package io.github.alexlacy.dominion.gametest;

import io.github.alexlacy.dominion.mobs.keepers.KeeperBlocks;
import io.github.alexlacy.dominion.mobs.keepers.KeeperOfTheSea;
import io.github.alexlacy.dominion.mobs.keepers.KeeperOfTheVoid;
import io.github.alexlacy.dominion.mobs.keepers.KeeperRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

/** Game tests for the keepers (mobs.keepers), registered by DominionGameTests. */
final class KeeperGameTests {
    private KeeperGameTests() {}

    /** A keeper's passage clears stone and leaves bedrock and barriers. */
    static void breakAllButUnbreakable(GameTestHelper helper) {
        helper.setBlock(new BlockPos(1, 1, 1), Blocks.STONE);
        helper.setBlock(new BlockPos(1, 2, 1), Blocks.BEDROCK);
        KeeperOfTheVoid keeper = helper.spawn(KeeperRegistry.KEEPER_OF_THE_VOID.get(), new BlockPos(1, 1, 1));
        try {
            int broken = KeeperBlocks.clear(helper.getLevel(), keeper, 0);
            DominionGameTests.check(helper, helper.getBlockState(new BlockPos(1, 1, 1)).isAir(), "stone survived a keeper");
            DominionGameTests.check(helper, helper.getBlockState(new BlockPos(1, 2, 1)).is(Blocks.BEDROCK), "a keeper broke bedrock");
            BlockPos at = helper.absolutePos(new BlockPos(1, 1, 1));
            DominionGameTests.check(helper, !KeeperBlocks.breakable(helper.getLevel(), at, Blocks.BARRIER.defaultBlockState()), "a keeper may break a barrier");
            DominionGameTests.check(helper, !KeeperBlocks.breakable(helper.getLevel(), at, Blocks.END_PORTAL_FRAME.defaultBlockState()), "a keeper may break an end portal frame");
            DominionGameTests.check(helper, KeeperBlocks.breakable(helper.getLevel(), at, Blocks.OBSIDIAN.defaultBlockState()), "a keeper may not break obsidian");
            DominionGameTests.check(helper, broken == 1, "expected 1 block broken, was " + broken);
        } finally {
            keeper.discard();
        }
        helper.succeed();
    }

    /** Nothing hurts the Keeper of the Void but /kill. */
    static void voidCannotBeHurt(GameTestHelper helper) {
        KeeperOfTheVoid keeper = helper.spawn(KeeperRegistry.KEEPER_OF_THE_VOID.get(), new BlockPos(1, 1, 1));
        try {
            Player p = helper.makeMockPlayer(GameType.SURVIVAL);
            float hp = keeper.getHealth();
            boolean hurt = keeper.hurtServer(helper.getLevel(), keeper.damageSources().playerAttack(p), 1000f);
            DominionGameTests.check(helper, !hurt && keeper.getHealth() == hp, "a player hurt the Keeper of the Void");
            keeper.hurtServer(helper.getLevel(), keeper.damageSources().explosion(null, null), 1000f);
            keeper.hurtServer(helper.getLevel(), keeper.damageSources().inWall(), 1000f);
            DominionGameTests.check(helper, keeper.isAlive() && keeper.getHealth() == hp, "an explosion or a wall hurt the Keeper of the Void");
            keeper.kill(helper.getLevel());
            DominionGameTests.check(helper, !keeper.isAlive(), "/kill didn't kill the Keeper of the Void");
        } finally {
            keeper.discard();
        }
        helper.succeed();
    }

    /** A doubled Keeper of the Sea has double health; armour stays. */
    static void seaDoubles(GameTestHelper helper) {
        KeeperOfTheSea keeper = helper.spawn(KeeperRegistry.KEEPER_OF_THE_SEA.get(), new BlockPos(1, 1, 1));
        try {
            keeper.configure(4, 1000, 12, 16);
            DominionGameTests.check(helper, Math.abs(keeper.effectiveMaxHealth() - 4000) < 1 && keeper.getHealth() == keeper.getMaxHealth(),
                    "x4 keeper has " + keeper.effectiveMaxHealth() + " effective health");
            // A 40-damage hit takes a quarter of that off the 1000 it really has.
            Player p = helper.makeMockPlayer(GameType.SURVIVAL);
            keeper.hurtServer(helper.getLevel(), keeper.damageSources().playerAttack(p), 40f);
            DominionGameTests.check(helper, keeper.getMaxHealth() - keeper.getHealth() <= 10.01f, "x4 keeper lost " + (keeper.getMaxHealth() - keeper.getHealth()) + " to a 40 hit");
            DominionGameTests.check(helper, keeper.getArmorValue() == 12, "x4 keeper's armour is " + keeper.getArmorValue());
            DominionGameTests.check(helper, keeper.strength() == 4, "strength " + keeper.strength());
            DominionGameTests.check(helper, Math.abs(keeper.getBbWidth() - 6.5f) < 0.01f, "x4 keeper is " + keeper.getBbWidth() + " wide, not 30% over 5");
            var b = keeper.looseBrood(helper.getLevel(), p, 7);
            DominionGameTests.check(helper, b != null && b.isAlive(), "no brood");
            keeper.discard();
            DominionGameTests.check(helper, b.isRemoved(), "brood outlived its keeper");
        } finally {
            keeper.discard();
        }
        helper.succeed();
    }
}
