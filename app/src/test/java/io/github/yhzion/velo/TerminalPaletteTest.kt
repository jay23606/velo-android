package io.github.yhzion.velo

import io.github.yhzion.velo.ui.parseHex
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.*
import org.junit.Test

class TerminalPaletteTest {
    private val harbor get() = terminalPresets.single { it.name == "Harbor" }
    private val paper get() = terminalPresets.single { it.name == "Paper" }
    private val remote get() = TerminalPalette.Remote

    @Test fun upgradingDoesNotReinterpretOldSettingsOrOptInToAnOverride() {
        val prefs = FakePrefs()
        prefs.edit().putString("colorScheme", "light").putString("paneHighlight", "custom")
            .putString("paneHighlightCustom", "FFDDCC").putString("paneStyle", "compact")
            .putString("cursorStyle", "bar").putBoolean("textContrast", false)
            .putString("boldBright", "light").putFloat("fontSize", 18f).putFloat("lineHeightScale", 1.2f).commit()
        val settings = Settings(prefs)
        val before = prefs.all
        assertEquals("Server colors", remote.name)
        assertEquals("remote", remote.id)
        assertEquals(remote, settings.terminalPalettes.active)
        assertEquals(TerminalPalettes(), settings.terminalPalettes)
        assertTrue(settings.terminalPalettes.custom.isEmpty())
        assertTrue(Settings(prefs).terminalPalettes.custom.isEmpty())
        assertEquals(JsonArray(emptyList()), remote.wire())
        assertFalse(settings.undoTerminalPalette())
        for (mode in AppColorScheme.entries) {
            assertTrue(settings.saveAppColorScheme(mode))
            assertEquals(remote, settings.terminalPalettes.active)
            assertTrue(settings.applyTerminalPalette(harbor))
            prefs.crash()
            assertEquals(mode, Settings(prefs).appColorScheme)
            assertEquals(harbor, Settings(prefs).terminalPalettes.active)
            assertEquals(JsonArray(harbor.colors.map(::JsonPrimitive)), harbor.wire())
            assertTrue(settings.undoTerminalPalette())
            assertEquals(remote, Settings(prefs).terminalPalettes.active)
            assertFalse(settings.undoTerminalPalette())
        }
        assertEquals(before, prefs.all.filterKeys { it != "appColorScheme" && it != "terminalPalettesV1" })
        val restored = Settings(prefs)
        assertEquals(18f, restored.fontSize, 0f)
        assertEquals(1.2f, restored.lineHeightScale, 0f)
        assertEquals("compact", restored.paneStyle)
        assertEquals("bar", restored.cursorStyle.saved)
        assertFalse(restored.textContrast)
    }

    @Test fun oldRemoteDefaultEntriesNormalizeToServerColors() {
        val key = "terminalPalettesV1"
        val prefs = FakePrefs()
        val old = """{"active":{"name":"Remote default","colors":[]},"previous":{"name":"Remote default","colors":[]},"custom":[]}"""
        prefs.edit().putString(key, old).commit()
        val read = Settings(prefs).terminalPalettes
        assertEquals(remote, read.active)
        assertEquals(remote, read.previous)
        assertEquals("Server colors", read.active.name)
        assertEquals("remote", read.active.id)
        val named = """{"active":{"name":"Server colors","colors":[],"id":"remote"}}"""
        prefs.edit().putString(key, named).commit()
        assertEquals(remote, Settings(prefs).terminalPalettes.active)
        val legacyId = """{"active":{"name":"Remote default","colors":[],"id":"remote"}}"""
        prefs.edit().putString(key, legacyId).commit()
        assertEquals(remote, Settings(prefs).terminalPalettes.active)
    }

    @Test fun originalsHaveDistinctNamesAndReadableForegroundCursorSelectionAndAnsi() {
        assertEquals(8, terminalPresets.map { it.name.lowercase() }.distinct().size)
        assertEquals(8, terminalPresets.map { it.id }.distinct().size)
        assertTrue(terminalPresets.all { it.id != null })
        assertEquals(setOf("Linen", "Glacier", "Petal", "Paper"), terminalPresets.filter { it.isLight }.map { it.name }.toSet())
        for (palette in terminalPresets) {
            assertEquals(20, palette.colors.size)
            assertEquals(16, palette.colors.drop(4).distinct().size)
            for ((index, color) in palette.colors.withIndex()) {
                assertTrue(color in 0..0xFFFFFF)
                if (index != 1) assertTrue("${palette.name} role $index", terminalContrast(color, palette.colors[1]) >= 4.5)
            }
            assertNotEquals(palette.colors[5], palette.colors[6])
        }
    }

