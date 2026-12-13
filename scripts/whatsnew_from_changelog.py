#!/usr/bin/env python3
"""Generate the "What's new" entry for a release from its CHANGELOG section.

    scripts/whatsnew_from_changelog.py X.Y.Z               # from "## [X.Y.Z] - date"
    scripts/whatsnew_from_changelog.py X.Y.Z --unreleased  # from "## [Unreleased]", keyed X.Y.Z
    scripts/whatsnew_from_changelog.py --unreleased --dry-run   # preview only, writes nothing
    scripts/whatsnew_from_changelog.py X.Y.Z --silent      # release without a popup

Headlines are the bold-titled top-level bullets (``* **Title:** text``) under ``### Added`` and
``### Changed``, in that order, at most 6. A bullet containing ``<!-- whatsnew: skip -->`` is never
picked; one containing ``<!-- whatsnew: headline -->`` is always picked (from any subsection) and
goes first.

Writes, between ``whatsnew:begin X.Y.Z`` / ``whatsnew:end X.Y.Z`` markers (re-running replaces them):
  * the WhatsNewEntry in app/src/main/java/com/fearmikey/garage/ui/whatsnew/WhatsNew.kt,
    newest version first, with an icon picked by keyword, and its icon imports;
  * English title/description strings in app/src/main/res/values/strings_whatsnew.xml,
    condensed from each bullet (review and trim them);
  * the same keys in every other locale's strings_whatsnew.xml as "TODO(translate) <English>"
    placeholders under a TODO(whatsnew) comment. WhatsNewEntriesTest and scripts/build-release.sh
    fail until they are translated. A translation is kept on re-runs while its English is unchanged.

Deterministic, standard library only. Tests: scripts/tests/test_whatsnew_from_changelog.py.
"""
from __future__ import annotations

import argparse
import os
import re
import sys
from dataclasses import dataclass, field

MAX_ITEMS = 6
TITLE_MAX = 40
DESC_MAX = 120
TODO_PREFIX = "TODO(translate) "
KOTLIN_PATH = "app/src/main/java/com/fearmikey/garage/ui/whatsnew/WhatsNew.kt"
RES_PATH = "app/src/main/res"
STRINGS_FILE = "strings_whatsnew.xml"
DEFAULT_ICON = "AutoAwesome"

# (keywords, Material icon in Icons.Filled). The title is matched first, then the description.
ICON_RULES: list[tuple[tuple[str, ...], str]] = [
    (("scan", "qr"), "QrCodeScanner"),
    (("widget",), "Widgets"),
    (("sync", "server", "cloud", "webdav"), "CloudSync"),
    (("backup", "restore"), "Backup"),
    (("import", "export"), "ImportExport"),
    (("fuel", "fill-up", "fill-ups", "gas", "mpg", "charging"), "LocalGasStation"),
    (("attachment",), "AttachFile"),
    (("pdf", "document"), "PictureAsPdf"),
    (("recurring", "cost", "payment", "insurance"), "EventRepeat"),
    (("reminder", "notification", "alert"), "NotificationsActive"),
    (("currency",), "AttachMoney"),
    (("language", "translation", "translated"), "Translate"),
    (("note", "notes"), "EditNote"),
    (("service", "maintenance", "task", "obd"), "Build"),
    (("chart", "statistic", "economy"), "BarChart"),
    (("photo", "camera"), "PhotoCamera"),
    (("what's new", "popup"), "Celebration"),
    (("icon", "name", "rename", "look"), "AutoAwesome"),
    (("theme", "color", "colors", "palette"), "Palette"),
    (("setting", "settings"), "Settings"),
    (("link", "url"), "Link"),
    (("android", "phone"), "PhoneAndroid"),
]
SLUG_STOPWORDS = {"a", "an", "the", "new", "now", "more", "better", "for", "on", "of", "and", "in", "to"}
MARKER_RE = re.compile(r"\s*<!--\s*whatsnew:\s*(skip|headline)\s*-->\s*", re.I)


class WhatsNewError(Exception):
    pass


@dataclass
class Bullet:
    section: str          # "Added", "Changed", ...
    title: str | None     # bold title without the colon, None for a plain bullet
    body: str             # text after the title, markdown kept
    marker: str | None    # "skip", "headline" or None


