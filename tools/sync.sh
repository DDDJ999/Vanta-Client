#!/bin/sh
# Brings newer fixes from the Forge source into this port: tools/sync.sh [/home/claude/buddy]
# It only reads the source. Branches: source = untouched copies, renamed = the same with rename.sed applied, neoforge-1.21.1 = the port.
# If git reports conflicts, fix them and commit, then run ./jc.sh to check it compiles.
set -e
S="${1:-/home/claude/buddy}"; R="$(cd "$(dirname "$0")/.." && pwd)"; cd "$R"
[ -z "$(git status --porcelain)" ] || { echo "Commit your changes first"; exit 1; }
G="git -c user.name=port -c user.email=port@localhost"; W="$(mktemp -d)"
fill() { rm -rf "$1/src"; cp -r "$S/src" "$1/src"; cp "$S/build.gradle" "$S/settings.gradle" "$S/gradle.properties" "$1/"; }
save() { (cd "$1"; git add -A; git diff --cached --quiet || $G commit -qm "Source as of $(date '+%F %T')"); git worktree remove --force "$1"; }
git worktree add -q "$W/s" source; fill "$W/s"
git worktree add -q "$W/r" renamed; rm -rf "$W/r/src"; cp -r "$W/s/src" "$W/r/src"; cp "$W/s/build.gradle" "$W/s/settings.gradle" "$W/s/gradle.properties" "$W/r/"
sed -i -E -f tools/rename.sed $(ls "$W"/r/src/main/java/dev/vanta/*.java | grep -v Test.java)
save "$W/s"; save "$W/r"; rmdir "$W"
$G merge -m "Merge newer source" renamed
