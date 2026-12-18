# Dominion

A NeoForge mod for Minecraft 26.3: one supercontinent with every biome once, ore only in vein structures,
scarcity rules per resource, and land claimed in cells that you pay for with goods from the biomes you own.

Design: *Scarcity & Territory: Minecraft World Design* (Claude doc). Build order and milestones: `docs/IMPLEMENTATION_PLAN.md`.

## Status

Milestone 1 (worldgen) is done; milestones 2 (claims) and 3 (scarcity) are playable.

Create a world, set **World Type** to **Dominion**, and press **Customize** to set players, world size, land, ore amount, vein size, how many veins and their shape. The world is sized for the group: 4 players get a continent about 1,300 blocks across, 16 players about 2,600, with land and ore growing in step. Ore follows an economy model (`docs/ORE_ECONOMY.md`): each player's season need times 2.5, the same per player for any group size.

### Claiming land

- Everyone gets a **Founding Stone** on first joining. Use it on the ground: the cell you clicked and the 8 around it become yours. It has to be on land, and far enough from anyone else's (about 5 cells).
- **Founding Altar:** your first 3 x 3 cells belong to the Founding Altar that the Founding Stone sets down, and can never be bought or sold. Mine the altar and you get the stone back; set it down again anywhere in those 9 cells. If it stays down for more than 2 real days (`altarGraceHours`), your land starts to fall away, one cell a day (`altarDecayHours`), bought cells first (farthest first), then the founding cells, until the altar is back or nothing is left.
- **Land deeds (buying, selling and swapping land):** every cell you pay for comes with a **Land Deed**. Bought at a claim table, it waits in the table's deed tray (the Deed tray button, or sneak and right-click the table); bought with `/claim pay`, it goes in your pack. Whoever right-clicks with the deed owns the cell, anywhere on the map (it needn't touch their land), so trade, sell or swap deeds like any item: the mod doesn't get in the way. Destroy a deed (lava, fire, cactus, the void, an explosion, or let it despawn), even inside a bundle or shulker box, and the cell goes back to the wilderness, to be bought again. Deeds can be stolen: a carried deed always drops where you die, even with keepInventory on. Founding and outpost cells have no deeds.
- **Starting out:** on first login a new player sees the claims map: everyone's land, which cells are far enough from others to found in, and which cells have an ore vein under them (not which ore). They pick a cell and drop in above it with 60 seconds of Slow Falling (`startMap`). Until they found, every map they open (`/claim start`, `/claim map`, the Map button or a claim table) is this start map, so they can pick again and drop in somewhere else; only the map before their first drop marks the ore veins. Ore veins sit at least 3 cells apart, so no 3 x 3 start holds two. They also get 32 dirt for climbing out of holes (`starterDirt`), since natural blocks in the wilderness can't be broken, and a dowsing rod for finding ore veins while they choose. While you hold the Founding Stone, the action bar says whether you can found where you stand, and how far and which way the nearest territory is. Founded somewhere hopeless? An operator can run `/dominion refound <player>`, which turns all of that player's land back into wilderness and gives them a new Founding Stone, as often as needed (also handy for testing). Players can't do it themselves. In Dominion worlds the inventory has a Map button that opens the claims map (same as `/claim map`). Once you've founded, the claims map names the ore veins in every cell it shows, so expansion can be planned from home; before that, the start map only marks which cells have one. Map cells are tinted by biome; `-` and `+` (the buttons, the keys or the mouse wheel over the map) zoom from 9 x 9 to 27 x 27 cells. With F3+G (chunk borders) on, thin white posts mark the claim cell corners near you, and where land changes hands the edge shows a grid of thin lines in the owner's colour.
- **Dowsing rod:** every new player gets one with their Founding Stone (craft more from three sticks and a copper ingot). Use it and pillars of light rise over every ore vein within 192 blocks for 20 seconds, seen only by you; it doesn't say which ore. The guaranteed ancient city and the strongholds show too, in pillars of their own (sculk souls for the city, purple for a stronghold); other ancient cities don't. It breaks after 12 uses.
- **Trading post:** craft one (chest, barrel and paper) and set it anywhere in your land (`tradingPostOnBorder = true` asks for within 2 blocks of the edge). It has two sides of 18 slots: yours on top, a visitor's below. Each of you puts goods on your own side only, then presses Accept; when both have accepted, the sides swap and each takes the new goods out. Any change to either side takes both accepts back, and an accept pressed within a second of a change doesn't count, so nobody can swap something at the last moment. Each side's heading shows what its goods are worth on the scale claim prices use (a first bought claim costs about 4), so both of you can see whether the swap is even; goods the economy doesn't price are counted as "other". One owner and one visitor at a time; the visitor side stays that visitor's until they empty it. Only you or an ally can break the post, never while it's open; the owner's side drops, and the visitor's goods go back to the visitor (straight away, or when they next log in).
- **Treaties:** treaties grant rights but don't protect you: they're kept by honour, so a guest can still lay siege to their host. Craft a **treaty table** (lectern, feather and ink sac) and set it in your land. Put a sheet of paper in it, pick the tier and write the terms (the game doesn't enforce them; they're for the two of you), and have your guest open the table too and read them. When you've both pressed Sign on the same draft, the paper becomes two copies, one for each of you, and your guest may then use what the tier allows **in your land only**. For the same rights the other way, sign a second treaty at a table in their land. Passage: wooden doors, trapdoors and fence gates. Trust: also buttons and levers (so iron doors), chests and other containers. Alliance: everything, including building, breaking, farming and animals. A change to the draft takes both signatures back. If either copy is destroyed (as with deeds), the treaty is void; a newer treaty between the same two in the same land replaces the old one. `/treaty` lists yours; `/treaty end <player>` ends any between you.
- **Offline decay (off by default):** with `offlineDecay = true`, a player who hasn't logged in for `offlineDecayDays` (7) loses a cell, then another every `offlineDecayEveryDays` (1), bought cells first and farthest first, until they come back.
- **Market board:** craft one (a sign, paper and an ink sac) and right-click it to see the last 10 trades made at any trading post, without names: what went for what, and when.
- **Villagers:** each villager living in one of your cells takes 2% off the price of the cells next to it (the 8 around), up to 5%; villagers with a bed and a workstation take 2% each again, up to 10% more (`villagerDiscount`, `villagerDiscountCap`, `villagerHousedDiscountCap`). The claim table shows the discount on each cell. Villages are worth having, and worth housing.
- **Stones are indestructible:** a dropped Founding or Outpost Stone can't burn, blow up or despawn, and one that falls into the void goes back to whoever dropped it. Altars can only be lifted with a pickaxe.
- **Siege camps (testing; `siegeCamps = false` turns them off):** craft a siege camp (white wool, a banner, two iron blocks, a campfire and a chest) and set it in the wilderness or your own land within 8 blocks of someone's bought cell. Everyone on their side is warned, with its position. It arrives provisioned for its first 10 minutes (`siegeStartMinutes`); after that, stock its supplies with food: it eats 48 at the start of each hour of progress (`siegeFoodPerHour`), and progress only counts while the defender or someone they've granted an Alliance treaty is online. After 1 such hour (`siegeHours`) the cell is the attacker's, with a new deed (the old one is void). Anyone can break the camp or take its food, even when it stands in the attacker's land, and while it stands there the defender and their allies may break any block in that cell, so it can't be walled in (a camp in the wilderness keeps the wilderness rules); out of food, it collapses. One camp per attacker, one siege per defender at a time, and 24 hours afterwards (`siegeCooldownHours`) before the attacker may besiege anyone, or the defender may be besieged by that same attacker, again (others may still besiege them), and founding and outpost cells can never be taken. The camp only advances while its chunk is loaded, so someone has to be nearby. Operators can test with `/dominion siege advance <minutes>` (runs the nearest camp on) and `/dominion siege reset` (clears every cooldown).
- **Outposts:** for a second territory far from home, craft an **Outpost Stone** (nether star in the middle, netherite ingots left and right, end stone above and below, echo shards in the corners) and use it on the ground. It claims that one cell and stands there as the outpost's altar: the cell has no deed, and if the altar is mined and not set down again within the grace period, the outpost decays like a home without its Founding Altar. It must keep the usual distance from other players' land, and can't go right next to your own (claim that instead).
- **Stuck in a hole? `/unstuck`:** any player (no op or cheats needed) gets 64 Unstuck Blocks, once every 2 hours of real time (`unstuckCooldownMinutes`, `unstuckBlocks`). The stack crumbles out of your pack 5 minutes after you get it, and each placed block crumbles 5 minutes after it's placed, cracking visibly after its first quarter and dropping nothing (`unstuckLifetimeSeconds`). They go anywhere within 24 blocks of where you used the command, other players' land and the wilderness included, but only into open air: never in or against water or lava, on crops, plants, carpets, rails or pressure plates, next to doors, gates, containers, altars, beds, bells, portals or redstone, within a block of another player or someone's pet, or in a cell under siege. Only whoever placed one, or the land's owner, can break it (by hand, as quickly as dirt); pistons can't move it and it doesn't stop explosions. They can't be stored in chests, bundles or the like. Using `/unstuck` again replaces any leftovers. Operators can clear someone's cooldown with `/dominion unstuck reset <player>`.
- **Victory points:** 1 per biome you hold at least 2 cells of; 2 for the Largest Territory (10+ cells and the most; the holder keeps it on a tie); 1 for each Dominion achievement (Trophy Hunter: kill every biome token mob this world has; Far Holdings: found an outpost; Foreign Goods: pay a claim with goods from a biome you don't hold; Surveyor: set foot in every region; Dominion: hold 50 cells); 1 each for Two by Two, A Balanced Diet, Monsters Hunted, Serious Dedication, How Did We Get Here? and Cover Me in Debris; 2 more for every vanilla advancement; 1 for every 4 altar offerings (below). The first to 15 is announced as the winner and play goes on. Scores show on the sidebar; `/claim score` gives your breakdown and progress. Config: `victoryPoints`, `victoryTarget`, `victorySidebar`.
- **Altar offerings:** once a week (real time), right-click your own Founding Altar to see the week's offering: goods priced like your next claim for an average cell, with the same share of other players' goods, asked from each supplier in turn. Holding all of it, right-click again within 15 seconds to give it. Every 4 offerings make 1 victory point. Missing a week costs nothing, and a week missed can't be made up later. The offering is what keeps trade going once the land is all claimed. `/claim offering` shows it from anywhere. Config: `offeringDays` (0 turns it off), `offeringsPerPoint`.
- **Nutritional variety:** every food is in one or more of six groups: grain, vegetables, fruit, meat, fish and sweets (shown in its tooltip). Your diet remembers about your last ten meals, weighted by how filling each was, so a berry beside a steak barely counts. Eating from 4 groups gives +1 heart, 5 gives +2 and all 6 give +3. Eating from only one group makes meals 25% less filling. Nothing applies for your first 8 meals. Since crops and animals are tied to biomes, a full diet usually means trading. After each meal the action bar shows your diet, and `/diet` shows each group and what's in it. Other mods' foods are grouped by their `c:foods` tags; `dietFoodOverrides` in the config adds or changes any food, and `nutrition` turns it off.
- **Combo foods and the Feast:** beef and beet stew (cooked beef, 2 beetroot, a bowl) gives Hearty (+10% mining, +5% attack speed), honey-glazed salmon (cooked salmon, a honey bottle) gives Brisk (+10% speed), and a fruit loaf (3 wheat and 2 melon slices) gives Sustained (hunger drains 25% slower), each for 5 minutes. One of each crafts 2 Feasts, which fill all six groups and give all three, stronger (+15%, +15%, a third slower), for 10 minutes. Hearty and Brisk do nothing while Haste or Speed is on.
- **Lunch box:** holds 4 stacks of food (put food in and take it out like a bundle). Right-click to eat from it; shift + right-click turns auto-feed on or off. With auto-feed on, 10 seconds out of combat it feeds you whatever does your diet most good without wasting any, or the smallest thing in it when you're down to 3.5 shanks. It won't take rotten flesh, spider eyes, pufferfish, poisonous potatoes, suspicious stew, raw chicken, chorus fruit or golden apples. Crafted from leather and tin ingots (iron without a tin mod).
- Cells are sized when the world is first opened so an equal share is about 100 cells per player (4 x 4 chunks in a default world).
- `/claim` shows the cell you stand in: who owns it, or what it costs. `/claim map` (or a claim table) shows prices for the cells around you. Prices come from the design audit's formula: they rise as you grow (counting the cells you've ever bought, so handing deeds to a friend and buying again doesn't make land cheaper), are paid in goods from your own biomes, and from your third claim part of the price is foreign goods: something you can't make on your own land (no home for it there, no vein of that ore) that another player can. Claims ask the other players in turn, so everyone's goods are wanted about equally, and while nobody can supply anything the whole price is local. A thin biome, one with fewer than 3 sources of goods (stony peaks has only its sheep and goats), carries only its share of a price in that proportion, and your other biomes make up the rest. See [docs/TRADE.md](docs/TRADE.md). Shape counts: a cell with 3 of its 4 sides already yours is 20% off (infill), and a cell that touches only one of yours, corners included, costs 10% more (a narrow spur). A price never rerolls.
- `/claim pay` takes the items and the cell. `/claim info` sums up your territory.
- The **claim table** (in settler's supplies, or craft a cartography table with a compass) shows a map of the 15 x 15 cells around it (arrows pan across the whole continent): yours, other players', open cells with their price, wilderness and sea. Click a cell for details, and pay for any open cell on the map while you stand at the table. The table takes tribute from your pack first, then from chests and barrels within 4 blocks of it in your own land, so you can stockpile a big price beside it. `/claim map` shows the same map anywhere, paying only for the cell you stand in.
- Each player has a territory colour, used on maps and the territory outline. `/claim colour` shows yours, and `/claim colour <name>` picks another free one.
- Borders near you show as a glowing wall about 2.5 blocks tall with a line on the ground, in the owner's colour (within 64 blocks; `outlineRange` in the server config). `/claim outline` hides or shows it for you. With a shader pack (Iris or Oculus) on, borders also show as coloured dust, which every pack draws; `borderStyle` in `dominion-client.toml` picks WALL, PARTICLES, BOTH or AUTO.
- Founding gives settler's supplies: a crafting table, a claim table and 12 bread. Before founding, `/claim` tells you what grows, breeds and lies underground where you stand.
- Protection: outsiders can't break or place blocks, open chests and doors, or hurt animals in your land; mobs spare it; explosions players cause only break blocks in the land of whoever set them off (your own TNT, or a dispenser's, in your own land), never across a border and never in the wilderness, and TNT lit by redstone answers for the land it was primed in, so a cannon that throws it over a border breaks and hurts nothing there; creepers and ghasts break blocks as in vanilla, except in land whose people they aren't chasing, so a creeper someone leads onto your land breaks nothing there (`mobExplosionsBreakBlocks`); endermen, withers and zombies can't take or break blocks in claimed land, while villagers and animals act as in vanilla; trees don't grow across borders. Nothing crosses a border on its own either: water and lava stop at it, fire won't burn or spread over it, pistons won't push or pull anything over it, hoppers and dispensers won't feed or fire into a neighbour's land (a dispenser's arrows, fire charges and potions do nothing in a claim other than the one they were fired in, however far back it stands), double chests can't join across it, a Nether portal never opens its exit in someone else's land, and a bad omen can't start a raid there or on a village within 64 blocks of it, sand, gravel and anvils that fall into a claim they didn't start in break into items, and TNT and hopper minecarts can't roll into a claim other than the one they were set down in. In your land, outsiders can't hurt you, but you can hurt trespassers; their tamed wolves and other pets follow the same rules as they do, and so do harmful potions they throw or shoot (poison, slowness, weakness and the like don't take hold where they couldn't hurt). A bed can't be set down with half of it over a border. Altars can't be pushed by pistons. In the Nether and the End none of this applies: explosions, mobs and building are as in vanilla.
- Wilderness (unclaimed land): natural blocks can't be broken, burned or washed away; blocks you place, and water and lava you pour from a bucket, vanish after 10 to 30 minutes, and so does stone or obsidian that poured fluids make; no chests or claims tables. When land goes back to the wilderness (a lost deed, a missing altar, offline decay), its altars, trading posts and claims tables come down and their goods go to the former owner. Creative-mode players aren't stopped. Switch off with `wildernessRules = false` in the server config.

