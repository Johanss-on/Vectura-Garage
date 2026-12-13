"""Tests for scripts/whatsnew_from_changelog.py and scripts/check-whatsnew.sh.

Run: python3 -m unittest discover -s scripts/tests   (also run by WhatsNewScriptTest in the JVM tests)
"""
import io
import os
import shutil
import subprocess
import sys
import tempfile
import unittest

SCRIPTS = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
REPO = os.path.dirname(SCRIPTS)
sys.path.insert(0, SCRIPTS)

import whatsnew_from_changelog as wn  # noqa: E402

CHANGELOG = """## [Unreleased]

### Added

* **Fuel Price Alerts:** Get told when fuel gets cheaper near you. Works offline.

## [9.1.0] - 2030-01-02

### Added

* **Scan to Connect:** Settings › Data, Backup & Sync › Vectura Garage Server sync has "Scan to connect": scan the QR code the server shows, check it, tap Connect, and sync is set up in one step.
* **Recurring Costs:** Add insurance or tax payments to a vehicle (DB v42 → v43). They count in Cost of Ownership.
* **Hidden Thing:** Internal only. <!-- whatsnew: skip -->
* Plain bullet without a title.
* **Notes on Records:** Records have a Notes field with Markdown, synced with LubeLogger (#84).
  It wraps onto a second line.
  * Nested detail that is not a headline.

### Changed

* **Redesigned Widgets:** All four widgets adapt to any size and follow the app's colors.
* **Mystery Feature:** Something brand-new happens.
* **Another One:** Yet another change.
* **Seventh Item:** Should be cut by the limit of six.

### Fixed

* **Repeated Alerts:** The same overdue items no longer alert many times a day. <!-- whatsnew: headline -->
* **Small Fix:** Not a headline.

## [9.0.0] - 2029-12-01

### Fixed

* **Only Fixes:** Nothing for the popup.
"""

LOCALES = ["values", "values-de", "values-fr"]


class Repo:
    """A throwaway copy of the files the script touches."""

    def __init__(self):
        self.root = tempfile.mkdtemp(prefix="whatsnew-test-")
        kt_dst = os.path.join(self.root, wn.KOTLIN_PATH)
        os.makedirs(os.path.dirname(kt_dst))
        shutil.copy(os.path.join(REPO, wn.KOTLIN_PATH), kt_dst)
        for loc in LOCALES:
            dst = os.path.join(self.root, wn.RES_PATH, loc)
            os.makedirs(dst)
            shutil.copy(os.path.join(REPO, wn.RES_PATH, loc, wn.STRINGS_FILE), dst)
        self.write("CHANGELOG.md", CHANGELOG)

    def path(self, rel):
        return os.path.join(self.root, rel)

    def read(self, rel):
        with open(self.path(rel), encoding="utf-8") as f:
            return f.read()

    def write(self, rel, text):
        with open(self.path(rel), "w", encoding="utf-8") as f:
            f.write(text)

    def strings(self, loc):
        return self.read(os.path.join(wn.RES_PATH, loc, wn.STRINGS_FILE))

    def kotlin(self):
        return self.read(wn.KOTLIN_PATH)

    def snapshot(self):
        files = [wn.KOTLIN_PATH] + [os.path.join(wn.RES_PATH, l, wn.STRINGS_FILE) for l in LOCALES]
        return {f: self.read(f) for f in files}

    def run(self, version, **kw):
        out = io.StringIO()
        rc = wn.run(self.root, version, kw.get("unreleased", False), kw.get("dry_run", False),
                    kw.get("silent", False), out=out)
        return rc, out.getvalue()

    def close(self):
        shutil.rmtree(self.root, ignore_errors=True)


