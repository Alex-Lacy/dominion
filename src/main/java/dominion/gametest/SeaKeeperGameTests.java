package dominion.gametest;

import dominion.mobs.keepers.KeeperBrood;
import dominion.mobs.keepers.KeeperOfTheSea;
import dominion.mobs.keepers.KeeperRegistry;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * The Keeper of the Sea's boss fight (dominion-design/keeper-fight/keeper-of-the-sea-fight-spec.md), registered by
 * DominionGameTests. The keepers are made with no AI and no armour, so each test drives exactly the rule it checks.
 */
final class SeaKeeperGameTests {
    private SeaKeeperGameTests() {}

    private static KeeperOfTheSea keeper(GameTestHelper helper, int strength) {
        KeeperOfTheSea k = helper.spawn(KeeperRegistry.KEEPER_OF_THE_SEA.get(), new BlockPos(1, 1, 1));
        k.setNoAi(true);
        k.configure(strength, 800, 0, 16);
        return k;
    }

    /**
     * One magic hit (no attacker, no armour) of amount; returns the health it took. Each test hits a keeper once
     * before its hurt cooldown would swallow a second blow, or uses a fresh keeper.
     */
    private static float hit(GameTestHelper helper, KeeperOfTheSea k, float amount) {
        float before = k.getHealth();
        k.hurtServer(helper.getLevel(), k.damageSources().magic(), amount);
        return before - k.getHealth();
    }

    private static boolean near(double a, double b) {
        return Math.abs(a - b) < 0.6;
    }

    /** Tiers: health 800 / 960 / 1358 / 1920 with one fighter, damage x1 / 1.1 / 1.56 / 2.2; the Elder is 30% bigger. */
    static void tierStats(GameTestHelper helper) {
        double[] health = {800, 960, 1357.6, 1920};
        double[] damage = {1, 1.1, 1.5556, 2.2};
        int[] strengths = {1, 2, 4, 8};
        for (int i = 0; i < 4; i++) {
            KeeperOfTheSea k = keeper(helper, strengths[i]);
            try {
                DominionGameTests.check(helper, near(k.effectiveMaxHealth(), health[i]), "x" + strengths[i] + " has " + k.effectiveMaxHealth() + " health, want " + health[i]);
                DominionGameTests.check(helper, Math.abs(k.blow(16) - 16 * damage[i]) < 0.05, "x" + strengths[i] + " rams for " + k.blow(16) + ", want " + 16 * damage[i]);
                if (strengths[i] == 2) {
                    DominionGameTests.check(helper, Math.abs(k.getBbWidth() - 6.5f) < 0.01f, "the Elder is " + k.getBbWidth() + " wide, not 30% over 5");
                    Player p = helper.makeMockPlayer(GameType.SURVIVAL);
                    KeeperBrood b = k.looseBrood(helper.getLevel(), p, 7);
                    DominionGameTests.check(helper, b != null && b.isAlive(), "no brood");
                    k.discard();
                    DominionGameTests.check(helper, b.isRemoved(), "brood outlived its keeper");
                }
            } finally {
                k.discard();
            }
        }
        helper.succeed();
    }

    /** No blow carries it past a phase threshold: a 1000 hit takes no more than 40, and health can't be set below 60%. */
    static void phaseGate(GameTestHelper helper) {
        KeeperOfTheSea k = keeper(helper, 1);
        try {
            float took = hit(helper, k, 1000);
            DominionGameTests.check(helper, took > 39 && took <= 40.01f, "a 1000 hit took " + took + ", not 40");
            k.setHealth(1);
            DominionGameTests.check(helper, k.getHealth() >= 0.6f * k.getMaxHealth() - 0.01f, "health went past the Song's gate to " + k.getHealth());
            DominionGameTests.check(helper, k.phase() == KeeperOfTheSea.HUNT, "phase " + k.phase());
        } finally {
            k.discard();
        }
        helper.succeed();
    }

    /** Health grows by half for each fighter after the first: two fighters, 1200 health, each hit takes two thirds. */
    static void fighters(GameTestHelper helper) {
        KeeperOfTheSea k = keeper(helper, 1), alone = keeper(helper, 1);
        try {
            DominionGameTests.check(helper, near(hit(helper, alone, 10), 10), "one fighter: a 10 hit didn't take 10");
            k.noteFighter(UUID.randomUUID());
            k.noteFighter(UUID.randomUUID());
            DominionGameTests.check(helper, k.fighterCount() == 2, "fighters " + k.fighterCount());
            DominionGameTests.check(helper, near(k.effectiveMaxHealth(), 1200), "two fighters: " + k.effectiveMaxHealth() + " health, want 1200");
            float took = hit(helper, k, 10);
            DominionGameTests.check(helper, Math.abs(took - 10 * 800 / 1200f) < 0.05, "two fighters: a 10 hit took " + took);
            for (int i = 0; i < 5; i++) k.noteFighter(UUID.randomUUID());
            DominionGameTests.check(helper, k.fighterCount() == 4, "fighters capped at 4, was " + k.fighterCount());
        } finally {
            k.discard();
            alone.discard();
        }
        helper.succeed();
    }

