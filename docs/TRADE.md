# Trade

Why players trade in a Dominion world, the rules that make sure they can, and how it's checked. The rules live in `planner/ClaimQuote.java` (`foreignOffers`), `planner/Holdings.java` and `core/TributePicker.java`; the checks in `src/test/.../planner/TradeTest.java` run on every build, and `tools/trade-sim.sh` measures whole games.

## Three conditions

A trade between two players happens only when all three hold:

1. **Difference.** One has something the other can't make. If both can make it, nobody trades for it.
2. **Both ways.** The other has something to give back. A player with nothing anyone lacks can't buy.
3. **Like value.** What each gives is worth about the same, or the deal doesn't close.

Scarcity (homes for every good, fewer ore veins than players) gives the first. The claim price gives the other two: it makes every player a buyer of every other player's goods, in like amounts.

## What a claim price asks for

From a player's third claim, 15% to 35% of the price is **foreign goods**.

- **Truly foreign.** A good only counts if the buyer can't make it on their own land and another player can make it on theirs. "Make" follows the scarcity preset: a crop, log or block needs one of its homes among the player's cells; an ore needs a vein of that ore reaching into their cells (the right biome without the vein isn't enough); leather, wool, hides and feathers need the animal's breeding home. Goods anyone can get anywhere (emeralds, mushrooms, gravel) are never asked.
- **Suppliers in turn.** Each claim asks one other player's goods, and a player's claims go round the suppliers in turn. So everyone who has something you lack is asked equally often, whatever their biome is worth: a snow biome's owner sells as much, in value, as a diamond biome's.
- **Never blocked.** While nobody can supply anything (a first player alone, or a world where the only other player has the same land), the whole price is local.
- The item comes from the supplier's biome nearest the buyer (one of the nearest three), picked by the world seed, the player and the claim number, so it can't be rerolled. It can change when the map does: a new neighbour, or a supplier gaining or losing land.

Before this rule the foreign part named any tribute item of a nearby biome the buyer didn't own, whether or not anyone owned it. Measured over 200 four-player worlds, 63% to 71% of those asks were for something the buyer already made at home (wheat, carrots, spruce), 4% to 8% for goods open to all, and up to 14% early on for goods nobody could supply, which held the claim up until someone settled that biome. About one ask in five took a trade.

## The altar offering: a sink that lasts

The claim price is the main sink (it destroys the goods paid), and it stops when the land runs out, a few weeks into a 16-week season. So the Founding Altar takes an **offering** once a week: the price of the player's next claim for an average cell, with the same foreign share and the same rules above. Suppliers go on taking turns with each offering made, and the goods change each week. Every 4 offerings make 1 victory point (`offeringsPerPoint`), so there is something to gain and nothing to lose: a missed week just isn't counted.

Other approved changes of 2 December 2026: the victory target is 15 (holding biomes already takes trade, since buying claims does); coal and iron veins keep step with players up to 8 (see ORE_ECONOMY.md); wild animals respawn only where they breed; the trading post shows what each side is worth. Trading with an offline player is in the backlog.

## Measured (200 worlds of 4 players, everyone grown to a fair share)

| | Before | Now |
| --- | --- | --- |
| Foreign asks that take a trade | 18% to 23% | 100% |
| Asks for something the buyer makes or anyone can get | 67% to 79% | 0% |
| Asks nobody can supply (claims 3 to 9) | 14% | 0% |
| Goods each player sells for others' claims, a season | 122 VP | 538 VP |
| Least-asked tenth of players sell this share of an equal split | 0.45 | 0.77 |
| Unevenness of sales between players (Gini, 0 = equal) | 0.27 | 0.10 |
| Balance of a pair's trade both ways (1 = even) | 0.45 | 0.78 |

At 2, 8 and 16 players the picture is the same: every ask takes a trade, a season's sales are 500 to 580 VP a player, and the Gini is 0.01, 0.14 and 0.16.

## Checks (TradeTest)

- On worlds of 2, 4 and 8 players, every foreign item asked is homed, isn't made by the buyer, and is made by another player; every claim has a price; at most 1 claim in 10 finds no supplier.
- A player alone is asked for nothing foreign.
- With 4 players grown to 60 cells, every player sells between 0.2 and 2.5 of an equal split and at least a quarter of what they buy, and every pair trades both ways.
- Altar offerings, 12 weeks running with no land bought: each one asks for another player's goods under the same rules, the suppliers and the goods change, and a player alone is asked for nothing foreign.
- An ore takes its vein: a cell in diamond's home biome that no vein reaches makes no diamonds.

## Simulation

`tools/trade-sim.sh [players] [worlds] [compact|seeker]` founds players at random on planned worlds, grows them a cell a turn with the mod's own prices, and prints: how each foreign ask is met, who sells to whom, what each player has and lacks from a basket of 17 needs at 9, 25, 50 cells and the end, and what each start biome begins with. `JAVA_OPTS=-Dold=true` prices claims the old way for comparison.

## Known limits

- One ask in three (4 players) is for a good only one player makes. A player who won't sell can hold up a neighbour's next claim until the map changes. At 8 players it's 13%, at 16 players 6%.
- The claim price stops creating trade when the land runs out. After that, trade rests on ores, food variety and single-biome goods.
