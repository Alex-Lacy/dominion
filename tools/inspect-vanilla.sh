#!/usr/bin/env bash
# Prints the parts of decompiled Minecraft 26.x that the implementation plan depends on.
# Run after `./gradlew createMinecraftArtifacts`. Output: build/vanilla-report.md
set -uo pipefail
OUT=build/vanilla-report.md
mkdir -p build/vanilla
JAR=$(find build .gradle "$HOME/.gradle" -name '*sources*.jar' 2>/dev/null | grep -iE 'neoforge|minecraft' | head -1)
echo "# Vanilla inspection" > "$OUT"
echo "Sources jar: \`${JAR:-not found}\`" >> "$OUT"
if [ -z "${JAR}" ]; then
  echo "Candidates:" >> "$OUT"; find build "$HOME/.gradle" -name '*.jar' 2>/dev/null | grep -iE 'neoforge|minecraft' | head -40 >> "$OUT"
  cat "$OUT"; exit 0
fi
unzip -q -o "$JAR" 'net/minecraft/*' -d build/vanilla
V=build/vanilla

src() { find "$V" -name "$1.java" | head -1; }
section() { echo; echo "## $1"; echo '```java'; }
endsec() { echo '```'; }
methods() { local f; f=$(src "$1"); [ -n "$f" ] || { echo "MISSING $1"; return; }; echo "// $f"; grep -nE '^\s+(public|protected|private|static|abstract|default)[^=;]*\(' "$f" | head -${2:-80}; }
around() { local f; f=$(src "$1"); [ -n "$f" ] || { echo "MISSING $1"; return; }; echo "// $f : $2"; grep -nE -A${3:-30} "$2" "$f" | head -${4:-120}; }

{
section "Structure start search radius (ChunkGenerator.createReferences)"; around ChunkGenerator 'void createReferences' 25 60; endsec
section "Other radius uses in ChunkGenerator"; f=$(src ChunkGenerator); grep -nE '\b8\b|range|radius' "$f" | head -40; endsec
section "StructureCheck"; methods StructureCheck 40; endsec
section "NoiseGeneratorSettings fields"; around NoiseGeneratorSettings 'record NoiseGeneratorSettings' 20 40; grep -n 'ore_veins_enabled\|oreVeinsEnabled' "$(src NoiseGeneratorSettings)"; endsec
section "BiomeSource"; methods BiomeSource 40; endsec
section "DensityFunction"; methods DensityFunction 60; endsec
section "StructurePlacement"; methods StructurePlacement 40; endsec
section "Structure"; methods Structure 50; endsec
section "FlowingFluid (fluids into claims)"; methods FlowingFluid 80; endsec
section "FireBlock (fire spread)"; methods FireBlock 60; endsec
section "HopperBlockEntity"; methods HopperBlockEntity 60; endsec
section "Raid / Raids (raid start)"; methods Raids 40; around Raid 'createOrExtendRaid|absorbRaidOmen' 5 40; endsec
section "PortalForcer (portal exits)"; methods PortalForcer 30; endsec
section "Dispense behaviours"; ls "$V/net/minecraft/core/dispenser" 2>/dev/null | head -40; endsec
section "Sniffer / Turtle / Frog egg hatching"; around SnifferEggBlock 'hatch|spawn' 3 30; around TurtleEggBlock 'hatch|spawn' 3 30; around FrogspawnBlock 'hatch|spawn' 3 30; endsec
section "WanderingTrader despawn"; around WanderingTrader 'despawnDelay' 2 40; endsec
} >> "$OUT" 2>&1
cat "$OUT"
