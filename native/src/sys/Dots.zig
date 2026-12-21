//! The live caption's working dots, drawn by the core on a surface of their own (#1253): three circles in the accent
//! on the surface's backdrop, one lit after another, a step every `step_ms` by the monotonic clock. A thread of its own
//! owns an EGL context on the window Kotlin hands over (`DotsNative`, jni.zig), so hwui, the app's main thread and
//! RenderThread take no part in it. The places, the radius and the alpha curve are those `ui/TabMarks.kt` draws into the
//! window for the sidebar's rows and the overview's cards (`WorkingDots`, `workingDotAlpha`), which still draw
//! there: `place`, `alpha` and `phase` are held to them by the tests below, and Kotlin gives the two times.
//!
//! It draws with GLES into the window's own buffers, not into a buffer the thread locks: one the CPU writes has
//! SurfaceFlinger compose the layer itself, which cost it 19 % of a core against 11 % here (docs/perf.md, 2026-12-21).
const std = @import("std");
const jni = @import("jni.zig");
const pane = @import("pane");

const Trace = pane.Trace;

const gl = pane.gl;

/// A colour as Kotlin's `Color.toArgb()` writes it: alpha, red, green and blue, a byte each.
pub const Argb = u32;

/// Where the wave is at `uptime_ms` of the monotonic clock: 0 to 3 over a cycle of three `interval_ms`, the lit dot's
/// number and how far the light has passed on from it (`dotPhase` in ui/TabMarks.kt).
pub fn phase(uptime_ms: i64, interval_ms: i32) f32 {
    const interval: i64 = interval_ms;
    return @as(f32, @floatFromInt(@mod(uptime_ms, 3 * interval))) / @as(f32, @floatFromInt(interval_ms));
}

/// How much of the accent dot `index` shows at `at`: the whole of the lit dot, 0.45 of each other, and between on
/// those the light is passing (`workingDotAlpha` in ui/SidebarModel.kt).
pub fn alpha(at: f32, index: u2) f32 {
    const distance = @abs(at - @as(f32, @floatFromInt(index)));
    const weight = @max(0, @min(1, 1 - @min(distance, 3 - distance)));
    const eased = weight * weight * (3 - 2 * weight);
    return 0.45 + 0.55 * eased;
}

/// Where a dot is on a surface, in its pixels.
pub const Place = struct { x: f32, y: f32, radius: f32 };

/// Dot `index` on a surface of `width` by `height` px: each as high as the surface, the first at its left edge and the
/// last at its right edge, their centres on its middle line (`forEachWorkingDot` in ui/TabMarks.kt).
pub fn place(index: u2, width: f32, height: f32) Place {
    const radius = height / 2;
    const step = (width - height) / 2;
    return .{ .x = radius + @as(f32, @floatFromInt(index)) * step, .y = radius, .radius = radius };
}

/// What one frame shows.
pub const Frame = struct {
    /// How much of the accent each dot shows, as an 8-bit alpha.
    alphas: [3]f32,
    accent: Argb,
    backdrop: Argb,
};

/// The frame for `uptime_ms`. Each alpha is rounded to the 8 bits a `Paint` takes, as the drawing in the window rounds
/// it (`(255 * alpha).roundToInt()`), so a dot at 45% of white reads the same 115 both ways.
pub fn frame(uptime_ms: i64, interval_ms: i32, accent: Argb, backdrop: Argb) Frame {
    const at = phase(uptime_ms, interval_ms);
    var alphas: [3]f32 = undefined;
    for (&alphas, 0..) |*a, index| a.* = @round(255 * alpha(at, @intCast(index))) / 255;
    return .{ .alphas = alphas, .accent = accent, .backdrop = backdrop };
}

/// One surface being drawn, by a thread of its own; `stop` ends the thread and frees it.
pub const Drawer = struct {
    /// Guards `stopping`; the thread waits on it between two steps.
    lock: pane.Lock = .{},
    /// Set by `stop`: the thread ends without another frame.
    stopping: bool = false,
    /// The colours, the accent in the low 32 bits and the backdrop above them; read before each frame.
    colours: std.atomic.Value(u64),
    /// The window: a reference the thread gives up when it ends.
    window: *anyopaque,
    /// A frame every this many ns.
    step_ns: i128,
    interval_ms: i32,
    thread: ?std.Thread = null,
};

