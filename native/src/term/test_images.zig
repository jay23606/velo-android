//! The pane's Kitty graphics images as the app shows them, on a real libghostty-vt terminal: the
//! list in the viewer's order, the image a tap hits, and the pixels of one (`Pane.Images`).
const std = @import("std");
const c = @import("c");
const P = @import("Pane.zig");
const Pane = P.Pane;
const Images = P.Images;
const Renderer = @import("Renderer.zig");

fn noGlyph(_: *anyopaque, _: []const u8, _: bool, _: bool, _: u32, _: u32, _: u32) ?P.GlyphBitmap {
    return null;
}

var dummy: u8 = 0;
/// A glyph source with no reference count: it outlives every render thread.
const no_glyphs: P.GlyphSource = .{ .ctx = &dummy, .rasterize = noGlyph };

const cell_w = 6;
const cell_h = 12;

/// A 40 × 10 terminal of 6 × 12 px cells on a 240 × 120 px surface.
fn pane() !*Pane {
    const p = try Pane.create(std.testing.allocator, no_glyphs);
    errdefer p.destroy();
    p.setFontSizePx(10);
    p.resize(40, 10, cell_w, cell_h);
    p.surface_w = 40 * cell_w;
    p.surface_h = 10 * cell_h;
    return p;
}

/// The middle of the cell (col, row) on the surface, as (x, y).
fn cell(col: i32, row: i32) [2]f32 {
    return .{
        @as(f32, @floatFromInt(col)) * cell_w + cell_w / 2,
        @as(f32, @floatFromInt(row)) * cell_h + cell_h / 2,
    };
}

fn hit(p: *Pane, col: i32, row: i32) ?Images.Key {
    const at = cell(col, row);
    return p.imageAt(at[0], at[1]);
}

/// One frame of [p], every image given the same texture: what it draws is what a tap hits.
fn frame(p: *Pane) !void {
    var t = try Renderer.TestRenderer.init(p);
    defer t.deinit();
    try t.buildOnly();
    try t.placeImagesWith(Renderer.PlainTextures{});
}

/// One Kitty graphics escape: `ESC _ G <keys> ESC \`.
fn apc(p: *Pane, keys: []const u8) void {
    var buf: [160]u8 = undefined;
    p.write(std.fmt.bufPrint(&buf, "\x1b_G{s}\x1b\\", .{keys}) catch unreachable);
}

/// The image [id], [w] × [h] px of RGBA: each pixel (x mod 256, y mod 256, id mod 256, 255).
fn pixelsOf(gpa: std.mem.Allocator, id: u32, w: u32, h: u32) ![]u8 {
    const data = try gpa.alloc(u8, @as(usize, w) * h * 4);
    for (0..h) |y| for (0..w) |x| {
        const i = (y * w + x) * 4;
        data[i..][0..4].* = .{ @intCast(x % 256), @intCast(y % 256), @intCast(id % 256), 255 };
    };
    return data;
}

/// Transmits the image [id] in base64 chunks; nothing is placed.
fn transmit(gpa: std.mem.Allocator, p: *Pane, id: u32, w: u32, h: u32) !void {
    const data = try pixelsOf(gpa, id, w, h);
    defer gpa.free(data);
    const enc = std.base64.standard.Encoder;
    const text = try gpa.alloc(u8, enc.calcSize(data.len));
    defer gpa.free(text);
    _ = enc.encode(text, data);
    var out: std.ArrayList(u8) = .empty;
    defer out.deinit(gpa);
    const chunk = 512;
    var n: usize = 0;
    while (n < text.len) : (n += chunk) {
        const more: u8 = @intFromBool(n + chunk < text.len);
        var keys: [96]u8 = undefined;
        const head = if (n == 0) try std.fmt.bufPrint(&keys, "a=t,f=32,s={d},v={d},i={d},m={d};", .{ w, h, id, more }) else try std.fmt.bufPrint(&keys, "m={d};", .{more});
        try out.appendSlice(gpa, "\x1b_G");
        try out.appendSlice(gpa, head);
        try out.appendSlice(gpa, text[n..@min(n + chunk, text.len)]);
        try out.appendSlice(gpa, "\x1b\\");
    }
    p.write(out.items);
}

/// The placeholder diacritics, as the Kitty protocol lists them: by row and by column.
const diacritics = [_]u21{ 0x0305, 0x030D, 0x030E, 0x0310, 0x0312, 0x033D, 0x033E, 0x033F, 0x0346, 0x034A, 0x034B, 0x034C };

