package io.github.yhzion.velo.ui

import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.util.concurrent.CopyOnWriteArrayList

/** A Rex audio device whose thread cannot start (#1241). No device is opened here. */
@RunWith(RobolectricTestRunner::class)
class RexAudioDeviceTest {
    @Test
    fun aDeviceWithNoThreadToStartIsClosedAndItsOwnerToldOnce() {
        val stops = CopyOnWriteArrayList<String>()
        val device = RexAudioDevice(
            ApplicationProvider.getApplicationContext<Context>(), capture = false, pcm = { 0 }, stopped = stops::add,
            spawn = RexAudioSpawn { throw OutOfMemoryError("no thread left") },
        )
        device.start()
        device.start()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(listOf("Velo couldn't start audio. Try again."), stops)
    }
}
