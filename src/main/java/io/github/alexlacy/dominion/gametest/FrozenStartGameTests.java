package io.github.alexlacy.dominion.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;

/**
 * A frozen start that works: ice drops to any pickaxe (so frozen ponds are a renewable good), goats drop 1 to 2
 * mutton and breed on carrots as well as wheat.
 */
final class FrozenStartGameTests {
    private FrozenStartGameTests() {}

    private static java.util.List<ItemStack> iceDrops(GameTestHelper helper, ItemStack tool) {
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        return Block.getDrops(Blocks.ICE.defaultBlockState(), helper.getLevel(), pos, null, null, tool);
    }

    /** Ice gives ice to any pickaxe and to Silk Touch, and nothing to a bare hand (as in vanilla). */
    static void iceDropsToAnyPickaxe(GameTestHelper helper) {
        for (ItemStack pick : new ItemStack[] {new ItemStack(Items.WOODEN_PICKAXE), new ItemStack(Items.IRON_PICKAXE)}) {
            var drops = iceDrops(helper, pick);
            DominionGameTests.check(helper, drops.size() == 1 && drops.get(0).is(Items.ICE) && drops.get(0).getCount() == 1,
                    "ice broken with " + pick.getItem() + " dropped " + drops);
        }
        DominionGameTests.check(helper, iceDrops(helper, ItemStack.EMPTY).isEmpty(), "ice dropped to a bare hand");
        ItemStack silk = new ItemStack(Items.IRON_SHOVEL);
        silk.enchant(helper.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SILK_TOUCH), 1);
        var drops = iceDrops(helper, silk);
        DominionGameTests.check(helper, drops.size() == 1 && drops.get(0).is(Items.ICE), "Silk Touch on ice dropped " + drops);
        helper.succeed();
    }

    /** The goat table (empty in vanilla) gives 1 to 2 mutton a kill. */
    static void goatsDropMutton(GameTestHelper helper) {
        LootTable t = helper.getLevel().getServer().reloadableRegistries()
                .getLootTable(ResourceKey.create(Registries.LOOT_TABLE, Identifier.fromNamespaceAndPath("minecraft", "entities/goat")));
        DominionGameTests.check(helper, t != LootTable.EMPTY, "minecraft:entities/goat did not load");
        var goat = helper.spawn(EntityTypes.GOAT, new BlockPos(1, 1, 1));
        int total = 0;
        for (int i = 0; i < 40; i++) {
            LootParams params = new LootParams.Builder(helper.getLevel())
                    .withParameter(LootContextParams.THIS_ENTITY, goat)
                    .withParameter(LootContextParams.ORIGIN, goat.position())
                    .withParameter(LootContextParams.DAMAGE_SOURCE, goat.damageSources().generic())
                    .create(LootContextParamSets.ENTITY);
            int n = 0;
            for (ItemStack s : t.getRandomItems(params)) {
                DominionGameTests.check(helper, s.is(Items.MUTTON), "a goat dropped " + s);
                n += s.getCount();
            }
            DominionGameTests.check(helper, n >= 1 && n <= 2, "a goat dropped " + n + " mutton, not 1 to 2");
            total += n;
        }
        DominionGameTests.check(helper, total > 40 && total < 80, "40 goats dropped " + total + " mutton");
        goat.discard();
        helper.succeed();
    }

    /** Goats breed on carrots (frozen homes grow them) as well as wheat. */
    static void goatsEatCarrots(GameTestHelper helper) {
        var goat = helper.spawn(EntityTypes.GOAT, new BlockPos(1, 1, 1));
        DominionGameTests.check(helper, goat.isFood(new ItemStack(Items.CARROT)), "goats don't take carrots");
        DominionGameTests.check(helper, goat.isFood(new ItemStack(Items.WHEAT)), "goats no longer take wheat");
        goat.discard();
        helper.succeed();
    }
}