    /** A song ring hurts a player in water, not one standing on a block. */
    static void songNeedsWater(GameTestHelper helper) {
        helper.setBlock(new BlockPos(2, 1, 2), Blocks.WATER);
        helper.setBlock(new BlockPos(0, 1, 0), Blocks.STONE);
        KeeperOfTheSea k = keeper(helper, 1);
        try {
            Player swimmer = helper.makeMockPlayer(GameType.SURVIVAL);
            swimmer.setPos(helper.absoluteVec(new Vec3(2.5, 1.1, 2.5)));
            Player standing = helper.makeMockPlayer(GameType.SURVIVAL);
            standing.setPos(helper.absoluteVec(new Vec3(0.5, 2.0, 0.5)));
            standing.setOnGround(true);
            DominionGameTests.check(helper, KeeperOfTheSea.touchingWater(swimmer), "the swimmer isn't touching water");
            DominionGameTests.check(helper, !KeeperOfTheSea.touchingWater(standing), "standing on stone counts as touching water");
            float hp = swimmer.getHealth();
            k.songStrike(helper.getLevel(), swimmer);
            DominionGameTests.check(helper, swimmer.getHealth() < hp, "the song didn't hurt the swimmer");
            hp = standing.getHealth();
            k.songStrike(helper.getLevel(), standing);
            DominionGameTests.check(helper, standing.getHealth() == hp, "the song hurt a player standing on a block");
        } finally {
            k.discard();
        }
        helper.succeed();
    }

    /** A song ring takes a flier out of the sky: it's hurt, and can't fly until the grounding wears off. */
    static void songGroundsFliers(GameTestHelper helper) {
        KeeperOfTheSea k = keeper(helper, 1);
        try {
            Player flier = helper.makeMockPlayer(GameType.SURVIVAL);
            flier.setPos(helper.absoluteVec(new Vec3(1.5, 2.5, 1.5)));
            flier.getAbilities().mayfly = true;
            flier.getAbilities().flying = true;
            float hp = flier.getHealth();
            k.songStrike(helper.getLevel(), flier);
            DominionGameTests.check(helper, flier.getHealth() < hp, "the song didn't hurt the flier");
            DominionGameTests.check(helper, !flier.getAbilities().flying, "the flier is still flying");
            DominionGameTests.check(helper, flier.getAbilities().mayfly, "grounding took the flier's wings away for good");
            DominionGameTests.check(helper, k.isGrounded(flier), "the flier isn't grounded");
        } finally {
            k.discard();
        }
        helper.succeed();
    }

    /** It takes x1.5 while it wallows, and x1.25 on the harpoon scars (the back, open while it spouts). */
    static void openings(GameTestHelper helper) {
        KeeperOfTheSea wallowing = keeper(helper, 1), spouting = keeper(helper, 1), under = keeper(helper, 1);
        try {
            wallowing.forceAction(KeeperOfTheSea.WALLOW);
            float took = hit(helper, wallowing, 10);
            DominionGameTests.check(helper, Math.abs(took - 15) < 0.05, "wallowing, a 10 hit took " + took + ", not 15");
            spouting.forceAction(KeeperOfTheSea.SPOUT);
            float before = spouting.getHealth();
            spouting.getParts()[3].hurtServer(helper.getLevel(), spouting.damageSources().magic(), 10);
            took = before - spouting.getHealth();
            DominionGameTests.check(helper, Math.abs(took - 12.5) < 0.05, "a 10 hit on the back took " + took + ", not 12.5");
            under.forceAction(KeeperOfTheSea.CIRCLE);
            before = under.getHealth();
            boolean hurt = under.getParts()[3].hurtServer(helper.getLevel(), under.damageSources().magic(), 10);
            DominionGameTests.check(helper, !hurt && under.getHealth() == before, "the back was hit while it was under water");
        } finally {
            wallowing.discard();
            spouting.discard();
            under.discard();
        }
        helper.succeed();
    }

