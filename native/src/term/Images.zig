//! The Kitty graphics images of a pane as the app shows them: the pane's list of images, what a
//! tap on one of them hits, and the pixels of one. All of it reads libghostty-vt's storage through
//! the library's public C API; the library itself is not changed. The renderer tells the pane what
//! each frame drew (`Renderer.placeImages`), so a tap is answered from the picture on the screen.
//! docs/superpowers/specs/2026-12-21-terminal-image-viewer-design.md
const std = @import("std");
const c = @import("c");

/// An image of the storage by its id and the generation of its pixels: a deleted and re-transmitted
/// id has another generation, so it is another image.
pub const Key = struct { id: u32, generation: u64 };

/// A placement the storage gives no place of its own: a run of Unicode placeholder cells, or one
/// placed relative to another. Known by its image and the number its cells asked for, or by 0 for
/// the one they asked none for (omp asks none): the storage numbers that one itself, while the
/// frame reports 0 for its cells, so the two meet under the image alone.
pub const AnchorKey = struct { id: u32, placement: u32 };

/// Where such a placement last showed on the viewport, as a row of the document counted from the
/// history's top, with what the document was then. `seq` is the order the pane first saw such
/// placements in: it breaks ties on a row. `frame` is the frame that last showed it: its runs
/// scroll together, so within one frame the topmost run is its place.
pub const Anchor = struct {
    generation: u64,
    row: i64,
    seq: u64,
    /// Rows the document had, and where its live screen began, when the placement last showed.
    total: i64,
    screen_top: i64,
    frame: u64 = 0,
};

/// An image the last frame drew: the cells of the viewport it covers, in the order the terminal
/// reports it. Its row is negative when its top scrolled above the viewport. The frame draws the
/// images above the text after all the ones below, so `above` orders what two of them cover.
pub const Hit = struct { key: Key, col: i32, row: i32, cols: u32, rows: u32, above: bool };

/// An image of the pane's list: the size of its pixels, and where it sits in the document. `order`
/// breaks a tie on a row: the column of a placement the storage places, else the order of first sight.
pub const Entry = struct { id: u32, generation: u64, w: u32, h: u32, row: i64, order: u64 };

/// The pane's images in the viewer's order, with the generation of the storage: it changes whenever
/// the storage does. The caller frees `entries`.
pub const List = struct {
    generation: u64 = 0,
    entries: []Entry = &.{},

    pub fn deinit(l: List, gpa: std.mem.Allocator) void {
        gpa.free(l.entries);
    }
};

/// The most the viewer makes of one image, in bytes of RGBA: a larger one is shown smaller.
pub const max_bytes: usize = 32 * 1024 * 1024;

/// At most this many placements without a place of their own are remembered; the oldest first sight goes first.
pub const anchors_max: usize = 256;

/// The scrollbar: rows of the document, how far its top is scrolled above the viewport, and rows of the viewport.
pub const Scroll = struct { total: i64, offset: i64, len: i64 };

pub fn scroll(term: c.GhosttyTerminal) Scroll {
    var s: c.GhosttyTerminalScrollbar = .{};
    if (c.ghostty_terminal_get(term, c.GHOSTTY_TERMINAL_DATA_SCROLLBAR, &s) != c.GHOSTTY_SUCCESS) return .{ .total = 0, .offset = 0, .len = 0 };
    return .{ .total = @intCast(s.total), .offset = @intCast(s.offset), .len = @intCast(s.len) };
}

/// The row of the document the viewport row [viewport_row] is at.
pub fn documentRow(s: Scroll, viewport_row: i32) i64 {
    return s.offset + viewport_row;
}

/// The row an anchor stands for now, or null when what it showed is gone: the document lost rows
/// since it last showed (a scrollback erase), and the placement stood in the history that went.
/// One that stood on the live screen keeps its cells, numbered from the screen's top now.
pub fn anchoredRow(a: Anchor, s: Scroll) ?i64 {
    if (s.total < a.total) {
        const lost = a.total - s.total;
        // The live screen of then: its rows are still all there if it lost none of its own.
        if (a.row < a.screen_top) return null;
        if (lost > a.row) return null;
        return a.row - lost;
    }
    return a.row;
}

