# Dominion — Implementation Plan

Nov 27, 2026 · AL. Live version: https://claude.ai/artifact/KXwsy2M6o5P8efioCeNxhP (this file is a copy).

## Summary

Build Dominion in six milestones, worldgen and claims first, and hold the first test weekend after milestone 4 (about 8 to 10 weeks of part-time work). The two prototypes go first because they carry the most risk and everything else sits on top of them: scarcity rules need the region map, and protection rules need claims.

- **Worldgen first** because it is the part we can't patch later. Once a world is generated, its continent and veins are fixed, so the planner has to be right before anyone plays.
- **Claims second** because the price formula is already audited in Python. Porting it with the same numbers gives a fast, testable win.
- **Every milestone ends with a check you can run**: Java unit tests that repeat the audit's numbers, in-game GameTests, and a short manual script.

Checking the real 26.3 code confirmed the 8-chunk vein size limit and changed four things: vanilla ore veins are now switched off by overriding two material rules, block-break protection uses a renamed event, tree growth at borders can use an event instead of a code patch, and egg-laying animals need an extra breeding check.

## Platform and project setup

Target **Minecraft 26.3 on NeoForge 26.3.0.118**, and pin that pair for the first play season. 26.4 is already being ported on NeoForge's side, so moving up is a deliberate step between seasons, not mid-season.