/// Starts the dots on `window` and takes over the caller's reference to it: a thread of its own draws a frame, then
/// one every `step_ms`, the wave in cycles of three `interval_ms`, in `accent` on `backdrop`; a time under 1 ms is
/// taken as 1 ms. Null when there is no thread for it: the reference is given up then, and the surface is not drawn.
pub fn start(window: *anyopaque, step_ms: i32, interval_ms: i32, accent: Argb, backdrop: Argb) ?*Drawer {
    const d = std.heap.c_allocator.create(Drawer) catch {
        gl.ANativeWindow_release(window);
        return null;
    };
    d.* = .{
        .colours = .init(packColours(accent, backdrop)),
        .window = window,
        .step_ns = @as(i128, @max(step_ms, 1)) * std.time.ns_per_ms,
        .interval_ms = @max(interval_ms, 1),
    };
    d.thread = std.Thread.spawn(.{}, run, .{d}) catch {
        std.heap.c_allocator.destroy(d);
        gl.ANativeWindow_release(window);
        return null;
    };
    return d;
}

/// The dots in `accent` on `backdrop` from the next frame on.
pub fn setColours(d: *Drawer, accent: Argb, backdrop: Argb) void {
    d.colours.store(packColours(accent, backdrop), .release);
}

/// Ends the thread, which gives the surface up, and frees the drawer. No frame is drawn on the surface after it.
pub fn stop(d: *Drawer) void {
    d.lock.lock();
    d.stopping = true;
    d.lock.signal();
    d.lock.unlock();
    if (d.thread) |thread| thread.join();
    std.heap.c_allocator.destroy(d);
}

fn packColours(accent: Argb, backdrop: Argb) u64 {
    return @as(u64, accent) | (@as(u64, backdrop) << 32);
}

/// The monotonic clock in ms, which the wave is read from (`SystemClock.uptimeMillis()`).
fn uptimeMs(now_ns: i128) i64 {
    return @intCast(@divFloor(now_ns, std.time.ns_per_ms));
}

/// The thread: the surface's EGL context, a frame at once and one every `step_ms` until `stop` wakes it or the window
/// takes no frame (a surface that is gone returns from the swap at once). The window's reference is given up last.
fn run(d: *Drawer) void {
    Trace.nameThread("velo-dots", "");
    defer gl.ANativeWindow_release(d.window);
    var g: Gl = .{};
    g.setup(d.window) catch |err| {
        jni.log(.warn, "dots: {s}: the working dots are not drawn on this surface", .{@errorName(err)});
        return;
    };
    defer g.teardown();
    if (!g.draw(frameOf(d, pane.monoNow()))) return;
    var next = pane.monoNow() + d.step_ns;
    while (true) {
        d.lock.lock();
        while (!d.stopping and pane.monoNow() < next) _ = d.lock.waitUntil(next);
        const stopped = d.stopping;
        d.lock.unlock();
        if (stopped) return;
        const now = pane.monoNow();
        // A step that waited long, as the phone did, starts afresh rather than catching up.
        next = @max(next + d.step_ns, now + d.step_ns);
        if (!g.draw(frameOf(d, now))) return;
    }
}

fn frameOf(d: *Drawer, now_ns: i128) Frame {
    const colours = d.colours.load(.acquire);
    return frame(uptimeMs(now_ns), d.interval_ms, @truncate(colours), @truncate(colours >> 32));
}

