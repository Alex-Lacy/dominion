# Dominion

A NeoForge mod for Minecraft 26.3: one supercontinent with every biome once, ore only in vein structures,
scarcity rules per resource, and land claimed in cells that you pay for with goods from the biomes you own.

Design: *Scarcity & Territory: Minecraft World Design* (Claude doc). Build order and milestones: `docs/IMPLEMENTATION_PLAN.md`.

## Status

Milestone 1 (worldgen) first pass. Create a world, set **World Type** to **Dominion Supercontinent**. What's here:

| Path | What |
| --- | --- |
| `core/` | Minecraft-free logic: claim price formula (ported from the design audit), cell grid, claim map with founding and edge contiguity |
| `event/ProtectionEvents` | Break, place, explosion, piston, mob-griefing listeners against the real 26.3 events (off until `enforceProtection=true`) |
| `event/GrowthLockEvents` | Crop, tree, bone meal, breeding and egg-hatch listeners; rules arrive with the scarcity preset |
| `probe/HookProbe` | Compile-time check that the worldgen and code-patch target classes exist in 26.3 |
| `gametest/` | In-game tests run headless in CI: outsiders can't break blocks in a claim, explosions spare claims, mobs can't grief, pricing matches the audit |
| `planner/` | Minecraft-free continent planner: one supercontinent, every surface biome once, cold north to hot south, an offshore mushroom island, and the chunks where each ore vein goes |
| `worldgen/` | The Dominion world type: biome source and continent shape driven by the planner, vanilla ore veins and scattered ore removed, planned ore-vein structures, and `WorldgenSmoke` (a headless server in CI that generates a world, checks it and renders its map) |
| `src/test` | JUnit tests that reproduce the audit's numbers (P0 = 4.589 VP on the default world, the claim ladder, 45 h to a fair share) |
| `tools/inspect-vanilla.sh` | Prints the decompiled vanilla code the plan depends on (structure search radius, patch targets) |

## Install (no Java or Git needed)

1. Open the latest release under **Releases** on GitHub and download `dominion-*.jar`.
2. In the Modrinth App or Prism Launcher, create a profile for Minecraft 26.3 with NeoForge 26.3.0.118 or a newer 26.3.0.x.
3. Put the jar in that profile's `mods` folder and start the game.

Every push to `main` builds the jar, runs the unit tests and the in-game tests on a headless server, generates a Dominion world (seed 20261127) on a headless server and checks it, and publishes a release only if all of them pass. Each release includes the map of that generated world.

Known limits of the first pass: terrain height is still vanilla noise apart from the continent outline, so a mountain biome can sit on gentle ground; there are no rivers, beaches or cave biomes yet; and removing scattered ore applies to every overworld while the mod is installed, not just Dominion worlds.

## Build from source

Needs JDK 25.

    ./gradlew build          # compile + unit tests
    ./gradlew runClient      # dev client with the mod
    ./gradlew runServer      # dev server
    ./gradlew runGameTestServer

CI runs `build` on every push. The **Inspect vanilla 26.x** workflow decompiles Minecraft and writes a report;
run it by hand after each Minecraft update.

## Versions

Minecraft 26.3, NeoForge 26.3.0.118, ModDevGradle 2.0.148, Gradle 9.2.1. Pin one version per play season.
