//! Whether a remote stands on the phone's own local network (#716, #995). Pure, std only.
//!
//! Android 17 stops an app's traffic to the phone's own local network until the person allows it
//! (`ACCESS_LOCAL_NETWORK`), and a TCP connection that waits for the leave only times out. So the
//! app asks before it dials such a remote, and says on the remote why it does not connect.
//!
//! The rule follows what Android gates, read from its Connectivity module
//! (`ConnectivityService.updateLocalNetworkAddresses`): per network, the subnets of the network's
//! own addresses that lie in 10/8, 172.16/12, 192.168/16, 169.254/16 or 100.64/10, every on-link
//! IPv6 subnet, and multicast and broadcast. Android's local network leaves VPN connections out
//! (the developer page "Local network definition"), so the app hands over no VPN's own subnet, however
//! wide. A private address the phone reaches through a VPN, on its route or on its own subnet, is
//! then on none of the subnets, so it is reached without the leave (#995), and so is a name the
//! network's DNS server answers for, `.local` included. Only a `.local` name nothing answers for
//! waits: that is one mDNS would find, which Android stops too.
//!
//! The app reads the phone's subnets, a VPN's left out, and looks a name up ([lookupName]); this
//! file judges.
const std = @import("std");
const testing = std.testing;
const Endpoint = @import("Endpoint.zig");

/// The name the app looks up before it judges the remote saved at [address] ([local]): a name
/// ending in `.local`, or a number written another way than an IP address is (`10.1`,
/// `0x0a.0.0.1`, `3232235777`), which the system reads as one. Null when the address tells by
/// itself: an IP address, any other name, the loopback, a Unix socket, or no server locator.
pub fn lookupName(address: []const u8) ?[]const u8 {
    const endpoint = Endpoint.parse(address) catch return null;
    if (endpoint.kind == .unix) return null;
    return if (looksUp(endpoint.host)) endpoint.host else null;
}

/// Whether the remote saved at [address] waits for the leave: whether an address it is reached at
/// stands on the phone's local network. That is the address written, else what its
/// [lookupName] resolved to ([resolved], one address a line, empty when nothing answered).
/// [subnets] are the addresses of the phone's networks with their prefix lengths, one
/// `address/length` a line, as Android gives them (a zone after `%` is read past). An address
/// that is no server locator is not local, and neither is any other name.
pub fn local(address: []const u8, resolved: []const u8, subnets: []const u8) bool {
    const endpoint = Endpoint.parse(address) catch return false;
    // A Unix socket is a file on a machine the phone already reached, often through ssh.
    if (endpoint.kind == .unix) return false;
    if (parseIp(endpoint.host)) |ip| return onLocalNetwork(ip, subnets);
    if (!looksUp(endpoint.host)) return false;
    var answered = false;
    var lines = std.mem.tokenizeAny(u8, resolved, "\r\n");
    while (lines.next()) |line| {
        const ip = parseIp(line) orelse continue;
        answered = true;
        if (onLocalNetwork(ip, subnets)) return true;
    }
    return !answered and unanswered(endpoint.host, subnets);
}

/// Whether a name [looksUp] took, which nothing answered for, waits. A `.local` name is one mDNS
/// would find, which Android stops without the leave. A number written as one number is the
/// address it says; another spelling waits unless it starts as the loopback's (`127.`).
fn unanswered(host: []const u8, subnets: []const u8) bool {
    const name = bareName(host);
    if (std.ascii.endsWithIgnoreCase(name, ".local")) return true;
    if (std.mem.indexOfScalar(u8, name, '.') == null) {
        const value = std.fmt.parseInt(u32, name, 10) catch return true;
        return onLocalNetwork(.{ .v4 = .{ @truncate(value >> 24), @truncate(value >> 16), @truncate(value >> 8), @truncate(value) } }, subnets);
    }
    return !std.mem.startsWith(u8, name, "127.");
}

/// [host] without a zone after `%` and without the root's trailing dot (`nas.local.`).
fn bareName(host: []const u8) []const u8 {
    const name = if (std.mem.indexOfScalar(u8, host, '%')) |zone| host[0..zone] else host;
    return if (name.len > 1 and name[name.len - 1] == '.') name[0 .. name.len - 1] else name;
}

