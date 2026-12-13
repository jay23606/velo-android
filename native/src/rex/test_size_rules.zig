//! Terminal size rules for one block: `zig test native/src/rex/test_size_rules.zig`.

const std = @import("std");
const testing = std.testing;
const rules = @import("SizeRules.zig");

const fit_a: rules.Size = .{ .cols = 100, .rows = 30, .cell_w = 8, .cell_h = 16 };
const fit_b: rules.Size = .{ .cols = 50, .rows = 15, .cell_w = 16, .cell_h = 32 };

fn expectActions(take: bool, ask: ?rules.Size, got: rules.Actions) !void {
    try testing.expectEqual(take, got.take);
    try testing.expectEqual(ask, got.resize);
}

test "size rules: the first surface takes the block and asks for the fit; a later surface sends nothing" {
    var s: rules.State = .{};
    try expectActions(true, fit_a, s.step(.surface, fit_a, true));
    // The view changed size (keyboard, rotation, fold): the app reports the settled size
    // with `fit`, so the frames of the animation ask for nothing.
    try expectActions(false, null, s.step(.surface, fit_b, true));
    try expectActions(false, null, s.step(.surface, fit_a, true));
    try expectActions(false, fit_b, s.step(.fit, fit_b, true));
}

test "size rules: no take when this client is the owner" {
    var s: rules.State = .{ .owned = true };
    try expectActions(false, fit_a, s.step(.surface, fit_a, true));
    try expectActions(false, null, s.step(.used, fit_a, true));
    // Shown again after a tab switch: still the owner, and the server holds the size.
    try expectActions(false, null, s.step(.hidden, null, true));
    try expectActions(false, null, s.step(.surface, fit_a, true));
}

test "size rules: fit asks only when the size changed, and only for a shown pane" {
    var s: rules.State = .{ .owned = true };
    // Not shown yet: nothing to fit.
    try expectActions(false, null, s.step(.fit, fit_a, true));
    try expectActions(false, fit_a, s.step(.surface, fit_a, true));
    try expectActions(false, null, s.step(.fit, fit_a, true));
    try expectActions(false, null, s.step(.fit, fit_a, true));
    // A finished pinch gave another cell size.
    try expectActions(false, fit_b, s.step(.fit, fit_b, true));
    try expectActions(false, null, s.step(.fit, fit_b, true));
    // Back to the first size: that is a change again.
    try expectActions(false, fit_a, s.step(.fit, fit_a, true));
    // Only the cell size differs: the terminal reports px sizes to its programs.
    var wider = fit_a;
    wider.cell_w += 1;
    try expectActions(false, wider, s.step(.fit, wider, true));
    // A surface without an area has nothing to ask for; the ask waits for one.
    try expectActions(false, null, s.step(.fit, null, true));
    try expectActions(false, null, s.step(.online, null, true));
    try expectActions(false, fit_b, s.step(.surface, fit_b, true));
    try expectActions(false, null, s.step(.fit, fit_b, true));
    try expectActions(false, wider, s.step(.fit, wider, true));
    // Hidden: a setting changes nothing on the server; shown again, the new fit is asked.
    try expectActions(false, null, s.step(.hidden, null, true));
    try expectActions(false, null, s.step(.fit, fit_b, true));
    try expectActions(false, fit_b, s.step(.surface, fit_b, true));
}

test "size rules: one take in flight, however much is typed" {
    var s: rules.State = .{};
    try expectActions(true, fit_a, s.step(.surface, fit_a, true));
    // Keys typed before the answer.
    for (0..20) |_| try expectActions(false, null, s.step(.used, fit_a, true));
    // The answer names this client: nothing more to take.
    s.take_inflight = false;
    s.owned = true;
    try expectActions(false, null, s.step(.used, fit_a, true));
    // An answer that failed (the block closed on the way) leaves the next key to try.
    s.owned = false;
    try expectActions(true, null, s.step(.used, fit_a, true));
    try expectActions(false, null, s.step(.used, fit_a, true));
}

test "size rules: a touch when another client owns takes the block and asks for nothing" {
    var s: rules.State = .{};
    try expectActions(true, fit_a, s.step(.surface, fit_a, true));
    s.take_inflight = false;
    s.owned = true;
    // The desktop took the block.
    s.owned = false;
    // The server applies the size this client asked for last.
    try expectActions(true, null, s.step(.used, fit_a, true));
}