/// The thread's EGL display, surface and context, and the program that draws a frame
/// (`term/Renderer.zig` has the panes').
const Gl = struct {
    dpy: gl.EGLDisplay = gl.EGL_NO_DISPLAY,
    surf: gl.EGLSurface = gl.EGL_NO_SURFACE,
    ctx: gl.EGLContext = gl.EGL_NO_CONTEXT,
    prog: gl.GLuint = 0,
    u_alphas: gl.GLint = -1,
    u_accent: gl.GLint = -1,
    u_backdrop: gl.GLint = -1,
    u_radius: gl.GLint = -1,
    u_step: gl.GLint = -1,

    fn setup(g: *Gl, window: *anyopaque) !void {
        g.dpy = gl.eglGetDisplay(gl.EGL_DEFAULT_DISPLAY);
        if (g.dpy == gl.EGL_NO_DISPLAY or gl.eglInitialize(g.dpy, null, null) == 0) return error.Egl;
        const attrs = [_]gl.EGLint{
            gl.EGL_RENDERABLE_TYPE, gl.EGL_OPENGL_ES3_BIT,
            gl.EGL_SURFACE_TYPE,    gl.EGL_WINDOW_BIT,
            gl.EGL_RED_SIZE,        8,
            gl.EGL_GREEN_SIZE,      8,
            gl.EGL_BLUE_SIZE,       8,
            gl.EGL_ALPHA_SIZE,      8,
            gl.EGL_NONE,
        };
        var cfg: [1]gl.EGLConfig = .{null};
        var n: gl.EGLint = 0;
        if (gl.eglChooseConfig(g.dpy, &attrs, &cfg, 1, &n) == 0 or n < 1) return error.Egl;
        g.surf = gl.eglCreateWindowSurface(g.dpy, cfg[0], window, null);
        if (g.surf == gl.EGL_NO_SURFACE) return error.Egl;
        errdefer _ = gl.eglDestroySurface(g.dpy, g.surf);
        const ctx_attrs = [_]gl.EGLint{ gl.EGL_CONTEXT_CLIENT_VERSION, 3, gl.EGL_NONE };
        g.ctx = gl.eglCreateContext(g.dpy, cfg[0], gl.EGL_NO_CONTEXT, &ctx_attrs);
        if (g.ctx == gl.EGL_NO_CONTEXT) return error.Egl;
        errdefer _ = gl.eglDestroyContext(g.dpy, g.ctx);
        if (gl.eglMakeCurrent(g.dpy, g.surf, g.surf, g.ctx) == 0) return error.Egl;
        g.prog = try program();
        gl.glUseProgram(g.prog);
        g.u_alphas = gl.glGetUniformLocation(g.prog, "u_alphas");
        g.u_accent = gl.glGetUniformLocation(g.prog, "u_accent");
        g.u_backdrop = gl.glGetUniformLocation(g.prog, "u_backdrop");
        g.u_radius = gl.glGetUniformLocation(g.prog, "u_radius");
        g.u_step = gl.glGetUniformLocation(g.prog, "u_step");
    }

    /// One frame of the surface's own size, handed to the window: false when it took it not.
    fn draw(g: *Gl, f: Frame) bool {
        Trace.begin("Dots.frame");
        defer Trace.end();
        var w: gl.EGLint = 0;
        var h: gl.EGLint = 0;
        if (gl.eglQuerySurface(g.dpy, g.surf, gl.EGL_WIDTH, &w) == 0 or
            gl.eglQuerySurface(g.dpy, g.surf, gl.EGL_HEIGHT, &h) == 0 or w <= 0 or h <= 0) return false;
        const across = place(1, @floatFromInt(w), @floatFromInt(h));
        const radius = across.radius;
        gl.glViewport(0, 0, w, h);
        gl.glUniform3f(g.u_alphas, f.alphas[0], f.alphas[1], f.alphas[2]);
        gl.glUniform3f(g.u_accent, channel(f.accent, 16), channel(f.accent, 8), channel(f.accent, 0));
        gl.glUniform3f(g.u_backdrop, channel(f.backdrop, 16), channel(f.backdrop, 8), channel(f.backdrop, 0));
        gl.glUniform1f(g.u_radius, radius);
        gl.glUniform1f(g.u_step, across.x - radius);
        gl.glDrawArrays(gl.GL_TRIANGLES, 0, 3);
        return gl.eglSwapBuffers(g.dpy, g.surf) != 0;
    }

    /// Everything the thread holds of EGL and GL, in the order `Renderer.teardown` lets it go.
    fn teardown(g: *Gl) void {
        if (g.ctx != gl.EGL_NO_CONTEXT) {
            if (g.prog != 0) gl.glDeleteProgram(g.prog);
            _ = gl.eglMakeCurrent(g.dpy, gl.EGL_NO_SURFACE, gl.EGL_NO_SURFACE, gl.EGL_NO_CONTEXT);
            _ = gl.eglDestroyContext(g.dpy, g.ctx);
        }
        if (g.surf != gl.EGL_NO_SURFACE) _ = gl.eglDestroySurface(g.dpy, g.surf);
        if (g.dpy != gl.EGL_NO_DISPLAY) _ = gl.eglReleaseThread();
    }
};