### Scarcity

Each region is rich in some things and short of others, from the design's scarcity preset (`data/dominion/economy/scarcity.txt`, synced from the audit by `tools/sync-economy.py`):

- Crops, saplings and plants grow only in their home biomes or climate bands (wheat in temperate lands and savanna, melons in wet lands, cactus in arid lands, each log type in its forests). Planting one elsewhere tells you where it does grow.
- Cows, sheep, pigs, chickens, rabbits, bees, armadillos and goats breed only in their homes. In a Dominion world they also spawn only there: sheep and goats graze stony peaks, pigs root in mangrove swamps, a few sheep wander the pale garden, cows the meadow, and rabbits live on the snowy lowlands, snowy slopes and the arid lands (not the high peaks, which have goats). Wild ones respawn only at home too: elsewhere a biome keeps the herds it was made with and gets no new ones (`wildAnimalsRespawnAtHomeOnly`).
- Every home supplies its own seeds: wild patches of carrots, potatoes, beetroot and sweet berries grow in their home biomes (about 6 a region, on grass or podzol, snowy or not), melons where they're homed but vanilla places none (swamps), and cocoa pods hang on bamboo jungle's jungle trees. Only newly generated land gets them.
- Fish have homes: salmon bite in the frozen and boreal lands and cold seas, pufferfish and tropical fish in the wet and arid lands and warm seas; cod bite everywhere.
- A frozen start works: ice broken with any pickaxe drops ice (it still leaves water when something is under it, so a frozen pond refreezes and can be cut again), water freezes in the frozen lands in any weather, goats drop 1 to 2 mutton and breed on carrots as well as wheat.
- Chest loot, mob drops and fishing give a homed item only at its home (an iron golem drops iron only in iron country, a chest has diamonds only in diamond country). Emerald, the villagers' currency, is the exception: it drops, comes in chests and trades everywhere. A mob killed at home drops finite homed goods (ore: iron, redstone) at half the rate (`homedMobDropRate`) and renewable ones (carrots, potatoes, slime balls) as in vanilla, and never gold ingots (zombified piglins give nuggets only), so nobody floods their own resource. The Nether and the End are nobody's home: their chests, mobs and piglin bartering give no homed item. Nether gold ore still drops its nuggets, the one gold source open to all.
- Emerald and redstone share one vein, kept to the mountains outside the frozen lands (windswept hills, gravelly hills and forest, meadow, cherry grove, stony peaks): about 45% of its ore is emerald, 70% at its heart falling to 20% at its rim. Claims there ask for emerald and redstone only where a vein really lies. Clerics sell redstone only where a vein is, and buy it anywhere.
- Coal is the better fuel: it cooks 12 items in a furnace (a block of coal 108) and crafts 4 torches; charcoal cooks 6 and crafts 2. This holds in every world, not only Dominion ones.
- Wandering traders never sell homed goods; villagers sell them only where they're at home.
- The Nether stays a commons.