test "size rules: a reconnect sends nothing; the next fit asks again" {
    var s: rules.State = .{};
    try expectActions(true, fit_a, s.step(.surface, fit_a, true));
    s.linkLost();
    // Offline: input is dropped and takes nothing.
    try expectActions(false, null, s.step(.used, fit_a, false));
    // Connected again. Another client may own the block by now: still nothing.
    try expectActions(false, null, s.step(.online, fit_a, true));
    try expectActions(false, null, s.step(.online, fit_a, true));
    // The same size as before the drop is asked for again.
    try expectActions(false, fit_a, s.step(.fit, fit_a, true));
    try expectActions(false, null, s.step(.fit, fit_a, true));
    // A take that was in flight when the link dropped does not block the next one.
    try expectActions(true, null, s.step(.used, fit_a, true));
}

test "size rules: a pane shown or fitted while offline is sent with the connection" {
    var s: rules.State = .{};
    try expectActions(false, null, s.step(.surface, fit_a, false));
    try expectActions(false, null, s.step(.fit, fit_b, false));
    try expectActions(true, fit_b, s.step(.online, fit_b, true));
    try expectActions(false, null, s.step(.online, fit_b, true));

    // Hidden again before the connection is back: nothing is owed.
    var gone: rules.State = .{};
    try expectActions(false, null, gone.step(.surface, fit_a, false));
    try expectActions(false, null, gone.step(.hidden, null, false));
    try expectActions(false, null, gone.step(.online, null, true));

    // A fit that could not be sent is not lost.
    var shown: rules.State = .{ .owned = true };
    try expectActions(false, fit_a, shown.step(.surface, fit_a, true));
    shown.linkLost();
    try expectActions(false, null, shown.step(.fit, fit_b, false));
    try expectActions(false, fit_b, shown.step(.online, fit_b, true));
}

test "size rules: a take after a reconnect asks for the size the server may not hold" {
    var s: rules.State = .{};
    try expectActions(true, fit_a, s.step(.surface, fit_a, true));
    s.take_inflight = false;
    s.linkLost();
    try expectActions(false, null, s.step(.online, fit_a, true));
    try expectActions(true, fit_a, s.step(.used, fit_a, true));
}

test "size rules: a surface without an area shows nothing; the first one with an area does" {
    var s: rules.State = .{};
    // `surfaceChanged(0, 0)`: no take, no ask, and the pane is not shown.
    try expectActions(false, null, s.step(.surface, null, true));
    try testing.expect(!s.shown);
    // A `fit` meanwhile sends nothing and uses nothing up.
    try expectActions(false, null, s.step(.fit, null, true));
    try expectActions(false, null, s.step(.surface, null, true));
    // The first real size is the show: one take, one ask.
    try expectActions(true, fit_a, s.step(.surface, fit_a, true));
    try expectActions(false, null, s.step(.surface, fit_a, true));
    try expectActions(false, null, s.step(.fit, fit_a, true));

    // Shown, then resized to nothing and back: a fit asked for meanwhile waits for the
    // area and goes out with it, once.
    try expectActions(false, null, s.step(.surface, null, true));
    try testing.expect(s.shown);
    try expectActions(false, null, s.step(.fit, null, true));
    try expectActions(false, fit_b, s.step(.surface, fit_b, true));
    try expectActions(false, null, s.step(.fit, fit_b, true));
    // Without a fit in between, the surface coming back sends nothing.
    try expectActions(false, null, s.step(.surface, null, true));
    try expectActions(false, null, s.step(.surface, fit_a, true));
    try expectActions(false, fit_a, s.step(.fit, fit_a, true));
}

test "size rules: a pane shown again while a take is in flight keeps its take" {
    var s: rules.State = .{};
    try expectActions(true, fit_a, s.step(.surface, fit_a, true));
    try expectActions(false, null, s.step(.hidden, null, true));
    // One take is in flight: no second one yet, and the show is not forgotten.
    try expectActions(false, null, s.step(.surface, fit_a, true));
    try expectActions(false, null, s.step(.fit, fit_a, true));
    // The answer names this client: the show has what it wanted.
    s.take_inflight = false;
    s.owned = true;
    try expectActions(false, null, s.step(.answered, fit_a, true));
    try expectActions(false, null, s.step(.online, fit_a, true));

    // The same, but another client took the block before the answer: take again, once.
    var lost: rules.State = .{};
    try expectActions(true, fit_a, lost.step(.surface, fit_a, true));
    try expectActions(false, null, lost.step(.hidden, null, true));
    try expectActions(false, null, lost.step(.surface, fit_a, true));
    lost.take_inflight = false;
    try expectActions(true, null, lost.step(.answered, fit_a, true));
    try expectActions(false, null, lost.step(.answered, fit_a, true));

    // Hidden again before the answer: nothing is owed.
    var gone: rules.State = .{};
    try expectActions(true, fit_a, gone.step(.surface, fit_a, true));
    try expectActions(false, null, gone.step(.hidden, null, true));
    try expectActions(false, null, gone.step(.surface, fit_a, true));
    try expectActions(false, null, gone.step(.hidden, null, true));
    gone.take_inflight = false;
    try expectActions(false, null, gone.step(.answered, null, true));

    // A refused take is not sent again by itself, whatever was pending.
    var refused: rules.State = .{};
    try expectActions(true, fit_a, refused.step(.surface, fit_a, true));
    try expectActions(false, null, refused.step(.hidden, null, true));
    try expectActions(false, null, refused.step(.surface, fit_a, true));
    refused.take_inflight = false;
    try expectActions(false, null, refused.step(.refused, fit_a, true));
    try expectActions(false, null, refused.step(.online, fit_a, true));
    // The next use tries.
    try expectActions(true, null, refused.step(.used, fit_a, true));
}

