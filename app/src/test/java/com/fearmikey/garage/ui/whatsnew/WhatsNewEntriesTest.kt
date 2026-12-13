package com.fearmikey.garage.ui.whatsnew

import com.fearmikey.garage.BuildConfig
import com.fearmikey.garage.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Release guard plus resource checks: the running version has an entry (or is listed as silent),
 * every entry is well formed, and each of its strings exists, translated, in every locale
 * (the base values folder plus all values-xx folders that hold strings).
 */
class WhatsNewEntriesTest {

    private val resDir = listOf(File("src/main/res"), File("app/src/main/res")).first { it.isDirectory }
    private val kotlinFile = listOf(
        File("src/main/java/com/fearmikey/garage/ui/whatsnew/WhatsNew.kt"),
        File("app/src/main/java/com/fearmikey/garage/ui/whatsnew/WhatsNew.kt"),
    ).first { it.isFile }

    /** R.string id -> resource name. */
    private val stringNames: Map<Int, String> =
        R.string::class.java.fields.associate { it.getInt(null) to it.name }

    private val localeDirs: List<File> by lazy {
        resDir.listFiles()!!
            .filter { it.isDirectory && it.name.startsWith("values") && File(it, "strings.xml").exists() }
            .sortedBy { it.name }
    }

    /** Locale folder -> (name -> text) for strings_whatsnew.xml. */
    private val localeStrings: Map<String, Map<String, String>> by lazy {
        localeDirs.associate { dir ->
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

    /**
     * The release guard: a build can't ship without "What's new" for its version. Fix it with
     * scripts/whatsnew_from_changelog.py <version> (or --silent); see AGENTS.md, RELEASE WORKFLOW.
     */
    @Test
    fun runningVersion_hasAnEntryOrIsSilent() {
        val version = BuildConfig.VERSION_NAME
        assertTrue(
            "No What's new entry for versionName $version and it isn't in WhatsNew.silent. " +
                "Run scripts/whatsnew_from_changelog.py $version (or add --silent for a release without a popup).",
            WhatsNew.entryFor(version) != null || WhatsNew.isSilent(version),
        )
    }

    @Test
    fun silentVersions_areValidAndHaveNoEntry() {
        WhatsNew.silent.forEach { version ->
            assertTrue("bad silent versionName $version", Regex("""\d+\.\d+\.\d+""").matches(version))
            assertTrue("$version is silent but also has an entry", WhatsNew.entryFor(version) == null)
        }
    }

    @Test
    fun entries_areWellFormed_andNewestFirst() {
        val versions = WhatsNew.entries.map { it.versionName }
        assertEquals("duplicate versionName", versions.size, versions.toSet().size)
        WhatsNew.entries.forEach { entry ->
            assertTrue("bad versionName ${entry.versionName}", Regex("""\d+\.\d+\.\d+""").matches(entry.versionName))
            assertTrue("${entry.versionName}: 1-6 items", entry.items.size in 1..6)
            assertEquals(
                "https://github.com/fearmikey/Vectura-Garage/releases/tag/v${entry.versionName}",
                entry.releaseNotesUrl,
            )
        }
        versions.zipWithNext().forEach { (newer, older) ->
            assertTrue("entries must be newest first: $newer before $older", WhatsNew.compareVersions(newer, older)!! > 0)
        }
    }

    /** scripts/whatsnew_from_changelog.py finds entries by these markers. */
    @Test
    fun everyEntry_hasScriptMarkers() {
        val source = kotlinFile.readText()
        val marked = Regex("""^\s*// whatsnew:begin (\S+)$""", RegexOption.MULTILINE).findAll(source).map { it.groupValues[1] }.toList()
        assertEquals(WhatsNew.entries.map { it.versionName }, marked)
        marked.forEach { assertTrue("$it has no end marker", source.contains("// whatsnew:end $it\n")) }
        assertTrue(source.contains("// whatsnew:silent"))
    }

    @Test
    fun everyEntryString_resolvesInEveryLocale() {
        assertEquals("expected 13 locales", 13, localeStrings.size)
        val shared = listOf(
            R.string.whats_new_title,
            R.string.whats_new_title_multi,
            R.string.whats_new_version_header,
            R.string.whats_new_earlier_versions,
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

    /** whatsnew_from_changelog.py writes "TODO(translate) <English>" placeholders for the release agent. */
    @Test
    fun noUntranslatedPlaceholders() {
        localeDirs.forEach { dir ->
            val text = File(dir, "strings_whatsnew.xml").readText()
            assertFalse(
                "${dir.name}/strings_whatsnew.xml still has TODO placeholders: translate them " +
                    "and remove the TODO(translate) prefixes and the TODO(whatsnew) comment",
                text.contains("TODO"),
            )
        }
    }

    @Test
    fun locales_haveTheSameKeys_andPlaceholders() {
        val base = localeStrings.getValue("values").keys
        localeStrings.forEach { (locale, strings) ->
            assertEquals("$locale keys differ from values/", base, strings.keys)
            assertTrue("$locale title lacks %1\$s", strings.getValue("whats_new_title").contains("%1\$s"))
            assertTrue("$locale header lacks %1\$s", strings.getValue("whats_new_version_header").contains("%1\$s"))
            val earlier = strings.getValue("whats_new_earlier_versions")
            assertTrue("$locale earlier-versions text lacks %1\$s/%2\$s", earlier.contains("%1\$s") && earlier.contains("%2\$s"))
        }
    }
}
