#!/usr/bin/env bash
# Prints, sorted, the state of a local repository that spares a later resolution a request to a
# remote. Two manifests differ exactly when a later resolution would ask a remote for less with the
# one than with the other, so a cache is worth saving again only when they differ.
#
# A downloaded file is listed as its path and the hash of its content, so a file Maven rewrote
# with the same content changes nothing. Two kinds of file record what Maven learned rather than
# what it fetched, and are listed entry by entry:
#   resolver-status.properties  when each remote was last asked for a piece of metadata. Maven asks
#                               again when that was before midnight under the daily update policy,
#                               so each time is listed as the UTC day it falls on; the runners'
#                               clocks are on UTC. Under -U every run asks whatever is cached, and
#                               a second run on the same day changes nothing.
#   _remote.repositories        which remote each file came from, which decides whether Maven
#                               takes the file for a remote it resolves from.
# Comments and the order of entries are left out. A *.lastUpdated file stands for an artifact Maven
# could not obtain and a *.tmp file for a transfer not finished; neither is kept, so neither is
# listed.
#
# Usage: manifest.sh <repository directory>
set -eo pipefail
repository="$1"
[ -d "$repository" ] || exit 0
cd "$repository"
work="$(mktemp -d)"
find . -type f ! -name '*.lastUpdated' ! -name '*.tmp' -print | LC_ALL=C sort > "$work/paths"
awk -v records="$work/records" -v files="$work/files" '
  { name = $0; sub(/.*\//, "", name) }
  name == "resolver-status.properties" || name == "_remote.repositories" { print > records; next }
  { print > files }
' "$work/paths"
: > "$work/manifest"
if [ -s "$work/files" ]; then
  git hash-object --no-filters --stdin-paths < "$work/files" | paste "$work/files" - > "$work/manifest"
fi
if [ -s "$work/records" ]; then
  while IFS= read -r record; do
    awk -v path="$record" '
      /^[ \t]*(#|!|$)/ { next }
      match($0, /\.lastUpdated=[0-9]+$/) {
        key = substr($0, 1, RSTART - 1)
        millis = substr($0, RSTART + length(".lastUpdated="))
        printf "%s\t%s.lastUpdated=day %d\n", path, key, int(millis / 86400000)
        next
      }
      { printf "%s\t%s\n", path, $0 }
    ' "$record" >> "$work/manifest"
  done < "$work/records"
fi
LC_ALL=C sort "$work/manifest"
rm -rf "$work"