const Storage = struct {
    kg: c.GhosttyKittyGraphics,
    it: c.GhosttyKittyGraphicsPlacementIterator,
    generation: u64,

    fn open(term: c.GhosttyTerminal) ?Storage {
        var kg: c.GhosttyKittyGraphics = null;
        if (c.ghostty_terminal_get(term, c.GHOSTTY_TERMINAL_DATA_KITTY_GRAPHICS, @ptrCast(&kg)) != c.GHOSTTY_SUCCESS) return null;
        var it: c.GhosttyKittyGraphicsPlacementIterator = null;
        if (c.ghostty_kitty_graphics_placement_iterator_new(null, &it) != c.GHOSTTY_SUCCESS) return null;
        if (c.ghostty_kitty_graphics_get(kg, c.GHOSTTY_KITTY_GRAPHICS_DATA_PLACEMENT_ITERATOR, @ptrCast(&it)) != c.GHOSTTY_SUCCESS) {
            c.ghostty_kitty_graphics_placement_iterator_free(it);
            return null;
        }
        var generation: u64 = 0;
        _ = c.ghostty_kitty_graphics_get(kg, c.GHOSTTY_KITTY_GRAPHICS_DATA_GENERATION, &generation);
        return .{ .kg = kg, .it = it, .generation = generation };
    }

    fn close(s: Storage) void {
        c.ghostty_kitty_graphics_placement_iterator_free(s.it);
    }

    fn next(s: *Storage) bool {
        return c.ghostty_kitty_graphics_placement_next(s.it);
    }

    fn get(s: *Storage, comptime data: c_int, out: anytype) bool {
        return c.ghostty_kitty_graphics_placement_get(s.it, data, out) == c.GHOSTTY_SUCCESS;
    }
};

/// Where the storage places a placement, as a row of the document: on the viewport by what it shows
/// there, else by the cell it is attached to. Null for one the storage gives no place.
fn placementRow(s: *Storage, image: c.GhosttyKittyGraphicsImage, term: c.GhosttyTerminal, sc: Scroll) ?struct { row: i64, col: i64 } {
    var info = std.mem.zeroes(c.GhosttyKittyGraphicsPlacementRenderInfo);
    info.size = @sizeOf(c.GhosttyKittyGraphicsPlacementRenderInfo);
    if (c.ghostty_kitty_graphics_placement_render_info(s.it, image, term, &info) == c.GHOSTTY_SUCCESS and info.viewport_visible)
        return .{ .row = documentRow(sc, info.viewport_row), .col = info.viewport_col };
    var sel: c.GhosttySelection = .{ .start = .{}, .end = .{}, .rectangle = false };
    if (c.ghostty_kitty_graphics_placement_rect(s.it, image, term, &sel) != c.GHOSTTY_SUCCESS) return null;
    var pt: c.GhosttyPointCoordinate = undefined;
    if (c.ghostty_terminal_point_from_grid_ref(term, &sel.start, c.GHOSTTY_POINT_TAG_SCREEN, &pt) != c.GHOSTTY_SUCCESS) return null;
    if (pt.y > std.math.maxInt(i64) or pt.x > std.math.maxInt(i64)) return null;
    return .{ .row = @intCast(pt.y), .col = @intCast(pt.x) };
}

fn before(_: void, a: Entry, b: Entry) bool {
    if (a.row != b.row) return a.row < b.row;
    if (a.order != b.order) return a.order < b.order;
    return a.id < b.id;
}

