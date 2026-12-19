//! What this client tells the Rex server about the colors of one terminal block (#1158): when
//! the phone's terminal palette is sent for a block, and when the theme Rex had for it is sent
//! back. See docs/native-core.md, "Terminal theme". Pure decisions, no I/O and no clock: the
//! core reports what happened and sends what `action` returns.
//!
//! Velo recolours a pane on the phone, and the server's terminal keeps its own theme, which a
//! program can ask for (OSC 10 and 11, the color-scheme report): started in a pane with a light
//! palette, it picked dark colors. So while this client owns a block it tells the server the
//! palette (`com.superlogical.terminal.set_theme`), and when the palette is cleared, or the
//! block is given up, it sends back the theme Rex announced for the block before its own, or no
//! colors, for the built-in ones.
//!
//! The server keeps the colors each client asked for last and shows the owner's, and applies
//! another client's when that one becomes the owner; a block without an owner keeps the colors
//! it shows. So a block this client does not own is not sent the palette, and the theme Rex had
//! goes back for a block whether or not this client owns it.

/// What to send for the block.
pub const Action = enum {
    /// Nothing: the server has what this client wants for it, or may not be told yet.
    none,
    /// The phone's terminal palette.
    palette,
    /// The theme Rex announced for the block before this client's own.
    restore,
};

pub const State = struct {
    /// The generation of the terminal palette (`Core.palette_generation`) this client last
    /// asked the server for while it owned the block. Null when it must ask again: it never
    /// asked, it stopped owning the block, the link stopped, or Rex's theme went back since.
    told: ?u32 = null,
    /// The request that sent Rex's theme back for the block, while the server did not answer
    /// it: nothing is sent back again meanwhile, and its answer confirms it only while no
    /// palette was asked for since.
    restore_request: ?u64 = null,

    /// This client stopped owning the block: the server shows its owner's colors from then on,
    /// so the palette is asked for again once this client owns it.
    pub fn lost(s: *State) void {
        s.told = null;
    }

    /// The palette of `generation` was asked for. A restore on its way is no last word any more.
    pub fn toldPalette(s: *State, generation: u32) void {
        s.told = generation;
        s.restore_request = null;
    }

    /// Rex's theme was sent back for the block with request `id`.
    pub fn restoreQueued(s: *State, id: u64) void {
        s.restore_request = id;
    }

    /// The link stopped. What was on its way may not have reached the server, so it is asked
    /// for again on the next one.
    pub fn linkLost(s: *State) void {
        s.told = null;
        s.restore_request = null;
    }

    /// The server answered request `id`. Whether it is the restore this client waits for, which
    /// leaves nothing of this client's on the block and nothing asked for.
    pub fn restored(s: *State, id: u64) bool {
        if (s.restore_request != id) return false;
        s.told = null;
        s.restore_request = null;
        return true;
    }

    /// The server answered request `id` with an error that retires nothing (`not_found` aside):
    /// the restore this client waits for is asked again at its next trigger.
    pub fn restoreFailed(s: *State, id: u64) void {
        if (s.restore_request == id) s.restore_request = null;
    }

    /// What to send for the block now. `owned`: this client owns it. `open`: its stream said
    /// what Rex had for it. `palette`: the generation of the phone's terminal palette, null
    /// when none is applied. `ours`: the block shows a palette of this device's, which the server
    /// keeps for it. A restore goes without ownership, and once until the server answered it.
    pub fn action(s: *const State, owned: bool, open: bool, palette: ?u32, ours: bool) Action {
        if (palette) |generation| return if (owned and open and s.told != generation) .palette else .none;
        return if (ours and s.restore_request == null) .restore else .none;
    }
};