@dataclass
class Item:
    slug: str
    title: str
    description: str
    icon: str


@dataclass
class Entry:
    version: str
    items: list[Item] = field(default_factory=list)


# --- CHANGELOG ------------------------------------------------------------------------------

def changelog_section(text: str, version: str | None) -> list[str]:
    """Lines of "## [version]" (or "## [Unreleased]" when version is None), header excluded."""
    want = "unreleased" if version is None else version.lower()
    lines = text.splitlines()
    start = None
    for i, line in enumerate(lines):
        m = re.match(r"^##\s+\[([^\]]+)\]", line)
        if not m:
            continue
        if start is not None:
            return lines[start:i]
        if m.group(1).strip().lower() == want:
            start = i + 1
    if start is None:
        label = "[Unreleased]" if version is None else f"[{version}]"
        raise WhatsNewError(f"CHANGELOG.md has no '## {label}' section")
    return lines[start:]


def parse_bullets(section_lines: list[str]) -> list[Bullet]:
    bullets: list[Bullet] = []
    current_section = ""
    buf: list[str] | None = None

    def flush():
        nonlocal buf
        if buf is None:
            return
        text = " ".join(buf).strip()
        buf = None
        marker = None
        mm = MARKER_RE.search(text)
        if mm:
            marker = mm.group(1).lower()
            text = MARKER_RE.sub(" ", text).strip()
        tm = re.match(r"^\*\*(.+?)\*\*\s*(.*)$", text)
        if tm:
            title = tm.group(1).strip()
            body = tm.group(2).strip()
            if title.endswith(":"):
                title = title[:-1].strip()
            elif body.startswith(":"):
                body = body[1:].strip()
            bullets.append(Bullet(current_section, title, body, marker))
        else:
            bullets.append(Bullet(current_section, None, text, marker))

    for line in section_lines:
        h = re.match(r"^###\s+(.+?)\s*$", line)
        if h:
            flush()
            current_section = h.group(1).strip()
            continue
        b = re.match(r"^[*-]\s+(.*)$", line)
        if b:
            flush()
            buf = [b.group(1)]
            continue
        if buf is None:
            continue
        if not line.strip():
            flush()
        elif re.match(r"^\s+[*-]\s+", line):
            continue  # nested sub-bullet: detail, not headline material
        elif MARKER_RE.fullmatch(line):
            buf.append(line.strip())
        elif line.startswith((" ", "\t")):
            buf.append(line.strip())  # wrapped continuation
        else:
            flush()
    flush()
    return bullets


def pick_headlines(bullets: list[Bullet]) -> list[Bullet]:
    forced = [b for b in bullets if b.marker == "headline"]
    for b in forced:
        if b.title is None:
            raise WhatsNewError(f"a 'whatsnew: headline' bullet needs a **Title:** ({b.body[:60]}...)")
    if len(forced) > MAX_ITEMS:
        raise WhatsNewError(f"{len(forced)} bullets are marked 'whatsnew: headline'; at most {MAX_ITEMS}")
    auto = [
        b for name in ("added", "changed") for b in bullets
        if b.section.lower() == name and b.title and b.marker is None
    ]
    return (forced + auto)[:MAX_ITEMS]


# --- Condensing -----------------------------------------------------------------------------

def strip_markdown(text: str) -> str:
    text = re.sub(r"\[([^\]]+)\]\([^)]*\)", r"\1", text)
    text = text.replace("**", "").replace("`", "")
    text = re.sub(r"(?<!\w)_(.+?)_(?!\w)", r"\1", text)
    text = re.sub(r"\s*\((?:DB v[^)]*|#\d+[^)]*)\)", "", text)
    return re.sub(r"\s+", " ", text).strip()


@dataclass
class Names:
    """How the CHANGELOG capitalizes words mid-sentence, to tell names from Title Case."""
    phrases: set[tuple[str, ...]]   # 2+ word capitalized runs seen mid-sentence ("Garage", "Server")
    capitalized: dict[str, int]     # word -> times seen capitalized mid-sentence
    lowercase: dict[str, int]       # word -> times seen in lowercase


WORD = r"[\w'’-]+"


