#!/usr/bin/env bash
# Reproducible-build check (T6.7). Run it in a FRESH clone to prove the project builds with no property edits:
#   git clone <repo> /tmp/fresh && bash /tmp/fresh/docs/remediation/verify/build-check.sh
# 1. nbproject/project.properties: no duplicate keys, only repo-relative jar paths, every javac.classpath jar exists.
# 2. src/java compiles with javac --release 8 against exactly that classpath plus the Servlet 3.1 API
#    (the server provides it in NetBeans). Tomcat's own jars are NOT on the classpath, so a compile that needs
#    them (for example Tomcat JULI) fails here, as it would on a machine whose NetBeans lacks them.
# 3. test/ compiles against javac.test.classpath and every *Test class passes (JUnit 4).
# It does not run Ant or NetBeans (they need a local Tomcat home); it checks what a fresh machine would trip over.
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$HERE/../../.." && pwd)"
LIBS="${AISH_LIBS:-${TMPDIR:-/tmp}/aish-libs}"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

if command -v cygpath >/dev/null 2>&1; then
  win() { cygpath -m "$1"; }
else
  win() { echo "$1"; }
fi

mkdir -p "$LIBS"
[ -s "$LIBS/servlet-api.jar" ] || curl -sSfL -o "$LIBS/servlet-api.jar" https://repo1.maven.org/maven2/javax/servlet/javax.servlet-api/3.1.0/javax.servlet-api-3.1.0.jar

echo "== project.properties and project.xml"
mkdir -p "$WORK/check"
javac -encoding UTF-8 -d "$(win "$WORK/check")" "$(win "$HERE/BuildCheck.java")"
java -cp "$(win "$WORK/check")" BuildCheck "$(win "$ROOT")" | tr -d '' > "$WORK/cp.txt"
CP="$(sed -n 1p "$WORK/cp.txt")"
TEST_CP="$(sed -n 2p "$WORK/cp.txt")"
case "$CP" in *";"*) SEP=";";; *) SEP=":";; esac

echo "== compiling src/java against javac.classpath + servlet-api"
mkdir -p "$WORK/out"
find "$ROOT/src/java" -name '*.java' | while read -r f; do win "$f"; done > "$WORK/srcs.txt"
if javac --release 8 -encoding UTF-8 -nowarn -cp "$CP$SEP$(win "$LIBS/servlet-api.jar")" -d "$(win "$WORK/out")" "@$(win "$WORK/srcs.txt")" 2> "$WORK/javac.log"; then
  echo "   ok: $(find "$WORK/out" -name '*.class' | wc -l) classes"
else
  grep -v '^Note:' "$WORK/javac.log" | head -30
  echo "BUILD-CHECK FAIL: src/java does not compile with the project classpath"
  exit 1
fi
echo "== compiling and running the unit tests in test/ (T7.1)"
mkdir -p "$WORK/testout"
find "$ROOT/test" -name '*.java' | while read -r f; do win "$f"; done > "$WORK/testsrcs.txt"
RUN_CP="$(win "$WORK/testout")$SEP$(win "$WORK/out")$SEP$CP$SEP$TEST_CP$SEP$(win "$LIBS/servlet-api.jar")"
javac --release 8 -encoding UTF-8 -nowarn -cp "$RUN_CP" -d "$(win "$WORK/testout")" "@$(win "$WORK/testsrcs.txt")"
# the classes NetBeans would run: **/*Test.java
CLASSES="$(cd "$ROOT/test" && find . -name '*Test.java' | sed 's|^\./||; s|\.java$||; s|/|.|g' | sort)"
java -cp "$RUN_CP" org.junit.runner.JUnitCore $CLASSES
echo "== BUILD CHECK PASSED"