/// A row of [n] placeholder cells for the image [id] and its placement [placement], as omp writes
/// them: the image id is the text's color, the placement the underline's color, and each cell is
/// U+10EEEE and two diacritics, the image row's ([image_row], from 0) and the column's. Written on
/// the screen's row [row] (from 0); the cursor stays after the cells.
fn placeholders(gpa: std.mem.Allocator, p: *Pane, id: u32, placement: u32, n: usize, image_row: usize, row: usize) !void {
    var line: std.ArrayList(u8) = .empty;
    defer line.deinit(gpa);
    try line.print(gpa, "\x1b[{d};1H\x1b[38;2;{d};{d};{d}m\x1b[58:2::{d}:{d}:{d}m", .{ row + 1, id >> 16 & 255, id >> 8 & 255, id & 255, placement >> 16 & 255, placement >> 8 & 255, placement & 255 });
    var buf: [4]u8 = undefined;
    for (0..n) |col| for ([_]u21{ 0x10EEEE, diacritics[image_row], diacritics[col] }) |cp| {
        try line.appendSlice(gpa, buf[0..try std.unicode.utf8Encode(cp, &buf)]);
    };
    try line.appendSlice(gpa, "\x1b[39;59m");
    p.write(line.items);
}

fn expectIds(l: Images.List, ids: []const u32) !void {
    var got: [16]u32 = undefined;
    for (l.entries, 0..) |e, i| got[i] = e.id;
    try std.testing.expectEqualSlices(u32, ids, got[0..l.entries.len]);
}

fn expectSize(e: Images.Entry, w: u32, h: u32) !void {
    try std.testing.expectEqual(w, e.w);
    try std.testing.expectEqual(h, e.h);
}

test "images: the list follows the document, keeps what scrolled into the history, merges one image's rows and drops a deleted image" {
    const gpa = std.testing.allocator;
    const p = try pane();
    defer p.destroy();
    p.write("L0\r\nL1\r\n");
    try transmit(gpa, p, 7, 64, 32);
    apc(p, "a=p,i=7,c=7,r=2,C=1;"); // row 2, 7 × 2 cells; the cursor stays
    p.write("\r\n\r\n\r\n"); // row 5
    try transmit(gpa, p, 11, 64, 40);
    apc(p, "a=p,i=11,p=1,C=1,c=7,r=1;"); // row 5: the upper half
    p.write("\r\n");
    apc(p, "a=p,i=11,p=2,C=1,c=7,r=1;"); // row 6: the lower half
    p.write("\r\n"); // row 7
    try transmit(gpa, p, 9, 100, 40);
    apc(p, "a=p,U=1,i=9,p=1,c=10,r=2;"); // shown by placeholder cells from the cursor on
    try placeholders(gpa, p, 9, 1, 10, 0, 7);
    try placeholders(gpa, p, 9, 1, 10, 1, 8);

    try frame(p);
    var shown = try p.imageList(gpa);
    defer shown.deinit(gpa);
    try expectIds(shown, &.{ 7, 11, 9 });
    try std.testing.expectEqual(@as(i64, 2), shown.entries[0].row);
    try std.testing.expectEqual(@as(i64, 5), shown.entries[1].row);
    try std.testing.expectEqual(@as(i64, 7), shown.entries[2].row);
    try expectSize(shown.entries[0], 64, 32);
    try expectSize(shown.entries[1], 64, 40);
    try expectSize(shown.entries[2], 100, 40);
    const generation = shown.generation;

    // Twelve more lines: every image is in the history and none on the viewport. All stay, where they were.
    p.write("\x1b[10;1H");
    for (0..12) |_| p.write("\r\n");
    try frame(p);
    var history = try p.imageList(gpa);
    defer history.deinit(gpa);
    try expectIds(history, &.{ 7, 11, 9 });
    try std.testing.expectEqual(@as(i64, 2), history.entries[0].row);
    try std.testing.expectEqual(@as(i64, 5), history.entries[1].row);
    try std.testing.expectEqual(@as(i64, 7), history.entries[2].row);
    // Output alone changes no image.
    try std.testing.expectEqual(generation, history.generation);
    // Nothing is on the viewport to tap.
    try std.testing.expectEqual(@as(?Images.Key, null), hit(p, 3, 1));

    // The program deletes its oldest image, as omp does.
    apc(p, "a=d,d=I,i=7;");
    var rest = try p.imageList(gpa);
    defer rest.deinit(gpa);
    try expectIds(rest, &.{ 11, 9 });
    try std.testing.expect(rest.generation != generation);

    // A reset leaves nothing.
    p.write("\x1bc");
    try frame(p);
    var none = try p.imageList(gpa);
    defer none.deinit(gpa);
    try std.testing.expectEqual(@as(usize, 0), none.entries.len);
    try std.testing.expectEqual(@as(usize, 0), p.image_anchors.count());
}

