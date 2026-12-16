package io.github.yhzion.velo.ui.theme

import io.github.yhzion.velo.findLicense
import io.github.yhzion.velo.noticeSection
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import io.github.yhzion.velo.R
import io.github.yhzion.velo.ui.icon.programIcon
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The catalog's offline credits and the separate Tailscale sign-in artwork. */
class BrandIconsTest {
    @Test fun classicTilesAndTheTailscaleLoginVectorKeepTheirCredits() {
        val old = File("src/main/res/drawable").listFiles()!!.filter { file ->
            listOf("ic_brand_", "ic_agent_", "ic_mark_").any { file.name.startsWith(it) }
        }
        assertEquals(25, old.size)
        val xml = old.single { it.name == "ic_brand_tailscale.xml" }.readText()
        assertTrue("android:viewportWidth=\"24\"" in xml && "android:viewportHeight=\"24\"" in xml)
        assertEquals(1, Regex("<path\\b").findAll(xml).count())
        assertTrue(Regex("android:pathData=\"[Mm][^\"]{20,}\"").containsMatchIn(xml))
        val section = checkNotNull(noticeSection(notice(), "Program logos"))
        for (s in listOf("login card", "Settings", "Tailscale", "Simple Icons 16.38.1", "CC0 1.0", "trademarks", "no endorsement")) {
            assertTrue(s, s in section)
        }
        assertTrue("ic_agent_omp.xml" in section && "ic_mark_pi.xml" in section && "CC BY 3.0" in section)
    }

    @Test fun originalProgramsKeepTheirTilesAndNewProgramsUseTheCatalog() {
        val originals = mapOf(
            "claude" to R.drawable.ic_brand_claude,
            "antigravity" to R.drawable.ic_agent_antigravity,
            "codex" to R.drawable.ic_agent_openai,
            "omp" to R.drawable.ic_agent_omp,
            "pi" to R.drawable.ic_mark_pi,
            "gemini" to R.drawable.ic_brand_googlegemini,
            "opencode" to R.drawable.ic_brand_opencode,
            "copilot" to R.drawable.ic_mark_copilot,
            "cursor" to R.drawable.ic_brand_cursor,
            "kiro" to R.drawable.ic_mark_kiro,
            "amp" to R.drawable.ic_mark_amp,
            "kimi" to R.drawable.ic_brand_kimi,
            "bash" to R.drawable.ic_mark_bash,
            "vim" to R.drawable.ic_brand_vim,
            "node" to R.drawable.ic_brand_nodedotjs,
            "github" to R.drawable.ic_brand_github,
            "fish" to R.drawable.ic_mark_fish,
            "bun" to R.drawable.ic_brand_bun,
            "pnpm" to R.drawable.ic_brand_pnpm,
            "neovim" to R.drawable.ic_glyph_neovim,
            "docker" to R.drawable.ic_brand_docker,
            "zsh" to R.drawable.ic_brand_zsh,
            "htop" to R.drawable.ic_brand_htop,
            "python" to R.drawable.ic_brand_python,
            "git" to R.drawable.ic_brand_git,
            "azure" to R.drawable.ic_drawn_azure,
            "heroku" to R.drawable.ic_drawn_heroku,
            "terminal" to R.drawable.ic_drawn_terminal,
        )
        for ((key, drawable) in originals) {
            assertEquals(key, drawable, classicIcon(programIcon(key).glyphID)?.logo)
        }
        assertEquals(R.drawable.ic_drawn_terminal, classicIcon(programIcon(null).glyphID)?.logo)
        for (key in listOf("btop", "jupyter", "browser", "cua")) {
            assertNull(key, classicIcon(programIcon(key).glyphID))
        }
    }

    @Test fun everyShippedDrawableHasAnAppReference() {
        val tree = File("src/main")
        val drawables = File(tree, "res").listFiles()!!.filter { it.name.startsWith("drawable") }
            .flatMap { it.listFiles()!!.toList() }.filter { it.isFile }.map { it.nameWithoutExtension.removeSuffix(".9") }.toSet()
        val ref = Regex("""(?:R\.drawable\.|@drawable/)([a-z0-9_]+)""")
        val used = tree.walkTopDown().filter { it.isFile && it.extension in setOf("kt", "java", "xml") }
            .flatMap { file -> ref.findAll(file.readText()).map { it.groupValues[1] } }.toSet()
        assertTrue(drawables.isNotEmpty())
        assertEquals(emptySet<String>(), drawables - used)
    }

    @Test fun allPublisherEditionsAppearInTheOfflineCreditForThatProduct() {
        val file = File("../tools/rex-icons/shapes.json")
        val shapes = Json.parseToJsonElement(file.readText()).jsonObject.getValue("shapes").jsonObject
        val published = shapes.mapValues { it.value.jsonObject }.filterValues {
            it["review"]?.jsonPrimitive?.content == "verified" && "artworkUrl" in it
        }
        val all = notice()
        val parts = checkNotNull(findLicense("simple-icons")).parts
        assertEquals(published.keys, parts.map { it.id.substringAfter(':') }.toSet())
        for ((key, item) in published) {
            val section = checkNotNull(noticeSection(all, "Program logos/$key")) { key }
            val terms = item.getValue("conditions").jsonPrimitive.content
            assertEquals(key, terms, noticeSection(all, "Program logos/$key/guidance"))
            assertFalse(key, terms in section)
            for (field in listOf("title", "author", "license", "changes", "programUrl", "artworkUrl", "licenseUrl", "termsUrl")) {
                item[field]?.let { assertTrue("$key $field", it.jsonPrimitive.content in section) }
            }
            for (field in listOf("onDark", "mono", "monoOnLight", "monoOnDark")) {
                val variant = item[field]?.jsonObject ?: continue
                assertTrue("$key $field", variant.getValue("artworkUrl").jsonPrimitive.content in section)
            }
            for (line in item.getValue("notices").jsonArray) {
                assertTrue("$key notice", line.jsonPrimitive.content in section)
            }
        }
        for (key in listOf("git", "neovim")) {
            val credit = checkNotNull(noticeSection(all, "Program logos/$key"))
            assertTrue("By Jason Long" in credit && "CC-BY-3.0" in credit)
            assertTrue("Android vector" in credit)
        }
    }

    private fun notice() = File("../NOTICE").readText()
}