/// Where a virtual placement of image [id], which the storage numbers [placement], last showed: by
/// the number its cells asked for, else by the image alone ([AnchorKey]).
fn anchorOf(anchors: *const std.AutoHashMapUnmanaged(AnchorKey, Anchor), id: u32, placement: u32) ?struct { key: AnchorKey, at: Anchor } {
    const asked: AnchorKey = .{ .id = id, .placement = placement };
    if (anchors.getPtr(asked)) |a| return .{ .key = asked, .at = a.* };
    const unnamed: AnchorKey = .{ .id = id, .placement = 0 };
    const a = anchors.getPtr(unnamed) orelse return null;
    return .{ .key = unnamed, .at = a.* };
}

/// The pane's images in the viewer's order. A placement the storage places is listed at its cell,
/// also once it scrolled into the history. One it gives no place is listed where it last showed on
/// the viewport (`anchors`), and not at all before it showed or after what it showed is gone.
/// Placements of one image, by id and generation, are one entry at the earliest of their places.
/// Anchors of placements the storage no longer holds are dropped from `anchors`.
pub fn list(gpa: std.mem.Allocator, term: c.GhosttyTerminal, anchors: *std.AutoHashMapUnmanaged(AnchorKey, Anchor)) !List {
    var s = Storage.open(term) orelse return .{};
    defer s.close();
    const sc = scroll(term);
    var entries: std.ArrayListUnmanaged(Entry) = .empty;
    errdefer entries.deinit(gpa);
    var places: std.AutoHashMapUnmanaged(Key, usize) = .empty;
    defer places.deinit(gpa);
    var held: std.AutoHashMapUnmanaged(AnchorKey, void) = .empty;
    defer held.deinit(gpa);
    while (s.next()) {
        var id: u32 = 0;
        var placement: u32 = 0;
        var virtual = false;
        _ = s.get(c.GHOSTTY_KITTY_GRAPHICS_PLACEMENT_DATA_IMAGE_ID, &id);
        _ = s.get(c.GHOSTTY_KITTY_GRAPHICS_PLACEMENT_DATA_PLACEMENT_ID, &placement);
        _ = s.get(c.GHOSTTY_KITTY_GRAPHICS_PLACEMENT_DATA_IS_VIRTUAL, &virtual);
        const image = c.ghostty_kitty_graphics_image(s.kg, id) orelse continue;
        var generation: u64 = 0;
        var w: u32 = 0;
        var h: u32 = 0;
        _ = c.ghostty_kitty_graphics_image_get(image, c.GHOSTTY_KITTY_GRAPHICS_IMAGE_DATA_GENERATION, &generation);
        _ = c.ghostty_kitty_graphics_image_get(image, c.GHOSTTY_KITTY_GRAPHICS_IMAGE_DATA_WIDTH, &w);
        _ = c.ghostty_kitty_graphics_image_get(image, c.GHOSTTY_KITTY_GRAPHICS_IMAGE_DATA_HEIGHT, &h);
        const anchor_key: AnchorKey = .{ .id = id, .placement = placement };
        try held.put(gpa, anchor_key, {});
        var row: i64 = 0;
        var order: u64 = 0;
        if (!virtual) {
            if (placementRow(&s, image, term, sc)) |at| {
                row = at.row;
                order = @intCast(@max(at.col, 0));
            } else if (anchors.get(anchor_key)) |a| {
                if (a.generation != generation) continue;
                row = anchoredRow(a, sc) orelse continue;
                order = a.seq;
            } else continue;
        } else {
            const found = anchorOf(anchors, id, placement) orelse continue;
            try held.put(gpa, found.key, {});
            const a = found.at;
            if (a.generation != generation) continue;
            row = anchoredRow(a, sc) orelse continue;
            order = a.seq;
        }
        const key: Key = .{ .id = id, .generation = generation };
        const gop = try places.getOrPut(gpa, key);
        if (!gop.found_existing) {
            gop.value_ptr.* = entries.items.len;
            try entries.append(gpa, .{ .id = id, .generation = generation, .w = w, .h = h, .row = row, .order = order });
        } else {
            const e = &entries.items[gop.value_ptr.*];
            if (row < e.row or (row == e.row and order < e.order)) {
                e.row = row;
                e.order = order;
            }
        }
    }
    std.mem.sort(Entry, entries.items, {}, before);
    // Anchors the storage no longer holds are of nothing.
    var stale: [16]AnchorKey = undefined;
    var stale_n: usize = 0;
    while (true) {
        stale_n = 0;
        var it = anchors.iterator();
        while (it.next()) |e| {
            if (held.contains(e.key_ptr.*)) continue;
            stale[stale_n] = e.key_ptr.*;
            stale_n += 1;
            if (stale_n == stale.len) break;
        }
        if (stale_n == 0) break;
        for (stale[0..stale_n]) |k| _ = anchors.remove(k);
    }
    return .{ .generation = s.generation, .entries = try entries.toOwnedSlice(gpa) };
}

