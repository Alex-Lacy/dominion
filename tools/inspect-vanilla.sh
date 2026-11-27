#!/usr/bin/env bash
# Prints the parts of Minecraft 26.x that the implementation plan depends on.
# Run after `./gradlew createMinecraftArtifacts`. Output: build/vanilla-report.md
# Uses decompiled sources when a sources jar exists, otherwise javap on the compiled game jar.
set -uo pipefail
OUT=build/vanilla-report.md
V=build/vanilla
mkdir -p "$V"
echo "# Vanilla inspection" > "$OUT"

SRC_JAR=""; BIN_JAR=""
while IFS= read -r j; do
  if unzip -l "$j" 2>/dev/null | grep -q 'net/minecraft/world/level/chunk/ChunkGenerator.java'; then SRC_JAR=${SRC_JAR:-$j}; fi
  if unzip -l "$j" 2>/dev/null | grep -q 'net/minecraft/world/level/chunk/ChunkGenerator.class'; then BIN_JAR=${BIN_JAR:-$j}; fi
done < <(find build .gradle "$HOME/.gradle" -name '*.jar' -size +5M 2>/dev/null | grep -iE 'neoforge|minecraft|neoform|moddev')
echo "Sources jar: \`${SRC_JAR:-none}\`  " >> "$OUT"
echo "Game jar: \`${BIN_JAR:-none}\`" >> "$OUT"
if [ -z "$SRC_JAR$BIN_JAR" ]; then
  echo '```' >> "$OUT"; find build "$HOME/.gradle" -name '*.jar' -size +5M 2>/dev/null | head -40 >> "$OUT"; echo '```' >> "$OUT"
  cat "$OUT"; exit 0
fi

cls() { echo "net/minecraft/$1" | tr '.' '/'; }
section() { echo; echo "## $1"; echo '```'; }
endsec() { echo '```'; }

if [ -n "$SRC_JAR" ]; then
  unzip -q -o "$SRC_JAR" 'net/minecraft/*' -d "$V"
  show() { local f="$V/$(cls "$1").java"; [ -f "$f" ] || { echo "MISSING $1"; return; }; if [ -n "${2:-}" ]; then grep -nE -A${3:-25} "$2" "$f" | head -${4:-90}; else grep -nE '^\s+(public|protected|private|static|abstract|default)[^=;]*\(' "$f" | head -70; fi; }
else
  show() { local c; c=$(cls "$1"); if [ -n "${2:-}" ]; then javap -p -c -cp "$BIN_JAR" "$c" 2>&1 | grep -nE -A${3:-25} "$2" | head -${4:-90}; else javap -p -cp "$BIN_JAR" "$c" 2>&1 | head -70; fi; }
fi
find_class() { unzip -l "${SRC_JAR:-$BIN_JAR}" | grep -E "/$1\.(java|class)$" | awk '{print $4}' | head -3; }

{
section "Where key types live now"; for t in DensityFunction DensityFunctions StructurePlacementType StructurePlacement BiomeSource PortalForcer Raids SnifferEggBlock FrogspawnBlock; do echo "$t: $(find_class $t | tr '\n' ' ')"; done; endsec
section "ChunkGenerator.createReferences (structure start search radius)"; show world.level.chunk.ChunkGenerator 'createReferences' 30 80; endsec
section "NoiseGeneratorSettings"; show world.level.levelgen.NoiseGeneratorSettings; show world.level.levelgen.NoiseGeneratorSettings 'ore_veins|oreVeins|OreVein' 2 20; endsec
section "Where ore veins live (classes named *Vein*, material rules)"; unzip -l "$BIN_JAR" | awk '{print $4}' | grep -E "levelgen/.*([Vv]ein|material/rule/)[^$]*\.class$" | grep -v "\$" | head -60; for c in $(unzip -l "$BIN_JAR" | awk '{print $4}' | grep -E "levelgen/.*[Vv]ein[^$]*\.class$" | grep -v "\$" | sed "s/\.class$//" | head -5); do javap -p -cp "$BIN_JAR" "$c" 2>&1 | head -25; done; endsec
section "Worldgen registries"; javap -p -cp "$BIN_JAR" net/minecraft/core/registries/Registries 2>&1 | grep -iE "STRUCTURE_PLACEMENT|DENSITY_FUNCTION|BIOME_SOURCE|STRUCTURE_TYPE|CHUNK_GENERATOR" | sed "s/net\.minecraft\.[a-z.]*\.//g"; endsec
section "BiomeSource"; show world.level.biome.BiomeSource; endsec
section "StructurePlacement"; show world.level.levelgen.structure.placement.StructurePlacement; endsec
section "Structure"; show world.level.levelgen.structure.Structure; endsec
section "FlowingFluid"; show world.level.material.FlowingFluid; endsec
section "FireBlock"; show world.level.block.FireBlock; endsec
section "HopperBlockEntity"; show world.level.block.entity.HopperBlockEntity; endsec
section "Raids"; show world.entity.raid.Raids; endsec
section "WanderingTrader despawn"; show world.entity.npc.wanderingtrader.WanderingTrader 'despawnDelay|DespawnDelay' 2 30; show world.entity.npc.WanderingTrader 'despawnDelay|DespawnDelay' 2 30; endsec
} >> "$OUT" 2>&1
cat "$OUT"
