package com.fearmikey.garage.ui.whatsnew

import com.fearmikey.garage.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Every curated entry is well formed and each of its strings exists, non-blank, in every locale
 * (the base values folder plus all values-xx folders that hold strings).
 */
class WhatsNewEntriesTest {

    private val resDir = listOf(File("src/main/res"), File("app/src/main/res")).first { it.isDirectory }

    /** R.string id -> resource name. */
    private val stringNames: Map<Int, String> =
        R.string::class.java.fields.associate { it.getInt(null) to it.name }

    /** Locale folder -> (name -> text) for strings_whatsnew.xml. */
    private val localeStrings: Map<String, Map<String, String>> by lazy {
        resDir.listFiles()!!
            .filter { it.isDirectory && it.name.startsWith("values") && File(it, "strings.xml").exists() }
            .associate { dir ->
                val file = File(dir, "strings_whatsnew.xml")
                assertTrue("${dir.name} has no strings_whatsnew.xml", file.exists())
                val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
                val nodes = doc.getElementsByTagName("string")
                dir.name to (0 until nodes.length).associate { i ->
                    val node = nodes.item(i)
                    node.attributes.getNamedItem("name").nodeValue to node.textContent
                }
            }
    }

    @Test
    fun entries_areWellFormed() {
        val versions = WhatsNew.entries.map { it.versionName }
        assertEquals("duplicate versionName", versions.size, versions.toSet().size)
        WhatsNew.entries.forEach { entry ->
            assertTrue("bad versionName ${entry.versionName}", Regex("""\d+\.\d+\.\d+""").matches(entry.versionName))
            assertTrue("${entry.versionName}: 3-6 items", entry.items.size in 3..6)
            assertEquals(
                "https://github.com/fearmikey/Vectura-Garage/releases/tag/v${entry.versionName}",
                entry.releaseNotesUrl,
            )
        }
    }

    @Test
    fun release160_hasAnEntry() {
        assertNotNull(WhatsNew.entryFor("1.6.0"))
    }

    @Test
    fun everyEntryString_resolvesInEveryLocale() {
        assertEquals("expected 13 locales", 13, localeStrings.size)
        val shared = listOf(
            R.string.whats_new_title,
            R.string.whats_new_got_it,
            R.string.whats_new_see_all,
            R.string.whats_new_settings_summary,
        )
        val ids = shared + WhatsNew.entries.flatMap { e -> e.items.flatMap { listOf(it.title, it.description) } }
        ids.forEach { id ->
            val name = stringNames[id] ?: error("id $id is not an R.string")
            localeStrings.forEach { (locale, strings) ->
                val text = strings[name]
                assertNotNull("$locale is missing $name", text)
                assertTrue("$locale has a blank $name", text!!.isNotBlank())
            }
        }
    }

    @Test
    fun locales_haveTheSameKeys() {
        val base = localeStrings.getValue("values").keys
        localeStrings.forEach { (locale, strings) ->
            assertEquals("$locale keys differ from values/", base, strings.keys)
        }
        // The title takes the version name.
        localeStrings.forEach { (locale, strings) ->
            assertTrue("$locale title lacks %1\$s", strings.getValue("whats_new_title").contains("%1\$s"))
        }
    }
}