/// An image's pixels as the storage keeps them, copied out of it (`Pane.imageRaw`): what `rgba`
/// makes the app's pixels from. The caller frees `src`.
pub const Raw = struct { src: []u8, w: u32, h: u32, format: c.GhosttyKittyImageFormat };

/// An image's pixels for the app: straight RGBA, the color as it was sent and beside its alpha, which
/// an Android bitmap multiplies with it as it is made; at most `max_side` px on either axis (0: any)
/// and `max_bytes` in all, the ratio kept. A smaller copy averages the pixels each of its pixels
/// covers.
pub const Pixels = struct { w: u32, h: u32, rgba: []u8 };

fn channel(src: []const u8, format: c.GhosttyKittyImageFormat, i: usize) ?[4]u8 {
    return switch (format) {
        c.GHOSTTY_KITTY_IMAGE_FORMAT_RGBA => if (src.len >= (i + 1) * 4) src[i * 4 ..][0..4].* else null,
        c.GHOSTTY_KITTY_IMAGE_FORMAT_RGB => if (src.len >= (i + 1) * 3) .{ src[i * 3], src[i * 3 + 1], src[i * 3 + 2], 255 } else null,
        c.GHOSTTY_KITTY_IMAGE_FORMAT_GRAY => if (src.len >= i + 1) .{ src[i], src[i], src[i], 255 } else null,
        c.GHOSTTY_KITTY_IMAGE_FORMAT_GRAY_ALPHA => if (src.len >= (i + 1) * 2) .{ src[i * 2], src[i * 2], src[i * 2], src[i * 2 + 1] } else null,
        else => null,
    };
}

/// A size in px.
pub const Size = struct { w: u32, h: u32 };

/// The size [w] × [h] is shown at under the caps: never less than 1 × 1.
pub fn shownSize(w: u32, h: u32, max_side: u32, max_bytes_: usize) Size {
    var scale: f64 = 1;
    const side = @max(w, h);
    if (max_side > 0 and side > max_side) scale = @as(f64, @floatFromInt(max_side)) / @as(f64, @floatFromInt(side));
    const full = @as(f64, @floatFromInt(@as(usize, w) * h)) * 4;
    if (full > @as(f64, @floatFromInt(max_bytes_))) scale = @min(scale, @sqrt(@as(f64, @floatFromInt(max_bytes_)) / full));
    return .{
        .w = @max(1, @as(u32, @intFromFloat(@floor(@as(f64, @floatFromInt(w)) * scale)))),
        .h = @max(1, @as(u32, @intFromFloat(@floor(@as(f64, @floatFromInt(h)) * scale)))),
    };
}

