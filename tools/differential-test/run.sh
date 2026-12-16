#!/usr/bin/env bash
# Differential test: runs the ORIGINAL BotDriver loop (original/BotDriver.java, only mechanically
# rewritten to use a simulated clock and a fake java.awt.Robot - the loop body is untouched) and the
# Java port (app/src/main/java/.../core) on identical random frames at identical simulated times,
# and asserts that both press exactly the same keys at exactly the same moments.
#
# Needs a JDK (17+). Usage:  tools/differential-test/run.sh
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

mkdir -p "$WORK/core" "$WORK/cls"
javac --release 17 -d "$WORK/core" "$ROOT"/app/src/main/java/app/karatekido/bot/core/*.java

# Mechanical rewrite of the original: class name, clock source, sleep. Nothing else.
sed -e 's/public class BotDriver/public class OriginalBot/' \
    -e 's/Instant\.now()/SimClock.now()/g' \
    -e 's/TimeUnit\.MILLISECONDS\.sleep(/SimClock.sleep(/g' \
    "$ROOT/original/BotDriver.java" > "$WORK/OriginalBot.java"

cp "$ROOT"/tools/differential-test/*.java "$WORK/"
javac --release 17 -cp "$WORK/core" -d "$WORK/cls" \
    "$WORK"/SimClock.java "$WORK"/StopSim.java "$WORK"/Robot.java "$WORK"/OriginalBot.java "$WORK"/Diff.java
java -cp "$WORK/cls:$WORK/core" Diff
