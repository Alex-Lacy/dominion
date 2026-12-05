package io.github.alexlacy.dominion.mobs.keepers;

import net.neoforged.neoforge.common.ModConfigSpec;

/** dominion-keepers.toml: the two keepers that guard the edges of a Dominion world. */
public final class KeeperConfig {
    private KeeperConfig() {}

    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    static {
        BUILDER.comment("Keeper of the Void: guards the Nether roof. Dominion worlds only.").push("void");
    }

    public static final ModConfigSpec.BooleanValue VOID_ENABLED = BUILDER
            .comment("A survival player above the Nether roof brings the Keeper of the Void. It can't be killed, hunts one",
                    "player up there at a time and passes through and breaks every block but bedrock (and other unbreakable blocks).")
            .define("keeperOfTheVoid", true);

    public static final ModConfigSpec.IntValue VOID_CEILING = BUILDER
            .comment("Players at or above this y in the Nether count as on the roof, and the keeper never goes below it.",
                    "-1: the Nether's own height (128, the top of the bedrock roof).")
            .defineInRange("ceiling", -1, -1, 2032);

    public static final ModConfigSpec.IntValue VOID_DELAY = BUILDER
            .comment("Seconds a player can be on the roof before the keeper comes.")
            .defineInRange("arrivalSeconds", 3, 0, 600);

    public static final ModConfigSpec.DoubleValue VOID_DAMAGE = BUILDER
            .comment("Multiplies all damage the keeper deals (its skulls and their blasts) over a wither's.")
            .defineInRange("damageMultiplier", 2.0, 0.1, 20.0);

    public static final ModConfigSpec.IntValue VOID_TELEPORT = BUILDER
            .comment("The keeper reappears beside its prey whenever it is further than this many blocks away.")
            .defineInRange("teleportDistance", 32, 8, 256);

    public static final ModConfigSpec.IntValue VOID_LINGER = BUILDER
            .comment("Seconds the keeper stays once nobody is on the roof, then it's gone.")
            .defineInRange("lingerSeconds", 30, 1, 3600);

    public static final ModConfigSpec.IntValue VOID_SWITCH = BUILDER
            .comment("If the keeper's prey goes this many seconds without taking damage from it (a greatshield wall, say), it turns",
                    "to another player on the roof, if there is one. 0: it never switches.")
            .defineInRange("switchAfterSeconds", 60, 0, 3600);

    static {
        BUILDER.pop();
        BUILDER.comment("Keeper of the Sea: a vast pale whale that hunts players far out at sea. Dominion worlds only.").push("sea");
    }

    public static final ModConfigSpec.BooleanValue SEA_ENABLED = BUILDER
            .comment("A survival player this far out to sea is hunted by the Keeper of the Sea.")
            .define("keeperOfTheSea", true);

    public static final ModConfigSpec.DoubleValue SEA_SPAWN_WIDTHS = BUILDER
            .comment("How far past the coast it comes, in continent widths (1 = a full continent's width offshore).")
            .defineInRange("spawnWidths", 1.0, 0.1, 20.0);

    public static final ModConfigSpec.DoubleValue SEA_CALL_FRACTION = BUILDER
            .comment("Its call is first heard at this fraction of that distance (0.75 = three quarters of the way out).",
                    "It also hunts anyone it can reach this far out, and gives up on a player who comes back inside it.")
            .defineInRange("callFraction", 0.75, 0.1, 1.0);

    public static final ModConfigSpec.IntValue SEA_DELAY = BUILDER
            .comment("Seconds past the spawn distance before it rises.")
            .defineInRange("arrivalSeconds", 10, 0, 600);

    public static final ModConfigSpec.DoubleValue SEA_HEALTH = BUILDER
            .comment("Health of the first keeper with one fighter (a wither has 300, Abaddon 800). Past 1000 it takes a share of each hit",
                    "instead, to the same effect.")
            .defineInRange("health", 800.0, 1.0, 1000000.0);

    public static final ModConfigSpec.DoubleValue SEA_ARMOR = BUILDER
            .comment("Armour (not doubled).")
            .defineInRange("armor", 12.0, 0.0, 30.0);

