package io.github.yhzion.velo

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The subnets the gate hands the core (#995): every network's own but a VPN's. Android's local network leaves VPN
 * connections out, so a VPN's own subnet is gated by no prefix length: a peer in NetBird's 100.x/16, WireGuard's
 * 10.8.0.0/24 or Tailscale's 100.64/10 is dialed without the leave. Before this, each one below waited for Allow.
 */
class LocalSubnetsTest {
    private val wifi = PhoneNetwork(vpn = false, addresses = listOf("192.168.1.19/24", "fe80::1c2d:3eff:fe4f:5a6b%wlan0/64"))

    @Test fun aNetBirdVpnWithASixteenBitPrefixGivesNoSubnet() {
        val netbird = PhoneNetwork(vpn = true, addresses = listOf("100.111.239.17/16"))
        assertEquals(wifi.addresses, localSubnets(listOf(wifi, netbird)))
    }

    @Test fun aWireGuardTunnelInTenSlashEightGivesNoSubnet() {
        val wireguard = PhoneNetwork(vpn = true, addresses = listOf("10.8.0.2/24", "fd86:ea04:1115::2/64"))
        assertEquals(wifi.addresses, localSubnets(listOf(wireguard, wifi)))
    }

    @Test fun aTailscaleAppVpnAcrossTheWholeCgnatRangeGivesNoSubnet() {
        val tailscale = PhoneNetwork(vpn = true, addresses = listOf("100.101.102.103/10", "fd7a:115c:a1e0::1234:5678/48"))
        assertEquals(wifi.addresses, localSubnets(listOf(wifi, tailscale)))
    }

    @Test fun everyOtherNetworkKeepsItsSubnets() {
        val ethernet = PhoneNetwork(vpn = false, addresses = listOf("10.0.0.7/8"))
        val cellular = PhoneNetwork(vpn = false, addresses = listOf("10.153.22.5/30"))
        assertEquals(wifi.addresses + ethernet.addresses + cellular.addresses, localSubnets(listOf(wifi, ethernet, cellular)))
    }

    @Test fun aVpnAloneLeavesNoLocalSubnet() {
        assertEquals(emptyList<String>(), localSubnets(listOf(PhoneNetwork(vpn = true, addresses = listOf("10.8.0.2/24")))))
        assertEquals(emptyList<String>(), localSubnets(emptyList()))
    }
}
