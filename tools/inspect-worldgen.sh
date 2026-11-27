#!/usr/bin/env bash
# Dumps the 26.x worldgen APIs and vanilla data files that milestone 1 builds on. Output: build/worldgen-report.md
set -uo pipefail
OUT=build/worldgen-report.md
JAR=$(find build/moddev/artifacts -name 'minecraft-patched-*.jar' | head -1)
J() { echo; echo "### javap $1"; echo '```'; javap -p -cp "$JAR" "$1" 2>&1 | grep -v 'lambda\$' | sed 's/net\.minecraft\.[a-z.]*\.//g' | head -${2:-60}; echo '```'; }
D() { echo; echo "### $1"; echo '```json'; unzip -p "$JAR" "$1" 2>&1 | head -c ${2:-3000}; echo; echo '```'; }
L() { echo; echo "### ls $1"; echo '```'; unzip -Z1 "$JAR" | grep "^$1" | head -${2:-80}; echo '```'; }
{
echo "# Worldgen report"
L data/minecraft/worldgen/world_preset/
D data/minecraft/worldgen/world_preset/normal.json
D data/minecraft/worldgen/noise_settings/overworld.json 2500
L data/minecraft/worldgen/material_rule/ 60
D data/minecraft/worldgen/material_rule/overworld/iron_ore_vein.json 1500
D data/minecraft/worldgen/material_rule/overworld.json 2500
L data/minecraft/worldgen/density_function/overworld/ 60
D data/minecraft/worldgen/density_function/overworld/continents.json 1000
L data/minecraft/tags/worldgen/biome/is_overworld 5
L data/minecraft/worldgen/structure_set/ 40
D data/minecraft/worldgen/structure_set/villages.json 1200
D data/minecraft/worldgen/placed_feature/ore_iron_upper.json 800
L data/minecraft/worldgen/placed_feature/ore_ 60
L data/minecraft/worldgen/multi_noise_biome_source_parameter_list/ 10
J net/minecraft/world/level/levelgen/densityfunction/DensityFunction 60
J 'net/minecraft/world/level/levelgen/densityfunction/DensityFunction$FunctionContext' 30
J 'net/minecraft/world/level/levelgen/densityfunction/DensityFunction$SimpleFunction' 30
J 'net/minecraft/world/level/levelgen/densityfunction/DensityFunction$Visitor' 20
J net/minecraft/world/level/biome/FixedBiomeSource 40
J net/minecraft/world/level/biome/CheckerboardColumnBiomeSource 40
J net/minecraft/world/level/biome/BiomeResolver 20
J 'net/minecraft/world/level/biome/Climate$Sampler' 30
J net/minecraft/world/level/levelgen/structure/Structure 70
J 'net/minecraft/world/level/levelgen/structure/Structure$GenerationContext' 30
J 'net/minecraft/world/level/levelgen/structure/Structure$GenerationStub' 20
J 'net/minecraft/world/level/levelgen/structure/Structure$StructureSettings' 30
J net/minecraft/world/level/levelgen/structure/StructureType 20
J net/minecraft/world/level/levelgen/structure/StructurePiece 60
J net/minecraft/world/level/levelgen/structure/pieces/StructurePieceSerializationContext 20
J net/minecraft/world/level/levelgen/structure/pieces/StructurePieceType 20
J net/minecraft/world/level/levelgen/structure/pieces/StructurePiecesBuilder 20
J net/minecraft/world/level/levelgen/structure/placement/RandomSpreadStructurePlacement 40
J net/minecraft/world/level/chunk/ChunkGeneratorStructureState 40
J net/minecraft/world/level/levelgen/material/rule/MaterialRule 30
J net/minecraft/world/level/levelgen/material/rule/SequenceRule 20
J net/minecraft/world/level/levelgen/material/rule/OreVeinRule 30
J net/minecraft/world/level/levelgen/presets/WorldPreset 30
J net/minecraft/core/registries/BuiltInRegistries 400
} > "$OUT" 2>&1
echo "report lines: $(wc -l < $OUT)"