/// [src] is the image's pixels as the storage keeps them, [w] × [h] in [format].
pub fn rgba(gpa: std.mem.Allocator, src: []const u8, w: u32, h: u32, format: c.GhosttyKittyImageFormat, max_side: u32) !Pixels {
    if (w == 0 or h == 0) return error.NoPixels;
    const n = @as(usize, w) * h;
    if (channel(src, format, n - 1) == null) return error.NoPixels;
    const size = shownSize(w, h, max_side, max_bytes);
    const out = try gpa.alloc(u8, @as(usize, size.w) * size.h * 4);
    errdefer gpa.free(out);
    if (size.w == w and size.h == h) {
        for (0..n) |i| out[i * 4 ..][0..4].* = channel(src, format, i).?;
        return .{ .w = size.w, .h = size.h, .rgba = out };
    }
    const fw: f64 = @floatFromInt(w);
    const fh: f64 = @floatFromInt(h);
    for (0..size.h) |dy| {
        const y0 = @as(f64, @floatFromInt(dy)) * fh / @as(f64, @floatFromInt(size.h));
        const y1 = @as(f64, @floatFromInt(dy + 1)) * fh / @as(f64, @floatFromInt(size.h));
        for (0..size.w) |dx| {
            const x0 = @as(f64, @floatFromInt(dx)) * fw / @as(f64, @floatFromInt(size.w));
            const x1 = @as(f64, @floatFromInt(dx + 1)) * fw / @as(f64, @floatFromInt(size.w));
            // Straight color is averaged as premultiplied, then divided back: a transparent pixel adds no color.
            var sum: [4]f64 = .{ 0, 0, 0, 0 };
            var y = @floor(y0);
            while (y < y1) : (y += 1) {
                const wy = @min(y + 1, y1) - @max(y, y0);
                if (wy <= 0) continue;
                var x = @floor(x0);
                while (x < x1) : (x += 1) {
                    const wx = @min(x + 1, x1) - @max(x, x0);
                    if (wx <= 0) continue;
                    const p = channel(src, format, @as(usize, @intFromFloat(y)) * w + @as(usize, @intFromFloat(x))) orelse continue;
                    const a: f64 = @as(f64, @floatFromInt(p[3])) / 255;
                    const weight = wx * wy;
                    sum[0] += @as(f64, @floatFromInt(p[0])) * a * weight;
                    sum[1] += @as(f64, @floatFromInt(p[1])) * a * weight;
                    sum[2] += @as(f64, @floatFromInt(p[2])) * a * weight;
                    sum[3] += a * weight;
                }
            }
            const area = (x1 - x0) * (y1 - y0);
            const o = (dy * size.w + dx) * 4;
            for (0..3) |k| out[o + k] = if (sum[3] > 0) @intFromFloat(@min(255, @round(sum[k] / sum[3]))) else 0;
            out[o + 3] = @intFromFloat(@min(255, @round(sum[3] / area * 255)));
        }
    }
    return .{ .w = size.w, .h = size.h, .rgba = out };
}

test "shown size keeps the ratio under a side cap, a byte cap and both" {
    try std.testing.expectEqual(Size{ .w = 1000, .h = 500 }, shownSize(2000, 1000, 1000, max_bytes));
    // 4096 x 4096 is 64 MiB of RGBA: the byte cap halves its area, so 2896 x 2896 (33,546,240 bytes).
    try std.testing.expectEqual(Size{ .w = 2896, .h = 2896 }, shownSize(4096, 4096, 4096, max_bytes));
    try std.testing.expectEqual(Size{ .w = 128, .h = 80 }, shownSize(1600, 1000, 128, max_bytes));
    // No side cap asked (0) and 28 MiB in all: shown whole.
    try std.testing.expectEqual(Size{ .w = 7000, .h = 1000 }, shownSize(7000, 1000, 0, max_bytes));
    // 9000 x 9000 is 309 MiB: the byte cap alone makes it 2896 x 2896, the largest square under 32 MiB.
    try std.testing.expectEqual(Size{ .w = 2896, .h = 2896 }, shownSize(9000, 9000, 0, max_bytes));
    try std.testing.expectEqual(Size{ .w = 1, .h = 1 }, shownSize(3, 2, 0, 1));
}