test "size rules: a preview is not shown, and using it takes nothing" {
    // A shown pane becomes a preview: nothing is sent, and nothing is owed.
    var s: rules.State = .{};
    try expectActions(true, fit_a, s.step(.surface, fit_a, true));
    s.take_inflight = false;
    s.owned = true;
    try expectActions(false, null, s.step(.preview, fit_a, true));
    try testing.expect(!s.shown);
    try expectActions(false, null, s.step(.fit, fit_b, true));
    try expectActions(false, null, s.step(.online, fit_b, true));
    // Another client took the block meanwhile: touching or typing on a preview takes nothing.
    s.owned = false;
    try expectActions(false, null, s.step(.used, fit_a, true));
    try expectActions(false, null, s.step(.preview, fit_a, true));
    try expectActions(false, null, s.step(.used, fit_a, true));
    // Shown again in place: as a first surface, a take; the size is the one asked last.
    try expectActions(true, null, s.step(.surface, fit_a, true));
    s.take_inflight = false;
    s.owned = true;
    // And with another fit, the owner asks for it without a take.
    try expectActions(false, null, s.step(.preview, fit_a, true));
    try expectActions(false, fit_b, s.step(.surface, fit_b, true));

    // A pane that was never shown: a preview, then its first surface as a shown pane.
    var first: rules.State = .{};
    try expectActions(false, null, first.step(.preview, fit_a, true));
    try expectActions(false, null, first.step(.used, fit_a, true));
    try expectActions(false, null, first.step(.fit, fit_a, true));
    try expectActions(true, fit_a, first.step(.surface, fit_a, true));

    // Its surface goes away: a pane without a surface, which a use takes as before.
    var gone: rules.State = .{};
    try expectActions(false, null, gone.step(.preview, fit_a, true));
    try expectActions(false, null, gone.step(.hidden, null, true));
    try expectActions(true, null, gone.step(.used, null, true));

    // A take owed when the pane became a preview is dropped with it.
    var owed: rules.State = .{};
    try expectActions(false, null, owed.step(.surface, fit_a, false));
    try expectActions(false, null, owed.step(.preview, fit_a, false));
    try expectActions(false, null, owed.step(.online, fit_a, true));
    var inflight: rules.State = .{};
    try expectActions(true, fit_a, inflight.step(.surface, fit_a, true));
    try expectActions(false, null, inflight.step(.hidden, null, true));
    try expectActions(false, null, inflight.step(.surface, fit_a, true));
    try expectActions(false, null, inflight.step(.preview, fit_a, true));
    inflight.take_inflight = false;
    try expectActions(false, null, inflight.step(.answered, fit_a, true));
}

