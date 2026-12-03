package io.github.alexlacy.dominion.gametest;

import io.github.alexlacy.dominion.Dominion;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;

/**
 * Dominion's loot tables load in the 26.3 format and their conditions and modifiers apply. Written in the old
 * format ("conditions" lists, "functions"), a pool's conditions were silently dropped: token mobs gave an emerald
 * every death, player or not, and the Keeper of the Sea's stacks came out as single items.
 */
final class LootGameTests {
    private LootGameTests() {}

    private static LootTable table(GameTestHelper helper, String path) {
        return helper.getLevel().getServer().reloadableRegistries()
                .getLootTable(ResourceKey.create(Registries.LOOT_TABLE, Identifier.fromNamespaceAndPath(Dominion.MODID, path)));
    }

    /** Rolls an entity table as if the mob died of something other than a player, n times. */
    private static java.util.List<ItemStack> rollNoPlayer(GameTestHelper helper, LootTable t, int n) {
        var mob = helper.spawn(EntityTypes.CREEPER, new BlockPos(1, 1, 1));
        try {
            java.util.List<ItemStack> all = new java.util.ArrayList<>();
            for (int i = 0; i < n; i++) {
                LootParams params = new LootParams.Builder(helper.getLevel())
                        .withParameter(LootContextParams.THIS_ENTITY, mob)
                        .withParameter(LootContextParams.ORIGIN, mob.position())
                        .withParameter(LootContextParams.DAMAGE_SOURCE, mob.damageSources().generic())
                        .create(LootContextParamSets.ENTITY);
                all.addAll(t.getRandomItems(params));
            }
            return all;
        } finally {
            mob.discard();
        }
    }

    /** A token mob not killed by a player never drops its emerald (the pool's killed_by_player condition holds). */
    static void tokenEmeraldNeedsAPlayer(GameTestHelper helper) {
        LootTable t = table(helper, "entities/meadow_creeper");
        DominionGameTests.check(helper, t != LootTable.EMPTY, "dominion:entities/meadow_creeper did not load");
        var drops = rollNoPlayer(helper, t, 40);
        DominionGameTests.check(helper, drops.stream().noneMatch(s -> s.is(Items.EMERALD)),
                "a meadow creeper dropped an emerald without a player kill");
        helper.succeed();
    }

    /** The Keeper of the Sea's counted drops come in stacks (set_count applies), and the trident needs a player. */
    static void keeperStacksAndTrident(GameTestHelper helper) {
        LootTable t = table(helper, "entities/keeper_of_the_sea");
        DominionGameTests.check(helper, t != LootTable.EMPTY, "dominion:entities/keeper_of_the_sea did not load");
        var drops = rollNoPlayer(helper, t, 10);
        int heart = 0;
        for (ItemStack s : drops) {
            if (s.is(Items.HEART_OF_THE_SEA)) heart++;
            if (s.is(Items.BONE_BLOCK)) DominionGameTests.check(helper, s.getCount() >= 12, "bone blocks came as " + s.getCount() + ", not 12 to 24");
            if (s.is(Items.PRISMARINE_CRYSTALS)) DominionGameTests.check(helper, s.getCount() >= 8, "prismarine crystals came as " + s.getCount() + ", not 8 to 16");
            DominionGameTests.check(helper, !s.is(Items.TRIDENT), "trident dropped without a player kill");
        }
        DominionGameTests.check(helper, heart == 10, "heart of the sea dropped " + heart + " times in 10");
        helper.succeed();
    }

    /** Every block and entity table Dominion ships loads (a table in an unreadable format comes back empty). */
    static void allTablesLoad(GameTestHelper helper) {
        String[] paths = {"blocks/claim_table", "blocks/founding_altar", "blocks/market_board", "blocks/outpost_altar",
                "blocks/siege_camp", "blocks/trading_post", "blocks/treaty_table", "entities/keeper_of_the_sea"};
        for (String p : paths) DominionGameTests.check(helper, table(helper, p) != LootTable.EMPTY, "dominion:" + p + " did not load");
        for (var tok : io.github.alexlacy.dominion.mobs.TokenMobRegistry.TABLE.tokens()) {
            DominionGameTests.check(helper, table(helper, "entities/" + tok.id()) != LootTable.EMPTY, "dominion:entities/" + tok.id() + " did not load");
        }
        helper.succeed();
    }
}
