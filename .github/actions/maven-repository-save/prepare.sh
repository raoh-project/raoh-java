#!/usr/bin/env bash
# Makes a local repository fit to keep, then says whether it would spare a later resolution more
# requests than the restored one did. Prints "save" when it would; manifest.sh says what counts.
#
# Nothing is kept that records a failure, so that a cache never stops Maven asking again:
#   *.lastUpdated               Maven keeps one only for an artifact it could not obtain.
#   *.tmp                       a transfer not finished.
#   resolver-status.properties  an entry <file>.error records a check of that metadata that failed
#                               or found nothing; it goes with its <file>.lastUpdated. A transfer
#                               that failed records its time under <file>/<remote>.lastUpdated, a
#                               key Maven removes once a check succeeds or finds nothing, so every
#                               key holding a slash goes. Successful checks stay, so that Maven
#                               asks for that metadata no sooner than its update policy says.
#
# Usage: prepare.sh <repository directory> <manifest written at the restore>
set -eo pipefail
repository="$1"
restored="$2"
here="$(cd "$(dirname "$0")" && pwd)"
[ -d "$repository" ] || exit 0

find "$repository" -type f \( -name '*.lastUpdated' -o -name '*.tmp' \) -delete

statuses="$(mktemp)"
find "$repository" -type f -name 'resolver-status.properties' -print > "$statuses"
while IFS= read -r status; do
  awk '
    NR == FNR { i = index($0, ".error="); if (i > 0) failed[substr($0, 1, i - 1)] = 1; next }
    /^[ \t]*(#|!|$)/ { print; next }
    {
      for (file in failed) {
        if (index($0, file ".error=") == 1 || index($0, file ".lastUpdated=") == 1) next
      }
      i = index($0, ".lastUpdated=")
      if (i > 0 && index(substr($0, 1, i - 1), "/") > 0) next
      print
    }
  ' "$status" "$status" > "$status.kept"
  entries="$(awk '!/^[ \t]*(#|!|$)/ { n++ } END { print n + 0 }' "$status.kept")"
  if [ "$entries" = 0 ]; then
    rm -f "$status.kept" "$status"
  elif cmp -s "$status.kept" "$status"; then
    rm -f "$status.kept"
  else
    mv "$status.kept" "$status"
  fi
done < "$statuses"
rm -f "$statuses"

now="$(mktemp)"
bash "$here/../maven-repository-restore/manifest.sh" "$repository" > "$now"
added="$(LC_ALL=C comm -13 "$restored" "$now" | wc -l | tr -d ' ')"
gone="$(LC_ALL=C comm -23 "$restored" "$now" | wc -l | tr -d ' ')"
if [ "$added" != 0 ] || [ "$gone" != 0 ]; then
  echo "Since the restore: $added entries new or changed, $gone gone. The first of them:" >&2
  LC_ALL=C comm -13 "$restored" "$now" | head -n 20 >&2 || true
  echo save
else
  echo "Nothing new since the restore." >&2
fi
rm -f "$now"