const Ip = union(enum) { v4: [4]u8, v6: [16]u8 };

/// An IP address as written (a zone after `%` read past), an IPv4 address behind the IPv6 prefix
/// that maps it (`::ffff:192.168.1.20`) as that IPv4 address; null for anything else.
fn parseIp(text: []const u8) ?Ip {
    const trimmed = std.mem.trim(u8, text, " \t");
    const name = if (std.mem.indexOfScalar(u8, trimmed, '%')) |zone| trimmed[0..zone] else trimmed;
    if (name.len == 0) return null;
    if (std.mem.indexOfScalar(u8, name, ':') == null) {
        const ip4 = std.Io.net.Ip4Address.parse(name, 0) catch return null;
        return .{ .v4 = ip4.bytes };
    }
    const ip6 = std.Io.net.Ip6Address.parse(name, 0) catch return null;
    const b = ip6.bytes;
    if (std.mem.allEqual(u8, b[0..10], 0) and b[10] == 0xff and b[11] == 0xff) return .{ .v4 = b[12..16].* };
    return .{ .v6 = b };
}

/// A name the rule looks up ([lookupName]): one ending in `.local`, or a number written another
/// way than an IP address. The loopback's names (`localhost` and what stands under it) are not.
fn looksUp(host: []const u8) bool {
    const name = bareName(host);
    if (name.len == 0 or parseIp(name) != null) return false;
    if (std.ascii.eqlIgnoreCase(name, "localhost") or std.ascii.endsWithIgnoreCase(name, ".localhost")) return false;
    if (std.ascii.endsWithIgnoreCase(name, ".local")) return true;
    const last = if (std.mem.lastIndexOfScalar(u8, name, '.')) |dot| name[dot + 1 ..] else name;
    return last.len > 0 and std.ascii.isDigit(last[0]);
}

/// Whether Android gates the app's traffic to [ip]: multicast, broadcast and IPv6 link-local
/// always, else an address on one of the phone's local [subnets]. The loopback and the
/// unspecified address never.
fn onLocalNetwork(ip: Ip, subnets: []const u8) bool {
    switch (ip) {
        .v4 => |a| {
            if (a[0] == 127 or a[0] == 0) return false;
            if (a[0] >= 224 and a[0] <= 239) return true;
            if (std.mem.allEqual(u8, &a, 255)) return true;
        },
        .v6 => |a| {
            if (std.mem.allEqual(u8, a[0..15], 0) and a[15] <= 1) return false;
            if (a[0] == 0xff) return true;
            // fe80::/10 is on every link the phone has.
            if (a[0] == 0xfe and a[1] & 0xc0 == 0x80) return true;
        },
    }
    var lines = std.mem.tokenizeAny(u8, subnets, "\r\n");
    while (lines.next()) |line| {
        const subnet = Subnet.parse(line) orelse continue;
        if (subnet.local() and subnet.contains(ip)) return true;
    }
    return false;
}

/// A network address and its prefix length: `192.168.1.19/24`, `fe80::1%wlan0/64`.
const Subnet = struct {
    ip: Ip,
    len: u8,

    fn parse(line: []const u8) ?Subnet {
        const slash = std.mem.lastIndexOfScalar(u8, line, '/') orelse return null;
        const ip = parseIp(line[0..slash]) orelse return null;
        const len = std.fmt.parseInt(u8, std.mem.trim(u8, line[slash + 1 ..], " \t\r"), 10) catch return null;
        // `::ffff:a.b.c.d/len` counts the IPv6 prefix's bits.
        const mapped = ip == .v4 and std.mem.indexOfScalar(u8, line[0..slash], ':') != null;
        if (mapped) return if (len >= 96 and len <= 128) .{ .ip = ip, .len = len - 96 } else null;
        const max: u8 = switch (ip) {
            .v4 => 32,
            .v6 => 128,
        };
        return if (len <= max) .{ .ip = ip, .len = len } else null;
    }

    /// Whether Android counts the subnet as local: within 10/8, 172.16/12, 192.168/16,
    /// 169.254/16 or 100.64/10 (`NetworkStackConstants.IPV4_LOCAL_PREFIXES`), or any IPv6
    /// subnet but the whole address space (`ConnectivityService.isPrefixLocal`).
    fn local(self: Subnet) bool {
        return switch (self.ip) {
            .v4 => |a| for (local_ranges) |range| {
                if (self.len >= range.len and prefixEql(&a, &range.ip, range.len)) break true;
            } else false,
            .v6 => self.len > 0,
        };
    }

    fn contains(self: Subnet, ip: Ip) bool {
        return switch (self.ip) {
            .v4 => |s| switch (ip) {
                .v4 => |a| prefixEql(&s, &a, self.len),
                .v6 => false,
            },
            .v6 => |s| switch (ip) {
                .v6 => |a| prefixEql(&s, &a, self.len),
                .v4 => false,
            },
        };
    }
};

