#!/usr/bin/env bash
# Makes a local repository fit to keep, then says whether it holds downloaded content that the
# restored one did not. Prints "save" when it does.
#
# Nothing is kept that records a failure. A *.lastUpdated file stands for an artifact Maven could
# not obtain, so it goes. resolver-status.properties records each check of a remote's metadata, and
# an entry <key>.error records one that failed or found nothing; that entry and its
# <key>.lastUpdated go, and the successful checks stay, so that Maven does not ask for that
# metadata again before its update policy says to. A *.tmp file is a transfer not finished.
#
# Usage: prepare.sh <repository directory> <manifest written at the restore>
set -eo pipefail
repository="$1"
restored="$2"
here="$(cd "$(dirname "$0")" && pwd)"
[ -d "$repository" ] || exit 0

find "$repository" -type f \( -name '*.lastUpdated' -o -name '*.tmp' \) -delete

find "$repository" -type f -name 'resolver-status.properties' -print | while IFS= read -r status; do
  grep -q '\.error=' "$status" || continue
  kept="$status.kept"
  awk '
    NR == FNR { i = index($0, ".error="); if (i > 0) failed[substr($0, 1, i - 1)] = 1; next }
    {
      for (key in failed) {
        if (index($0, key ".error=") == 1 || index($0, key ".lastUpdated=") == 1) next
      }
      print
    }
  ' "$status" "$status" > "$kept"
  if grep -q '^[^#]' "$kept"; then mv "$kept" "$status"; else rm -f "$kept" "$status"; fi
done

now="$(mktemp)"
bash "$here/../maven-repository-restore/manifest.sh" "$repository" > "$now"
changed="$(mktemp)"
LC_ALL=C comm -13 "$restored" "$now" | cut -f1 > "$changed"
removed="$(LC_ALL=C comm -23 <(cut -f1 "$restored") <(cut -f1 "$now") | wc -l | tr -d ' ')"
if [ -s "$changed" ] || [ "$removed" != 0 ]; then
  echo "Downloaded since the restore: $(wc -l < "$changed" | tr -d ' ') files new or changed, $removed gone. The first of them:" >&2
  head -n 20 "$changed" >&2
  echo save
else
  echo "Nothing downloaded since the restore." >&2
fi
rm -f "$now" "$changed"