def proper_words(text: str) -> Names:
    plain = strip_markdown(re.sub(r"\*\*.*?\*\*", " ", text))  # bold titles are Title Case
    phrases: set[tuple[str, ...]] = set()
    cap: dict[str, int] = {}
    low: dict[str, int] = {}
    for m in re.finditer(r"\b[a-z][\w'’-]*,? ((?:[A-Z][\w'’-]*)(?: [A-Z][\w'’-]*)*)", plain):
        run = m.group(1).split(" ")
        for w in run:
            cap[w] = cap.get(w, 0) + 1
        for i in range(len(run)):
            for j in range(i + 2, len(run) + 1):
                phrases.add(tuple(run[i:j]))
    for w in re.findall(r"\b[a-z][\w'’-]*", plain):
        low[w] = low.get(w, 0) + 1
    return Names(phrases, cap, low)


def sentence_case(title: str, names: Names) -> str:
    """Title Case -> Sentence case. Keeps acronyms and mixed case (PDF, LubeLogger), runs the
    CHANGELOG writes capitalized mid-sentence ("Vectura Garage Server"), and single words it
    capitalizes more often than not (Android)."""
    words = strip_markdown(title).split(" ")
    cores = [re.sub(r"[^\w'’-]", "", w) for w in words]
    keep = [True] + [False] * (len(words) - 1)
    i = 1
    while i < len(words):
        for j in range(len(words), i, -1):
            if j - i >= 2 and tuple(cores[i:j]) in names.phrases:
                keep[i:j] = [True] * (j - i)
                i = j
                break
        else:
            c = cores[i]
            keep[i] = names.capitalized.get(c, 0) > names.lowercase.get(c.lower(), 0)
            i += 1
    out = []
    for w, c, k in zip(words, cores, keep):
        simple_cap = len(c) > 1 and c[0].isupper() and c[1:] == c[1:].lower()
        out.append(w.lower() if simple_cap and not k else w)
    return " ".join(out)


def first_sentence(text: str) -> str:
    parts = re.split(r"(?<=[.!?])\s+(?=[A-Z\"“])", text, maxsplit=1)
    return parts[0].strip()


def smart_quotes(text: str) -> str:
    """Straight double quotes -> “ ” pairs (Android resources would need them escaped anyway)."""
    out, open_ = [], True
    for ch in text:
        if ch == '"':
            out.append("“" if open_ else "”")
            open_ = not open_
        else:
            out.append(ch)
    return "".join(out)


def cut_points(s: str, sep: str, limit: int) -> list[int]:
    """Positions of sep in s[40:limit] that aren't inside a "Settings › A, B › C" menu path."""
    points = []
    for m in re.finditer(re.escape(sep), s[:limit]):
        in_path = "›" in s[max(0, m.start() - 30): m.start()] and "›" in s[m.end(): m.end() + 30]
        if m.start() >= 40 and not in_path:
            points.append(m.start())
    return points


def condense(text: str, limit: int = DESC_MAX) -> str:
    """One line from a bullet: its first sentence without parentheses, cut at a clause if too long."""
    s = strip_markdown(text)
    s = re.sub(r"\s*\([^()]*\)", "", s)
    s = smart_quotes(first_sentence(s))
    if len(s) > limit:
        # A colon usually ends the complete statement; otherwise cut at the last clause break.
        colon = cut_points(s, ": ", limit)
        cut = colon[0] if colon else max(
            [p for sep in (", ", "; ", " – ", " — ") for p in cut_points(s, sep, limit)], default=-1)
        if cut > 0:
            s = s[:cut]
        else:
            idx = s.rfind(" ", 0, limit - 1)
            s = s[: idx if idx > 0 else limit - 1].rstrip(",;:") + "…"
    s = s.rstrip()
    if not s.endswith((".", "!", "?", "…")):
        s += "."
    return s[0].upper() + s[1:] if s else s


def pick_icon(title: str, body: str) -> str:
    for text in (title.lower(), body.lower()):
        for keywords, icon in ICON_RULES:
            for kw in keywords:
                if re.search(r"(?<![\w])" + re.escape(kw) + r"s?(?![\w])", text):
                    return icon
    return DEFAULT_ICON


