#!/usr/bin/env bash
# Prints one line per file of what Maven downloaded into a local repository: its path and the hash
# of its content, sorted by path. Two manifests differ exactly when downloaded content was added,
# removed or changed, whatever the files' times say.
#
# Left out are the files in which Maven records its own checks rather than what it downloaded:
# *.lastUpdated and resolver-status.properties (when a remote was last asked, and what failed),
# _remote.repositories (which remote a file came from), and *.tmp (a transfer not finished).
# Maven rewrites them on its own schedule, so they say nothing about whether more was obtained.
#
# Usage: manifest.sh <repository directory>
set -eo pipefail
repository="$1"
[ -d "$repository" ] || exit 0
cd "$repository"
paths="$(mktemp)"
find . -type f \
  ! -name '*.lastUpdated' ! -name 'resolver-status.properties' ! -name '_remote.repositories' \
  ! -name '*.tmp' -print | LC_ALL=C sort > "$paths"
[ -s "$paths" ] || { rm -f "$paths"; exit 0; }
git hash-object --no-filters --stdin-paths < "$paths" | paste "$paths" -
rm -f "$paths"