    @Test fun saveAndEditAreIsolatedFromAppliedAndUndoEvenAfterProcessDeath() {
        val prefs = FakePrefs()
        val first = TerminalPalette("First", harbor.colors)
        val edited = first.copy(colors = listOf(0xDCEAF6) + first.colors.drop(1).toMutableList().also { it[5] = 0xFF5C5C })
        val s = Settings(prefs)
        assertTrue(s.saveTerminalPalette(first))
        assertEquals(remote, s.terminalPalettes.active)
        assertTrue(s.applyTerminalPalette(first))
        assertTrue(s.saveTerminalPalette(edited, first))
        prefs.crash()
        val reloaded = Settings(prefs)
        assertEquals(listOf(edited), reloaded.terminalPalettes.custom)
        assertEquals(first, reloaded.terminalPalettes.active)
        assertFalse(reloaded.saveTerminalPalette(first, first)) // stale editor
        assertTrue(reloaded.applyTerminalPalette(edited))
        assertFalse(reloaded.applyTerminalPalette(edited))
        prefs.crash()
        assertTrue(Settings(prefs).undoTerminalPalette())
        val restored = Settings(prefs)
        assertEquals(first, restored.terminalPalettes.active)
        assertEquals(listOf(edited), restored.terminalPalettes.custom)
        assertTrue(restored.applyTerminalPalette(remote))
        assertEquals(remote, Settings(prefs).terminalPalettes.active)
    }

    @Test fun savingAndEditingKeepEverySavedPaletteAndRejectRenamesOntoAnother() {
        val s = Settings(FakePrefs())
        val ember = terminalPresets.single { it.name == "Ember" }
        val a = TerminalPalette("A", harbor.colors)
        val b = TerminalPalette("B", ember.colors)
        assertTrue(s.saveTerminalPalette(a))
        assertTrue(s.saveTerminalPalette(b))
        assertEquals(listOf("A", "B"), s.terminalPalettes.custom.map { it.name })
        val edited = TerminalPalette("A", b.colors)
        assertTrue(s.saveTerminalPalette(edited, a))
        assertEquals(listOf("A", "B"), s.terminalPalettes.custom.map { it.name })
        assertEquals(edited, s.terminalPalettes.custom[0])
        // Another name adds a new look and keeps the original.
        val copy = TerminalPalette("A′", ember.colors)
        assertTrue(s.saveTerminalPalette(copy, edited))
        assertEquals(listOf("A", "B", "A′"), s.terminalPalettes.custom.map { it.name })
        // Duplicates and reserved names are refused; renaming keeps the others.
        assertFalse(s.saveTerminalPalette(copy.copy(name = "b"), edited))
        assertTrue(s.renameTerminalPalette(copy, "C"))
        assertFalse(s.renameTerminalPalette(s.terminalPalettes.custom[2], "B"))
        assertFalse(s.renameTerminalPalette(s.terminalPalettes.custom[2], "Harbor"))
        assertEquals(listOf("A", "B", "C"), s.terminalPalettes.custom.map { it.name })
        val d = TerminalPalette("D", harbor.colors)
        assertTrue(s.saveTerminalPalette(d))
        assertEquals(listOf("A", "B", "C", "D"), s.terminalPalettes.custom.map { it.name })
        assertEquals(4, s.terminalPalettes.custom.size)
    }

    @Test fun storedEntriesKeepValidSnapshotsAndDropInvalidOrDuplicateOnes() {
        val key = "terminalPalettesV1"
        val prefs = FakePrefs()
        val ember = terminalPresets.single { it.name == "Ember" }
        val store = TerminalPalettes(
            active = TerminalPalette("Harbor", harbor.colors),
            previous = TerminalPalette("Ghost", listOf(1, 2)),
            custom = listOf(
                TerminalPalette("Harbor", listOf(1)),
                TerminalPalette("a", harbor.colors),
                TerminalPalette("A", ember.colors),
                TerminalPalette("b", harbor.colors),
            ),
        )
        prefs.edit().putString(key, Json.encodeToString(TerminalPalettes.serializer(), store)).commit()
        val read = Settings(prefs).terminalPalettes
        assertEquals(harbor, read.active)
        assertNull(read.previous)
        assertEquals(listOf(TerminalPalette("a", harbor.colors), TerminalPalette("b", harbor.colors)), read.custom)

        val previous = TerminalPalette("Kept", harbor.colors)
        prefs.edit().putString(key, Json.encodeToString(TerminalPalettes.serializer(),
            TerminalPalettes(harbor, previous, emptyList()))).commit()
        assertEquals(previous, Settings(prefs).terminalPalettes.previous)

        val payload = """{"active":{"name":"Harbor","colors":${Json.encodeToString(harbor.colors)},"future":1},"custom":[],"unknown":true}"""
        prefs.edit().putString(key, payload).commit()
        assertEquals(harbor, Settings(prefs).terminalPalettes.active)
    }