test "images: a placeholder image is listed from where a frame showed it, also once it scrolled away, and not after a scrollback erase took its cells" {
    const gpa = std.testing.allocator;
    const p = try pane();
    defer p.destroy();
    try transmit(gpa, p, 9, 100, 40);
    apc(p, "a=p,U=1,i=9,p=1,c=10,r=2;");
    // The storage holds it, but it has no place of its own until a frame shows its cells.
    var before = try p.imageList(gpa);
    defer before.deinit(gpa);
    try std.testing.expectEqual(@as(usize, 0), before.entries.len);

    try placeholders(gpa, p, 9, 1, 10, 0, 0);
    try placeholders(gpa, p, 9, 1, 10, 1, 1);
    try frame(p);
    var shown = try p.imageList(gpa);
    defer shown.deinit(gpa);
    try expectIds(shown, &.{9});
    try std.testing.expectEqual(@as(i64, 0), shown.entries[0].row);

    // It scrolls into the history and stays listed where it was.
    p.write("\x1b[10;1H");
    for (0..12) |_| p.write("\r\n");
    try frame(p);
    var kept = try p.imageList(gpa);
    defer kept.deinit(gpa);
    try expectIds(kept, &.{9});
    try std.testing.expectEqual(@as(i64, 0), kept.entries[0].row);

    // The scrollback is erased: the cells it showed on went with it, and so does its entry.
    p.write("\x1b[3J");
    try frame(p);
    var erased = try p.imageList(gpa);
    defer erased.deinit(gpa);
    try std.testing.expectEqual(@as(usize, 0), erased.entries.len);
    try std.testing.expectEqual(@as(usize, 0), p.image_anchors.count());

    // One on the live screen keeps its cells when the history under it goes: row 6 of the document, then row 3.
    for (0..3) |_| p.write("\r\n"); // the cursor is on the last row: three lines of history
    p.write("\x1b[4;1H");
    try transmit(gpa, p, 10, 64, 40);
    apc(p, "a=p,U=1,i=10,p=1,c=8,r=2;");
    try placeholders(gpa, p, 10, 1, 8, 0, 3);
    try placeholders(gpa, p, 10, 1, 8, 1, 4);
    try frame(p);
    var before_erase = try p.imageList(gpa);
    defer before_erase.deinit(gpa);
    try expectIds(before_erase, &.{10});
    try std.testing.expectEqual(@as(i64, 6), before_erase.entries[0].row);
    p.write("\x1b[3J");
    try frame(p);
    var live = try p.imageList(gpa);
    defer live.deinit(gpa);
    try expectIds(live, &.{10});
    try std.testing.expectEqual(@as(i64, 3), live.entries[0].row);
}