fn channel(argb: Argb, shift: u5) f32 {
    return @as(f32, @floatFromInt((argb >> shift) & 0xff)) / 255;
}

const vs_src: [*:0]const u8 =
    \\#version 300 es
    \\// A triangle over the whole surface, from the vertex id alone.
    \\void main() {
    \\    vec2 corner = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2));
    \\    gl_Position = vec4(corner * 2.0 - 1.0, 0.0, 1.0);
    \\}
;

const fs_src: [*:0]const u8 =
    \\#version 300 es
    \\precision highp float;
    \\uniform vec3 u_alphas;
    \\uniform vec3 u_accent;
    \\uniform vec3 u_backdrop;
    \\uniform float u_radius;
    \\uniform float u_step;
    \\out vec4 outColor;
    \\void main() {
    \\    // A pixel is covered by its distance from the dot's centre, over one pixel at the edge, as
    \\    // Skia's antialiasing covers it. Each centre is at half the height, so it does not matter
    \\    // from where the surface counts y. The colours mix as they are stored, not in linear light,
    \\    // as the canvas mixed them.
    \\    float cover = 0.0;
    \\    for (int i = 0; i < 3; i++) {
    \\        vec2 centre = vec2(u_radius + float(i) * u_step, u_radius);
    \\        float distance = length(gl_FragCoord.xy - centre);
    \\        float inside = clamp(u_radius - distance + 0.5, 0.0, 1.0) * u_alphas[i];
    \\        cover = 1.0 - (1.0 - cover) * (1.0 - inside);
    \\    }
    \\    outColor = vec4(mix(u_backdrop, u_accent, cover), 1.0);
    \\}
;

fn shader(kind: gl.GLenum, src: [*:0]const u8) !gl.GLuint {
    const s = gl.glCreateShader(kind);
    const srcs = [1][*]const u8{src};
    gl.glShaderSource(s, 1, &srcs, null);
    gl.glCompileShader(s);
    var ok: gl.GLint = 0;
    gl.glGetShaderiv(s, gl.GL_COMPILE_STATUS, &ok);
    if (ok == 0) {
        var log: [512:0]u8 = @splat(0);
        gl.glGetShaderInfoLog(s, 511, null, &log);
        jni.log(.err, "dots: the shader did not compile: {s}", .{std.mem.sliceTo(&log, 0)});
        gl.glDeleteShader(s);
        return error.Shader;
    }
    return s;
}

fn program() !gl.GLuint {
    const v = try shader(gl.GL_VERTEX_SHADER, vs_src);
    defer gl.glDeleteShader(v);
    const f = try shader(gl.GL_FRAGMENT_SHADER, fs_src);
    defer gl.glDeleteShader(f);
    const p = gl.glCreateProgram();
    gl.glAttachShader(p, v);
    gl.glAttachShader(p, f);
    gl.glLinkProgram(p);
    var ok: gl.GLint = 0;
    gl.glGetProgramiv(p, gl.GL_LINK_STATUS, &ok);
    if (ok == 0) {
        jni.log(.err, "dots: the program did not link", .{});
        gl.glDeleteProgram(p);
        return error.Shader;
    }
    return p;
}