    @Test fun storedBuiltInSnapshotsAndSavedCustomsSurvivePresetRetunesAndNameCollisions() {
        val key = "terminalPalettesV1"
        val prefs = FakePrefs()
        val ember = terminalPresets.single { it.name == "Ember" }
        val orchard = terminalPresets.single { it.name == "Orchard" }
        val retunedHarbor = harbor.copy(colors = ember.colors)
        val previous = harbor.copy(colors = orchard.colors)
        val custom = TerminalPalette("Harbor", ember.colors)
        val stored = TerminalPalettes(retunedHarbor, previous, listOf(custom))
        prefs.edit().putString(key, Json.encodeToString(TerminalPalettes.serializer(), stored)).commit()
        val s = Settings(prefs)
        assertEquals(retunedHarbor, s.terminalPalettes.active)
        assertEquals(previous, s.terminalPalettes.previous)
        assertEquals(listOf(custom), s.terminalPalettes.custom)
        val recolored = TerminalPalette("Harbor", orchard.colors)
        assertTrue(s.saveTerminalPalette(recolored, custom))
        assertEquals(listOf(recolored), s.terminalPalettes.custom)
        assertTrue(s.applyTerminalPalette(harbor))
        prefs.crash()
        val reloaded = Settings(prefs)
        assertEquals(harbor, reloaded.terminalPalettes.active)
        assertEquals(retunedHarbor, reloaded.terminalPalettes.previous)
        assertEquals(listOf(recolored), reloaded.terminalPalettes.custom)
        assertTrue(reloaded.undoTerminalPalette())
        assertEquals(retunedHarbor, Settings(prefs).terminalPalettes.active)
        // That saved "Harbor" can be deleted and put back with Undo: only saved looks can take its name meanwhile.
        assertTrue(reloaded.deleteTerminalPalette(recolored))
        assertTrue(reloaded.terminalPalettes.custom.isEmpty())
        assertTrue(reloaded.restoreTerminalPalette(recolored, 0))
        assertEquals(listOf(recolored), Settings(prefs).terminalPalettes.custom)
        assertNull(reloaded.terminalPalettes.restoring(TerminalPalette("harbor", ember.colors), 0))
    }

    @Test fun contrastFormulaAndMinimumBoundaryArePinned() {
        assertEquals(21.0, terminalContrast(0, 0xFFFFFF), 0.01)
        assertEquals(21.0, terminalContrast(0xFFFFFF, 0), 0.01)
        assertEquals(4.54, terminalContrast(0x767676, 0xFFFFFF), 0.01)
        assertEquals(4.48, terminalContrast(0x777777, 0xFFFFFF), 0.01)
        // Each channel keeps its own WCAG weight (red .2126, green .7152, blue .0722); gray alone cannot tell them apart.
        assertEquals(4.0, terminalContrast(0xFF0000, 0xFFFFFF), 0.01)
        assertEquals(1.37, terminalContrast(0x00FF00, 0xFFFFFF), 0.01)
        assertEquals(8.59, terminalContrast(0x0000FF, 0xFFFFFF), 0.01)
        fun palette(foreground: Int, red: Int = 0x000000) = TerminalPalette("Boundary", List(TerminalRole.entries.size) { index ->
            when (index) {
                TerminalRole.Foreground.ordinal -> foreground
                TerminalRole.Background.ordinal -> 0xFFFFFF
                TerminalRole.Red.ordinal -> red
                else -> 0x000000
            }
        })
        assertTrue(palette(0x767676).valid())
        assertFalse(palette(0x777777).valid())
        assertEquals(ContrastLevel.Block, palette(0x777777).issues()[TerminalRole.Foreground]?.level)
        assertEquals(null, palette(0x767676).issues()[TerminalRole.Foreground])
    }