const local_ranges = [_]struct { ip: [4]u8, len: u8 }{
    .{ .ip = .{ 10, 0, 0, 0 }, .len = 8 },
    .{ .ip = .{ 172, 16, 0, 0 }, .len = 12 },
    .{ .ip = .{ 192, 168, 0, 0 }, .len = 16 },
    .{ .ip = .{ 169, 254, 0, 0 }, .len = 16 },
    .{ .ip = .{ 100, 64, 0, 0 }, .len = 10 },
};

/// Whether [a] and [b] share their first [bits] bits.
fn prefixEql(a: []const u8, b: []const u8, bits: u8) bool {
    const whole = bits / 8;
    if (!std.mem.eql(u8, a[0..whole], b[0..whole])) return false;
    const rest: u8 = bits % 8;
    if (rest == 0) return true;
    const mask: u8 = @as(u8, 0xff) << @intCast(8 - rest);
    return a[whole] & mask == b[whole] & mask;
}

/// The phone on a home Wi-Fi, with its IPv6 link-local and global addresses.
const wifi = "192.168.1.19/24\nfe80::1c2d:3eff:fe4f:5a6b%wlan0/64\n2001:db8:1:2:1c2d:3eff:fe4f:5a6b/64";

test "the phone's own subnets are local, a private address elsewhere is not" {
    try testing.expect(local("http://192.168.1.20:8080", "", wifi));
    try testing.expect(local("ssh://alice@192.168.1.5:2222", "", wifi));
    try testing.expect(local("https://alice@192.168.1.254", "", wifi));
    // Without its scheme, and with what follows the host.
    try testing.expect(local("192.168.1.20:8080", "", wifi));
    try testing.expect(local("http://192.168.1.20:8080/pair?t=y#z", "", wifi));
    try testing.expect(local("  http://192.168.1.20  ", "", wifi));
    // Private, but on none of the phone's subnets: Android lets the traffic go to the router.
    try testing.expect(!local("http://192.168.2.20:8080", "", wifi));
    try testing.expect(!local("http://10.0.0.5:8080", "", wifi));
    try testing.expect(!local("http://172.16.0.5", "", wifi));
    try testing.expect(!local("http://169.254.169.254", "", wifi));
}

test "with no local subnet, as on mobile data alone, no address but multicast is local" {
    const cellular = "10.153.22.5/30\n2001:db8:aaaa:bbbb::5/64";
    try testing.expect(!local("http://192.168.1.20:8080", "", cellular));
    try testing.expect(!local("http://192.168.1.20:8080", "", ""));
    try testing.expect(!local("http://10.0.2.2:47301", "", ""));
    // The carrier's own small subnet is gated by Android, as any private one the phone is on.
    try testing.expect(local("http://10.153.22.6", "", cellular));
    try testing.expect(local("http://224.0.0.251:5353", "", ""));
    try testing.expect(local("http://255.255.255.255", "", ""));
}

test "a remote behind another VPN is reached without the leave" {
    // A NetBird-like VPN: its own address alone (/32), and routes to the company's networks.
    const vpn = wifi ++ "\n100.111.239.17/32";
    try testing.expect(!local("http://100.111.103.51:47391", "", vpn));
    // A company network on the VPN's route is on none of the phone's subnets.
    try testing.expect(!local("http://10.0.3.7:7297", "", vpn));
    try testing.expect(!local("https://192.168.14.134", "", vpn));
    // Unless it is also the Wi-Fi's subnet, which Android gates.
    try testing.expect(local("http://192.168.1.20:8080", "", vpn));
    // A tailnet's IPv4 and IPv6 addresses, as the Tailscale app's VPN gives the phone one of each.
    const tailscale = wifi ++ "\n100.101.102.103/32\nfd7a:115c:a1e0::1234:5678/128";
    try testing.expect(!local("http://100.64.0.1:8080", "", tailscale));
    try testing.expect(!local("http://[fd7a:115c:a1e0::abcd]:7297", "", tailscale));
}