def version_key(version: str) -> str:
    parts = version.split(".")
    if all(p.isdigit() for p in parts):
        return "".join(parts) if all(len(p) == 1 for p in parts) else "_".join(parts)
    return re.sub(r"[^a-z0-9]", "", version.lower()) or "next"


def make_slug(title: str, used: set[str]) -> str:
    words = [re.sub(r"[^a-z0-9]", "", w.lower().replace("'", "").replace("’", "")) for w in title.split()]
    words = [w for w in words if w]
    meaningful = [w for w in words if w not in SLUG_STOPWORDS] or words or ["item"]
    slug = meaningful[0][:12]
    i = 1
    while slug in used:
        if i < len(meaningful):
            slug = (meaningful[0][:12] + "_" + meaningful[i][:8])
        else:
            slug = f"{meaningful[0][:12]}{i + 1}"
        i += 1
    used.add(slug)
    return slug


def build_entry(changelog: str, version: str, unreleased: bool) -> Entry:
    bullets = parse_bullets(changelog_section(changelog, None if unreleased else version))
    names = proper_words(changelog)
    picked = pick_headlines(bullets)
    if not picked:
        raise WhatsNewError(
            "no headline bullets (bold '* **Title:** text' items under Added/Changed). "
            "Mark one with <!-- whatsnew: headline -->, or release silently with --silent."
        )
    used: set[str] = set()
    entry = Entry(version)
    for b in picked:
        title = sentence_case(b.title or "", names)
        if len(title) > TITLE_MAX:
            print(f"warning: title longer than {TITLE_MAX} characters, shorten it: {title}", file=sys.stderr)
        entry.items.append(Item(
            slug=make_slug(title, used),
            title=title,
            description=condense(b.body),
            icon=pick_icon(b.title or "", strip_markdown(b.body)),
        ))
    return entry


# --- Android string resources ---------------------------------------------------------------

def android_escape(text: str) -> str:
    text = text.replace("\\", "\\\\").replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    text = text.replace("'", "\\'").replace('"', '\\"')
    if text.startswith(("@", "?")):
        text = "\\" + text
    return text


def string_keys(entry: Entry, item: Item) -> tuple[str, str]:
    base = f"whats_new_{version_key(entry.version)}_{item.slug}"
    return base + "_title", base + "_desc"


def english_strings(entry: Entry) -> list[tuple[str, str]]:
    out = []
    for item in entry.items:
        t, d = string_keys(entry, item)
        out += [(t, android_escape(item.title)), (d, android_escape(item.description))]
    return out


def block_re(version: str, xml: bool) -> re.Pattern:
    v = re.escape(version)
    if xml:
        return re.compile(rf"[ \t]*<!-- whatsnew:begin {v} -->\n.*?[ \t]*<!-- whatsnew:end {v} -->\n", re.S)
    return re.compile(rf"[ \t]*// whatsnew:begin {v}\n.*?[ \t]*// whatsnew:end {v}\n", re.S)


def read_block_strings(text: str, version: str) -> dict[str, str]:
    m = block_re(version, xml=True).search(text)
    if not m:
        return {}
    return dict(re.findall(r'<string name="([^"]+)">(.*?)</string>', m.group(0), re.S))


def version_tuple(v: str) -> tuple:
    try:
        return tuple(int(p) for p in v.split("."))
    except ValueError:
        return (float("inf"),)  # placeholder versions sort as newest


def insert_sorted(text: str, version: str, block: str, xml: bool, fallback_pos: int) -> str:
    """Removes any old block for version, then inserts block before the first older version's block."""
    text = block_re(version, xml).sub("", text)
    begin = r"<!-- whatsnew:begin (\S+) -->" if xml else r"// whatsnew:begin (\S+)"
    for m in re.finditer(r"^[ \t]*" + begin, text, re.M):
        if version_tuple(m.group(1)) < version_tuple(version):
            return text[: m.start()] + block + text[m.start():]
    pos = fallback_pos if fallback_pos >= 0 else len(text)
    # Fallback: after the last existing block, else at fallback_pos.
    ends = list(re.finditer(r"^[ \t]*" + (r"<!-- whatsnew:end \S+ -->\n" if xml else r"// whatsnew:end \S+\n"), text, re.M))
    if ends:
        pos = ends[-1].end()
    return text[:pos] + block + text[pos:]


