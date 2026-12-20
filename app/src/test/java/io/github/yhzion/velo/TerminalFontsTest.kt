package io.github.yhzion.velo

import io.github.yhzion.velo.ui.theme.KeyLegendFont
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest

class TerminalFontsTest {
    private val assets = File("src/main/assets")
    private val provenance = File(assets, "fonts/PROVENANCE.txt").readText()

    @Test fun savedFontIdsStillRestore() {
        // Settings saved before more fonts were bundled keep their font.
        for (id in listOf("jetbrains", "system", "d2coding")) {
            val prefs = FakePrefs()
            prefs.edit().putString("font", id).apply()
            assertEquals(id, Settings(prefs).font.id)
        }
    }

    @Test fun savedJetBrainsSelectionRestoresJetBrainsMono() {
        val prefs = FakePrefs()
        prefs.edit().putString("font", "jetbrains").apply()
        val font = Settings(prefs).font
        val faces = font.assets
        assertEquals("JetBrains Mono", font.label)
        assertEquals(faces, savedFontAssets(prefs))
        assertEquals(
            listOf("Regular", "Bold", "Italic", "BoldItalic").map { "fonts/JetBrainsMono-$it.ttf" },
            faces,
        )
        // The stock faces as tools/fonts/subset.py writes them, never the retired Jetendard composite.
        val shippedHashes = listOf(
            "b4fd43c1a9d7fa23c427be0ae8da6fd3c69e5022c25535521dc8268584eabcc6",
            "b56bd622f2b32163de0fbb779a7112f52e9dbf70528b60658c58d749744a1350",
            "df57ef545cab3fa7b74495b66f582b1633236d45db0ce2410acb56a4fe8bca5d",
            "32daec8f9b12a57627083e563689220b389eb7eb3b39d69162afd9bcdb7f55e7",
        )
        for ((face, hash) in faces.zip(shippedHashes)) {
            assertEquals(face, hash, sha256(File(assets, face)))
        }
    }

    @Test fun retiredJetendardSelectionKeepsBundledHangul() {
        val prefs = FakePrefs()
        prefs.edit().putString("font", "jetendard").apply()
        assertEquals("d2coding", Settings(prefs).font.id)
        assertEquals(TerminalFont.D2CODING.assets, savedFontAssets(prefs))
    }

    @Test fun iosevkaIsBundledOnceWithItsFourFaces() {
        // The rasterizer selects Regular, Bold, Italic and BoldItalic by position. Iosevka has no Hangul of its own: as for
        // every bundled font without it, the terminal draws Hangul from D2Coding.
        assertEquals(1, TerminalFont.bundled.count { it.id == "iosevka" })
        assertEquals(listOf("Regular", "Bold", "Italic", "BoldItalic").map { "fonts/Iosevka-$it.ttf" }, TerminalFont.IOSEVKA.assets)
        assertFalse(TerminalFont.IOSEVKA.hangul)
        val prefs = FakePrefs()
        prefs.edit().putString("font", "iosevka").apply()
        assertEquals(TerminalFont.IOSEVKA, Settings(prefs).font)
        assertEquals(TerminalFont.IOSEVKA.assets, savedFontAssets(prefs))
    }

    @Test fun iosevkaShipsItsLicenceBesideItsFaces() {
        val licence = File(assets, "fonts/Iosevka-OFL.txt").readText()
        assertTrue(licence.contains("SIL Open Font License v1.1"))
        assertTrue(licence.contains("Copyright (c) 2015-2026, Renzhi Li (aka. Belleve Invis"))
    }

    @Test fun slotsPersistConcreteFacesAndResetIndependently() {
        val prefs = FakePrefs()
        val settings = Settings(prefs)
        assertTrue(settings.styleFaces.isEmpty())
        val chosen = mapOf(
            FontSlot.Bold to TerminalFont.CASCADIA_CODE.faceChoices().first(),
            FontSlot.Italic to TerminalFont.CASCADIA_CODE.faceChoices().last(),
            FontSlot.BoldItalic to TerminalFont.FIRA_CODE.faceChoices().last(),
        )
        chosen.forEach(settings::saveFace)
        settings.saveFont(TerminalFont.D2CODING)
        val restored = Settings(prefs)
        assertEquals(chosen.mapValues { it.value.asset }, restored.styleFaces.mapValues { it.value.asset })
        restored.saveFace(FontSlot.Italic, null)
        val reset = Settings(prefs)
        assertEquals(TerminalFont.D2CODING, reset.font)
        assertEquals((chosen - FontSlot.Italic).mapValues { it.value.asset }, reset.styleFaces.mapValues { it.value.asset })
    }

    @Test fun unavailableOrMalformedFaceFallsBackOnlyInItsOwnSlot() {
        val prefs = FakePrefs()
        val settings = Settings(prefs)
        settings.saveFont(TerminalFont.FIRA_CODE)
        val bold = TerminalFont.JETBRAINS.faceChoices().last()
        settings.saveFace(FontSlot.Bold, bold)
        prefs.edit().putInt(FontSlot.BoldItalic.preference, 1).apply()
        for (bad in listOf("", "unknown", "missing.ttf/jetbrains", "regular/device:Removed", "Italic/import:../missing")) {
            prefs.edit().putString(FontSlot.Italic.preference, bad).apply()
            val restored = Settings(prefs)
            assertEquals(TerminalFont.FIRA_CODE, restored.font)
            assertEquals(mapOf(FontSlot.Bold to bold.id), restored.styleFaces.mapValues { it.value.id })
        }
    }

    @Test fun bundledFontsHaveDistinctIdsAndLabels() {
        val fonts = TerminalFont.bundled
        assertEquals(fonts.size, fonts.map { it.id }.toSet().size)
        assertEquals(fonts.size, fonts.map { it.label }.toSet().size)
        assertEquals(TerminalFont.JETBRAINS, fonts.first())
    }

    @Test fun bundledFacesHaveSupportedStyleCounts() {
        // The rasterizer selects Regular, Bold, Italic and BoldItalic by position.
        for (font in TerminalFont.bundled.filter { it.assets.isNotEmpty() }) {
            assertTrue(font.id, font.assets.size in setOf(1, 2, 4))
        }
    }

    @Test fun everyShippedFaceMatchesItsRecordedHash() {
        val records = Regex("(?m)^  ([a-f0-9]{64})  ([^/\\s]+\\.ttf)$").findAll(provenance)
            .groupBy({ it.groupValues[2] }, { it.groupValues[1] })
        val files = File(assets, "fonts").listFiles().orEmpty().filter { it.extension == "ttf" }
        assertEquals(files.map { it.name }.toSet(), records.keys)
        for (file in files) {
            assertEquals(file.name, listOf(sha256(file)), records[file.name])
        }
    }

    @Test fun everyShippedFontFileIsBundled() {
        // The SemiBold face is no terminal font: the key bar's word legends are set in it (KeyLegendFont).
        val used = TerminalFont.bundled.flatMap { it.assets }.toSet() + "fonts/Noto-COLRv1.ttf" + KeyLegendFont
        val shipped = File(assets, "fonts").listFiles().orEmpty().filter { it.extension == "ttf" }.map { "fonts/${it.name}" }.toSet()
        assertEquals(shipped, used)
    }

    private fun sha256(file: File): String = MessageDigest.getInstance("SHA-256").digest(file.readBytes())
        .joinToString("") { "%02x".format(it) }
}