test "images: a tap hits the image on its cells, the one drawn last where two cover a cell, and only the rows it shows" {
    const gpa = std.testing.allocator;
    const p = try pane();
    defer p.destroy();
    try transmit(gpa, p, 7, 64, 32);
    p.write("\x1b[1;1H");
    apc(p, "a=p,i=7,c=7,r=2,z=-1,C=1;"); // rows 0-1, 7 cells wide, below the text
    try transmit(gpa, p, 11, 64, 40);
    p.write("\x1b[4;1H");
    apc(p, "a=p,i=11,p=1,C=1,c=7,r=1;"); // row 3
    p.write("\x1b[5;1H");
    apc(p, "a=p,i=11,p=2,C=1,c=7,r=1,x=0,y=20;"); // row 4: the lower half of the image
    try transmit(gpa, p, 9, 100, 40);
    p.write("\x1b[7;1H");
    apc(p, "a=p,U=1,i=9,p=1,c=10,r=2;");
    try placeholders(gpa, p, 9, 1, 10, 0, 6);
    try placeholders(gpa, p, 9, 1, 10, 1, 7);

    // Before a frame drew them, nothing is to tap.
    try std.testing.expectEqual(@as(?Images.Key, null), hit(p, 3, 1));

    try frame(p);
    const seven = hit(p, 3, 1).?;
    try std.testing.expectEqual(@as(u32, 7), seven.id);
    try std.testing.expectEqual(seven, hit(p, 0, 1).?);
    try std.testing.expectEqual(@as(?Images.Key, null), hit(p, 7, 1)); // the cell right of it
    try std.testing.expectEqual(@as(?Images.Key, null), hit(p, 3, 2)); // the row below it
    try std.testing.expectEqual(@as(?Images.Key, null), p.imageAt(-5, cell(3, 1)[1])); // the margin
    try std.testing.expectEqual(@as(?Images.Key, null), p.imageAt(cell(3, 1)[0], std.math.nan(f32)));
    // Both rows of one image are that image.
    try std.testing.expectEqual(@as(u32, 11), hit(p, 0, 3).?.id);
    try std.testing.expectEqual(@as(u32, 11), hit(p, 6, 4).?.id);
    try std.testing.expectEqual(@as(?Images.Key, null), hit(p, 0, 5)); // the row between it and the placeholders
    // Placeholder cells are their image too.
    const nine = hit(p, 0, 6).?;
    try std.testing.expectEqual(@as(u32, 9), nine.id);
    try std.testing.expectEqual(nine, hit(p, 9, 7).?);
    try std.testing.expectEqual(@as(?Images.Key, null), hit(p, 10, 7)); // the cell right of them

    // Another image over the first, in the same cells and above the text (a z-index of 0 or more):
    // the frame draws that layer after the one below, so it is what the screen shows there.
    try transmit(gpa, p, 12, 64, 32);
    p.write("\x1b[1;1H");
    apc(p, "a=p,i=12,c=7,r=2,C=1;");
    try frame(p);
    try std.testing.expectEqual(@as(u32, 12), hit(p, 3, 1).?.id);
    apc(p, "a=d,d=I,i=12;");
    try frame(p);
    try std.testing.expectEqual(@as(u32, 7), hit(p, 3, 1).?.id);

    // One line scrolls the screen: the first image's top row is above the viewport, and its lower
    // row still shows.
    p.write("\x1b[10;1H\r\n");
    try frame(p);
    try std.testing.expectEqual(@as(u32, 7), hit(p, 3, 0).?.id);
    // One more: none of it shows; the others are where the screen scrolled them to.
    p.write("\r\n");
    try frame(p);
    try std.testing.expectEqual(@as(?Images.Key, null), hit(p, 3, 0));
    try std.testing.expectEqual(@as(u32, 11), hit(p, 0, 1).?.id);
    try std.testing.expectEqual(@as(u32, 9), hit(p, 0, 4).?.id);
}

/// One picture as omp places the ones in its answers (`xwt`/`Rwt`): transmitted whole, then placed on
/// [rows] rows of 10 placeholder cells with the columns and rows named (`c=10,r=rows`) but no
/// placement number of their own; the image id is the cells' color. A blank row follows.
fn ompPicture(gpa: std.mem.Allocator, p: *Pane, id: u32, h: u32, rows: usize) !void {
    try transmit(gpa, p, id, 100, h);
    var keys: [96]u8 = undefined;
    p.write(try std.fmt.bufPrint(&keys, "\x1b_Ga=p,U=1,q=2,i={d},c=10,r={d};\x1b\\\x1b[38;2;0;0;{d}m", .{ id, rows, id }));
    var buf: [4]u8 = undefined;
    for (0..rows) |r| {
        for (0..10) |col| for ([_]u21{ 0x10EEEE, diacritics[r], diacritics[col] }) |cp| {
            p.write(buf[0..try std.unicode.utf8Encode(cp, &buf)]);
        };
        p.write("\r\n");
    }
    p.write("\x1b[39;59m\r\n");
}

test "images: pictures placed on cells that name no placement are listed in order, and each one opens" {
    const gpa = std.testing.allocator;
    const p = try pane();
    defer p.destroy();
    try ompPicture(gpa, p, 21, 40, 2);
    try ompPicture(gpa, p, 22, 60, 2);
    try ompPicture(gpa, p, 23, 80, 2);
    try frame(p);

    const l = try p.imageList(gpa);
    defer l.deinit(gpa);
    try expectIds(l, &.{ 21, 22, 23 });
    try std.testing.expectEqual(@as(i64, 0), l.entries[0].row);
    try std.testing.expectEqual(@as(i64, 3), l.entries[1].row);
    try std.testing.expectEqual(@as(i64, 6), l.entries[2].row);

    // A tap on each finds its own picture, with its pixels whole.
    for ([_]struct { row: i32, id: u32, h: u32 }{ .{ .row = 0, .id = 21, .h = 40 }, .{ .row = 3, .id = 22, .h = 60 }, .{ .row = 6, .id = 23, .h = 80 } }) |want| {
        const key = hit(p, 5, want.row).?;
        try std.testing.expectEqual(want.id, key.id);
        const whole = (try pixelsFor(p, gpa, key, 0)).?;
        defer gpa.free(whole.rgba);
        try std.testing.expectEqual(@as(u32, 100), whole.w);
        try std.testing.expectEqual(want.h, whole.h);
    }
    // Asked again, the list is the same: its places outlived the first answer.
    const again = try p.imageList(gpa);
    defer again.deinit(gpa);
    try expectIds(again, &.{ 21, 22, 23 });
}