test "size rules: back from a preview on the pane that was shown claims nothing" {
    // The pane was shown, and another client has taken its block since.
    var s: rules.State = .{};
    try expectActions(true, fit_a, s.step(.surface, fit_a, true));
    s.take_inflight = false;
    try expectActions(false, null, s.step(.preview, fit_a, true));
    // Back on it with nothing changed: no take and no size.
    try expectActions(false, null, s.step(.resumed, fit_a, true));
    try testing.expect(s.shown);
    // It is shown as it was: a fit asks, and only a use takes.
    try expectActions(false, fit_b, s.step(.fit, fit_b, true));
    try expectActions(true, null, s.step(.used, fit_b, true));

    // The fit changed while it was a preview: the new size is asked, nothing is taken.
    var resized: rules.State = .{};
    try expectActions(true, fit_a, resized.step(.surface, fit_a, true));
    resized.take_inflight = false;
    try expectActions(false, null, resized.step(.preview, fit_a, true));
    try expectActions(false, fit_b, resized.step(.resumed, fit_b, true));
    try expectActions(false, null, resized.step(.fit, fit_b, true));

    // A pane that was never shown has nothing to come back to: its first surface.
    var first: rules.State = .{};
    try expectActions(false, null, first.step(.preview, fit_a, true));
    try expectActions(true, fit_a, first.step(.resumed, fit_a, true));

    // Nor has one whose surface went away while it was a preview.
    var gone: rules.State = .{};
    try expectActions(true, fit_a, gone.step(.surface, fit_a, true));
    gone.take_inflight = false;
    try expectActions(false, null, gone.step(.preview, fit_a, true));
    try expectActions(false, null, gone.step(.hidden, null, true));
    try expectActions(false, null, gone.step(.preview, fit_a, true));
    try expectActions(true, null, gone.step(.resumed, fit_a, true));

    // A return is used once: shown by the take rules since, the pane is a preview that
    // was shown again, and that return is its own.
    var once: rules.State = .{};
    try expectActions(true, fit_a, once.step(.surface, fit_a, true));
    once.take_inflight = false;
    try expectActions(false, null, once.step(.preview, fit_a, true));
    try expectActions(false, null, once.step(.resumed, fit_a, true));
    try expectActions(false, null, once.step(.hidden, null, true));
    try expectActions(true, null, once.step(.resumed, fit_a, true));

    // A take that was still owed when the preview began is owed again, and no other.
    var owed: rules.State = .{};
    try expectActions(false, null, owed.step(.surface, fit_a, false));
    try expectActions(false, null, owed.step(.preview, fit_a, false));
    try expectActions(false, null, owed.step(.online, fit_a, true));
    try expectActions(false, null, owed.step(.resumed, fit_a, false));
    try expectActions(true, fit_a, owed.step(.online, fit_a, true));

    // Without an area there is nothing to show: the pane is not shown, as by a surface.
    var flat: rules.State = .{};
    try expectActions(true, fit_a, flat.step(.surface, fit_a, true));
    flat.take_inflight = false;
    try expectActions(false, null, flat.step(.preview, fit_a, true));
    try expectActions(false, null, flat.step(.resumed, null, true));
    try testing.expect(!flat.shown);
    try expectActions(true, null, flat.step(.surface, fit_a, true));
}

test "size rules: a pane whose surface went away with the app comes back as it was" {
    // Shown, then the screen goes off and another client takes the terminal.
    var s: rules.State = .{};
    try expectActions(true, fit_a, s.step(.surface, fit_a, true));
    s.take_inflight = false;
    try expectActions(false, null, s.step(.suspended, null, true));
    try testing.expect(!s.shown);
    try expectActions(false, null, s.step(.fit, fit_a, true));
    // Awake again with nothing changed: no take and no size.
    try expectActions(false, null, s.step(.resumed, fit_a, true));
    try testing.expect(s.shown);
    // Shown as it was: only a use takes.
    try expectActions(true, null, s.step(.used, fit_a, true));

    // The pane area changed meanwhile (the phone was folded): the size is asked, nothing is taken.
    var folded: rules.State = .{};
    try expectActions(true, fit_a, folded.step(.surface, fit_a, true));
    folded.take_inflight = false;
    try expectActions(false, null, folded.step(.suspended, null, true));
    try expectActions(false, fit_b, folded.step(.resumed, fit_b, true));

    // The link dropped while the screen was off: the size is asked again, still no take.
    var dropped: rules.State = .{};
    try expectActions(true, fit_a, dropped.step(.surface, fit_a, true));
    dropped.take_inflight = false;
    try expectActions(false, null, dropped.step(.suspended, null, true));
    dropped.linkLost();
    try expectActions(false, null, dropped.step(.online, null, true));
    try expectActions(false, fit_a, dropped.step(.resumed, fit_a, true));

    // The overview was open when the screen went off: back, the pane is a preview again,
    // and closing the overview on its tab still claims nothing.
    var overview: rules.State = .{};
    try expectActions(true, fit_a, overview.step(.surface, fit_a, true));
    overview.take_inflight = false;
    try expectActions(false, null, overview.step(.preview, fit_a, true));
    try expectActions(false, null, overview.step(.suspended, null, true));
    try expectActions(false, null, overview.step(.preview, fit_a, true));
    try expectActions(false, null, overview.step(.resumed, fit_a, true));

    // The pane was closed while the app was away: nothing to come back to.
    var closed: rules.State = .{};
    try expectActions(true, fit_a, closed.step(.surface, fit_a, true));
    closed.take_inflight = false;
    try expectActions(false, null, closed.step(.suspended, null, true));
    try expectActions(false, null, closed.step(.hidden, null, true));
    try expectActions(true, null, closed.step(.resumed, fit_a, true));

    // A pane that was never shown is shown by its first surface, with its take.
    var first: rules.State = .{};
    try expectActions(false, null, first.step(.suspended, null, true));
    try expectActions(true, fit_a, first.step(.resumed, fit_a, true));
}

