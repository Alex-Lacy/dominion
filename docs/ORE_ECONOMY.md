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
| Gold | 300 | Golden food, powered rails, clocks | 1 | 750 |
| Redstone | 600 | Contraptions, rails, compasses | 4.5 | 334 |
| Lapis | 400 | Enchanting, claim prices | 6.5 | 154 |
| Diamond | 100 | A full set of tools and armour, enchanting table, trades | 1 | 250 |

Fortune adds roughly 1.5 to 2.2x on top, which is a reward for investing in enchanting, not part of the budget.

## Vein shape

A vein is a tilted, flattened ellipsoid (length r, width 0.4r, half height r/6). Ore chance is highest at the core and falls to zero at the edge. The radius is chosen so the core is about 40% ore, which reads as a deposit rather than scattered dust. The vein-size setting spreads the same ore thinner or packs it tighter, never past solid ore and never wider than about a third of a region. 15% of a vein is assumed lost to caves.

In small worlds (few players, small size) regions are too narrow for full-width veins, so veins grow thicker instead (up to 32 blocks tall) and only split into more veins if even that isn't enough. Veins of the same ore are kept apart so they don't share stone; in crowded worlds they may touch at their sparse edges.

## Default 4-player world

| Ore | Veins | Radius | Ore blocks each |
| --- | --- | --- | --- |
| Coal | 9 | 35 | 1,666 |
| Iron | 6 | 37 | 2,000 |
| Copper | 6 | 20 | 286 |
| Gold | 4 | 27 | 750 |
| Redstone | 4 | 21 | 334 |
| Lapis | 4 | 16 | 154 |
| Diamond | 3 | 21 | 333 |

## Checks

- Every group size from 1 to 64 players gets the target ore per player, within 2%.
- Supply is at least 2.4x need for every ore.
- No vein needs more than 90% ore at its core, and none is wider than 128 blocks or a third of its region.
- The ore amount setting doubles total ore when doubled; veins get richer, and only split when they can't hold more.
- A 1-player half-size world still gets its full ore, and plans cleanly on every tested seed.
- Veins of the same ore don't overlap in the default world.
- In CI's generated worlds (4, 16 and 1 player), up to three veins of each ore average 60% to 140% of target (caves take some), none is under 25%, and no ore is within 4 blocks of the ground or seabed.

The season needs are estimates. Tune them after playtests by editing `oreVeins` in `config/dominion-worldgen.toml` (ore blocks per player), or the ore amount slider.
