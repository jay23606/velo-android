package io.github.yhzion.velo

import io.github.yhzion.velo.ui.parseHex
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.*
import org.junit.Test

class TerminalPaletteTest {
    private val harbor get() = terminalPresets.single { it.name == "Harbor" }
    private val ember get() = terminalPresets.single { it.name == "Ember" }
    private val orchard get() = terminalPresets.single { it.name == "Orchard" }
    private val eclipse get() = terminalPresets.single { it.id == DARK_REPRESENTATIVE_ID }
    private val linen get() = terminalPresets.single { it.name == "Linen" }
    private val glacier get() = terminalPresets.single { it.name == "Glacier" }
    private val paper get() = terminalPresets.single { it.id == LIGHT_REPRESENTATIVE_ID }
    private val remote get() = TerminalPalette.Remote
    private val key = "terminalPalettesV1"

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
        assertEquals(remote, settings.terminalPalettes.light.active)
        assertEquals(remote, settings.terminalPalettes.dark.active)
        assertNull(settings.terminalPalettes.light.previous)
        assertNull(settings.terminalPalettes.dark.previous)
        assertEquals(TerminalPalettes(), settings.terminalPalettes)
        assertTrue(settings.terminalPalettes.custom.isEmpty())
        assertTrue(Settings(prefs).terminalPalettes.custom.isEmpty())
        assertEquals(JsonArray(emptyList()), remote.wire())
        assertFalse(settings.undoTerminalPalette(PaletteSlot.Dark))
        assertFalse(settings.undoTerminalPalette(PaletteSlot.Light))

