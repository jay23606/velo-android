package io.github.yhzion.velo

import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import io.github.yhzion.velo.core.VeloCore
import java.net.InetAddress
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/** The status of a remote that waits for the person's leave to reach the phone's local network (#716). */
const val LOCAL_NETWORK_STATUS = "local_network"

/** Whether an address stands on the phone's own local network: the core's rule, with what the app read of the phone. */
internal interface LocalNetworkRules {
    /** The name to look up before [local] can judge the remote at [url]; null when its address tells by itself. */
    fun lookupName(url: String): String?

    /**
     * Whether the remote at [url] stands on the phone's local network: [resolved] is what its [lookupName] resolved
     * to, empty when nothing answered, and [subnets] the phone's networks' addresses as `address/length`.
     */
    fun local(url: String, resolved: List<String>, subnets: List<String>): Boolean
}

/** [LocalNetworkRules] as the core decides it (`native/src/net/LocalNet.zig`, through libvelocore.so). */
internal object NativeLocalNetworkRules : LocalNetworkRules {
    override fun lookupName(url: String): String? = VeloCore.localNetworkLookup(url)

    override fun local(url: String, resolved: List<String>, subnets: List<String>): Boolean =
        VeloCore.localNetwork(url, resolved.joinToString("\n"), subnets.joinToString("\n"))
}

/** Whether the remote at an address waits for the person's leave before the app dials it (#716). */
fun interface LocalNetworkGate {
    /** The gate every remote passes at once: a test's connection, or an Android before 17. */
    companion object {
        val Never: LocalNetworkGate = LocalNetworkGate { _, answer -> answer(false) }
    }

    /**
     * Tells [answer], on the main thread, whether the remote at [url] waits for the leave: at once when no remote can
     * wait, else once the phone's networks are read and the remote's name is looked up, off the main thread.
     */
    fun check(url: String, answer: (Boolean) -> Unit)
}

/** What the gate reads of the phone, off the main thread: binder calls and a name's lookup. */
internal interface PhoneNetworks {
    /** The addresses of the phone's networks but its VPNs, `address/length` each, as Android gates each one's own subnets. */
    fun subnets(): List<String>

    /** The addresses [name] resolves to; none when nothing answered in time. */
    fun resolve(name: String): List<String>
}

/** One of the phone's networks as the gate reads it: whether it is a VPN, and its addresses, `address/length` each. */
internal class PhoneNetwork(val vpn: Boolean, val addresses: List<String>)

/**
 * The subnets Android gates among the phone's [networks]: those of every network but a VPN. Android's local network is
 * the phone's broadcast links, Wi-Fi or Ethernet, and leaves VPN connections out (the developer page "Local network
 * definition"). So a VPN's own address stands on no local subnet, however wide its prefix and in whichever private
 * range: NetBird's 100.x/16, WireGuard's 10.8.0.2/24 and an address in Tailscale's 100.64/10 alike, and a peer in it
 * is dialed without the leave (#995).
 */
internal fun localSubnets(networks: List<PhoneNetwork>): List<String> = networks.filterNot { it.vpn }.flatMap { it.addresses }

/** [PhoneNetworks] as the system tells them. */
internal class SystemNetworks(context: Context) : PhoneNetworks {
    private val cm = context.getSystemService(ConnectivityManager::class.java)

    // Every network the app's traffic can take: a VPN that does not carry the app's traffic is not among them.
    // `allNetworks` is what lists them at once; a callback would only keep the same list.
    @Suppress("DEPRECATION")
    override fun subnets(): List<String> {
        // Without the system's answer no subnet is known, and no address is held back: the dial goes out as before #716.
        val manager = cm ?: return emptyList()
        return localSubnets(
            manager.allNetworks.map { network ->
                PhoneNetwork(
                    vpn = manager.getNetworkCapabilities(network)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true,
                    addresses = manager.getLinkProperties(network)?.linkAddresses.orEmpty().mapNotNull { link ->
                        link.address.hostAddress?.let { "$it/${link.prefixLength}" }
                    },
                )
            },
        )
    }

    override fun resolve(name: String): List<String> {
        // A lookup has no time limit of its own: one that does not answer in time counts as no answer. Its thread
        // is left to end when the system's resolver gives up; a cancel does not stop it.
        val lookup = FutureTask { InetAddress.getAllByName(name).mapNotNull { it.hostAddress } }
        Thread(lookup, "velo-local-lookup").apply { isDaemon = true }.start()
        return try {
            lookup.get(LOOKUP_MS, TimeUnit.MILLISECONDS)
        } catch (_: TimeoutException) {
            lookup.cancel(true)
            emptyList()
        } catch (_: ExecutionException) {
            emptyList()
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            emptyList()
        }
    }

    private companion object {
        const val LOOKUP_MS = 5_000L
    }
}

/**
 * The leave Android 17 asks of an app before it reaches the phone's own local network (#716,
 * `ACCESS_LOCAL_NETWORK`). It is read each time a remote is dialed, so a leave given or taken
 * back in the settings is known at once. Before Android 17, and with the leave, no remote waits.
 *
 * Android gates only the subnets of the phone's own networks, a VPN's left out (#995): a private address behind another
 * VPN's route or on the VPN's own subnet, and a `.local` name that network's DNS answers for, are reached without it. So the phone's subnets are read, and a
 * `.local` name is looked up, each time, on [work]; the core judges.
 */
internal class LocalNetworkAccess(
    context: Context,
    private val rules: LocalNetworkRules,
    /** Whether the system gates the app's local traffic: Android 17 (API 37) and later. */
    private val gated: Boolean = Build.VERSION.SDK_INT >= 37,
    private val phone: PhoneNetworks = SystemNetworks(context),
    private val work: Executor = CHECKS,
) : LocalNetworkGate {
    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())

    /** Whether the app may reach the phone's local network now. */
    val granted: Boolean
        get() = !gated || app.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED

    override fun check(url: String, answer: (Boolean) -> Unit) {
        if (granted) return answer(false)
        work.execute {
            // A check that fails holds no remote back: the dial goes out, as before the gate.
            val local = try {
                waits(url)
            } catch (e: Exception) {
                Log.w(LOG, "local network check failed: ${e.javaClass.simpleName}: ${e.message}")
                false
            } catch (e: LinkageError) {
                // A core without the rule: the check cannot be made, and no answer would leave the remote undialed.
                Log.w(LOG, "local network check failed: ${e.javaClass.simpleName}: ${e.message}")
                false
            }
            // A leave given while the phone was read lets the dial go.
            main.post { answer(local && !granted) }
        }
    }

    /** Whether the remote at [url] stands on the phone's local network, read on the calling thread. */
    private fun waits(url: String): Boolean {
        val name = rules.lookupName(url)
        val resolved = if (name == null) emptyList() else phone.resolve(name)
        return rules.local(url, resolved, phone.subnets())
    }

    companion object {
        /** `Manifest.permission.ACCESS_LOCAL_NETWORK`, as Android names it from 17 on. */
        const val PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"

        private const val LOG = "velo.localnet"

        /** A thread for each check while it runs: one remote's lookup holds back no other remote's dial. */
        private val CHECKS: Executor = Executors.newCachedThreadPool { Thread(it, "velo-local-network").apply { isDaemon = true } }
    }
}