    public static final ModConfigSpec.DoubleValue SEA_RAM = BUILDER
            .comment("Base damage: the first keeper's ram. Every attack scales from it (fluke slam 14, breach 20, song ring 7 at 16).",
                    "Keeper damage ignores armour points but not Protection.")
            .defineInRange("ramDamage", 16.0, 0.0, 10000.0);

    public static final ModConfigSpec.DoubleValue SEA_FIGHTER_SHARE = BUILDER
            .comment("Health added for each fighter after the first, as a share of its health (0.5: +50% each, up to 4 fighters).",
                    "A fighter is a player it hunts or who has hurt it, within 96 blocks.")
            .defineInRange("fighterHealthShare", 0.5, 0.0, 10.0);

    public static final ModConfigSpec.IntValue SEA_ENRAGE = BUILDER
            .comment("Minutes into a fight before it enrages: attacks twice as often, each x1.25 (0 = never).")
            .defineInRange("enrageMinutes", 10, 0, 600);

    public static final ModConfigSpec.DoubleValue SEA_MAX_HIT = BUILDER
            .comment("Biggest blow it takes, before its multipliers, and the most it deals in one hit.")
            .defineInRange("maxHit", 40.0, 1.0, 100000.0);

    public static final ModConfigSpec.DoubleValue SEA_ELDER_HEALTH = BUILDER
            .comment("The Elder (the first doubling): health multiplier.")
            .defineInRange("elderHealth", 1.2, 0.1, 100.0);

    public static final ModConfigSpec.DoubleValue SEA_ELDER_DAMAGE = BUILDER
            .comment("The Elder: damage multiplier.")
            .defineInRange("elderDamage", 1.1, 0.1, 100.0);

    public static final ModConfigSpec.DoubleValue SEA_TIER_SCALE = BUILDER
            .comment("Each doubling past the Elder multiplies health and damage by this (1.41421 = the square root of 2).")
            .defineInRange("tierScale", 1.41421, 1.0, 10.0);

    public static final ModConfigSpec.IntValue SEA_SONG_GROUND = BUILDER
            .comment("Seconds a flier hit by a song ring can't fly or glide.")
            .defineInRange("songGroundSeconds", 5, 0, 600);

    public static final ModConfigSpec.IntValue SEA_COOLDOWN = BUILDER
            .comment("Minutes after one is killed before another can come.")
            .defineInRange("cooldownMinutes", 20, 0, 10080);

    public static final ModConfigSpec.IntValue SEA_KILLS_PER_DOUBLING = BUILDER
            .comment("Every this many kills, the next keeper doubles (0 = never): its loot doubles, and its health and damage grow",
                    "by elderHealth/elderDamage for the first doubling and tierScale for each after.")
            .defineInRange("killsPerDoubling", 3, 0, 1000);

    public static final ModConfigSpec.IntValue SEA_MAX_DOUBLINGS = BUILDER
            .comment("Most times it can double (3: up to 8 times as strong).")
            .defineInRange("maxDoublings", 3, 0, 10);

    public static final ModConfigSpec.IntValue SEA_BROOD_COUNT = BUILDER
            .comment("A doubled keeper (30% bigger) looses this many player-sized brood at its prey, one at a time.",
                    "Very fast, no drops, and gone when their keeper dies or leaves (0 = none).")
            .defineInRange("broodCount", 4, 0, 16);

    public static final ModConfigSpec.IntValue SEA_BROOD_INTERVAL = BUILDER
            .comment("Seconds between brood.")
            .defineInRange("broodIntervalSeconds", 15, 1, 600);

    public static final ModConfigSpec.DoubleValue SEA_BROOD_DAMAGE = BUILDER
            .comment("Damage of one brood bite (an enderman hits for 7).")
            .defineInRange("broodDamage", 7.0, 0.0, 1000.0);

    public static final ModConfigSpec.DoubleValue SEA_PALE_HIDE_CHANCE = BUILDER
            .comment("Chance a killed keeper drops a Pale Hide (for Sounding Boots), rolled once per kill however strong it was.")
            .defineInRange("paleHideChance", 0.5, 0.0, 1.0);

    static {
        BUILDER.pop();
    }

    public static final ModConfigSpec SPEC = BUILDER.build();
}