test "a smaller copy averages the pixels it covers, each as much as its alpha weighs" {
    const gpa = std.testing.allocator;
    // 2 x 2: opaque red, green, blue and a half-transparent white.
    const src = [_]u8{ 255, 0, 0, 255, 0, 255, 0, 255, 0, 0, 255, 255, 255, 255, 255, 128 };
    const one = try rgba(gpa, &src, 2, 2, c.GHOSTTY_KITTY_IMAGE_FORMAT_RGBA, 1);
    defer gpa.free(one.rgba);
    try std.testing.expectEqual(@as(u32, 1), one.w);
    // Each color channel is (255 + 255 * 128/255) over the alpha (3 + 128/255); the alpha is that over the area 4.
    const c1: u8 = @intFromFloat(@round((255.0 + 128.0) / (3.0 + 128.0 / 255.0)));
    try std.testing.expectEqual([4]u8{ c1, c1, c1, @intFromFloat(@round((3 * 255.0 + 128) / 4.0)) }, one.rgba[0..4].*);
    try std.testing.expectEqual([4]u8{ 109, 109, 109, 223 }, one.rgba[0..4].*);
    const same = try rgba(gpa, &src, 2, 2, c.GHOSTTY_KITTY_IMAGE_FORMAT_RGBA, 0);
    defer gpa.free(same.rgba);
    // Shown whole, the pixels are as they were sent: the color beside its alpha, not multiplied with it.
    try std.testing.expectEqual([4]u8{ 255, 0, 0, 255 }, same.rgba[0..4].*);
    try std.testing.expectEqual([4]u8{ 255, 255, 255, 128 }, same.rgba[12..16].*);
}

test "pixels of other formats read as RGBA, and a short one is refused" {
    const gpa = std.testing.allocator;
    const rgb = try rgba(gpa, &[_]u8{ 10, 20, 30, 40, 50, 60 }, 2, 1, c.GHOSTTY_KITTY_IMAGE_FORMAT_RGB, 0);
    defer gpa.free(rgb.rgba);
    try std.testing.expectEqual([4]u8{ 10, 20, 30, 255 }, rgb.rgba[0..4].*);
    try std.testing.expectEqual([4]u8{ 40, 50, 60, 255 }, rgb.rgba[4..8].*);
    const gray = try rgba(gpa, &[_]u8{ 200, 100 }, 1, 1, c.GHOSTTY_KITTY_IMAGE_FORMAT_GRAY_ALPHA, 0);
    defer gpa.free(gray.rgba);
    try std.testing.expectEqual([4]u8{ 200, 200, 200, 100 }, gray.rgba[0..4].*);
    try std.testing.expectError(error.NoPixels, rgba(gpa, &[_]u8{ 1, 2, 3 }, 2, 1, c.GHOSTTY_KITTY_IMAGE_FORMAT_RGBA, 0));
}

test "an anchor stands while the document grows, and goes with the history it stood in" {
    const a: Anchor = .{ .generation = 1, .row = 3, .seq = 0, .total = 12, .screen_top = 2 };
    // More output: row 3 is still row 3, also once it scrolled into the history.
    try std.testing.expectEqual(@as(?i64, 3), anchoredRow(a, .{ .total = 40, .offset = 0, .len = 10 }));
    // The scrollback is erased: one that stood in it is gone.
    const in_history: Anchor = .{ .generation = 1, .row = 1, .seq = 0, .total = 12, .screen_top = 2 };
    try std.testing.expectEqual(@as(?i64, null), anchoredRow(in_history, .{ .total = 10, .offset = 0, .len = 10 }));
    // One that stood on the live screen keeps its cells, numbered from the screen's top.
    const on_screen: Anchor = .{ .generation = 1, .row = 9, .seq = 0, .total = 12, .screen_top = 2 };
    try std.testing.expectEqual(@as(?i64, 7), anchoredRow(on_screen, .{ .total = 10, .offset = 0, .len = 10 }));
    try std.testing.expectEqual(@as(i64, 13), documentRow(.{ .total = 23, .offset = 11, .len = 10 }, 2));
}
