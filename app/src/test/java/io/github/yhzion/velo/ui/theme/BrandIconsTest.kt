package io.github.yhzion.velo.ui.theme

import io.github.yhzion.velo.findLicense
import io.github.yhzion.velo.noticeSection
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The catalog's offline credits and the separate Tailscale sign-in artwork. */
class BrandIconsTest {
    @Test fun onlyTheTailscaleLoginVectorRemainsFromTheOldBrandSet() {
        val old = File("src/main/res/drawable").listFiles()!!.filter { file ->
            listOf("ic_brand_", "ic_agent_", "ic_mark_").any { file.name.startsWith(it) }
        }
        assertEquals(listOf("ic_brand_tailscale.xml"), old.map { it.name })
        val xml = old.single().readText()
        assertTrue("android:viewportWidth=\"24\"" in xml && "android:viewportHeight=\"24\"" in xml)
        assertEquals(1, Regex("<path\\b").findAll(xml).count())
        assertTrue(Regex("android:pathData=\"[Mm][^\"]{20,}\"").containsMatchIn(xml))
        val section = checkNotNull(noticeSection(notice(), "Program logos"))
        for (s in listOf("login card", "Settings", "Tailscale", "Simple Icons 16.38.1", "CC0 1.0", "trademarks", "no endorsement")) {
            assertTrue(s, s in section)
        }
        assertFalse("ic_agent_" in section || "ic_mark_" in section || "ic_brand_*" in section)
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
