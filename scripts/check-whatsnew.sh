#!/usr/bin/env bash
# Release guard for the "What's new" popup:
#
#   scripts/check-whatsnew.sh X.Y.Z [repo-dir]
#
# Fails unless WhatsNew.kt has an entry for X.Y.Z (a "// whatsnew:begin X.Y.Z" block) or lists
# X.Y.Z in WhatsNew.silent, and unless every strings_whatsnew.xml is free of TODO placeholders
# (untranslated output of scripts/whatsnew_from_changelog.py). A cheap grep, so
# scripts/build-release.sh runs it before the long build. WhatsNewEntriesTest checks the same
# (and more) in the unit tests.
set -euo pipefail

VERSION=${1:-}
[[ $VERSION =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] || { echo "usage: $0 X.Y.Z [repo-dir]" >&2; exit 2; }
ROOT=${2:-$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)}
KT=$ROOT/app/src/main/java/com/fearmikey/garage/ui/whatsnew/WhatsNew.kt
[[ -f $KT ]] || { echo "error: $KT not found" >&2; exit 1; }

V=${VERSION//./\\.}
if ! grep -Eq "^[[:space:]]*// whatsnew:begin $V\$" "$KT" \
   && ! grep -Eq "^[[:space:]]*\"$V\",[[:space:]]*\$" "$KT"; then
  cat >&2 <<EOF
error: WhatsNew.kt has no "What's new" entry for $VERSION and doesn't list it in WhatsNew.silent.
  Generate it from the CHANGELOG:  scripts/whatsnew_from_changelog.py $VERSION
  (then review the English and translate the TODO blocks), or, for a release without a popup:
  scripts/whatsnew_from_changelog.py $VERSION --silent
  See AGENTS.md, RELEASE WORKFLOW > Steps.
EOF
  exit 1
fi

shopt -s nullglob
todo=()
for f in "$ROOT"/app/src/main/res/values*/strings_whatsnew.xml; do
  if grep -q "TODO" "$f"; then todo+=("${f#"$ROOT"/}"); fi
done
if (( ${#todo[@]} )); then
  echo "error: untranslated \"What's new\" strings (TODO placeholders) in:" >&2
  printf '  %s\n' "${todo[@]}" >&2
  echo "  Translate them and delete the TODO(translate) prefixes and TODO(whatsnew) comments." >&2
  exit 1
fi
echo "What's new: OK for $VERSION"
