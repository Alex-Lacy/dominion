# Ore economy

How much ore a Dominion world holds, and why. The numbers live in `planner/OreEconomy.java`; the checks in `src/test/.../OreEconomyTest.java` run on every build.

## Rule

For each ore: **ore blocks per player = season need x 2.5 / items per block**. A world holds players x that x the ore amount setting, split evenly over its veins. Vein count grows with players (veins per home region are written for 4 players), so each player gets the same ore whatever the group size.

Supply is 2.5x need on purpose. Scarcity in Dominion comes from **where** ore is (each ore lives in two or three home regions), not from how little there is. With 2.5x, the owners of a deposit always have a surplus to trade, and a player without one can buy what they need instead of quitting. That is the fun-and-balance trade-off: plenty to go around, but you have to deal for it.

## Season need per player (16 weeks)

| Ore | Items | Main uses | Items per block (no Fortune) | Ore blocks per player |
| --- | --- | --- | --- | --- |
| Coal | 1,500 | Smelting, torches, claim prices | 1 | 3,750 |
| Iron | 1,200 | Tools, armour, buckets, rails, hoppers, anvils | 1 | 3,000 |
| Copper | 600 | Building blocks, lightning rods, bulbs | 3.5 | 429 |
| Gold | 250 | Golden food, powered rails, clocks (kept under need: nether gold ore is open to all) | 1 | 625 |
| Redstone | 600 | Contraptions, rails, compasses | 4.5 | 334 |
| Lapis | 400 | Enchanting, claim prices | 6.5 | 154 |
| Diamond | 100 | A full set of tools and armour, enchanting table, trades | 1 | 250 |

Fortune adds roughly 1.5 to 2.2x on top, which is a reward for investing in enchanting, not part of the budget.

## Vein count and shape

Rare ores have **fewer veins than players**, so not everyone can own one: for 4 players there are 2 diamond, 2 gold, 2 redstone and 2 lapis veins, against 6 coal, 4 iron and 3 copper. Counts grow in step with players up to 4, then with the square root, each vein getting bigger so ore per player stays the same (16 players get 4 diamond veins). Coal and iron are the everyday ores, so they keep step with players up to 8 (8 players get 12 coal veins and 8 iron, one iron vein each) and only then grow with the square root (16 players get 17 coal and 11 iron). They stop at 8 because more veins no longer fit three claim cells apart inside their home biomes. Size a world for the group you expect by the end of the season, not the number who start: late joiners need unclaimed land and veins too. When an ore has fewer veins than home regions, the world's seed picks which homes get one, and `/claim` only lists veins that really exist where you stand.

Veins are **upright ore bodies** by default: an ellipsoid about 1.6 times as tall as it is long and 0.7 times as wide, the kind of deposit you dig a quarry down into. Ore chance is highest at the core and falls to zero at the edge; the size is chosen so the core is about 40% ore. A vein always stays at least 12 blocks under the lowest ground or seabed above it and above the bedrock layers; under low ground (a coast, a valley) a tall vein is squashed to fit and made richer to keep its ore.

Settings (Customize screen and `config/dominion-worldgen.toml`):

- `veinCount` (Veins): below 1, fewer and bigger veins; above 1, more and smaller. The total ore stays the same.
- `veinShape` (Vein shape): 1 upright (default), 0 flat wide seams (the old shape), or anything between.
- `veinSize`: spreads the same ore thinner or packs it tighter.
- `oreAmount`: more or less ore in every vein.

## Default 4-player world

| Ore | Veins | Size (long x wide x tall) | Ore blocks each |
| --- | --- | --- | --- |
| Coal | 6 | 32 x 22 x 52 | 2,500 |
| Iron | 4 | 34 x 24 x 54 | 3,000 |
| Copper | 3 | 20 x 14 x 32 | 572 |
| Gold | 2 | 24 x 17 x 40 | 1,250 |
| Redstone | 2 | 20 x 14 x 32 | 668 |
| Lapis | 2 | 16 x 11 x 26 | 308 |
| Diamond | 2 | 18 x 13 x 28 | 500 |

## Checks

- Every group size from 1 to 64 players gets the target ore per player, within 2%, at every vein count and shape setting.
- Diamonds, gold, redstone and lapis have fewer veins than players at 2, 4, 8 and 16 players; 4 players get at most 2 diamond veins.
- Upright veins are taller than they are long, flat ones are not, and none is taller than 96 blocks.
- Worlds made before the vein rework keep their flat veins exactly where they were.
- Supply is at least 2.4x need for every ore.
- No vein needs more than 90% ore at its core, and none is wider than 128 blocks or a third of its region.
- The ore amount setting doubles total ore when doubled; veins get richer, and only split when they can't hold more.
- A 1-player half-size world still gets its full ore, and plans cleanly on every tested seed.
- Veins of the same ore don't overlap in the default world.
- In CI's generated worlds (4, 16 and 1 player), up to three veins of each ore average 60% to 140% of target (caves take some), none is under 25%, and no ore is within 4 blocks of the ground or seabed.

The season needs are estimates. Tune them after playtests by editing `veins` in `config/dominion-worldgen.toml` (veins for 4 players and ore blocks per player), or the sliders.