test "size rules: a pane the app's own sidebar or screen covered comes back as it was" {
    // Shown, and another device owns the terminal. The compact sidebar or Settings takes
    // the workspace's place: the pane's view goes, which the app reports as `suspended`.
    var s: rules.State = .{};
    try expectActions(true, fit_a, s.step(.surface, fit_a, true));
    s.take_inflight = false;
    try testing.expect(!s.owned);
    try expectActions(false, null, s.step(.suspended, null, true));
    try testing.expect(!s.shown);
    // Shown again with the size it had: no take and no size.
    try expectActions(false, null, s.step(.resumed, fit_a, true));
    try testing.expect(s.shown);
    // Looking was no use; typing in the pane is, and takes as before.
    try expectActions(true, null, s.step(.used, fit_a, true));

    // The window was rotated or folded under the cover: the size is asked for, as for a
    // shown pane whose size changes, and nothing is taken.
    var turned: rules.State = .{};
    try expectActions(true, fit_a, turned.step(.surface, fit_a, true));
    turned.take_inflight = false;
    try expectActions(false, null, turned.step(.suspended, null, true));
    try expectActions(false, fit_b, turned.step(.resumed, fit_b, true));
    try expectActions(false, null, turned.step(.fit, fit_b, true));
    try expectActions(true, null, turned.step(.used, fit_b, true));

    // Covered a second time: each return is its own, and each claims nothing.
    var twice: rules.State = .{};
    try expectActions(true, fit_a, twice.step(.surface, fit_a, true));
    twice.take_inflight = false;
    try expectActions(false, null, twice.step(.suspended, null, true));
    try expectActions(false, null, twice.step(.resumed, fit_a, true));
    try expectActions(false, null, twice.step(.suspended, null, true));
    try expectActions(false, null, twice.step(.resumed, fit_a, true));

    // Another tab was picked under the cover, and this one again later: a pane that the app
    // does not report as back is shown by the take rules.
    var picked: rules.State = .{};
    try expectActions(true, fit_a, picked.step(.surface, fit_a, true));
    picked.take_inflight = false;
    try expectActions(false, null, picked.step(.suspended, null, true));
    try expectActions(true, null, picked.step(.surface, fit_a, true));

    // This device owns the terminal: the same, and the changed size is the owner's.
    var mine: rules.State = .{};
    try expectActions(true, fit_a, mine.step(.surface, fit_a, true));
    mine.take_inflight = false;
    mine.owned = true;
    try expectActions(false, null, mine.step(.suspended, null, true));
    try expectActions(false, null, mine.step(.resumed, fit_a, true));
    try expectActions(false, null, mine.step(.suspended, null, true));
    try expectActions(false, fit_b, mine.step(.resumed, fit_b, true));
}

test "size rules: a block given up is taken and sized again when its pane is shown, also by a resume" {
    // Shown, taken and sized; its overview opens; the block is given up; the overview
    // closes on its tab. Without the block given up that is no take (`resumed`).
    var s: rules.State = .{};
    try expectActions(true, fit_a, s.step(.surface, fit_a, true));
    s.owned = true;
    s.take_inflight = false;
    _ = s.step(.preview, fit_a, true);
    var kept = s;
    try expectActions(false, null, kept.step(.resumed, fit_a, true));
    s.givenUp();
    try expectActions(false, null, s.step(.fit, fit_a, false));
    try expectActions(true, fit_a, s.step(.resumed, fit_a, true));

    // Its surface stayed: the take and the size are owed, and go out once they can.
    var shown: rules.State = .{};
    try expectActions(true, fit_a, shown.step(.surface, fit_a, true));
    shown.givenUp();
    try expectActions(false, null, shown.step(.fit, fit_a, false));
    try expectActions(true, fit_a, shown.step(.online, fit_a, true));

    // A pane without a surface owes nothing until it has one.
    var hidden: rules.State = .{ .owned = true, .asked = fit_a };
    hidden.givenUp();
    try expectActions(false, null, hidden.step(.online, null, true));
    try expectActions(true, fit_a, hidden.step(.surface, fit_a, true));
}
