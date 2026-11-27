# Dominion

A NeoForge mod for Minecraft 26.3: one supercontinent with every biome once, ore only in vein structures,
scarcity rules per resource, and land claimed in cells that you pay for with goods from the biomes you own.

Design: *Scarcity & Territory: Minecraft World Design* (Claude doc). Build order and milestones: `docs/IMPLEMENTATION_PLAN.md`.

## Status

Milestone 0 skeleton. What's here:

| Path | What |
| --- | --- |
| `core/` | Minecraft-free logic: claim price formula (ported from the design audit), cell grid, claim map with founding and edge contiguity |
| `event/ProtectionEvents` | Break, place, explosion, piston, mob-griefing listeners against the real 26.3 events (off until `enforceProtection=true`) |
| `event/GrowthLockEvents` | Crop, tree, bone meal, breeding and egg-hatch listeners; rules arrive with the scarcity preset |
| `probe/HookProbe` | Compile-time check that the worldgen and code-patch target classes exist in 26.3 |
| `src/test` | JUnit tests that reproduce the audit's numbers (P0 = 4.589 VP on the default world, the claim ladder, 45 h to a fair share) |
| `tools/inspect-vanilla.sh` | Prints the decompiled vanilla code the plan depends on (structure search radius, patch targets) |

## Build

Needs JDK 25.

    ./gradlew build          # compile + unit tests
    ./gradlew runClient      # dev client with the mod
    ./gradlew runServer      # dev server
    ./gradlew runGameTestServer

CI runs `build` on every push. The **Inspect vanilla 26.x** workflow decompiles Minecraft and writes a report;
run it by hand after each Minecraft update.

## Versions

Minecraft 26.3, NeoForge 26.3.0.118, ModDevGradle 2.0.148, Gradle 9.2.1. Pin one version per play season.