def strings_block(version: str, pairs: list[tuple[str, str]], todo_note: str | None) -> str:
    lines = [f"    <!-- whatsnew:begin {version} -->\n"]
    if todo_note:
        lines.append(f"    <!-- {todo_note} -->\n")
    lines += [f'    <string name="{k}">{v}</string>\n' for k, v in pairs]
    lines.append(f"    <!-- whatsnew:end {version} -->\n")
    return "".join(lines)


def todo_note(version: str) -> str:
    return (f"TODO(whatsnew): translate the {version} strings below from values/{STRINGS_FILE}, "
            f"then delete each \"{TODO_PREFIX.strip()}\" prefix and this comment.")


def update_strings_file(text: str, version: str, pairs: list[tuple[str, str]], note: str | None) -> str:
    block = strings_block(version, pairs, note)
    return insert_sorted(text, version, block, xml=True, fallback_pos=text.rfind("</resources>"))


def locale_pairs(new_en: list[tuple[str, str]], old_en: dict[str, str], old_loc: dict[str, str]):
    pairs, todo = [], False
    for key, en in new_en:
        old = old_loc.get(key)
        if old is not None and "TODO" not in old and old_en.get(key) == en:
            pairs.append((key, old))
        else:
            pairs.append((key, TODO_PREFIX + en))
            todo = True
    return pairs, todo


def locale_dirs(root: str) -> list[str]:
    res = os.path.join(root, RES_PATH)
    return sorted(
        d for d in os.listdir(res)
        if d.startswith("values") and os.path.isfile(os.path.join(res, d, STRINGS_FILE))
    )


# --- Kotlin ---------------------------------------------------------------------------------

def kotlin_block(entry: Entry) -> str:
    rows = []
    for item in entry.items:
        t, d = string_keys(entry, item)
        rows.append(f"                WhatsNewItem(Icons.Filled.{item.icon}, R.string.{t}, R.string.{d}),\n")
    return (
        f"        // whatsnew:begin {entry.version}\n"
        f"        WhatsNewEntry(\n"
        f"            versionName = \"{entry.version}\",\n"
        f"            items = listOf(\n"
        + "".join(rows)
        + f"            ),\n"
        f"        ),\n"
        f"        // whatsnew:end {entry.version}\n"
    )


def fix_icon_imports(text: str) -> str:
    used = sorted(set(re.findall(r"Icons\.Filled\.(\w+)", text)))
    text = re.sub(r"^import androidx\.compose\.material\.icons\.filled\.\w+\n", "", text, flags=re.M)
    anchor = "import androidx.compose.material.icons.Icons\n"
    if anchor not in text:
        raise WhatsNewError(f"{KOTLIN_PATH}: missing '{anchor.strip()}'")
    imports = "".join(f"import androidx.compose.material.icons.filled.{n}\n" for n in used)
    return text.replace(anchor, anchor + imports, 1)


def entries_list_start(text: str) -> int:
    m = re.search(r"val entries: List<WhatsNewEntry> = listOf\(\n", text)
    if not m:
        raise WhatsNewError(f"{KOTLIN_PATH}: can't find 'val entries: List<WhatsNewEntry> = listOf('")
    return m.end()


def silent_re() -> re.Pattern:
    return re.compile(r"(val silent: Set<String> = setOf\(\n)(.*?)(\n[ \t]*\))", re.S)


def set_silent(text: str, version: str, silent: bool) -> str:
    m = silent_re().search(text)
    if not m:
        raise WhatsNewError(f"{KOTLIN_PATH}: can't find 'val silent: Set<String> = setOf('")
    body = m.group(2)
    line = f'        "{version}",'
    lines = [l for l in body.split("\n") if l.strip() != line.strip()]
    if silent:
        lines.append(line)
    return text[: m.start(2)] + "\n".join(lines) + text[m.end(2):]


def update_kotlin(text: str, entry: Entry) -> str:
    text = insert_sorted(text, entry.version, kotlin_block(entry), xml=False,
                         fallback_pos=entries_list_start(text))
    text = set_silent(text, entry.version, False)
    return fix_icon_imports(text)


def make_silent_kotlin(text: str, version: str) -> str:
    text = block_re(version, xml=False).sub("", text)
    return fix_icon_imports(set_silent(text, version, True))