### The way to the End

- Strongholds sit under the continent (one per 8 players, at least one), away from where players found, instead of under the sea where vanilla's rings would put them, three claim cells from every ore vein and the ancient city where there's room, and otherwise preferring thin land that no ore vein reaches. Eyes of ender lead there.
- A stronghold's land is ordinary land: unclaimed it's wilderness (nobody may dig down to it), and whoever claims it may dig to the End portal room and keep others out or charge for entry. Nothing marks a stronghold on the claim map; eyes of ender find it. A Nether fortress for blaze rods is checked in CI too.
- **Ancient city:** every world has at least one, under the thinnest mountain or peak region with no ore vein, at least 64 blocks (or half a region) from any region centre and, where there's room, three claim cells from every ore vein, with deep dark around it. The start map marks it (before your first drop, like ore veins); other ancient cities aren't marked. Its chests are the only source of echo shards, which Outpost Stones need.
- **Caves are home to their own plants:** glow berries and azalea grow in any lush cave, and tropical fish and moss from lush caves aren't filtered, whatever the land above. Cave patches are placed from the world's seed, so they differ from world to world.
- The Nether has no claims. A Nether portal never builds a new exit in someone else's land (you stay put and are told why), but an existing portal links as usual.

### Token mobs

- Each biome that spawns monsters has its own rare variant of a common one: a Snow Creeper in snowy taiga (tougher and faster), a Swamp Zombie (hits harder, more armour), an invisible Jungle Spider, a Frost Zombie that slows you, and so on, 42 in all (plus the Flint Zombie, which only comes out of Gravel Zombies). Each has its own colours, made from the vanilla texture when resources load (`assets/dominion/token_looks.txt`; `tools/token-looks-preview.py` draws a contact sheet), with a few stats or an effect changed (`data/dominion/token_mobs/token_mobs.txt`; run `tools/gen-token-mobs.py` after editing). Every token deals a quarter more damage (`tokenMobStrength`), bows included. A few trade toughness for a trick: the Gale Creeper is fragile and very fast with a short fuse and a small blast, the Sunburst Creeper's blast is followed a moment later by a smaller aftershock, and the Gravel Zombie is frail but hits hard, and crumbles into a baby Flint Zombie (drops flint; not a trophy) when it dies.
- About 1 in 10 natural spawns of the base mob in that biome is the token (`tokenMobChance`, or `tokenMobs = false` to turn them off). `tokenMobChanceOverrides` sets a chance per mob, such as `frost_zombie=0.05; dune_husk=0`. The mobs are: frost_zombie, shard_stray, snow_creeper, hoarfrost_spider, drift_skeleton, glacier_zombie, peak_stray, pine_spider, moss_zombie, bark_skeleton, gale_creeper, gravel_zombie, thorn_spider, dapple_skeleton, field_zombie, sunburst_creeper, oakheart_zombie, pollen_spider, birch_skeleton, pale_creeper, gloom_zombie, ashen_skeleton, meadow_creeper, blossom_spider, granite_zombie, jungle_spider, vine_zombie, bamboo_skeleton, swamp_zombie, mangrove_bogged, dune_husk, acacia_creeper, plateau_skeleton, dust_spider, terracotta_zombie, mesa_creeper, ochre_skeleton, coral_drowned, reef_drowned, tide_drowned, brine_drowned, rime_drowned. Killed by a player, they drop their base mob's loot (the Bamboo Skeleton drops bamboo instead of bones), a 50% chance of an emerald, and triple xp. The Peak Stray takes the place of skeletons on jagged peaks, where strays don't spawn.