| Piece | Version or choice | Why |
| --- | --- | --- |
| Minecraft | 26.3 | Latest release with a stable NeoForge |
| NeoForge | 26.3.0.118 | Current MDK build (Nov 25, 2026) |
| Build | ModDevGradle 2.0.148, Gradle 9.2.1 | What the official 26.3 MDK uses |
| Java | 25 | Mojang ships Java 25 with 26.3 |
| Repo | [Alex-Lacy/dominion](https://github.com/Alex-Lacy/dominion) (private) | Skeleton with CI already in place |

The repo splits Minecraft-free logic from game code. Everything in `core/` (price formula, cells, claim rules, and later the region planner) is plain Java with fast unit tests. The `event/` and later `worldgen/` packages are thin layers over NeoForge and vanilla.

- `core/`: claim price formula ported from the audit, cell grid, claim map with founding and edge contiguity
- `event/`: protection and growth-lock listeners, typed against the real 26.3 events
- `probe/`: a compile-time list of vanilla classes the plan depends on, so a Minecraft update that moves one fails the build
- `tools/inspect-vanilla.sh` and its CI workflow: decompiles Minecraft and prints the code we patch or rely on

The design audit stays the source of truth for numbers. The Java tests check the same constants the audit uses (P0 = 4.589 VP on the default world, the claim ladder, 45 hours to a fair share), so a tuning change has to pass both.

## Build order and milestones

Six milestones take Dominion from an empty repo to a playable test weekend; M1 to M4 are the design's Phase 1 MVP. Weeks are rough guesses for part-time work, counted from the start of M1.

1. **M0: Skeleton and dev loop (done).** Repo, CI build, unit tests for the price formula, protection and growth listeners typed against 26.3, vanilla inspection workflow. Every push to main also runs the in-game tests on a headless server and publishes the jar as a GitHub release. Left for you: drop the jar into a NeoForge 26.3 profile in the Modrinth App or Prism (no Java or Git install needed) and check it loads.
2. **M1: Worldgen prototype (weeks 1 to 3).**
   - Region planner in `core/`: continent outline from noise, about 38 regions on a climate gradient, compatibility rules, start regions, re-roll check. Pure Java, so it's tested without starting Minecraft.
   - A custom BiomeSource that returns each region's biome, and a DensityFunction type that feeds continentalness from the planner so land and ocean land where planned.
   - Ore off: override the two vanilla ore-vein material rules with an empty rule, plus `remove_features` biome modifiers for every ore feature.
   - One vein structure type (coal seam first, then the diamond pipe) and a StructurePlacement type that puts the exact configured count in each home region.
   - A `/dominion map` command that writes the region map as a PNG.
3. **M2: Claims prototype (done except the claim table screen; `/claim` and `/claim pay` stand in).**
   - Claim map saved with the world (SavedData), synced to clients.
   - Founding Stone item: 3 x 3 cells, distance rule, scouting window.
   - Claim table block with a price screen: live price from `ClaimPricing`, item slots from the tribute lists. Tribute crates became the table's storage: chests and barrels within 4 blocks, in your own land, count toward a price.
   - Turn on protection: break, place, containers, PvP by zone, explosions, pistons, mob griefing. Wilderness placed blocks decay.
4. **M3: Scarcity preset and growth lock (done: growth, breeding and hatchlings, loot, villager and wandering trader gates).**
   - Preset loader reads the audit's `preset.json` format and generates biome modifiers, loot gates, type-locked villager trades, trader stock and exact-material recipes as a datapack at world creation.
   - Growth and breeding rules fill in `GrowthRules`. Egg-laying animals are caught when the baby joins the world.
   - Wandering trader timer counted in world time.
5. **M4: Border edge cases (done).** The code patches: fluids, fire, hoppers, dispensers, raids, portal exits. Falling blocks at borders. Tree growth across borders through the grow event. Animal crowd limit and a lag watchdog (`/dominion lag`, lag.csv).
6. **M5: Test weekend 1 (playtest CSV logs, BlueMap markers and `/dominion pregen` done).** Pre-generated world, BlueMap markers for borders and regions, logging of claims and trades. See the test-weekend plan below.

After the weekend, Phase 2 (deeds, neglect, contests, treaties, ocean claims) and Phase 3 (partitioned Nether, villages as factions) start only if the core loop proved fun.

## How to verify each milestone

A milestone is done when its automated checks pass in CI and its manual script works on a dev server. Three kinds of check cover it: unit tests for `core/`, NeoForge GameTests for in-world rules, and a short scripted session.

| Milestone | Automated checks | Manual check |
| --- | --- | --- |
| M0 | CI build green; price tests match the audit (P0 4.589 VP, ladder, 45 h); `HookProbe` compiles | The released jar loads in a launcher profile with Dominion in the mod list |
| M1 | Planner tests on 200 seeds: every configured biome exactly once, no frozen next to arid, every resource home exists, starts spread apart. Vein placement test: exact count per home region | Make a world sized for the group, pre-generate it, view the PNG map. A block scan finds zero ore outside vein structures, and every vein type at least once |
| M2 | `ClaimMap` and pricing tests; GameTests: outsider can't break, place, open chests or blow up blocks in a claim; owner can | Found, claim 5 cells, check the price screen against the audit ladder (57 jungle logs, then 69 lapis, ...) |
| M3 | Preset loader test: generated datapack parses; audit's data checks re-run on the same preset. GameTests: wheat won't grow outside its band, cows won't breed in a swamp, cleric trades follow villager type | Walk a villager and a cow across bands and try to break the rules |
| M4 | One GameTest per row of the design's grief table (fluids, fire, pistons, hoppers, dispensers, falling blocks, raids, portals) | A red-team hour: try every grief route against a claimed base |
| M5 | Server boots on the pinned version; TPS above 18 with 6 players on a pre-generated world | The test weekend itself |

Re-run the Python audit whenever a number in config or preset changes, and keep `ClaimPricingTest` in step with it.

## Open technical risks, checked against 26.3 code

The vein size limit is confirmed and every hook the plan needs exists in 26.3, but six things changed since 1.21, the biggest being how vanilla ore veins are switched off. I checked NeoForge's 26.3 source (main branch, Nov 25, 2026) and the decompiled 26.3 game jar from the repo's CI, and the skeleton's listeners compile against the real classes.

**Vein size: confirmed.** In 26.3, `ChunkGenerator.createReferences` still searches 8 chunks around each chunk for structure starts. A vein can reach about 128 blocks from its centre, about 250 blocks across, as the design assumed.

**The 17 hooks known only from 1.21**

| Hook | 26.3 result | What changes |
| --- | --- | --- |
| Block break protection | Renamed | `BlockEvent.BreakEvent` is now `event.level.block.BreakBlockEvent`; it can notify the client when cancelled |
| Block place, right-click, PvP damage | Same | `EntityPlaceEvent`, `RightClickBlock`, `LivingIncomingDamageEvent` |
| Crop growth lock | Same | `CropGrowEvent.Pre` covers crops, stems, berries, cactus, sugar cane, bamboo, cocoa, chorus, nether wart, kelp and vines |
| Sapling lock | Same | `BlockGrowFeatureEvent` covers trees (azalea and mangrove included), mushrooms and fungi |
| Bone meal lock | Same | `BonemealEvent` now covers dispensers too |
| Breeding lock | Gap | `BabyEntitySpawnEvent` misses turtles, frogs and sniffers, which lay eggs. Fix: cancel the hatchling on `EntityJoinLevelEvent` |
| Entity and server tick handlers | Same | `EntityTickEvent`, `ServerTickEvent`, `LevelTickEvent` |
| Mob drop gating | Same | Global loot modifiers and `LootTableIdCondition` |
| Vanilla ore veins off | Changed | The `ore_veins_enabled` switch is gone. Veins are now material rules (`material_rule/overworld/iron_ore_vein` and `copper_ore_vein`). Our datapack overrides those two files with an empty rule, still data only |
| Vein structures | Same | `StructureType` registry and `Structure.biomes()` |
| Exact counts per region | Changed, easier | `StructurePlacement` is now an interface; we implement `isStructureChunk(state, chunkX, chunkZ)` and a codec. `StructurePlacementType` is gone |
| Supercontinent shape | Moved | `DensityFunction` moved to `levelgen.densityfunction`; ours feeds the noise router's continents input |
| One region per biome | Same | `BiomeSource`: implement `collectPossibleBiomes`, `createResolver` and a codec |
| Exact-material recipes | Same | Data only |
| Claim table and screen | Same | `IMenuTypeExtension.create`, payloads through `RegisterPayloadHandlersEvent` |
| Server config | Changed | `ModConfig.Type.SERVER` is gone; the skeleton uses `SYNCED` |

**The 7 code patches.** All target methods exist in 26.3, and one patch can likely become an event instead.

- Fluids: patch `FlowingFluid.spreadTo` (NeoForge only has events for sources and fluid-made blocks, not flow).
- Fire: patch `FireBlock.tick` and `checkBurnOut`.
- Hoppers: in 26.3 hoppers go through NeoForge's transfer hooks, so the patch targets `suckInItems` and NeoForge's own code, which should break less often.
- Dispensers: wrap the dispense behaviours.
- Raids: patch `Raids.createOrExtendRaid(player, pos)`, which hands us both the player and the village.
- Portal exits: patch `PortalForcer`. Separately, `PortalSpawnEvent` can stop anyone lighting a portal in foreign land.
- Tree growth across borders: probably no patch. `BlockGrowFeatureEvent` gives the position, so we cancel trees within a few blocks of a border.

**Other risks**

- Version churn: NeoForge is already porting 26.4. Stay on 26.3 for the first season and rerun the CI inspection before any upgrade.
- Terrain quality on vanilla noise is unknown until M1's first worlds; budget a day to borrow ideas from Tectonic's code (MIT).
- Pre-generation time grows fast with region size (2.5 million chunks at the largest size), so the test weekend uses the smallest map.

## Test-weekend plan

The first weekend tests one question: does uneven land plus priced claims make 4 to 6 players trade within the first few hours? Everything else (wars, deeds, the Nether split) waits.

**Setup, the week before**

- World sized for the group from the Customize screen (4 to 6 players gives regions of 192 to 235 blocks and a continent about 1,300 to 1,600 blocks across), pre-generated, so cells are 4 x 4 chunks with about 115 cells per player.
- Scarcity preset as audited. End closed, Nether open as a commons.
- Server on the pinned 26.3 and NeoForge build, with BlueMap showing borders and regions. Each player gets the client mod jar from CI.
- Logging on: every claim (player, cell, price, items paid), every player-to-player item handover, and hourly TPS. Logs go to CSV so they feed back into the audit.

**Schedule**

| When | Session | What we watch |
| --- | --- | --- |
| Friday evening, 1 h | Install, scouting window, founding | Does everyone find a start they like within 30 minutes? |
| Saturday, 3 h | Free play | Claims in the first hour (audit target: 3 to 8). Time to the first trade |
| Saturday evening, 1 h | Red team: everyone tries to grief a volunteer's base | Every route that gets through, against the grief table |
| Sunday, 3 h | Free play, market hub open | Which goods people lack most; whether anyone stalls on a price |
| Sunday, 30 min | Debrief | Fun, frustration, and the one rule each player would change |

**Pass criteria for moving to Phase 2**

- Every player trades at least twice without being told to.
- Claims per hour land within 30% of the audit's curve.
- No grief route from the red team survives a fix.
- At least half the players want to keep the world going.

After the weekend, load the claim CSV into the audit, retune `hours_to_fair_share` and the tribute lists, and rerun both test suites before the next weekend.