# --- Main -----------------------------------------------------------------------------------

def read(path: str) -> str:
    with open(path, encoding="utf-8") as f:
        return f.read()


def write(path: str, text: str) -> None:
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write(text)


def run(root: str, version: str | None, unreleased: bool, dry_run: bool, silent: bool, out=sys.stdout) -> int:
    if version is None:
        if not (unreleased and dry_run):
            raise WhatsNewError("give the version (X.Y.Z); only --unreleased --dry-run may omit it")
        version = "next"
    elif not re.fullmatch(r"\d+\.\d+\.\d+", version):
        raise WhatsNewError(f"version must look like 1.7.0, got '{version}'")

    kt_path = os.path.join(root, KOTLIN_PATH)
    res = os.path.join(root, RES_PATH)
    kotlin = read(kt_path)
    locales = locale_dirs(root)
    if "values" not in locales:
        raise WhatsNewError(f"{RES_PATH}/values/{STRINGS_FILE} not found")

    if silent:
        new_kotlin = make_silent_kotlin(kotlin, version)
        changes = {kt_path: new_kotlin}
        for loc in locales:
            p = os.path.join(res, loc, STRINGS_FILE)
            changes[p] = block_re(version, xml=True).sub("", read(p))
        summary = f"{version} is listed in WhatsNew.silent (no popup); any entry for it was removed."
    else:
        entry = build_entry(read(os.path.join(root, "CHANGELOG.md")), version, unreleased)
        en_path = os.path.join(res, "values", STRINGS_FILE)
        en_text = read(en_path)
        new_en = english_strings(entry)
        old_en = read_block_strings(en_text, version)
        changes = {kt_path: update_kotlin(kotlin, entry), en_path: update_strings_file(en_text, version, new_en, None)}
        todo_locales = []
        for loc in locales:
            if loc == "values":
                continue
            p = os.path.join(res, loc, STRINGS_FILE)
            text = read(p)
            pairs, todo = locale_pairs(new_en, old_en, read_block_strings(text, version))
            changes[p] = update_strings_file(text, version, pairs, todo_note(version) if todo else None)
            if todo:
                todo_locales.append(loc)
        if dry_run:
            print(f"# What's new {version} from CHANGELOG [{'Unreleased' if unreleased else version}]\n", file=out)
            print(f"## {KOTLIN_PATH}\n", file=out)
            print(kotlin_block(entry), file=out)
            print(f"## {RES_PATH}/values/{STRINGS_FILE}\n", file=out)
            print(strings_block(version, new_en, None), file=out)
            if todo_locales:
                sample = todo_locales[0]
                pairs, _ = locale_pairs(new_en, old_en, read_block_strings(read(os.path.join(res, sample, STRINGS_FILE)), version))
                print(f"## {RES_PATH}/{sample}/{STRINGS_FILE} (same TODO block in {len(todo_locales)} locales)\n", file=out)
                print(strings_block(version, pairs, todo_note(version)), file=out)
            print("(dry run: nothing written)", file=out)
            return 0
        summary = (f"Wrote the {version} entry ({len(entry.items)} items). Review and trim the English in "
                   f"values/{STRINGS_FILE}, then translate the TODO blocks in: {', '.join(todo_locales) or 'none'}.")

    if dry_run:
        print("(dry run: nothing written)", file=out)
        return 0
    for path in sorted(changes):
        if read(path) != changes[path]:
            write(path, changes[path])
            print(f"updated {os.path.relpath(path, root)}", file=out)
    print(summary, file=out)
    return 0


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("version", nargs="?", help="release versionName, e.g. 1.7.0")
    ap.add_argument("--unreleased", action="store_true", help="read the [Unreleased] section instead of [X.Y.Z]")
    ap.add_argument("--dry-run", action="store_true", help="print what would be written, change nothing")
    ap.add_argument("--silent", action="store_true", help="list the version in WhatsNew.silent instead (no popup)")
    ap.add_argument("--root", default=os.path.normpath(os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")),
                    help="repository root (default: this script's parent directory)")
    args = ap.parse_args(argv)
    try:
        return run(args.root, args.version, args.unreleased, args.dry_run, args.silent)
    except WhatsNewError as e:
        print(f"error: {e}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    sys.exit(main())