    @Test fun nonTextContrastWarnsWithoutBlockingSaving() {
        fun palette(red: Int) = TerminalPalette("Warn", List(TerminalRole.entries.size) { index ->
            when (index) {
                TerminalRole.Foreground.ordinal -> 0x000000
                TerminalRole.Background.ordinal -> 0xFFFFFF
                TerminalRole.Red.ordinal -> red
                else -> 0x000000
            }
        })
        assertTrue(terminalContrast(0x949494, 0xFFFFFF) >= 3.0)
        assertTrue(terminalContrast(0x989898, 0xFFFFFF) < 3.0)
        val readable = palette(0x949494)
        val low = palette(0x989898)
        assertNull(readable.issues()[TerminalRole.Red])
        assertEquals(ContrastLevel.Warn, low.issues()[TerminalRole.Red]?.level)
        assertTrue(readable.valid())
        assertTrue(low.valid())
        val s = Settings(FakePrefs())
        assertTrue(s.saveTerminalPalette(low.copy(name = "Low red")))
        assertEquals(0x989898, s.terminalPalettes.custom.single().colors[TerminalRole.Red.ordinal])
        // A non-text role at 1:1 still saves; Text at 1:1 does not.
        val invisibleRed = palette(0xFFFFFF)
        assertTrue(invisibleRed.valid())
        assertEquals(ContrastLevel.Warn, invisibleRed.issues()[TerminalRole.Red]?.level)
        assertFalse(palette(0x000000).copy(colors = palette(0x000000).colors.toMutableList().apply {
            this[TerminalRole.Foreground.ordinal] = 0xFFFFFF
        }).valid())
    }

    @Test fun invalidColorsNamesAndDuplicatesCannotReplaceAValidPalette() {
        val s = Settings(FakePrefs())
        val valid = harbor.copy(name = "바다")
        assertTrue(s.saveTerminalPalette(valid))
        for (name in listOf("harbor", "Server colors", "server colors", "바다", "", "  ", " Sea ", "a\nb", "a".repeat(33), "\u202Eabc")) {
            assertFalse(name, s.saveTerminalPalette(valid.copy(name = name)))
        }
        assertTrue(s.saveTerminalPalette(valid.copy(name = "Aurora")))
        assertFalse(s.saveTerminalPalette(valid.copy(name = "AURORA")))
        val errors = s.terminalPalettes
        assertEquals("Enter a name", errors.nameError("", null))
        assertEquals("Remove the spaces at the start or end", errors.nameError(" Sea ", null))
        assertEquals("Use 32 characters or fewer (33 now)", errors.nameError("a".repeat(33), null))
        assertEquals("“Harbor” is already a look", errors.nameError("Harbor", null))
        assertEquals("“server colors” is already a look", errors.nameError("server colors", null))
        assertEquals("“AURORA” is already a look", errors.nameError("AURORA", null))
        assertNull(errors.nameError("Aurora", errors.custom.single { it.name == "Aurora" }))
        for (hex in listOf("", "#123", "#gg9900", "12345678", "-11111", "#１２３４５６")) assertNull(parseHex(hex))
        assertEquals(0x12AB34, parseHex("#12ab34"))
        val colors = valid.colors
        val invalidColors = listOf(colors.drop(1), colors + 0, emptyList(), colors.dropLast(1) + -1, colors.dropLast(1) + 0x1000000) +
            listOf(0, 1).map { i -> colors.toMutableList().apply { this[i] = if (i == 0) colors[1] else 0xFFFFFF } }
        for (bad in invalidColors) {
            val broken = valid.copy(name = "Broken", colors = bad)
            assertFalse(s.saveTerminalPalette(broken))
            assertFalse(s.applyTerminalPalette(broken))
        }
        assertEquals(remote, s.terminalPalettes.active)
    }

