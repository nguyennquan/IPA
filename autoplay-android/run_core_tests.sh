#!/usr/bin/env bash
# Builds the pure-Java core and runs its tests, one JVM per test class, in parallel.
# JUNIT_DIR: folder with junit-4.13.2.jar and hamcrest-core-1.3.jar. CLIP: optional folder with real frames.
set -euo pipefail
cd "$(dirname "$0")"
: "${JUNIT_DIR:?folder holding junit-4.13.2.jar and hamcrest-core-1.3.jar}"
OUT="${OUT:-build/core}"
rm -rf "$OUT" && mkdir -p "$OUT/log"
CP="$JUNIT_DIR/junit-4.13.2.jar:$JUNIT_DIR/hamcrest-core-1.3.jar"
javac -nowarn -Xlint:-options -source 8 -target 8 -cp "$CP" -d "$OUT" $(find core/src core/test -name '*.java')
TESTS="${*:-$(cd core/test && find . -name '*Test.java' | sed 's|^\./||;s|/|.|g;s|\.java$||' | sort)}"
one() { java -Djava.awt.headless=true ${CLIP:+-Dclip="$CLIP"} -cp "$2:$3" org.junit.runner.JUnitCore "$1" > "$2/log/$1.log" 2>&1 || true; }
export -f one; export CLIP="${CLIP:-}"
printf '%s\n' $TESTS | xargs -P "$(nproc)" -I{} bash -c 'one "$@"' _ {} "$OUT" "$CP"
bad=0
for t in $TESTS; do
  if r=$(grep -E '^OK \(' "$OUT/log/$t.log"); then echo "PASS ${t##*.}: $r"; else bad=1; echo "FAIL ${t##*.}"; grep -vE '^\s+at (org|java|jdk|sun)|^$|^JUnit' "$OUT/log/$t.log"; fi
done
[ -n "$CLIP" ] || echo "NOTE: tests on the real clip were SKIPPED (CLIP not set)"
exit $bad