test "a VPN with a wide private subnet: its peers are reached without the leave" {
    // The app hands over the Wi-Fi's subnets alone: a VPN's own, however wide, is not Android's
    // local network. Its peers are on none of them.
    // NetBird with 100.111.239.17/16.
    try testing.expect(!local("http://100.111.103.51:47391", "", wifi));
    // WireGuard with 10.8.0.2/24.
    try testing.expect(!local("http://10.8.0.5:7297", "", wifi));
    // The Tailscale app's VPN, anywhere in 100.64/10.
    try testing.expect(!local("http://100.64.0.1:8080", "", wifi));
    try testing.expect(!local("http://100.127.255.254", "", wifi));
    // A .local name its DNS answers with such a peer.
    try testing.expect(!local("http://rex.corp.local", "10.8.0.5", wifi));
}

test "a private subnet handed over is judged as Android's, whatever its prefix" {
    // A network that is not a VPN, such as Ethernet, with 10.8.0.2/24.
    try testing.expect(local("http://10.8.0.5:7297", "", "10.8.0.2/24"));
    try testing.expect(!local("http://10.9.0.5:7297", "", "10.8.0.2/24"));
    // In 100.64/10 with a wider prefix than its own address.
    try testing.expect(local("http://100.111.103.51", "", "100.111.239.17/16"));
    // A public subnet is never local.
    try testing.expect(!local("http://203.0.113.9", "", "203.0.113.5/24"));
}

test "a .local name is judged by what it resolves to" {
    try testing.expectEqualStrings("rex.corp.local", lookupName("http://rex.corp.local:47391").?);
    try testing.expectEqualStrings("studio.local", lookupName("ssh://me@studio.local").?);
    try testing.expectEqualStrings("REX.LOCAL", lookupName("http://REX.LOCAL").?);
    // A company DNS behind a VPN answers with the VPN's address: no leave is needed (#995).
    const vpn = wifi ++ "\n100.111.239.17/32";
    try testing.expect(!local("http://rex.corp.local:47391", "100.111.103.51", vpn));
    try testing.expect(!local("http://rex.corp.local:47391", "10.0.3.7\n", vpn));
    // A name on the Wi-Fi's subnet waits, whichever of its addresses is.
    try testing.expect(local("http://nas.local", "2001:db8:9::1\n192.168.1.30", wifi));
    try testing.expect(local("http://nas.local", "fe80::1", ""));
    // Nothing answered: a name mDNS would find, which Android stops without the leave.
    try testing.expect(local("http://studio.local:8080", "", wifi));
    try testing.expect(local("http://studio.local:8080", "", ""));
    try testing.expect(local("http://studio.local", "not an address", wifi));
}

test "other names are not looked up, and not local" {
    try testing.expect(lookupName("https://studio.example.ts.net") == null);
    try testing.expect(!local("https://studio.example.ts.net", "", wifi));
    try testing.expect(!local("ssh://me@studio.example.ts.net", "", wifi));
    try testing.expect(lookupName("http://rex.local.example.com") == null);
    try testing.expect(!local("http://rex.local.example.com", "", wifi));
    try testing.expect(lookupName("http://local") == null);
    try testing.expect(!local("http://local", "", wifi));
    // The loopback's names.
    try testing.expect(lookupName("http://localhost:8080") == null);
    try testing.expect(!local("http://localhost:8080", "", wifi));
    try testing.expect(!local("http://rex.localhost", "", wifi));
    try testing.expect(!local("http://localhost.example.com", "", wifi));
}

test "the loopback, a public address and a Unix socket are not local" {
    try testing.expect(!local("http://127.0.0.1:47301", "", wifi));
    try testing.expect(!local("http://[::1]:8080", "", wifi));
    try testing.expect(!local("http://0.0.0.0", "", wifi));
    try testing.expect(!local("http://8.8.8.8", "", wifi));
    try testing.expect(!local("http://[2001:db8::1]:8080", "", wifi));
    try testing.expect(lookupName("unix:///run/user/1000/rex/server.sock") == null);
    try testing.expect(!local("unix:///run/user/1000/rex/server.sock", "", wifi));
}

