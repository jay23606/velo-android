//! Program display only. Agent identity, prompts and reply eligibility have their own rules.
//! Every returned slice points into the static, generated index.
const std = @import("std");
const index = @import("ProgramGlyphs.zig");

fn compare(key: []const u8, entry: index.Entry) std.math.Order {
    return std.mem.order(u8, key, entry.key);
}

/// Longest complete path suffix, with the command index's ASCII-only folding.
/// Bound the scratch space by the longest possible match, even for a long path.
/// The extra byte accommodates a login shell's leading dash.
pub fn command(raw: []const u8) ?[]const u8 {
    const trimmed = std.mem.trim(u8, raw, " \t\r\n");
    const path = if (std.ascii.endsWithIgnoreCase(trimmed, ".exe")) trimmed[0 .. trimmed.len - 4] else trimmed;
    var buffer: [index.max_key_len + 1]u8 = undefined;
    const offset = path.len -| buffer.len;
    const tail = buffer[0 .. path.len - offset];
    for (tail, path[offset..]) |*out, c| out.* = if (c == '\\') '/' else std.ascii.toLower(c);

    for (tail, 0..) |c, i| {
        if (offset + i > 0) {
            const preceding = path[offset + i - 1];
            if (preceding != '/' and preceding != '\\') continue;
        }
        const key: []const u8 = if (c == '-' and std.mem.findScalar(u8, tail[i..], '/') == null) tail[i + 1 ..] else tail[i..];
        if (std.sort.binarySearch(index.Entry, &index.entries, key, compare)) |at| {
            return index.entries[at].glyph;
        }
    }
    return null;
}

const testing = std.testing;

test "glyph: command keys, case, whole path components and Velo shell forms" {
    for ([_][2][]const u8{
        .{ "kak", "kakoune" },
        .{ "bunx", "bun" },
        .{ "emacsclient", "emacs" },
        .{ "/bin/-zsh", "zsh" },
        .{ " -BASH.EXE ", "bash" },
        .{ "-fish", "fish" },
        .{ "NODE.EXE", "node" },
        .{ "C:\\Program Files\\Git\\bin\\GIT.exe", "git" },
        .{ "copilot/npm-loader.js", "copilot" },
        .{ "/x/Pi-Coding-Agent/dist/bundle/cli.js", "pi" },
        .{ "/Applications/Delta.app/Contents/MacOS/delta", "zed-delta" },
        .{ "Delta Trunk.app/Contents/MacOS/delta", "zed-delta" },
        .{ "C:\\Users\\dev\\other\\very long directory\\applications" ++ "\\Delta Trunk.app\\Contents\\MacOS\\delta.EXE", "zed-delta" },
        .{ "vibe cli", "mistral" },
        .{ "./gradlew", "gradle" },
        .{ "tart", "shell-container" },
        .{ "agent", "cursor" },
    }) |case| try testing.expectEqualStrings(case[1], command(case[0]).?);
    for ([_][]const u8{
        "",
        "/",
        "-",
        ".exe",
        "--zsh",
        "nu",
        "curl",
        "nνim",
        "/usr/bin/agit",
        "/x/npm-loader.js",
        "notcopilot/npm-loader.js",
        "-copilot/npm-loader.js",
        "XDelta Trunk.app/Contents/MacOS/delta",
        "/app/Delta.app/Contents/MacOS/delta.log",
        "git status",
        "git.exe.exe",
    }) |miss| try testing.expect(command(miss) == null);
}

test "glyph: every generated command is reachable as a name and under a prefix" {
    for (index.entries) |entry| {
        try testing.expectEqualStrings(entry.glyph, command(entry.key).?);
        var buf: [index.max_key_len + 64]u8 = undefined;
        const path = try std.fmt.bufPrint(&buf, "/some/very/long/prefix/{s}.EXE", .{entry.key});
        try testing.expectEqualStrings(entry.glyph, command(path).?);
    }
}

test "glyph: all display aliases from the old tile table retain their identities" {
    const Alias = struct { []const u8, []const []const u8 };
    for ([_]Alias{
        .{ "claude", &.{ "claude", "claude-code" } },
        .{ "codex", &.{ "codex", "codex-cli", "openai-codex" } },
        .{ "omp", &.{ "omp", "oh-my-pi" } },
        .{ "pi", &.{ "pi", "pi-coding-agent" } },
        .{ "gemini", &.{ "gemini", "gemini-cli" } },
        .{ "antigravity", &.{ "agy", "antigravity" } },
        .{ "opencode", &.{"opencode"} },
        .{ "copilot", &.{ "copilot", "github-copilot" } },
        .{ "cursor", &.{ "cursor", "cursor-agent" } },
        .{ "kiro", &.{ "kiro", "kiro-cli", "kiro-cli-chat" } },
        .{ "amp", &.{"amp"} },
        .{ "kimi", &.{ "kimi", "kimi-cli" } },
        .{ "bash", &.{"bash"} },
        .{ "vim", &.{"vim"} },
        .{ "node", &.{ "node", "nodejs" } },
        .{ "github", &.{ "gh", "github" } },
        .{ "fish", &.{"fish"} },
        .{ "bun", &.{"bun"} },
        .{ "pnpm", &.{"pnpm"} },
        .{ "neovim", &.{ "nvim", "neovim" } },
        .{ "docker", &.{ "docker", "docker-compose" } },
        .{ "zsh", &.{"zsh"} },
        .{ "htop", &.{"htop"} },
        .{ "python", &.{ "python", "python3", "ipython" } },
        .{ "git", &.{"git"} },
        .{ "azure", &.{ "az", "azure" } },
        .{ "heroku", &.{"heroku"} },
    }) |row| {
        for (row[1]) |alias| try testing.expectEqualStrings(row[0], command(alias).?);
    }
}
