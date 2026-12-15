package io.github.yhzion.velo.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The palette matches every typed word in any order, ignoring case, and lists rows that hold the query as typed first. */
class PaletteQueryTest {
    @Test fun aBlankQueryMatchesEveryLabelAndKeepsTheirOrder() {
        for (query in listOf("", "   ", " \t\n ")) {
            val search = PaletteQuery(query)
            assertTrue(search.isBlank)
            assertTrue(search.matches("New Tab"))
            assertEquals(listOf("b", "a"), search.filterRanked(listOf("b", "a")) { it })
        }
    }

    @Test fun everyWordMustAppearInAnyOrderIgnoringCase() {
        val search = PaletteQuery("tab NEW")
        assertEquals(listOf("tab", "NEW"), search.words)
        assertTrue(search.matches("New Tab"))
        assertTrue(search.matches("New Floating Tab"))
        assertFalse(search.matches("New Session"))
        assertFalse(search.matches("Close Tab"))
    }

    @Test fun wordsAreSplitOnAnyRunOfWhitespace() {
        val search = PaletteQuery("  zsh \t  mac ")
        assertEquals(listOf("zsh", "mac"), search.words)
        assertTrue(search.matches("Go to Tab: zsh · mac"))
        assertFalse(search.matches("Go to Tab: zsh · workstation"))
    }

    @Test fun oneWordStillMatchesAnywhereInsideALabel() {
        val search = PaletteQuery("loy")
        assertTrue(search.matches("Go to Tab: deploy-prod · mac"))
        assertFalse(search.isBlank)
    }

    @Test fun labelsThatHoldTheQueryAsTypedComeFirstEachGroupInItsOwnOrder() {
        val labels = listOf(
            "Go to Tab: tab-new · mac",
            "New Tab",
            "Close Tab",
            "Go to Tab: new tab notes · pi",
            "New Floating Tab",
        )
        assertEquals(
            listOf("New Tab", "Go to Tab: new tab notes · pi", "Go to Tab: tab-new · mac", "New Floating Tab"),
            PaletteQuery("new tab").filterRanked(labels) { it },
        )
    }

    @Test fun aQueryOfOneWordKeepsTheListedOrder() {
        val labels = listOf("Split Right", "Close Tab", "New Tab", "Settings…")
        assertEquals(listOf("Close Tab", "New Tab"), PaletteQuery("tab").filterRanked(labels) { it })
    }

    @Test fun theCapIsFilledWithRowsHeldAsTypedBeforeRowsInAnotherOrder() {
        val matches = PaletteCappedMatches<String>(PaletteQuery("deploy prod"), limit = 2)
        assertFalse(matches.add("prod-deploy", "prod-deploy"))
        assertFalse(matches.add("prod deploy", "prod deploy"))
        assertFalse(matches.add("staging", "staging"))
        assertFalse(matches.add("deploy prod a", "deploy prod a"))
        assertEquals(listOf("deploy prod a", "prod-deploy"), matches.toList())
        // Two as-typed rows fill the cap: the walk can stop.
        assertTrue(matches.add("deploy prod b", "deploy prod b"))
        assertEquals(listOf("deploy prod a", "deploy prod b"), matches.toList())
        // More as-typed rows than the cap keep the first ones.
        matches.add("deploy prod c", "deploy prod c")
        assertEquals(listOf("deploy prod a", "deploy prod b"), matches.toList())
    }
}
