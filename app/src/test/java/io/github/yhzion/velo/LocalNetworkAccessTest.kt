package io.github.yhzion.velo

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.util.concurrent.Executor

/**
 * The leave Android 17 asks before an app reaches the phone's local network (#716). Only on Android 17, only without
 * the leave, and only for a remote the rule says is local does a remote wait; a leave given in the settings is read
 * at the next dial. The rule is the core's (`LocalNet.zig`, tested there); here it is a stand-in, and what matters is
 * what the gate hands it: the phone's subnets, and what a name it looks up resolved to (#995).
 */
@RunWith(RobolectricTestRunner::class)
class LocalNetworkAccessTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val local = "http://192.168.1.20:8080"
    private val named = "http://rex.corp.local:47391"

    /** The phone on Wi-Fi with a NetBird-like VPN, and a company DNS that answers for `.local` names. */
    private val phone = object : PhoneNetworks {
        val looked = mutableListOf<String>()
        var subnetReads = 0
        override fun subnets(): List<String> {
            subnetReads++
            return listOf("192.168.1.19/24", "100.111.239.17/32")
        }

        override fun resolve(name: String): List<String> {
            looked += name
            return if (name == "rex.corp.local") listOf("100.111.103.51") else emptyList()
        }
    }

    /** What the rule was asked, and a rule that holds back the Wi-Fi's subnet alone, as the core's would here. */
    private val asked = mutableListOf<Triple<String, List<String>, List<String>>>()
    private val rules = object : LocalNetworkRules {
        override fun lookupName(url: String): String? = if (url == named) "rex.corp.local" else null

        override fun local(url: String, resolved: List<String>, subnets: List<String>): Boolean {
            asked += Triple(url, resolved, subnets)
            return resolved.ifEmpty { listOf(url) }.any { it.contains("192.168.1.") }
        }
    }

    /** Runs each check on the test's thread; the answer still comes on the main thread. */
    private val inline = Executor { it.run() }
    private val held = mutableListOf<Runnable>()
    private val later = Executor { held += it }

    private fun access(gated: Boolean, work: Executor = inline) = LocalNetworkAccess(context, rules, gated, phone, work)

    private fun LocalNetworkAccess.answer(url: String): Boolean? {
        var answer: Boolean? = null
        check(url) { answer = it }
        shadowOf(Looper.getMainLooper()).idle()
        return answer
    }

    @Test fun beforeAndroid17NoRemoteWaitsAndThePhoneIsNotRead() {
        val access = access(gated = false)
        assertTrue(access.granted)
        var answer: Boolean? = null
        access.check(local) { answer = it }
        // At once, on the caller's thread: nothing was read.
        assertEquals(false, answer)
        assertEquals(0, phone.subnetReads)
        assertTrue(asked.isEmpty())
    }

    @Test fun onAndroid17ALocalRemoteWaitsJudgedWithThePhonesSubnets() {
        val access = access(gated = true)
        assertFalse(access.granted)
        assertEquals(true, access.answer(local))
        assertEquals(Triple(local, emptyList<String>(), listOf("192.168.1.19/24", "100.111.239.17/32")), asked.single())
        // An address the rule needs no lookup for is not looked up.
        assertTrue(phone.looked.isEmpty())
        assertEquals(false, access.answer("http://100.111.103.51:47391"))
    }

    @Test fun aLocalNameBehindAVpnIsLookedUpAndReachedWithoutTheLeave() {
        val access = access(gated = true)
        assertEquals(false, access.answer(named))
        assertEquals(listOf("rex.corp.local"), phone.looked)
        assertEquals(listOf("100.111.103.51"), asked.single().second)
    }

    @Test fun theAnswerComesOnTheMainThreadAfterThePhoneIsRead() {
        val access = access(gated = true, work = later)
        var answer: Boolean? = null
        access.check(local) { answer = it }
        shadowOf(Looper.getMainLooper()).idle()
        assertNull(answer)
        held.single().run()
        assertNull(answer)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(true, answer)
    }

    @Test fun aLeaveGivenWhileThePhoneIsReadLetsTheDialGo() {
        val access = access(gated = true, work = later)
        var answer: Boolean? = null
        access.check(local) { answer = it }
        held.single().run()
        shadowOf(context as Application).grantPermissions(LocalNetworkAccess.PERMISSION)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(false, answer)
    }

    @Test fun aRuleThatFailsHoldsNoRemoteBack() {
        val failing = object : LocalNetworkRules {
            override fun lookupName(url: String): String? = null
            override fun local(url: String, resolved: List<String>, subnets: List<String>): Boolean = throw IllegalStateException("no core")
        }
        var answer: Boolean? = null
        LocalNetworkAccess(context, failing, gated = true, phone, inline).check(local) { answer = it }
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(false, answer)
    }

    @Test fun withTheLeaveNoRemoteWaitsAndALeaveTakenBackIsRead() {
        val access = access(gated = true)
        shadowOf(context as Application).grantPermissions(LocalNetworkAccess.PERMISSION)
        assertTrue(access.granted)
        assertEquals(false, access.answer(local))
        assertTrue(asked.isEmpty())
        shadowOf(context as Application).denyPermissions(LocalNetworkAccess.PERMISSION)
        assertEquals(false, access.granted)
        assertEquals(true, access.answer(local))
    }
}
