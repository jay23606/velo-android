//! Terminal theme rules for one block: `zig test native/src/rex/test_theme_rules.zig`.

const std = @import("std");
const testing = std.testing;
const rules = @import("ThemeRules.zig");

test "theme rules: the palette goes to an owned block once its stream said what Rex had, once per palette" {
    var s: rules.State = .{};
    // Not owned: the server shows the owner's colors, and keeps this client's for later.
    try testing.expectEqual(rules.Action.none, s.action(false, true, 1, false));
    // Owned, but the stream did not say yet what Rex had for the block: the palette would
    // hide it, and nothing could be sent back when the palette is cleared.
    try testing.expectEqual(rules.Action.none, s.action(true, false, 1, false));
    try testing.expectEqual(rules.Action.palette, s.action(true, true, 1, false));
    s.toldPalette(1);
    // The same palette again is not sent again, by whatever route it is asked for.
    try testing.expectEqual(rules.Action.none, s.action(true, true, 1, false));
    try testing.expectEqual(rules.Action.none, s.action(true, false, 1, false));
    // Another palette is.
    try testing.expectEqual(rules.Action.palette, s.action(true, true, 2, false));
}

test "theme rules: a block this client owns again is asked again, and a theme that may be its own is sent back until it was" {
    var s: rules.State = .{ .told = 3 };
    try testing.expectEqual(rules.Action.none, s.action(true, true, 3, false));
    s.lost();
    try testing.expectEqual(rules.Action.palette, s.action(true, true, 3, false));
    s.toldPalette(3);
    // With no palette, a block whose theme may still be this client's gets Rex's back, owned
    // or not: the server keeps it for this client. One with another client's theme is left alone.
    try testing.expectEqual(rules.Action.restore, s.action(true, true, null, true));
    try testing.expectEqual(rules.Action.restore, s.action(false, false, null, true));
    try testing.expectEqual(rules.Action.none, s.action(true, true, null, false));
    // Rex's theme sent back leaves nothing asked for: the same palette would be told again.
    s.restored();
    try testing.expectEqual(rules.Action.palette, s.action(true, true, 3, false));
}