test "IPv6: link-local and multicast always, an on-link subnet, and no other address" {
    try testing.expect(local("http://[fe80::1]:8080", "", ""));
    try testing.expect(local("http://[febf::ffff]", "", ""));
    try testing.expect(local("http://[ff02::fb]", "", ""));
    try testing.expect(local("http://[2001:db8:1:2::9]:8080", "", wifi));
    try testing.expect(!local("http://[2001:db8:1:3::9]:8080", "", wifi));
    // A unique local address off the phone's subnets goes through a router, as any other.
    try testing.expect(!local("http://[fd12:3456::1]:8080", "", wifi));
    try testing.expect(local("http://[fd12:3456::1]:8080", "", "fd12:3456::7/64"));
    // An IPv4 address behind the prefix that maps it is that IPv4 address.
    try testing.expect(local("http://[::ffff:192.168.1.20]:8080", "", wifi));
    try testing.expect(!local("http://[::ffff:8.8.8.8]", "", wifi));
    try testing.expect(local("http://[::FFFF:10.8.0.5]", "", "::ffff:10.8.0.2/120"));
}

test "a number written another way is looked up, and judged by the address it is" {
    try testing.expectEqualStrings("10.1", lookupName("http://10.1").?);
    try testing.expectEqualStrings("0x0a.0.0.1", lookupName("http://0x0a.0.0.1").?);
    try testing.expectEqualStrings("3232235777", lookupName("http://3232235777").?);
    try testing.expect(lookupName("http://192.168.1.20") == null);
    try testing.expect(local("http://3232235777", "192.168.1.1", wifi));
    try testing.expect(!local("http://10.1", "10.0.0.1", wifi));
    try testing.expect(local("http://10.1", "10.0.0.1", "10.0.0.9/8"));
    try testing.expect(!local("http://2130706433", "127.0.0.1", wifi));
    try testing.expect(!local("http://0", "0.0.0.0", wifi));
    // Nothing answered: one number is the address it says, and another spelling waits unless it
    // starts as the loopback's.
    try testing.expect(!local("http://127.1", "", wifi));
    try testing.expect(!local("http://2130706433", "", wifi));
    try testing.expect(local("http://3232235797", "", wifi));
    try testing.expect(!local("http://3232235797", "", ""));
    try testing.expect(local("http://99999999999", "", ""));
    try testing.expect(local("http://0x0a.0.0.1", "", ""));
}

test "a .local name written with the root's dot is looked up as well" {
    try testing.expectEqualStrings("nas.local.", lookupName("http://nas.local.").?);
    try testing.expect(local("http://nas.local.", "", wifi));
    try testing.expect(!local("http://nas.local.", "100.111.103.51", wifi));
}

test "subnets: Android's local ranges, a zone, and lines that are not one" {
    try testing.expect(local("http://169.254.7.7", "", "169.254.1.2/16"));
    try testing.expect(local("http://172.20.0.9", "", "172.20.0.1/16"));
    // A subnet wider than the local range it starts in is not Android's.
    try testing.expect(!local("http://10.0.0.9", "", "10.0.0.1/7"));
    const junk = "garbage\n/24\n192.168.1.19/33\n192.168.1.19/x";
    try testing.expect(local("http://[fe80::2]", "", junk));
    try testing.expect(!local("http://192.168.1.20", "", junk));
    try testing.expect(local("http://192.168.1.20", "", "  192.168.1.19/24  \r\n"));
    try testing.expect(local("http://[2001:db8:1:2::9]", "", "2001:db8:1:2::1%wlan0/64"));
    try testing.expect(!local("http://[2001:db8::1]", "", "::/0"));
}

test "what is no server address is not local" {
    try testing.expect(!local("", "", wifi));
    try testing.expect(!local("garbage with no host", "", wifi));
    try testing.expect(!local("http://", "", wifi));
    try testing.expect(!local("http://[bad::address", "", wifi));
    try testing.expect(lookupName("") == null);
    try testing.expect(lookupName("http://") == null);
}