test "dots: the lit dot is whole, the others are at 45%, and the light passes between two in the same curve" {
    for (0..3) |index| {
        const i: u2 = @intCast(index);
        const other: u2 = @intCast((index + 1) % 3);
        const at: f32 = @floatFromInt(index);
        try std.testing.expectApproxEqAbs(@as(f32, 1), alpha(at, i), 0.0001);
        try std.testing.expectApproxEqAbs(@as(f32, 0.45), alpha(at, other), 0.0001);
        try std.testing.expectEqual(alpha(0, i), alpha(3, i));
        const halfway = alpha(at + 0.5, i);
        try std.testing.expect(halfway >= 0.7 and halfway <= 0.75);
        try std.testing.expectEqual(halfway, alpha(at + 0.5, other));
    }
}

test "dots: the phase is read from the clock once a cycle of three intervals" {
    try std.testing.expectEqual(@as(f32, 0), phase(0, 220));
    try std.testing.expectEqual(@as(f32, 1), phase(220, 220));
    try std.testing.expectEqual(@as(f32, 2), phase(440, 220));
    // A cycle later the wave is where it was.
    try std.testing.expectEqual(@as(f32, 0), phase(660, 220));
    try std.testing.expectEqual(phase(66, 220), phase(726, 220));
}

test "dots: each dot is as high as a 50 x 11 px surface, the first at its left edge and the last at its right" {
    const first = place(0, 50, 11);
    try std.testing.expectEqual(Place{ .x = 5.5, .y = 5.5, .radius = 5.5 }, first);
    try std.testing.expectEqual(Place{ .x = 25, .y = 5.5, .radius = 5.5 }, place(1, 50, 11));
    const last = place(2, 50, 11);
    try std.testing.expectEqual(@as(f32, 44.5), last.x);
    try std.testing.expectEqual(@as(f32, 50), last.x + last.radius);
    // The centres are as far apart each time.
    try std.testing.expectEqual(@as(f32, 19.5), place(1, 50, 11).x - first.x);
    try std.testing.expectEqual(@as(f32, 19.5), last.x - place(1, 50, 11).x);
}

test "dots: the alphas are what a Paint takes, 8 bits, and each dot is lit in turn" {
    const dim: f32 = @as(f32, @round(255 * 0.45)) / 255;
    // White at 45% over opaque blue reads 115: 115 of 255.
    try std.testing.expectEqual(@as(f32, 115), dim * 255);
    try std.testing.expectEqual([3]f32{ 1, dim, dim }, frame(0, 220, 0xFFFFFFFF, 0xFF0000FF).alphas);
    try std.testing.expectEqual([3]f32{ dim, 1, dim }, frame(220, 220, 0xFFFFFFFF, 0xFF0000FF).alphas);
    try std.testing.expectEqual([3]f32{ dim, dim, 1 }, frame(440, 220, 0xFFFFFFFF, 0xFF0000FF).alphas);
    // A step on, the light is between two dots: one gives way to the other by the same amount.
    const passing = frame(66, 220, 0, 0).alphas;
    try std.testing.expect(passing[0] > dim and passing[0] < 1 and passing[1] > dim and passing[1] < 1);
    try std.testing.expectEqual(@as(f32, 0), passing[2] - dim);
    try std.testing.expectApproxEqAbs(@as(f32, 1) + dim, passing[0] + passing[1], 0.01);
    // The colours cross as they were given.
    const f = frame(0, 220, 0xFF102030, 0xFF405060);
    try std.testing.expectEqual(@as(Argb, 0xFF102030), f.accent);
    try std.testing.expectEqual(@as(Argb, 0xFF405060), f.backdrop);
}

test "dots: the packed colours each keep their 32 bits" {
    try std.testing.expectEqual(@as(u64, 0xFF405060_FF102030), packColours(0xFF102030, 0xFF405060));
    try std.testing.expectEqual(@as(u32, 0xFF102030), @as(u32, @truncate(packColours(0xFF102030, 0xFF405060))));
    try std.testing.expectEqual(@as(u32, 0xFF405060), @as(u32, @truncate(packColours(0xFF102030, 0xFF405060) >> 32)));
}