### Sounding Boots

- A Keeper of the Sea's drops go into a chest at sea level above where it died (waterlogged, and a double chest if needed); the wilderness rules leave that chest alone. Looting adds to its bone blocks, nautilus shells and prismarine crystals. It takes less from arrows and other projectiles (x0.75 in the Hunt, x0.6 later), but not from tridents, and 15% more from melee by a player whose head is underwater. Impaling works on it at half strength. It breaks every block it swims through except obsidian, crying obsidian and anything as blast-proof.
- A Keeper of the Sea drops a **Pale Hide** half the time it's killed (`paleHideChance` in `dominion-keepers.toml`), once per kill however strong it was. Leather, hide, leather over leather, gap, leather crafts **Sounding Boots** (leather boots' armour and durability).
- Wearing them, bedrock isn't solid to you: stand on it and you fall through, in any dimension, and you don't suffocate inside it. Nothing catches you under the overworld floor, and the void still kills. Packs can add blocks to the `dominion:sounding_passable` tag.

### Looking around a Dominion world (operators)

| Command | What it does |
| --- | --- |
| `/dominion where` | Which region you're in, its climate band and centre |
| `/dominion regions` | Every region with its centre, north to south |
| `/dominion tp <biome>` | Teleport to the centre of that biome's region |
| `/dominion vein <ore> [n]` | Teleport above the n-th vein of that ore (nearest the centre first) and print its depth |
| `/dominion flyspeed <x>` | Flying speed multiplier (1 is normal) |
| `/dominion nightvision` | Night vision on or off |
| `/dominion light <radius>` / `light clear <radius>` | Fill the air around you with light blocks, or remove them |
| `/dominion strip <radius>` | Removes every block that isn't ore within the radius (up to 64), so veins hang in the air. Can't be undone |
| `/dominion strip <ore> [n]` | Strips a whole vein's box (vein n of that ore, default the first) and puts you above it. `emerald` finds the redstone veins it runs in |
| `/dominion map` | Write `dominion-map.png` (biomes, ore veins as black dots, north up) into the world folder |
| `/dominion pregen` | Generate the whole continent plus 96 blocks of sea in the background, centre first. Slows down while people play, carries on after a restart. `/dominion pregen status` and `/dominion pregen stop` |
| `/dominion lag` | Tick time and the 5 chunks with the most entities, what they mostly are and whose land. When ticks run slow the same list goes to the log and `dominion-logs/lag.csv` once a minute |
| `/give @s dominion:founding_stone` | Another Founding Stone, for testing |

