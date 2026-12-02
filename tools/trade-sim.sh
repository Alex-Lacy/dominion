#!/usr/bin/env bash
# Simulates trade on planned worlds with the mod's own planner and price code (no Minecraft needed).
# Usage: tools/trade-sim.sh [players=4] [worlds=200] [compact|seeker]     (JAVA_OPTS="-Dold=true -Ditems=30")
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
out="$(mktemp -d)"
trap 'rm -rf "$out"' EXIT
mkdir -p "$out/stub/org/jspecify/annotations"
cat > "$out/stub/org/jspecify/annotations/Nullable.java" <<'J'
package org.jspecify.annotations;
import java.lang.annotation.*;
@Target({ElementType.TYPE_USE}) public @interface Nullable {}
J
src="$root/src/main/java/io/github/alexlacy/dominion"
javac -nowarn -d "$out/classes" "$out/stub/org/jspecify/annotations/Nullable.java" "$src"/core/*.java "$src"/planner/*.java "$root/tools/TradeSim.java"
java ${JAVA_OPTS:-} -cp "$out/classes" TradeSim "$root" "${1:-4}" "${2:-200}" "${3:-compact}"