    /** The Elder's Brood Guard: with two brood about, it takes half damage. */
    static void broodGuard(GameTestHelper helper) {
        KeeperOfTheSea k = keeper(helper, 2), bare = keeper(helper, 2);
        try {
            DominionGameTests.check(helper, near(hit(helper, bare, 10), 10), "no brood: a 10 hit didn't take 10");
            Player p = helper.makeMockPlayer(GameType.SURVIVAL);
            k.looseBrood(helper.getLevel(), p, 7);
            k.looseBrood(helper.getLevel(), p, 7);
            DominionGameTests.check(helper, k.broodGuarding(), "two brood aren't guarding it");
            float took = hit(helper, k, 10);
            DominionGameTests.check(helper, Math.abs(took - 5) < 0.05, "guarded, a 10 hit took " + took + ", not 5");
        } finally {
            k.discard();
            bare.discard();
        }
        helper.succeed();
    }

    /** A swallowed player's hits do double, and they're spat out after three seconds. */
    static void swallow(GameTestHelper helper) {
        KeeperOfTheSea k = keeper(helper, 2);
        try {
            Player p = helper.makeMockPlayer(GameType.SURVIVAL);
            p.setPos(helper.absoluteVec(new Vec3(1.5, 2, 1.5)));
            k.swallow(p);
            float before = k.getHealth();
            k.hurtServer(helper.getLevel(), k.damageSources().playerAttack(p), 10);
            float took = before - k.getHealth();
            DominionGameTests.check(helper, Math.abs(took - 20) < 0.05, "from inside, a 10 hit took " + took + ", not 20");
            for (int i = 0; i < 59; i++) k.tickSwallow(helper.getLevel());
            DominionGameTests.check(helper, k.swallowed() == p, "spat out too soon");
            k.tickSwallow(helper.getLevel());
            k.tickSwallow(helper.getLevel());
            DominionGameTests.check(helper, k.swallowed() == null, "still swallowed after three seconds");
        } finally {
            k.discard();
        }
        helper.succeed();
    }

    /** No blow is over 40 raw, even from the strongest keeper. */
    static void blowCap(GameTestHelper helper) {
        KeeperOfTheSea k = keeper(helper, 8);
        try {
            for (float raw : new float[] {16, 14, 20, 9, 3, 7, 18, 4}) {
                DominionGameTests.check(helper, k.blow(raw) <= 40.0001f, "x8 blow of " + raw + " deals " + k.blow(raw));
            }
            DominionGameTests.check(helper, Math.abs(k.blow(20) - 40) < 0.01, "x8 breach should hit the 40 cap, deals " + k.blow(20));
        } finally {
            k.discard();
        }
        helper.succeed();
    }

    /** A player struck by a breach isn't struck again by that breach's crash wave; anyone else is. */
    static void breachSparesCrash(GameTestHelper helper) {
        KeeperOfTheSea k = keeper(helper, 1);
        try {
            Player struck = helper.makeMockPlayer(GameType.SURVIVAL);
            Player other = helper.makeMockPlayer(GameType.SURVIVAL);
            k.newBreach();
            DominionGameTests.check(helper, k.breachStrike(helper.getLevel(), struck, 20), "the breach didn't hurt");
            DominionGameTests.check(helper, !k.crashStrike(helper.getLevel(), struck), "the crash wave hit a player the breach already struck");
            DominionGameTests.check(helper, k.crashStrike(helper.getLevel(), other), "the crash wave missed a player the breach didn't strike");
        } finally {
            k.discard();
        }
        helper.succeed();
    }

    /**
     * A ram at a hovering flier 34 blocks off, started side-on from the circle, still hits it (audit M1). It waits
     * until the level can find the flier: the land under it loads in the background, however many ticks that takes
     * (this server doesn't pace its ticks), and until then the ram passes through it.
     */
    static void ramReachesFlier(GameTestHelper helper) {
        KeeperOfTheSea k = keeper(helper, 1);
        var flier = DominionGameTests.survivalPlayer(helper);
        flier.getAbilities().mayfly = true;
        flier.getAbilities().flying = true;
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 30, 1.5));
        k.snapTo(at.x, at.y, at.z, 0, 0);
        flier.snapTo(at.add(34, 0, 0));
        helper.startSequence().thenWaitUntil(() -> {
            flier.snapTo(at.add(34, 0, 0));
            DominionGameTests.check(helper, helper.getLevel().getEntities(k, flier.getBoundingBox()).contains(flier), "the land under the flier never loaded");
        }).thenExecute(() -> {
            try {
                k.snapTo(at.x, at.y, at.z, 0, 0);
                flier.snapTo(at.add(34, 0, 0));
                flier.setDeltaMovement(Vec3.ZERO);
                boolean hit = k.testAirRam(helper.getLevel(), flier);
                DominionGameTests.check(helper, hit, "the ram missed a hovering flier 34 blocks away (keeper went " + at + " to " + k.position()
                        + ", flier at " + flier.position() + ", contacts " + k.testRamContacts + ", closest " + k.testRamClosest + ")");
            } finally {
                k.discard();
                helper.getLevel().getServer().getPlayerList().remove(flier);
            }
        }).thenSucceed();
    }
}