Every new Dominion world also writes `dominion-map.png` into its world folder when it's created.

### Settings

`config/dominion-worldgen.toml` (created on first launch) holds the defaults the Customize screen starts from, and the settings a dedicated server uses: `players`, `worldSize`, `landFraction`, `oreAmount`, `veinSize`, `veinCount` (fewer and bigger, or more and smaller), `veinShape` (upright ore bodies for quarries, or flat seams), the biome list (`regions`, with each biome's climate band and terrain) and `veins` (veins for 4 players, ore blocks per player, home biomes in order: vein 1 goes to the first, vein 2 to the second, looping round). Every vein sits at least 3 claim cells from every other; vein counts grow in step with players up to 4, then with the square root, each vein bigger, so ore per player holds. A file still holding an older default home list is upgraded to the new ordered lists when a world is made. `fixedRegionSize` forces a region size and ignores players and world size. A world keeps the settings it was created with, so editing the file never changes an existing map.

The other Dominion config file in `config/` (not the worldgen one) has `claimProtection` and `wildernessRules`.

What's here:

| Path | What |
| --- | --- |
| `core/` | Minecraft-free logic: claim price formula and item picker (ported from the design audit), item values and tribute lists (`tools/sync-economy.py` copies them from the audit), cell grid, claim layout, claim map with founding and edge contiguity |
| `claims/` | Claims in game: saved claim state, Founding Stone, claim table and its map, `/claim`, wilderness decay |
| `event/ProtectionEvents` | Break, place, explosion, piston (whole structure), fluid-placed blocks, chest joins, buckets, mob-griefing listeners against the real 26.3 events |
| `border/BorderRules`, `mixin/` | The one border rule, and the seven small code patches that use it where no event exists (fluid spread, fire, portal exits, hoppers, dispensers, raids). `BorderSmoke` tests each in CI with a control |
| `event/GrowthLockEvents` | Crop, tree, bone meal and breeding locks |
| `scarcity/` | Growth rules, home-only loot modifier, trade gates |
| `probe/HookProbe` | Compile-time check that the worldgen and code-patch target classes exist in 26.3 |
| `gametest/` | In-game tests run headless in CI: outsiders can't break blocks in a claim, explosions spare claims, mobs can't grief, pricing matches the audit |
| `planner/` | Minecraft-free continent planner: one supercontinent, every surface biome once, cold north to hot south, an offshore mushroom island, the chunks where each ore vein goes, ore per vein (`OreEconomy`), and the claim survey and price quotes |
| `worldgen/` | The Dominion world type: biome source and continent shape driven by the planner, vanilla ore veins and scattered ore removed, planned ore-vein structures, and `WorldgenSmoke` (a headless server in CI that generates a world, checks it and renders its map) |
| `src/test` | JUnit tests that reproduce the audit's numbers (P0 = 4.589 VP on the default world, the claim ladder, 45 h to a fair share) |
| `tools/inspect-vanilla.sh` | Prints the decompiled vanilla code the plan depends on (structure search radius, patch targets) |

### Playtest logs

Each world writes `dominion-logs/claims.csv` (every founding and paid claim with its price), `handovers.csv` (every item a player picks up that another player dropped) and `tps.csv` (every 10 minutes), ready to load into the design audit after a test weekend. Trades through chests aren't seen. Turn off with `playtestLogs = false`.

### Server settings

| Setting | Default | What it does |
| --- | --- | --- |
| `claimProtection` | true | Claim protection and border rules |
| `mobExplosionsBreakBlocks` | true | Creeper and ghast explosions break blocks (not in land whose people they aren't chasing) |
| `wildernessRules` | true | Natural wilderness blocks can't be broken; placed ones decay; no chests |
| `wildAnimalsRespawnAtHomeOnly` | true | Wild animals with a breeding home respawn only there; other biomes keep the herds they were made with |
| `offeringDays` | 7 | Real days between altar offerings (0 = none) |
| `offeringsPerPoint` | 4 | Altar offerings for each victory point |
| `animalCrowdLimit` | 32 | Animals won't breed or hatch with this many farm animals within 16 blocks (0 = no limit) |
| `wildernessDecayMinMinutes`, `wildernessDecayMaxMinutes` | 10, 30 | How long a block placed in the wilderness lasts |
| `claimPriceScale` | 1.0 | Multiplies every claim price |
| `openSeaClaims` | true | Open sea far from land can be claimed too (cell by cell out from your land), to mine monuments and ocean ruins |
| `settlerSupplies` | true | Founding gives a crafting table, a claim table and bread |
| `foundingGapCells` | 3 | Cells of wilderness that must lie between a new start (or outpost) and anyone else's land; 0 lets the world pick from its size |
| `tokenMobs`, `tokenMobChance` | true, 0.1 | Biome token mobs and how often they replace a natural spawn |
| `tokenMobStrength` | 1.25 | Multiplies all damage token mobs deal |
| `tokenMobChanceOverrides` | (empty) | Per-mob chance, e.g. `frost_zombie=0.05; dune_husk=0` |
| `playtestLogs` | true | The CSV logs above |

### For other mods

Dark Torch and Wrought ask Dominion about land through one class, `io.github.alexlacy.dominion.api.DominionApi`:
who owns a spot, whether something acting for a player may break a block there, whether fire or darkness may
spread from one spot to another, and whether two players are allied. Its methods don't change within an API
`VERSION` (a unit test pins them). The entity tag `dominion:token_mobs` lists every biome token mob.

## Run a server for your group

Dominion is one jar. The server and every player use the same file: there is no separate server version.

1. **Install the server.** Download the NeoForge 26.3.0.118 installer from neoforged.net and run `java -jar neoforge-26.3.0.118-installer.jar --install-server` in an empty folder. Put `dominion-*.jar` in its `mods` folder and accept the EULA (`eula=true` in `eula.txt`).
2. **First start.** Start it with `run.sh` (or `run.bat`). With no world yet, Dominion sets `level-type=dominion\:supercontinent` in `server.properties`, writes `config/dominion-worldgen.toml` (or keeps the one already there), and stops, so nothing is generated with settings you didn't choose. It stops only once per server folder (`config/dominion-server-setup.txt` records it; delete that to have it stop again). (`dominionOnNewServers = false` in that file leaves `server.properties` alone; a server that already has a world, including a copied-in single-player world, is never touched.)
3. **Size the world.** In `config/dominion-worldgen.toml` set `players` (1 to 16 is the tested range), and optionally `worldSize`, `landFraction`, `oreAmount`, `veinSize`, `veinCount` and `veinShape`. These do the same job as the Customize screen. Set `level-seed` in `server.properties` for a particular seed. Delete the `world` folder if a world was already made with other settings, because a world keeps the settings it was created with.
4. **Start it again.** The log line `Dominion world for 4 players: ... continent 1318 blocks across` confirms it, and `world/dominion-map.png` shows the map. Rule settings (protection, wilderness, prices, token mobs, logs) are in the other Dominion config file in `config/` (see Server settings above) and can be changed between restarts.
5. **Players.** Everyone installs the same jar in a NeoForge 26.3 profile (see Install below). A player without Dominion, or with plain vanilla, is turned away at login: NeoForge's mod check says Dominion is missing. Its blocks, items, mobs and claim table messages have to match on both ends. Optional extras: JourneyMap on the client shows territories on its minimap, and BlueMap on the server shows them on its web map.

Pre-generate before the first session with `/dominion pregen` (about 7,000 chunks for 4 players; it runs faster with nobody online). Chunky works too.

CI starts a real NeoForge dedicated server with the released jar and these exact steps on every build, and checks that it builds and tests a 4-player Dominion world.

## Install (no Java or Git needed)

1. Open the latest release under **Releases** on GitHub and download `dominion-*.jar`.
2. In the Modrinth App or Prism Launcher, create a profile for Minecraft 26.3 with NeoForge 26.3.0.118 or a newer 26.3.0.x.
3. Put the jar in that profile's `mods` folder and start the game.

Every push to `main` builds the jar, runs the unit tests and the in-game tests on a headless server, generates a Dominion world (seed 20261127) on a headless server and checks it, and publishes a release only if all of them pass.

The generated-world check also confirms that terrain follows the biomes (in the last run, peaks averaged y 142, mountains 123 and flat regions 67), that beaches, stony shores, rivers, lush caves, dripstone caves, sulfur caves and deep dark all appear (the build fails otherwise), that the guaranteed ancient city generates (with its chests and echo shards counted), and that the regions and veins the commands jump to exist. Scattered ore is removed only in Dominion worlds.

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