class ParsingTest(unittest.TestCase):

    def entry(self, version="9.1.0", unreleased=False):
        return wn.build_entry(CHANGELOG, version, unreleased)

    def test_picksBoldAddedThenChanged_markersOverride_capsAtSix(self):
        titles = [i.title for i in self.entry().items]
        self.assertEqual(
            ["Repeated alerts", "Scan to connect", "Recurring costs", "Notes on records",
             "Redesigned widgets", "Mystery feature"],
            titles,
        )

    def test_skipMarker_plainBullets_fixed_andNested_areNotPicked(self):
        text = " ".join(i.title + " " + i.description for i in self.entry().items)
        for absent in ("Hidden", "Plain bullet", "Small fix", "Nested", "Seventh"):
            self.assertNotIn(absent, text)

    def test_descriptions_areOneCondensedLine(self):
        items = {i.slug: i for i in self.entry().items}
        self.assertEqual("Add insurance or tax payments to a vehicle.", items["recurring"].description)
        self.assertEqual(
            "Records have a Notes field with Markdown, synced with LubeLogger.", items["notes"].description)
        scan = items["scan"].description
        self.assertEqual("Settings › Data, Backup & Sync › Vectura Garage Server sync has “Scan to connect”.", scan)
        for item in items.values():
            self.assertLessEqual(len(item.description), wn.DESC_MAX + 1)
            self.assertTrue(item.description.endswith((".", "…")))

    def test_icons_byKeyword_withDefault(self):
        icons = {i.slug: i.icon for i in self.entry().items}
        self.assertEqual("QrCodeScanner", icons["scan"])
        self.assertEqual("EventRepeat", icons["recurring"])
        self.assertEqual("Widgets", icons["redesigned"])
        self.assertEqual("NotificationsActive", icons["repeated"])
        self.assertEqual(wn.DEFAULT_ICON, icons["mystery"])

    def test_unreleasedSection(self):
        entry = self.entry("9.2.0", unreleased=True)
        self.assertEqual(["Fuel price alerts"], [i.title for i in entry.items])
        self.assertEqual("Get told when fuel gets cheaper near you.", entry.items[0].description)
        self.assertEqual("LocalGasStation", entry.items[0].icon)

    def test_versionWithoutHeadlines_orMissing_fails(self):
        with self.assertRaisesRegex(wn.WhatsNewError, "no headline bullets"):
            self.entry("9.0.0")
        with self.assertRaisesRegex(wn.WhatsNewError, r"no '## \[8.0.0\]'"):
            self.entry("8.0.0")

    def test_sentenceCase_keepsNamesAndAcronyms(self):
        names = wn.proper_words("Sync with your own Vectura Garage Server or a PDF. we use the server.")
        self.assertEqual("Vectura Garage Server sync", wn.sentence_case("Vectura Garage Server Sync", names))
        self.assertEqual("PDF documents on Vectura Garage Server",
                         wn.sentence_case("PDF Documents on Vectura Garage Server", names))

    def test_versionKey_andEscaping(self):
        self.assertEqual("170", wn.version_key("1.7.0"))
        self.assertEqual("1_10_0", wn.version_key("1.10.0"))
        self.assertEqual("It\\'s &amp; \\\"x\\\" &lt;b&gt;", wn.android_escape("It's & \"x\" <b>"))
        self.assertEqual("\\@home", wn.android_escape("@home"))


class WriteTest(unittest.TestCase):

    def setUp(self):
        self.repo = Repo()

    def tearDown(self):
        self.repo.close()

    def test_writesEntryNewestFirst_withImportsAndStrings(self):
        rc, _ = self.repo.run("9.1.0")
        self.assertEqual(0, rc)
        kt = self.repo.kotlin()
        self.assertLess(kt.index("// whatsnew:begin 9.1.0"), kt.index("// whatsnew:begin 1.6.0"))
        self.assertIn('versionName = "9.1.0"', kt)
        self.assertIn("WhatsNewItem(Icons.Filled.QrCodeScanner, R.string.whats_new_910_scan_title, "
                      "R.string.whats_new_910_scan_desc),", kt)
        self.assertIn("import androidx.compose.material.icons.filled.QrCodeScanner\n", kt)
        self.assertEqual(1, kt.count("import androidx.compose.material.icons.filled.CloudSync\n"))
        en = self.repo.strings("values")
        self.assertIn('<string name="whats_new_910_scan_title">Scan to connect</string>', en)
        self.assertNotIn("TODO", en)
        self.assertLess(en.index("whatsnew:begin 9.1.0"), en.index("whatsnew:begin 1.6.0"))
        de = self.repo.strings("values-de")
        self.assertIn('<string name="whats_new_910_scan_title">TODO(translate) Scan to connect</string>', de)
        self.assertIn("TODO(whatsnew): translate the 9.1.0 strings", de)
        # The 1.6.0 translations are untouched.
        self.assertIn("Jetzt Vectura Garage", de)

    def test_rerun_isIdempotent(self):
        self.repo.run("9.1.0")
        first = self.repo.snapshot()
        self.repo.run("9.1.0")
        self.assertEqual(first, self.repo.snapshot())

    def test_rerun_keepsTranslationsWhileEnglishIsUnchanged(self):
        self.repo.run("9.1.0")
        de_path = os.path.join(wn.RES_PATH, "values-de", wn.STRINGS_FILE)
        de = self.repo.read(de_path).replace("TODO(translate) Scan to connect", "Zum Verbinden scannen")
        self.repo.write(de_path, de)
        self.repo.run("9.1.0")
        de = self.repo.read(de_path)
        self.assertIn('<string name="whats_new_910_scan_title">Zum Verbinden scannen</string>', de)
        # English changed: that translation goes back to TODO.
        self.repo.write("CHANGELOG.md", CHANGELOG.replace("**Scan to Connect:**", "**Scan a Code:**"))
        self.repo.run("9.1.0")
        de = self.repo.read(de_path)
        self.assertNotIn("Zum Verbinden scannen", de)
        self.assertIn('<string name="whats_new_910_scan_title">TODO(translate) Scan a code</string>', de)
        self.assertEqual(1, de.count("whatsnew:begin 9.1.0"))

    def test_versionsAreKeptInOrder(self):
        self.repo.write("CHANGELOG.md", CHANGELOG.replace("## [9.0.0] - 2029-12-01\n\n### Fixed",
                                                          "## [9.0.0] - 2029-12-01\n\n### Added\n\n"
                                                          "* **Old Feature:** An older one.\n\n### Fixed"))
        self.repo.run("9.1.0")
        self.repo.run("9.0.0")
        kt = self.repo.kotlin()
        order = [kt.index(f"// whatsnew:begin {v}") for v in ("9.1.0", "9.0.0", "1.6.0")]
        self.assertEqual(sorted(order), order)

    def test_dryRun_writesNothing(self):
        before = self.repo.snapshot()
        rc, out = self.repo.run(None, unreleased=True, dry_run=True)
        self.assertEqual(0, rc)
        self.assertEqual(before, self.repo.snapshot())
        self.assertIn("whats_new_next_fuel_title", out)
        self.assertIn("(dry run: nothing written)", out)

    def test_versionRequiredOutsideDryRun(self):
        with self.assertRaises(wn.WhatsNewError):
            self.repo.run(None, unreleased=True)
        with self.assertRaises(wn.WhatsNewError):
            self.repo.run("1.7")

    def test_silent_listsVersion_andRemovesItsEntry(self):
        self.repo.run("9.1.0")
        self.repo.run("9.1.0", silent=True)
        kt = self.repo.kotlin()
        self.assertNotIn("whatsnew:begin 9.1.0", kt)
        # Its items are gone (QrCodeScanner may still be imported for a real entry that uses it).
        self.assertNotIn("whats_new_910_", kt)
        self.assertIn('        "9.1.0",\n', kt)
        self.assertNotIn("9.1.0", self.repo.strings("values-de"))
        # Idempotent, and generating an entry again takes it off the silent list.
        self.repo.run("9.1.0", silent=True)
        self.assertEqual(1, self.repo.kotlin().count('"9.1.0",'))
        self.repo.run("9.1.0")
        self.assertNotIn('        "9.1.0",\n', self.repo.kotlin())