        val lightAppearance = AppAppearance(AppColorScheme.Light, isDark = false)
        val darkAppearance = AppAppearance(AppColorScheme.Dark, isDark = true)
        for (mode in AppColorScheme.entries) {
            assertTrue(settings.saveAppColorScheme(mode))
            assertEquals(remote, settings.terminalPalettes.activeFor(darkAppearance))
            assertEquals(remote, settings.terminalPalettes.activeFor(lightAppearance))
            assertTrue(settings.applyTerminalPalette(PaletteSlot.Dark, harbor))
            assertTrue(settings.applyTerminalPalette(PaletteSlot.Light, paper))
            prefs.crash()
            val reloaded = Settings(prefs)
            assertEquals(mode, reloaded.appColorScheme)
            assertEquals(harbor, reloaded.terminalPalettes.activeFor(darkAppearance))
            assertEquals(paper, reloaded.terminalPalettes.activeFor(lightAppearance))
            assertEquals(JsonArray(harbor.colors.map(::JsonPrimitive)), harbor.wire())
            assertTrue(settings.undoTerminalPalette(PaletteSlot.Dark))
            assertTrue(settings.undoTerminalPalette(PaletteSlot.Light))
            assertEquals(remote, Settings(prefs).terminalPalettes.activeFor(PaletteSlot.Dark))
            assertEquals(remote, Settings(prefs).terminalPalettes.activeFor(PaletteSlot.Light))
            assertFalse(settings.undoTerminalPalette(PaletteSlot.Dark))
            assertFalse(settings.undoTerminalPalette(PaletteSlot.Light))
        }
        assertEquals(before, prefs.all.filterKeys { it != "appColorScheme" && it != key })
        val restored = Settings(prefs)
        assertEquals(18f, restored.fontSize, 0f)
        assertEquals(1.2f, restored.lineHeightScale, 0f)
        assertEquals("compact", restored.paneStyle)
        assertEquals("bar", restored.cursorStyle.saved)
        assertFalse(restored.textContrast)
    }

    @Test fun migrationFromLegacySingleSlotStorageAssignsFamilySlotAndRepresentative() {
        val prefs = FakePrefs()
        val customDark = TerminalPalette("Night", harbor.colors)
        val customLight = TerminalPalette("Day", paper.colors)

        // Old Server colors -> both slots Server colors.
        val legacyRemote = """{"active":{"name":"Server colors","colors":[],"id":"remote"},"custom":${Json.encodeToString(listOf(customDark, customLight))}}"""
        prefs.edit().putString(key, legacyRemote).commit()
        val fromRemote = TerminalPalettes.read(prefs)
        assertEquals(TerminalPaletteSlot(remote, null), fromRemote.light)
        assertEquals(TerminalPaletteSlot(remote, null), fromRemote.dark)
        assertEquals(listOf(customDark, customLight), fromRemote.custom)

        // Old light concrete -> light slot holds it, dark slot gets Eclipse.
        val legacyLight = """{"active":${Json.encodeToString(linen)},"previous":${Json.encodeToString(glacier)},"custom":[]}"""
        prefs.edit().putString(key, legacyLight).commit()
        val fromLight = TerminalPalettes.read(prefs)
        assertEquals(TerminalPaletteSlot(linen, glacier), fromLight.light)
        assertEquals(TerminalPaletteSlot(eclipse, null), fromLight.dark)

        // Old dark concrete (without stored preset id) -> dark slot holds it with preset id, light slot gets Paper.
        val legacyDark = """{"active":{"name":"Harbor","colors":${Json.encodeToString(harbor.colors)}},"previous":${Json.encodeToString(remote)},"custom":[]}"""
        prefs.edit().putString(key, legacyDark).commit()
        val fromDark = TerminalPalettes.read(prefs)
        assertEquals(TerminalPaletteSlot(harbor, remote), fromDark.dark)
        assertEquals(TerminalPaletteSlot(paper, null), fromDark.light)

        // Old previous of the wrong family is dropped (both directions).
        val darkWithLightPrevious = """{"active":${Json.encodeToString(harbor)},"previous":${Json.encodeToString(paper)},"custom":[]}"""
        prefs.edit().putString(key, darkWithLightPrevious).commit()
        val migratedDark = TerminalPalettes.read(prefs)
        assertEquals(TerminalPaletteSlot(harbor, null), migratedDark.dark)
        assertEquals(TerminalPaletteSlot(paper, null), migratedDark.light)

        val lightWithDarkPrevious = """{"active":${Json.encodeToString(customLight)},"previous":${Json.encodeToString(harbor)},"custom":[${Json.encodeToString(customLight)}]}"""
        prefs.edit().putString(key, lightWithDarkPrevious).commit()
        val migratedLight = TerminalPalettes.read(prefs)
        assertEquals(TerminalPaletteSlot(customLight, null), migratedLight.light)
        assertEquals(TerminalPaletteSlot(eclipse, null), migratedLight.dark)
        assertEquals(listOf(customLight), migratedLight.custom)

        // Absent or invalid legacy active falls back to Server colors in both slots while preserving valid customs.
        val absentActive = """{"custom":[${Json.encodeToString(customDark)}]}"""
        prefs.edit().putString(key, absentActive).commit()
        val fromAbsent = TerminalPalettes.read(prefs)
        assertEquals(TerminalPaletteSlot(remote, null), fromAbsent.light)
        assertEquals(TerminalPaletteSlot(remote, null), fromAbsent.dark)
        assertEquals(listOf(customDark), fromAbsent.custom)
    }

    @Test fun oldRemoteDefaultEntriesNormalizeToServerColors() {
        val prefs = FakePrefs()
        val old = """{"active":{"name":"Remote default","colors":[]},"previous":{"name":"Remote default","colors":[]},"custom":[]}"""
        prefs.edit().putString(key, old).commit()
        val read = Settings(prefs).terminalPalettes
        assertEquals(remote, read.light.active)
        assertEquals(remote, read.dark.active)
        assertNull(read.light.previous)
        assertNull(read.dark.previous)

        val legacyPreviousRemote = """{"active":${Json.encodeToString(harbor)},"previous":{"name":"Remote default","colors":[]},"custom":[]}"""
        prefs.edit().putString(key, legacyPreviousRemote).commit()
        val migrated = Settings(prefs).terminalPalettes
        assertEquals(harbor, migrated.dark.active)
        assertEquals(remote, migrated.dark.previous)
        assertEquals(paper, migrated.light.active)

        val legacyId = """{"active":{"name":"Remote default","colors":[],"id":"remote"}}"""
        prefs.edit().putString(key, legacyId).commit()
        assertEquals(TerminalPalettes(), Settings(prefs).terminalPalettes)

        val twoSlotLegacyName = """{"light":{"active":{"name":"Remote default","colors":[]}},"dark":{"active":${Json.encodeToString(harbor)},"previous":{"name":"Remote default","colors":[]}},"custom":[]}"""
        prefs.edit().putString(key, twoSlotLegacyName).commit()
        val twoSlot = Settings(prefs).terminalPalettes
        assertEquals(remote, twoSlot.light.active)
        assertEquals(harbor, twoSlot.dark.active)
        assertEquals(remote, twoSlot.dark.previous)
    }

    @Test fun roundTripWritesBothSlotsAndCustomWithoutTopLevelActiveOrPrevious() {
        val prefs = FakePrefs()
        val customDark = TerminalPalette("Night", harbor.colors)
        val customLight = TerminalPalette("Day", paper.colors)
        val stored = TerminalPalettes(
            light = TerminalPaletteSlot(active = customLight, previous = linen),
            dark = TerminalPaletteSlot(active = customDark, previous = remote),
            custom = listOf(customDark, customLight),
        )
        assertTrue(stored.write(prefs))
        val raw = prefs.getString(key, null)!!
        val root = Json.parseToJsonElement(raw).jsonObject
        assertTrue("light" in root)
        assertTrue("dark" in root)
        assertTrue("custom" in root)
        assertFalse("active" in root)
        assertFalse("previous" in root)
        prefs.crash()
        assertEquals(stored, TerminalPalettes.read(prefs))

        // Writing after migrating legacy JSON clears top-level active/previous on disk.
        val legacy = """{"active":${Json.encodeToString(harbor)},"previous":${Json.encodeToString(ember)},"custom":[]}"""
        prefs.edit().putString(key, legacy).commit()
        val s = Settings(prefs)
        assertTrue(s.applyTerminalPalette(PaletteSlot.Light, linen))
        val rewritten = Json.parseToJsonElement(prefs.getString(key, null)!!).jsonObject
        assertFalse("active" in rewritten)
        assertFalse("previous" in rewritten)
        assertEquals(TerminalPaletteSlot(linen, paper), TerminalPalettes.read(prefs).light)
        assertEquals(TerminalPaletteSlot(harbor, ember), TerminalPalettes.read(prefs).dark)
    }

    @Test fun familyCheckRefusesWrongFamilyAndAllowsServerColorsInBothSlots() {
        val customDark = TerminalPalette("Night", harbor.colors)
        val customLight = TerminalPalette("Day", paper.colors)
        val base = TerminalPalettes(custom = listOf(customDark, customLight))

        // Wrong-family presets and customs are refused.
        assertNull(base.applying(PaletteSlot.Light, harbor))
        assertNull(base.applying(PaletteSlot.Light, eclipse))
        assertNull(base.applying(PaletteSlot.Light, customDark))
        assertNull(base.applying(PaletteSlot.Dark, paper))
        assertNull(base.applying(PaletteSlot.Dark, linen))
        assertNull(base.applying(PaletteSlot.Dark, customLight))

        // Matching-family presets and customs are accepted; Server colors is accepted in both.
        val withLight = base.applying(PaletteSlot.Light, paper)!!
        assertEquals(paper, withLight.light.active)
        assertEquals(remote, withLight.light.previous)
        assertEquals(remote, withLight.dark.active)

        val withBoth = withLight.applying(PaletteSlot.Dark, harbor)!!
        assertEquals(paper, withBoth.light.active)
        assertEquals(harbor, withBoth.dark.active)
        assertEquals(remote, withBoth.dark.previous)

        val lightBackToRemote = withBoth.applying(PaletteSlot.Light, remote)!!
        assertEquals(remote, lightBackToRemote.light.active)
        assertEquals(paper, lightBackToRemote.light.previous)
        assertEquals(harbor, lightBackToRemote.dark.active)

        val bothBackToRemote = lightBackToRemote.applying(PaletteSlot.Dark, remote)!!
        assertEquals(remote, bothBackToRemote.dark.active)
        assertEquals(harbor, bothBackToRemote.dark.previous)

        // Wrong-family entries in stored two-slot JSON are rejected on read.
        val prefs = FakePrefs()
        val corrupted = """{"light":{"active":${Json.encodeToString(harbor)},"previous":${Json.encodeToString(ember)}},"dark":{"active":${Json.encodeToString(paper)},"previous":${Json.encodeToString(linen)}},"custom":[]}"""
        prefs.edit().putString(key, corrupted).commit()
        val cleaned = TerminalPalettes.read(prefs)
        assertEquals(TerminalPaletteSlot(remote, null), cleaned.light)
        assertEquals(TerminalPaletteSlot(remote, null), cleaned.dark)
    }

    @Test fun perSlotUndoDoesNotTouchTheOtherSlot() {
        val prefs = FakePrefs()
        val s = Settings(prefs)
        assertTrue(s.applyTerminalPalette(PaletteSlot.Light, linen))
        assertTrue(s.applyTerminalPalette(PaletteSlot.Light, paper))
        assertTrue(s.applyTerminalPalette(PaletteSlot.Dark, harbor))
        assertTrue(s.applyTerminalPalette(PaletteSlot.Dark, ember))

        assertTrue(s.undoTerminalPalette(PaletteSlot.Light))
        prefs.crash()
        val afterLightUndo = Settings(prefs).terminalPalettes
        assertEquals(TerminalPaletteSlot(linen, null), afterLightUndo.light)
        assertEquals(TerminalPaletteSlot(ember, harbor), afterLightUndo.dark)

        assertFalse(s.undoTerminalPalette(PaletteSlot.Light))
        assertEquals(TerminalPaletteSlot(ember, harbor), s.terminalPalettes.dark)

        assertTrue(s.undoTerminalPalette(PaletteSlot.Dark))
        prefs.crash()
        val afterDarkUndo = Settings(prefs).terminalPalettes
        assertEquals(TerminalPaletteSlot(linen, null), afterDarkUndo.light)
        assertEquals(TerminalPaletteSlot(harbor, null), afterDarkUndo.dark)
    }

    @Test fun customLookFlippingFamilySavesWithoutMovingSlotsAndStopsBeingValidForOldSlot() {
        val prefs = FakePrefs()
        val s = Settings(prefs)
        val darkLook = TerminalPalette("Shift", harbor.colors)
        assertTrue(s.saveTerminalPalette(darkLook))
        assertTrue(s.applyTerminalPalette(PaletteSlot.Dark, darkLook))

        // Flip the saved custom look to light colors in place: saving succeeds, dark keeps its old snapshot,
        // light is not auto-changed, and applying the flipped look to Dark is now refused.
        val flippedToLight = TerminalPalette("Shift", paper.colors)
        assertTrue(flippedToLight.isLight)
        assertTrue(s.saveTerminalPalette(flippedToLight, darkLook))
        prefs.crash()
        val reloaded = Settings(prefs)
        assertEquals(listOf(flippedToLight), reloaded.terminalPalettes.custom)
        assertEquals(darkLook, reloaded.terminalPalettes.dark.active)
        assertEquals(remote, reloaded.terminalPalettes.light.active)
        assertFalse(reloaded.applyTerminalPalette(PaletteSlot.Dark, flippedToLight))
        assertTrue(reloaded.applyTerminalPalette(PaletteSlot.Light, flippedToLight))
        assertEquals(flippedToLight, reloaded.terminalPalettes.light.active)
        assertEquals(darkLook, reloaded.terminalPalettes.dark.active)
    }

    @Test fun originalsHaveDistinctNamesAndReadableForegroundCursorSelectionAndAnsi() {
        assertEquals(8, terminalPresets.map { it.name.lowercase() }.distinct().size)
        assertEquals(8, terminalPresets.map { it.id }.distinct().size)
        assertTrue(terminalPresets.all { it.id != null })
        assertEquals(setOf("Linen", "Glacier", "Petal", "Paper"), terminalPresets.filter { it.isLight }.map { it.name }.toSet())
        assertFalse(PaletteSlot.Dark.representative.isLight)
        assertTrue(PaletteSlot.Light.representative.isLight)
        assertEquals("eclipse", PaletteSlot.Dark.representative.id)
        assertEquals("paper", PaletteSlot.Light.representative.id)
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
        assertEquals(remote, s.terminalPalettes.dark.active)
        assertTrue(s.applyTerminalPalette(PaletteSlot.Dark, first))
        assertTrue(s.saveTerminalPalette(edited, first))
        prefs.crash()
        val reloaded = Settings(prefs)
        assertEquals(listOf(edited), reloaded.terminalPalettes.custom)
        assertEquals(first, reloaded.terminalPalettes.dark.active)
        assertFalse(reloaded.saveTerminalPalette(first, first)) // stale editor
        assertTrue(reloaded.applyTerminalPalette(PaletteSlot.Dark, edited))
        assertFalse(reloaded.applyTerminalPalette(PaletteSlot.Dark, edited))
        prefs.crash()
        assertTrue(Settings(prefs).undoTerminalPalette(PaletteSlot.Dark))
        val restored = Settings(prefs)
        assertEquals(first, restored.terminalPalettes.dark.active)
        assertEquals(listOf(edited), restored.terminalPalettes.custom)
        assertTrue(restored.applyTerminalPalette(PaletteSlot.Dark, remote))
        assertEquals(remote, Settings(prefs).terminalPalettes.dark.active)
    }

    @Test fun savingAndEditingKeepEverySavedPaletteAndRejectRenamesOntoAnother() {
        val s = Settings(FakePrefs())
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
        val prefs = FakePrefs()
        val store = TerminalPalettes(
            light = TerminalPaletteSlot(
                active = TerminalPalette("Paper", paper.colors),
                previous = TerminalPalette("Ghost", listOf(1, 2)),
            ),
            dark = TerminalPaletteSlot(
                active = TerminalPalette("Harbor", harbor.colors),
                previous = TerminalPalette("Ghost", listOf(1, 2)),
            ),
            custom = listOf(
                TerminalPalette("Harbor", listOf(1)),
                TerminalPalette("a", harbor.colors),
                TerminalPalette("A", ember.colors),
                TerminalPalette("b", paper.colors),
            ),
        )
        prefs.edit().putString(key, Json.encodeToString(TerminalPalettes.serializer(), store)).commit()
        val read = Settings(prefs).terminalPalettes
        assertEquals(paper, read.light.active)
        assertNull(read.light.previous)
        assertEquals(harbor, read.dark.active)
        assertNull(read.dark.previous)
        assertEquals(listOf(TerminalPalette("a", harbor.colors), TerminalPalette("b", paper.colors)), read.custom)

        val prevDark = TerminalPalette("KeptDark", harbor.colors)
        val prevLight = TerminalPalette("KeptLight", linen.colors)
        prefs.edit().putString(
            key,
            Json.encodeToString(
                TerminalPalettes.serializer(),
                TerminalPalettes(
                    light = TerminalPaletteSlot(paper, prevLight),
                    dark = TerminalPaletteSlot(harbor, prevDark),
                ),
            ),
        ).commit()
        val withPrev = Settings(prefs).terminalPalettes
        assertEquals(prevLight, withPrev.light.previous)
        assertEquals(prevDark, withPrev.dark.previous)

        val payload = """{"light":{"active":{"name":"Paper","colors":${Json.encodeToString(paper.colors)},"future":1}},"dark":{"active":{"name":"Harbor","colors":${Json.encodeToString(harbor.colors)},"future":2}},"custom":[],"unknown":true}"""
        prefs.edit().putString(key, payload).commit()
        val withUnknown = Settings(prefs).terminalPalettes
        assertEquals(paper, withUnknown.light.active)
        assertEquals(harbor, withUnknown.dark.active)
    }

    @Test fun storedBuiltInSnapshotsAndSavedCustomsSurvivePresetRetunesAndNameCollisions() {
        val prefs = FakePrefs()
        val retunedHarbor = harbor.copy(colors = ember.colors)
        val previous = harbor.copy(colors = orchard.colors)
        val custom = TerminalPalette("Harbor", ember.colors)
        val stored = TerminalPalettes(
            dark = TerminalPaletteSlot(retunedHarbor, previous),
            custom = listOf(custom),
        )
        prefs.edit().putString(key, Json.encodeToString(TerminalPalettes.serializer(), stored)).commit()
        val s = Settings(prefs)
        assertEquals(retunedHarbor, s.terminalPalettes.dark.active)
        assertEquals(previous, s.terminalPalettes.dark.previous)
        assertEquals(listOf(custom), s.terminalPalettes.custom)
        val recolored = TerminalPalette("Harbor", orchard.colors)
        assertTrue(s.saveTerminalPalette(recolored, custom))
        assertEquals(listOf(recolored), s.terminalPalettes.custom)
        assertTrue(s.applyTerminalPalette(PaletteSlot.Dark, harbor))
        prefs.crash()
        val reloaded = Settings(prefs)
        assertEquals(harbor, reloaded.terminalPalettes.dark.active)
        assertEquals(retunedHarbor, reloaded.terminalPalettes.dark.previous)
        assertEquals(listOf(recolored), reloaded.terminalPalettes.custom)
        assertTrue(reloaded.undoTerminalPalette(PaletteSlot.Dark))
        assertEquals(retunedHarbor, Settings(prefs).terminalPalettes.dark.active)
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
            assertFalse(s.applyTerminalPalette(PaletteSlot.Dark, broken))
            assertFalse(s.applyTerminalPalette(PaletteSlot.Light, broken))
        }
        assertEquals(remote, s.terminalPalettes.dark.active)
        assertEquals(remote, s.terminalPalettes.light.active)
    }

    @Test fun renameSaveInPlaceDeleteAndRestoreUpdateBothSlotsAndRespectCommitFailures() {
        val prefs = FakePrefs()
        val s = Settings(prefs)
        val darkA = TerminalPalette("A", harbor.colors)
        val lightB = TerminalPalette("B", paper.colors)
        assertTrue(s.saveTerminalPalette(darkA))
        assertTrue(s.saveTerminalPalette(lightB))
        assertTrue(s.applyTerminalPalette(PaletteSlot.Dark, darkA))
        assertTrue(s.applyTerminalPalette(PaletteSlot.Light, lightB))
        assertTrue(s.renameTerminalPalette(darkA, "A′"))
        assertTrue(s.renameTerminalPalette(lightB, "B′"))
        prefs.crash()
        val renamed = Settings(prefs).terminalPalettes
        assertEquals(listOf("A′", "B′"), renamed.custom.map { it.name })
        assertEquals("A′", renamed.dark.active.name)
        assertEquals(darkA.colors, renamed.dark.active.colors)
        assertEquals("B′", renamed.light.active.name)
        assertEquals(lightB.colors, renamed.light.active.colors)
        assertNull(renamed.renaming(renamed.custom[0], "b′"))

        val deleted = renamed.deleting(renamed.custom[0])!!
        assertEquals(listOf("B′"), deleted.custom.map { it.name })
        assertEquals("A′", deleted.dark.active.name)
        assertEquals("B′", deleted.light.active.name)
        assertNull(deleted.deleting(TerminalPalette("Missing", harbor.colors)))
        val restored = deleted.restoring(renamed.custom[0], 0)!!
        assertEquals(listOf("A′", "B′"), restored.custom.map { it.name })
        val withNew = deleted.saving(TerminalPalette("A′", harbor.colors), null)!!
        assertNull(withNew.restoring(renamed.custom[0], 0))
        assertTrue(s.deleteTerminalPalette(renamed.custom[0]))
        prefs.crash()
        assertEquals(listOf("B′"), Settings(prefs).terminalPalettes.custom.map { it.name })
        assertTrue(s.restoreTerminalPalette(renamed.custom[0], 0))
        prefs.crash()
        assertEquals(listOf("A′", "B′"), Settings(prefs).terminalPalettes.custom.map { it.name })

        val failing = FakePrefs()
        val t = Settings(failing)
        assertTrue(t.saveTerminalPalette(darkA))
        val before = failing.all
        failing.commitsFail = true
        assertFalse(t.renameTerminalPalette(t.terminalPalettes.custom.single(), "Renamed"))
        assertFalse(t.deleteTerminalPalette(t.terminalPalettes.custom.single()))
        assertEquals(before, failing.all)
        assertEquals("A", t.terminalPalettes.custom.single().name)

        // Snapshots of the same custom look across both slots (active and previous) follow rename and case-only save-in-place.
        val u = Settings(FakePrefs())
        val sharedDark = TerminalPalette("Mood", harbor.colors)
        val sharedLight = TerminalPalette("Mood", paper.colors)
        assertTrue(u.saveTerminalPalette(sharedDark))
        assertTrue(u.applyTerminalPalette(PaletteSlot.Dark, sharedDark))
        assertTrue(u.applyTerminalPalette(PaletteSlot.Dark, ember))
        // Edit "Mood" to light colors in place, then apply it to Light as active and move it to previous as well.
        assertTrue(u.saveTerminalPalette(sharedLight, sharedDark))
        assertTrue(u.applyTerminalPalette(PaletteSlot.Light, sharedLight))
        assertTrue(u.renameTerminalPalette(sharedLight, "Vibe"))
        assertEquals("Vibe", u.terminalPalettes.dark.previous?.name)
        assertEquals(harbor.colors, u.terminalPalettes.dark.previous?.colors)
        assertEquals("Vibe", u.terminalPalettes.light.active.name)
        assertEquals(paper.colors, u.terminalPalettes.light.active.colors)
        // Case-only save-in-place updates both slots' snapshots too without altering snapshot colors.
        assertTrue(u.saveTerminalPalette(TerminalPalette("vibe", linen.colors), u.terminalPalettes.custom.single()))
        assertEquals("vibe", u.terminalPalettes.dark.previous?.name)
        assertEquals(harbor.colors, u.terminalPalettes.dark.previous?.colors)
        assertEquals("vibe", u.terminalPalettes.light.active.name)
        assertEquals(paper.colors, u.terminalPalettes.light.active.colors)
    }

    @Test fun malformedStorageAndFailedWritesDoNotMutateOtherPreferencesOrActivateADraft() {
        val prefs = FakePrefs()
        for (bad in listOf("not json", """{"active":{"name":"Bad","colors":[1,2]}}""")) {
            prefs.edit().putString(key, bad).commit()
            assertEquals(TerminalPalettes(), Settings(prefs).terminalPalettes)
            assertEquals(bad, prefs.getString(key, null))
        }
        prefs.edit().putInt(key, 3).commit()
        assertEquals(TerminalPalettes(), Settings(prefs).terminalPalettes)
        prefs.edit().remove(key).commit()
        val s = Settings(prefs)
        assertTrue(s.applyTerminalPalette(PaletteSlot.Dark, harbor))
        val old = prefs.all
        prefs.commitsFail = true
        assertFalse(s.undoTerminalPalette(PaletteSlot.Dark))
        assertFalse(s.applyTerminalPalette(PaletteSlot.Dark, remote))
        assertFalse(s.applyTerminalPalette(PaletteSlot.Light, paper))
        assertFalse(s.saveTerminalPalette(harbor.copy(name = "Unsaved")))
        assertEquals(harbor, s.terminalPalettes.dark.active)
        assertEquals(remote, s.terminalPalettes.light.active)
        assertEquals(old, prefs.all)
        prefs.commitsFail = false
        prefs.edit().putBoolean("other", true).commit()
        prefs.crash()
        assertEquals(s.terminalPalettes, Settings(prefs).terminalPalettes)
    }

    @Test fun wrongTypeStoredValueIsReplacedByTheNextWriteAndRolledBackOnFailure() {
        val prefs = FakePrefs()
        prefs.edit().putInt(key, 7).commit()
        assertEquals(TerminalPalettes(), Settings(prefs).terminalPalettes)
        val s = Settings(prefs)
        assertTrue(s.applyTerminalPalette(PaletteSlot.Dark, harbor))
        assertTrue(prefs.getString(key, null)!!.contains("Harbor"))
        prefs.crash()
        assertEquals(harbor, Settings(prefs).terminalPalettes.dark.active)

        val failing = FakePrefs()
        failing.edit().putInt(key, 7).commit()
        val t = Settings(failing)
        val old = failing.all
        failing.commitsFail = true
        assertFalse(t.applyTerminalPalette(PaletteSlot.Dark, harbor))
        assertEquals(remote, t.terminalPalettes.dark.active)
        assertEquals(old, failing.all)
    }
}