    @Test fun renameDeleteAndRestoreKeepSnapshotsAndRespectCommitFailures() {
        val prefs = FakePrefs()
        val s = Settings(prefs)
        val a = TerminalPalette("A", harbor.colors)
        val b = TerminalPalette("B", paper.colors)
        assertTrue(s.saveTerminalPalette(a))
        assertTrue(s.saveTerminalPalette(b))
        assertTrue(s.applyTerminalPalette(a))
        assertTrue(s.renameTerminalPalette(a, "A′"))
        prefs.crash()
        val renamed = Settings(prefs).terminalPalettes
        assertEquals(listOf("A′", "B"), renamed.custom.map { it.name })
        assertEquals("A′", renamed.active.name)
        assertEquals(a.colors, renamed.active.colors)
        assertNull(renamed.renaming(renamed.custom[0], "b"))
        val deleted = renamed.deleting(renamed.custom[0])!!
        assertEquals(listOf("B"), deleted.custom.map { it.name })
        assertEquals("A′", deleted.active.name)
        assertNull(deleted.deleting(TerminalPalette("Missing", harbor.colors)))
        val restored = deleted.restoring(renamed.custom[0], 0)!!
        assertEquals(listOf("A′", "B"), restored.custom.map { it.name })
        val withNew = deleted.saving(TerminalPalette("A′", harbor.colors), null)!!
        assertNull(withNew.restoring(renamed.custom[0], 0))
        assertTrue(s.deleteTerminalPalette(renamed.custom[0]))
        prefs.crash()
        assertEquals(listOf("B"), Settings(prefs).terminalPalettes.custom.map { it.name })
        assertTrue(s.restoreTerminalPalette(renamed.custom[0], 0))
        prefs.crash()
        assertEquals(listOf("A′", "B"), Settings(prefs).terminalPalettes.custom.map { it.name })

        val failing = FakePrefs()
        val t = Settings(failing)
        assertTrue(t.saveTerminalPalette(a))
        val before = failing.all
        failing.commitsFail = true
        assertFalse(t.renameTerminalPalette(t.terminalPalettes.custom.single(), "Renamed"))
        assertFalse(t.deleteTerminalPalette(t.terminalPalettes.custom.single()))
        assertEquals(before, failing.all)
        assertEquals("A", t.terminalPalettes.custom.single().name)

        // The look panes used before keeps its saved name in the previous snapshot too (rename and a case-only save),
        // so "Back to" and Undo name it as it is now.
        val u = Settings(FakePrefs())
        assertTrue(u.saveTerminalPalette(a))
        assertTrue(u.saveTerminalPalette(b))
        assertTrue(u.applyTerminalPalette(a))
        assertTrue(u.applyTerminalPalette(b))
        assertTrue(u.renameTerminalPalette(a, "A′"))
        assertEquals("A′", u.terminalPalettes.previous?.name)
        assertEquals(a.colors, u.terminalPalettes.previous?.colors)
        assertEquals("B", u.terminalPalettes.active.name)
        assertTrue(u.saveTerminalPalette(TerminalPalette("a′", paper.colors), u.terminalPalettes.custom[0]))
        assertEquals("a′", u.terminalPalettes.previous?.name)
        assertEquals(a.colors, u.terminalPalettes.previous?.colors)
    }

    @Test fun malformedStorageAndFailedWritesDoNotMutateOtherPreferencesOrActivateADraft() {
        val key = "terminalPalettesV1"
        val prefs = FakePrefs()
        for (bad in listOf("not json", """{"active":{"name":"Bad","colors":[1,2]}}""")) {
            prefs.edit().putString(key, bad).commit()
            assertEquals(remote, Settings(prefs).terminalPalettes.active)
            assertEquals(bad, prefs.getString(key, null))
        }
        prefs.edit().putInt(key, 3).commit()
        assertEquals(remote, Settings(prefs).terminalPalettes.active)
        prefs.edit().remove(key).commit()
        val s = Settings(prefs)
        assertTrue(s.applyTerminalPalette(harbor))
        val old = prefs.all
        prefs.commitsFail = true
        assertFalse(s.undoTerminalPalette())
        assertFalse(s.applyTerminalPalette(remote))
        assertFalse(s.saveTerminalPalette(harbor.copy(name = "Unsaved")))
        assertEquals(harbor, s.terminalPalettes.active)
        assertEquals(old, prefs.all)
        prefs.commitsFail = false
        prefs.edit().putBoolean("other", true).commit()
        prefs.crash()
        assertEquals(s.terminalPalettes, Settings(prefs).terminalPalettes)
    }

    @Test fun wrongTypeStoredValueIsReplacedByTheNextWriteAndRolledBackOnFailure() {
        val key = "terminalPalettesV1"
        val prefs = FakePrefs()
        prefs.edit().putInt(key, 7).commit()
        assertEquals(remote, Settings(prefs).terminalPalettes.active)
        val s = Settings(prefs)
        assertTrue(s.applyTerminalPalette(harbor))
        assertTrue(prefs.getString(key, null)!!.contains("Harbor"))
        prefs.crash()
        assertEquals(harbor, Settings(prefs).terminalPalettes.active)

        val failing = FakePrefs()
        failing.edit().putInt(key, 7).commit()
        val t = Settings(failing)
        val old = failing.all
        failing.commitsFail = true
        assertFalse(t.applyTerminalPalette(harbor))
        assertEquals(remote, t.terminalPalettes.active)
        assertEquals(old, failing.all)
    }
}
