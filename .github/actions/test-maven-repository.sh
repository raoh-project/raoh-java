#!/usr/bin/env bash
# Tests what maven-repository-save decides to keep and to save, one small repository per case.
# Run from anywhere: bash .github/actions/test-maven-repository.sh
set -uo pipefail
actions="$(cd "$(dirname "$0")" && pwd)"
work="$(mktemp -d)"
trap 'chmod -R u+rwx "$work" 2> /dev/null; rm -rf "$work"' EXIT
repository="$work/repository"
artifact="$repository/org/x/a/1.0"
group="$repository/org/x/a"
failures=0
day=86400000

# A repository as a restore leaves it: an artifact, its checksum, its origin, metadata, and a
# successful metadata check yesterday (day 20000).
restore() {
  chmod -R u+rwx "$work" 2> /dev/null
  rm -rf "$repository"
  mkdir -p "$artifact"
  printf 'jar' > "$artifact/a-1.0.jar"
  printf 'sha' > "$artifact/a-1.0.jar.sha1"
  printf '#NOTE\na-1.0.jar>central=\na-1.0.pom>central=\n' > "$artifact/_remote.repositories"
  printf '<m/>' > "$group/maven-metadata-central.xml"
  printf '#NOTE\n#Mon Dec 14\nmaven-metadata-central.xml.lastUpdated=%s\n' $((20000 * day + 5)) > "$group/resolver-status.properties"
  bash "$actions/maven-repository-restore/manifest.sh" "$repository" > "$work/restored"
}

decide() {
  bash "$actions/maven-repository-save/prepare.sh" "$repository" "$work/restored" 2> "$work/log"
}

fail() { echo "FAIL  $1"; failures=$((failures + 1)); }

expect() { # case, expected decision: save or keep
  local out rc
  out="$(decide)"; rc=$?
  if [ "$rc" != 0 ]; then fail "$1: exit $rc: $(cat "$work/log")"; return; fi
  if { [ "$2" = save ] && [ "$out" = save ]; } || { [ "$2" = keep ] && [ -z "$out" ]; }; then
    echo "ok    $1"
  else
    fail "$1: expected $2, got [$out]: $(cat "$work/log")"
  fi
}

status_is() { # case, expected entries of resolver-status.properties without comments, or "absent"
  local file="$group/resolver-status.properties" got
  if [ ! -e "$file" ]; then got=absent; else got="$(grep -v '^#' "$file" | LC_ALL=C sort | tr '\n' ' ')"; fi
  [ "$got" = "$2" ] && echo "ok    $1" || fail "$1: status is [$got], expected [$2]"
}

gone() { [ ! -e "$2" ] && echo "ok    $1" || fail "$1: $2 is still there"; }

restore; expect "nothing new" keep

restore; printf 'x' > "$artifact/b-1.0.jar.lastUpdated"; expect "an artifact not obtained" keep
gone "its record is deleted" "$artifact/b-1.0.jar.lastUpdated"

restore; printf 'part' > "$artifact/b-1.0.jar.123.tmp"; expect "a transfer not finished" keep
gone "its file is deleted" "$artifact/b-1.0.jar.123.tmp"

restore
printf '<m/>' > "$group/maven-metadata-central.xml"
printf 'sha' > "$artifact/a-1.0.jar.sha1"
expect "files rewritten with the same content" keep

restore; printf '<m2/>' > "$group/maven-metadata-central.xml"; expect "metadata with new content" save
restore; printf 'sha' > "$artifact/c-1.0.jar.sha1"; expect "a new checksum without its artifact" save
restore; printf 'jar' > "$artifact/b-1.0.jar"; expect "a new artifact" save
restore; rm -f "$artifact/a-1.0.jar"; expect "an artifact gone" save

restore
printf '#NOTE\n#Tue Dec 15\nmaven-metadata-central.xml.lastUpdated=%s\n' $((20001 * day + 7)) > "$group/resolver-status.properties"
expect "a successful check on a later day" save

restore
printf '#NOTE\n#Tue Dec 15\nmaven-metadata-central.xml.lastUpdated=%s\n' $((20000 * day + 99)) > "$group/resolver-status.properties"
expect "a successful check later on the same day, as under -U" keep

restore
printf '#OTHER\n#Wed Dec 16\nmaven-metadata-central.xml.lastUpdated=%s\n' $((20000 * day + 5)) > "$group/resolver-status.properties"
expect "only the comments changed" keep

restore
printf '#NOTE\na-1.0.pom>central=\na-1.0.jar>central=\n' > "$artifact/_remote.repositories"
expect "only the order of origins changed" keep

restore
printf '#NOTE\na-1.0.jar>central=\na-1.0.jar>mirror=\na-1.0.pom>central=\n' > "$artifact/_remote.repositories"
expect "the same artifact found in one more remote" save

restore
printf '#NOTE\nmaven-metadata-central.xml.lastUpdated=%s\nmaven-metadata-other.xml.error=Could not transfer\\: status code\\: 429\nmaven-metadata-other.xml/@default-other-https\\://other/.lastUpdated=%s\n' $((20000 * day + 5)) $((20000 * day + 9)) > "$group/resolver-status.properties"
expect "a transfer that failed with HTTP 429" keep
status_is "its error and its transfer time are removed" "maven-metadata-central.xml.lastUpdated=$((20000 * day + 5)) "

restore
printf '#NOTE\nmaven-metadata-central.xml.lastUpdated=%s\nmaven-metadata-other.xml.error=\nmaven-metadata-other.xml.lastUpdated=%s\nmaven-metadata-third.xml.error=Could not transfer\nmaven-metadata-third.xml/@default-third-https\\://third/.lastUpdated=%s\n' $((20000 * day + 5)) $((20000 * day + 8)) $((20000 * day + 9)) > "$group/resolver-status.properties"
expect "a not-found and a failed transfer together" keep
status_is "only the successful check stays" "maven-metadata-central.xml.lastUpdated=$((20000 * day + 5)) "

restore
printf '#NOTE\nmaven-metadata-other.xml.error=\nmaven-metadata-other.xml.lastUpdated=%s\n' $((20000 * day + 8)) > "$group/resolver-status.properties"
expect "a status holding only a not-found" save
status_is "the status file is removed" absent

# Runs one after another across a day: the first run on a new day saves the check it made, and the
# next run, restoring that, saves nothing when it makes the same check again.
restore
printf '#NOTE\nmaven-metadata-central.xml.lastUpdated=%s\n' $((20001 * day + 7)) > "$group/resolver-status.properties"
expect "the first run on a new day" save
bash "$actions/maven-repository-restore/manifest.sh" "$repository" > "$work/restored"
printf '#NOTE\nmaven-metadata-central.xml.lastUpdated=%s\n' $((20001 * day + 60)) > "$group/resolver-status.properties"
expect "the next run that day, restoring what the first saved" keep

restore; for i in $(seq 1 5000); do printf '%s' "$i" > "$artifact/f$i.jar"; done; expect "5000 new artifacts" save

rm -rf "$repository"; : > "$work/restored"; expect "no repository" keep

restore; chmod 000 "$group/resolver-status.properties"
if decide > /dev/null; then fail "an unreadable status file: the script went on"; else echo "ok    an unreadable status file stops the script"; fi

restore; chmod 000 "$artifact"
if decide > /dev/null; then fail "an unreadable directory: the script went on"; else echo "ok    an unreadable directory stops the script"; fi

if [ "$failures" != 0 ]; then
  echo "$failures failed"
  exit 1
fi
echo "all passed"