test "images: a pane keeps 64 MiB of pictures, so two pictures over the library's 10 MB default both stay" {
    const gpa = std.testing.allocator;
    const p = try pane();
    defer p.destroy();
    var limit: u64 = 0;
    try std.testing.expectEqual(c.GHOSTTY_SUCCESS, c.ghostty_terminal_get(p.term, c.GHOSTTY_TERMINAL_DATA_KITTY_IMAGE_STORAGE_LIMIT, &limit));
    try std.testing.expectEqual(P.image_storage_limit, limit);

    // 1536 x 1024 is 6.3 MB of pixels: two of them pass the library's default 10 MB, which evicted the first.
    try transmit(gpa, p, 7, 1536, 1024);
    p.write("\x1b[1;1H");
    apc(p, "a=p,i=7,c=7,r=2,C=1;");
    try transmit(gpa, p, 11, 1536, 1024);
    p.write("\x1b[4;1H");
    apc(p, "a=p,i=11,c=7,r=2,C=1;");

    const l = try p.imageList(gpa);
    defer l.deinit(gpa);
    try expectIds(l, &.{ 7, 11 });
    // The first picture's pixels are whole: the second did not evict it.
    const raw = (try p.imageRaw(gpa, .{ .id = 7, .generation = l.entries[0].generation })).?;
    defer gpa.free(raw.src);
    try std.testing.expectEqual(@as(u32, 1536), raw.w);
    try std.testing.expectEqual(@as(u32, 1024), raw.h);
}

/// The image [key] of the pane as the app gets it (`Core.paneImagePixels`): its pixels copied out
/// under the pane's lock, then made for the app.
fn pixelsFor(p: *Pane, gpa: std.mem.Allocator, key: Images.Key, max_side: u32) !?Images.Pixels {
    const raw = (try p.imageRaw(gpa, key)) orelse return null;
    defer gpa.free(raw.src);
    return try Images.rgba(gpa, raw.src, raw.w, raw.h, raw.format, max_side);
}

test "images: an image's pixels come back whole, smaller when asked for less, and nothing once it is gone" {
    const gpa = std.testing.allocator;
    const p = try pane();
    defer p.destroy();
    try transmit(gpa, p, 7, 64, 32);
    apc(p, "a=p,i=7,c=7,r=2,C=1;");
    try frame(p);
    const key = hit(p, 3, 1).?;
    const raw = (try p.imageRaw(gpa, key)).?;
    defer gpa.free(raw.src);
    try std.testing.expectEqual(@as(u32, 64), raw.w);
    try std.testing.expectEqual(@as(u32, 32), raw.h);
    try std.testing.expectEqual(@as(c.GhosttyKittyImageFormat, c.GHOSTTY_KITTY_IMAGE_FORMAT_RGBA), raw.format);
    const want = try pixelsOf(gpa, 7, 64, 32);
    defer gpa.free(want);
    // Copied out as they were sent.
    try std.testing.expectEqualSlices(u8, want, raw.src);
    const whole = (try pixelsFor(p, gpa, key, 0)).?;
    defer gpa.free(whole.rgba);
    try std.testing.expectEqual(@as(u32, 64), whole.w);
    try std.testing.expectEqual(@as(u32, 32), whole.h);
    try std.testing.expectEqualSlices(u8, want, whole.rgba);

    const small = (try pixelsFor(p, gpa, key, 16)).?;
    defer gpa.free(small.rgba);
    try std.testing.expectEqual(@as(u32, 16), small.w);
    try std.testing.expectEqual(@as(u32, 8), small.h);
    // Each small pixel is the average of the 4 × 4 it covers: x 0..3 averages 1.5, which rounds to 2.
    try std.testing.expectEqual([4]u8{ 2, 2, 7, 255 }, small.rgba[0..4].*);

    // Another generation is another image.
    try std.testing.expectEqual(@as(?Images.Raw, null), try p.imageRaw(gpa, .{ .id = key.id, .generation = key.generation + 1 }));
    apc(p, "a=d,d=I,i=7;");
    try std.testing.expectEqual(@as(?Images.Raw, null), try p.imageRaw(gpa, key));
    try std.testing.expectEqual(@as(?Images.Raw, null), try p.imageRaw(gpa, .{ .id = 4000, .generation = 1 }));
}
