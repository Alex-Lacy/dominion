# Dominion

A NeoForge mod for Minecraft 26.3: one supercontinent with every biome once, ore only in vein structures,
scarcity rules per resource, and land claimed in cells that you pay for with goods from the biomes you own.

Design: *Scarcity & Territory: Minecraft World Design* (Claude doc). Build order and milestones: `docs/IMPLEMENTATION_PLAN.md`.

## Status

Milestone 1 (worldgen). Create a world, set **World Type** to **Dominion**, and press **Customize** to set players, world size, land, ore amount and vein size. The world is sized for the group: 4 players get a continent about 1,300 blocks across, 16 players about 2,600, with land and ore veins growing in step.

### Looking around a Dominion world (operators)

| Command | What it does |
| --- | --- |
| `/dominion where` | Which region you're in, its climate band and centre |
| `/dominion regions` | Every region with its centre, north to south |
| `/dominion tp <biome>` | Teleport to the centre of that biome's region |
| `/dominion vein <ore> [n]` | Teleport above the n-th vein of that ore (nearest the centre first) and print its depth |
| `/dominion flyspeed <x>` | Flying speed multiplier (1 is normal) |
| `/dominion strip <radius>` | Removes every block that isn't ore within the radius (up to 48), so veins hang in the air. Can't be undone |
| `/dominion strip vein <ore> [n]` | Strips a whole vein's box and puts you above it |
| `/dominion map` | Write `dominion-map.png` (biomes, ore veins as black dots, north up) into the world folder |

Every new Dominion world also writes `dominion-map.png` into its world folder when it's created.

### Settings

`config/dominion-worldgen.toml` (created on first launch) holds the defaults the Customize screen starts from, and the settings a dedicated server uses: players, world size, how much of the world is land, ore amount, vein size, the biome list (with each biome's climate band and terrain: wetland, flat, rolling, hills, plateau, mountains, peaks) and the ore veins (count per home biome, radius, home biomes). A world keeps the settings it was created with, so editing the file never changes an existing map.

What's here:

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

Every push to `main` builds the jar, runs the unit tests and the in-game tests on a headless server, generates a Dominion world (seed 20261127) on a headless server and checks it, and publishes a release only if all of them pass.

The generated-world check also confirms that terrain follows the biomes (in the last run, peaks averaged y 142, mountains 123 and flat regions 67), that beaches, stony shores, rivers, lush caves, dripstone caves and deep dark all appear, and that the regions and veins the commands jump to exist. Scattered ore is removed only in Dominion worlds.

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