class CheckScriptTest(unittest.TestCase):

    def setUp(self):
        self.repo = Repo()

    def tearDown(self):
        self.repo.close()

    def check(self, version):
        return subprocess.run(["bash", os.path.join(SCRIPTS, "check-whatsnew.sh"), version, self.repo.root],
                              capture_output=True, text=True)

    def test_failsWithoutEntry_passesWhenSilent(self):
        result = self.check("9.1.0")
        self.assertEqual(1, result.returncode)
        self.assertIn("no \"What's new\" entry for 9.1.0", result.stderr)
        self.repo.run("9.1.0", silent=True)
        self.assertEqual(0, self.check("9.1.0").returncode)

    def test_failsWhileTodoPlaceholdersRemain(self):
        self.repo.run("9.1.0")
        result = self.check("9.1.0")
        self.assertEqual(1, result.returncode)
        self.assertIn("values-de/strings_whatsnew.xml", result.stderr)
        for loc in ("values-de", "values-fr"):
            p = os.path.join(wn.RES_PATH, loc, wn.STRINGS_FILE)
            text = self.repo.read(p).replace("TODO(translate) ", "")
            text = "\n".join(l for l in text.split("\n") if "TODO(whatsnew)" not in l)
            self.repo.write(p, text)
        self.assertEqual(0, self.check("9.1.0").returncode)

    def test_existingEntryPasses(self):
        self.assertEqual(0, self.check("1.6.0").returncode)
        # A version that will never be released, so the test doesn't break when a real one ships.
        self.assertEqual(1, self.check("0.0.1").returncode)


class RealChangelogTest(unittest.TestCase):

    def test_everyReleasedSectionGeneratesDeterministically(self):
        with open(os.path.join(REPO, "CHANGELOG.md"), encoding="utf-8") as f:
            text = f.read()
        import re
        versions = re.findall(r"^## \[(\d+\.\d+\.\d+)\]", text, re.M)[:5]
        self.assertTrue(versions)
        for v in versions:
            try:
                a = wn.build_entry(text, v, False)
            except wn.WhatsNewError:
                continue  # fix-only release
            b = wn.build_entry(text, v, False)
            self.assertEqual(a, b)
            self.assertLessEqual(len(a.items), wn.MAX_ITEMS)


if __name__ == "__main__":
    unittest.main()
