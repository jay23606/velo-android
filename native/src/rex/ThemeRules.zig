//! What this client tells the Rex server about the colors of one terminal block (#1158): when
//! the phone's terminal palette is sent for a block, and when the theme Rex had for it is sent
//! back. See docs/native-core.md, "Terminal theme". Pure decisions, no I/O and no clock: the
//! core reports what happened and sends what `action` returns.
//!
//! Velo recolours a pane on the phone, and the server's terminal keeps its own theme, which a
//! program can ask for (OSC 10 and 11, the color-scheme report): started in a pane with a light
//! palette, it picked dark colors. So while this client owns a block it tells the server the
//! palette (`com.superlogical.terminal.set_theme`), and when the palette is cleared it sends
//! back the theme Rex announced for the block before its own, or no colors, for the built-in ones.
//!
//! The server keeps the colors each client asked for last and shows the owner's, and applies
//! another client's when that one becomes the owner. So a block this client does not own is not
//! sent for: its palette goes with its next take.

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
    /// asked, it stopped owning the block, or it sent Rex's theme back since.
    told: ?u32 = null,

    /// This client stopped owning the block: the server shows its owner's colors from then on,
    /// so the palette is asked for again once this client owns it.
    pub fn lost(s: *State) void {
        s.told = null;
    }

    /// The palette of `generation` was asked for.
    pub fn toldPalette(s: *State, generation: u32) void {
        s.told = generation;
    }

    /// Rex's theme was sent back for the block: nothing of this client's is asked for.
    pub fn restored(s: *State) void {
        s.told = null;
    }

    /// What to send for the block now. `owned`: this client owns it. `open`: its stream said
    /// what Rex had for it. `palette`: the generation of the phone's terminal palette, null
    /// when none is applied. `ours`: the server stores a theme this client sent for the block.
    /// A restore goes without ownership: the server keeps it for this client.
    pub fn action(s: *const State, owned: bool, open: bool, palette: ?u32, ours: bool) Action {
        if (palette) |generation| return if (owned and open and s.told != generation) .palette else .none;
        return if (ours) .restore else .none;
    }
};
