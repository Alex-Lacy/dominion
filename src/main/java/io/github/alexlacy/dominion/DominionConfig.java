package io.github.alexlacy.dominion;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Server config. World-creation settings (region size, players, cell size) move to the world preset in milestone 1. */
public final class DominionConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.BooleanValue ENFORCE_PROTECTION = BUILDER
            .comment("Claim protection: outsiders can't break or place blocks in a claim, explosions and mobs spare claims.",
                    "(Was enforceProtection, which builds before 40 wrote as false; renamed so old config files don't switch protection off.)")
            .define("claimProtection", true);

    public static final ModConfigSpec.BooleanValue MOB_EXPLOSIONS_BREAK_BLOCKS = BUILDER
            .comment("Creeper and ghast explosions break blocks as in vanilla, in claims too, except in land whose owner",
                    "they aren't chasing (a creeper led onto someone's land breaks nothing there). Off: they break nothing.")
            .define("mobExplosionsBreakBlocks", true);

    public static final ModConfigSpec.BooleanValue WILDERNESS_RULES = BUILDER
            .comment("In Dominion worlds, unclaimed land is wilderness: natural blocks can't be broken, placed blocks vanish after 10 to 30 minutes, and containers can't be placed.")
            .define("wildernessRules", true);

    public static final ModConfigSpec.IntValue CELL_CHUNKS = BUILDER
            .comment("Claim cell side in chunks outside Dominion worlds. Dominion worlds pick their own when first opened (about 100 cells per player).")
            .defineInRange("cellChunks", 14, 2, 24);

    public static final ModConfigSpec.IntValue WILDERNESS_DECAY_MIN = BUILDER
            .comment("Blocks placed in the wilderness vanish after a random time between these two, in minutes.")
            .defineInRange("wildernessDecayMinMinutes", 10, 1, 1440);

    public static final ModConfigSpec.IntValue WILDERNESS_DECAY_MAX = BUILDER
            .defineInRange("wildernessDecayMaxMinutes", 30, 1, 1440);

    public static final ModConfigSpec.DoubleValue CLAIM_PRICE_SCALE = BUILDER
            .comment("Multiplies every claim price (1 = the audited prices; 0.5 halves them, 2 doubles them). Tune after a playtest.")
            .defineInRange("claimPriceScale", 1.0, 0.1, 10.0);

    public static final ModConfigSpec.BooleanValue SETTLER_SUPPLIES = BUILDER
            .comment("Founding a territory gives settler's supplies: a crafting table, a claim table, wooden pickaxe and axe, and 12 bread.")
            .define("settlerSupplies", true);

    public static final ModConfigSpec.IntValue ANIMAL_CROWD = BUILDER
            .comment("Animals won't breed or hatch when this many farm animals are already within 16 blocks (0 = no limit). Keeps big farms from lagging the server.")
            .defineInRange("animalCrowdLimit", 32, 0, 1000);

    public static final ModConfigSpec.BooleanValue WILD_ANIMALS_AT_HOME_ONLY = BUILDER
            .comment("Wild animals with a breeding home (cows, sheep, pigs, chickens, rabbits and the like) only respawn there.",
                    "Elsewhere a biome keeps the herds it was made with and gets no new ones, so leather, wool and meat",
                    "can't be hunted for ever outside their homes. Off: animals respawn slowly wherever vanilla allows.")
            .define("wildAnimalsRespawnAtHomeOnly", true);

    public static final ModConfigSpec.IntValue OFFERING_DAYS = BUILDER
            .comment("Altar offerings: once every this many real days, a player may give goods at their Founding Altar, priced like",
                    "their next claim with the same share of other players' goods. It keeps trade going after the land is all",
                    "claimed. Missing one costs nothing. 0 = no offerings. Needs victoryPoints.")
            .defineInRange("offeringDays", 7, 0, 60);

    public static final ModConfigSpec.IntValue OFFERINGS_PER_POINT = BUILDER
            .comment("One victory point for every this many altar offerings (4 = up to 4 points in a 16-week season).")
            .defineInRange("offeringsPerPoint", 4, 1, 100);

    public static final ModConfigSpec.BooleanValue PLAYTEST_LOGS = BUILDER
            .comment("Write playtest logs as CSV in the world folder (dominion-logs): every claim, every item one player hands another, and server TPS every 10 minutes.")
            .define("playtestLogs", true);

    public static final ModConfigSpec.BooleanValue TOKEN_MOBS = BUILDER
            .comment("Biome token mobs: rare recoloured, slightly tougher variants of common monsters, one per biome (see data/dominion/token_mobs).")
            .define("tokenMobs", true);

    public static final ModConfigSpec.DoubleValue TOKEN_MOB_CHANCE = BUILDER
            .comment("Chance that a monster spawning naturally in a biome is that biome's token instead (0.1 = 1 in 10).")
            .defineInRange("tokenMobChance", 0.1, 0.0, 1.0);

    public static final ModConfigSpec.DoubleValue TOKEN_MOB_STRENGTH = BUILDER
            .comment("Multiplies all damage token mobs deal (melee, arrows and explosions), on top of their own stats.")
            .defineInRange("tokenMobStrength", 1.25, 0.1, 5.0);

    public static final ModConfigSpec.ConfigValue<String> TOKEN_MOB_CHANCE_OVERRIDES = BUILDER
            .comment("Per-mob token chance, overriding tokenMobChance, separated by ';', e.g. \"frost_zombie=0.05; dune_husk=0\" (0 = never).",
                    "Mob names are listed in data/dominion/token_mobs/token_mobs.txt inside the mod jar (and in the README).")
            .define("tokenMobChanceOverrides", "");

    public static final ModConfigSpec.IntValue OUTLINE_RANGE = BUILDER
            .comment("Territory borders show as a low glowing wall and a line on the ground in the owner's colour within this many blocks of each player (0 = off). Players can hide it for themselves with /claim outline.")
            .defineInRange("outlineRange", 64, 0, 128);

    public static final ModConfigSpec.BooleanValue BORDER_MESSAGES = BUILDER
            .comment("Show 'Entering <name>'s land' above the hotbar when a player crosses a territory border.")
            .define("borderMessages", true);

    public static final ModConfigSpec.BooleanValue VICTORY_POINTS = BUILDER
            .comment("Victory points: biomes held, Largest Territory, Dominion achievements and hard vanilla advancements. See /claim score.")
            .define("victoryPoints", true);

    public static final ModConfigSpec.IntValue VICTORY_TARGET = BUILDER
            .comment("The first player to reach this many victory points is announced as the winner (0 = no winner, just a score). Play goes on either way.")
            .defineInRange("victoryTarget", 15, 0, 100);

    public static final ModConfigSpec.BooleanValue VP_SIDEBAR = BUILDER
            .comment("Show everyone's victory points on the sidebar.")
            .define("victorySidebar", true);

    public static final ModConfigSpec.IntValue ALTAR_GRACE_HOURS = BUILDER
            .comment("Real hours a Founding Altar (or an outpost's altar) may be away (mined, not set down again) before its land starts to decay.")
            .defineInRange("altarGraceHours", 48, 1, 24 * 30);

    public static final ModConfigSpec.IntValue ALTAR_DECAY_HOURS = BUILDER
            .comment("While an altar is away past its grace time, its land loses one cell every this many real hours (bought cells first).")
            .defineInRange("altarDecayHours", 24, 1, 24 * 30);

    public static final ModConfigSpec.BooleanValue OFFLINE_DECAY = BUILDER
            .comment("Offline decay: land of a player who hasn't logged in for offlineDecayDays starts to fall away, one cell every",
                    "offlineDecayEveryDays (bought cells first, farthest first), until they log in again. Off by default.")
            .define("offlineDecay", false);

    public static final ModConfigSpec.IntValue OFFLINE_DECAY_DAYS = BUILDER
            .comment("Real days offline before a player's land loses its first cell (with offlineDecay on).")
            .defineInRange("offlineDecayDays", 7, 1, 365);

    public static final ModConfigSpec.IntValue OFFLINE_DECAY_EVERY_DAYS = BUILDER
            .comment("After the first, real days between each further cell lost while the player stays offline.")
            .defineInRange("offlineDecayEveryDays", 1, 1, 365);

    public static final ModConfigSpec.IntValue VILLAGER_DISCOUNT = BUILDER
            .comment("Each villager living in one of your cells takes this many percent off the price of the cells next to it (0 = off).")
            .defineInRange("villagerDiscount", 2, 0, 20);

    public static final ModConfigSpec.IntValue VILLAGER_DISCOUNT_MAX = BUILDER
            .comment("The most villagers next to a cell can take off its price, in percent.")
            .defineInRange("villagerDiscountCap", 5, 0, 90);

    public static final ModConfigSpec.IntValue VILLAGER_HOUSED_DISCOUNT_MAX = BUILDER
            .comment("Housed villagers (bed and workstation claimed) take villagerDiscount off again each, up to this many percent more.")
            .defineInRange("villagerHousedDiscountCap", 10, 0, 90);

    public static final ModConfigSpec.DoubleValue HOMED_MOB_DROP_RATE = BUILDER
            .comment("Share of finite homed goods (ore: iron from golems, redstone from witches) a mob still drops when killed at their home.",
                    "Renewable homed goods (carrots, potatoes, slime balls) always drop as in vanilla. Gold ingots from mobs are always removed: nuggets only. 1 = vanilla.")
            .defineInRange("homedMobDropRate", 0.5, 0.0, 1.0);

    public static final ModConfigSpec.BooleanValue OPEN_SEA_CLAIMS = BUILDER
            .comment("Open sea far from land can be claimed like any other cell (next to your land, priced like an average cell), so",
                    "players can mine ocean monuments and ruins. Off: only land and the sea near it can be claimed.")
            .define("openSeaClaims", true);

    public static final ModConfigSpec.BooleanValue SIEGE_CAMPS = BUILDER
            .comment("Siege camps (for testing): a camp in the wilderness beside someone's bought cell takes it after siegeHours of the",
                    "defender's (or an Alliance ally's) online time, eating siegeFoodPerHour food each hour. Off: camps can't be set and stop.")
            .define("siegeCamps", true);

    public static final ModConfigSpec.IntValue SIEGE_HOURS = BUILDER
            .comment("Hours of the defender's online time a siege camp needs to take its cell.")
            .defineInRange("siegeHours", 1, 1, 48);

    public static final ModConfigSpec.IntValue UNSTUCK_COOLDOWN_MINUTES = BUILDER
            .comment("/unstuck: minutes of real time before a player may use it again (saved with the world).")
            .defineInRange("unstuckCooldownMinutes", 120, 0, 10080);

    public static final ModConfigSpec.IntValue UNSTUCK_BLOCKS = BUILDER
            .comment("/unstuck: how many Unstuck Blocks it gives.")
            .defineInRange("unstuckBlocks", 64, 1, 64);

    public static final ModConfigSpec.IntValue UNSTUCK_LIFETIME_SECONDS = BUILDER
            .comment("/unstuck: seconds before the stack crumbles out of the inventory, and before each placed block crumbles.")
            .defineInRange("unstuckLifetimeSeconds", 300, 30, 3600);

    public static final ModConfigSpec.IntValue STARTER_DIRT = BUILDER
            .comment("Dirt a new player gets with their Founding Stone, to climb out of holes in the wilderness (where natural blocks can't be broken).")
            .defineInRange("starterDirt", 32, 0, 64);

    public static final ModConfigSpec.BooleanValue START_MAP = BUILDER
            .comment("A new player is shown the claims map on first login: everyone's land, where they may found, and which cells hold an"
                    + " ore vein (not which ore). They pick a cell and drop in above it with Slow Falling. /claim start reopens it until they pick.")
            .define("startMap", true);

    public static final ModConfigSpec.BooleanValue TRADING_POST_ON_BORDER = BUILDER
            .comment("Must a trading post stand within 2 blocks of its land's border? Off: anywhere in the owner's land.")
            .define("tradingPostOnBorder", false);

    public static final ModConfigSpec.IntValue SIEGE_START_MINUTES = BUILDER
            .comment("Minutes of progress a new siege camp is provisioned for before it first eats from its supplies, so the attacker has time to stock it.")
            .defineInRange("siegeStartMinutes", 10, 0, 240);

    public static final ModConfigSpec.IntValue SIEGE_FOOD_PER_HOUR = BUILDER
            .comment("Food items a siege camp eats from its supplies at the start of each hour of progress. Out of food, it collapses.")
            .defineInRange("siegeFoodPerHour", 48, 0, 576);

    public static final ModConfigSpec.IntValue SIEGE_COOLDOWN_HOURS = BUILDER
            .comment("After a siege ends, real hours before the attacker may start another, and before the defender can be besieged again.")
            .defineInRange("siegeCooldownHours", 24, 0, 24 * 30);

    public static final ModConfigSpec.BooleanValue NUTRITION = BUILDER
            .comment("Nutritional variety in Dominion worlds: eating from more of the six food groups (grain, vegetables, fruit, meat, fish, sweets)",
                    "gives up to 3 extra hearts; eating from only one makes meals 25% less filling. See /diet.")
            .define("nutrition", true);

    public static final ModConfigSpec.ConfigValue<String> DIET_OVERRIDES = BUILDER
            .comment("Extra or changed food groups, separated by ';', e.g. \"othermod:mango fruit; othermod:sushi fish grain; minecraft:dried_kelp fish\".",
                    "Groups: grain, vegetable, fruit, meat, fish, sweet, none. Foods not in the table or these are classed by their c:foods tags, or ignored.")
            .define("dietFoodOverrides", "");

    public static final ModConfigSpec.IntValue FOUNDING_GAP = BUILDER
            .comment("Cells of wilderness that must lie between a new start (or outpost) and anyone else's land.",
                    "0 = let the world pick from its size (about 4).")
            .defineInRange("foundingGapCells", 3, 0, 20);

    public static final ModConfigSpec SPEC = BUILDER.build();

    private DominionConfig() {}
}
