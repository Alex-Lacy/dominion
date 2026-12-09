package io.github.alexlacy.dominion.gametest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Coal is the better fuel: in a furnace it cooks 12 items (vanilla 8), charcoal 6, a block of coal 108. */
final class FuelGameTests {
    private FuelGameTests() {}

    /** A furnace that says how long a fuel would burn in it. */
    private static final class Probe extends FurnaceBlockEntity {
        Probe(BlockPos pos, BlockState state) {
            super(pos, state);
        }

        int burn(ServerLevel level, ItemStack stack) {
            return getBurnDuration(level, stack);
        }
    }

    /** Charcoal over a stick makes Dominion's 2 torches; the vanilla torch recipe takes coal only. */
    static void charcoalMakesTwoTorches(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var recipes = level.getServer().getRecipeManager();
        var charcoal = net.minecraft.world.item.crafting.CraftingInput.of(1, 2, java.util.List.of(new ItemStack(Items.CHARCOAL), new ItemStack(Items.STICK)));
        var coal = net.minecraft.world.item.crafting.CraftingInput.of(1, 2, java.util.List.of(new ItemStack(Items.COAL), new ItemStack(Items.STICK)));
        var vanilla = recipes.byKey(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.RECIPE,
                net.minecraft.resources.Identifier.withDefaultNamespace("torch")));
        DominionGameTests.check(helper, vanilla.isPresent(), "minecraft:torch is missing");
        @SuppressWarnings("unchecked")
        var torch = (net.minecraft.world.item.crafting.Recipe<net.minecraft.world.item.crafting.CraftingInput>) vanilla.get().value();
        DominionGameTests.check(helper, !torch.matches(charcoal, level), "minecraft:torch still takes charcoal");
        DominionGameTests.check(helper, torch.matches(coal, level), "minecraft:torch no longer takes coal");
        var found = recipes.getRecipeFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING, charcoal, level);
        DominionGameTests.check(helper, found.isPresent() && found.get().id().identifier().toString().equals("dominion:torch_from_charcoal"),
                "charcoal over a stick crafts " + found.map(h -> h.id().identifier().toString()).orElse("nothing"));
        helper.succeed();
    }

    static void coalOutburnsCharcoal(GameTestHelper helper) {
        BlockPos rel = new BlockPos(1, 1, 1);
        helper.setBlock(rel, Blocks.FURNACE);
        BlockPos abs = helper.absolutePos(rel);
        Probe probe = new Probe(abs, helper.getLevel().getBlockState(abs));
        probe.setLevel(helper.getLevel());
        ServerLevel level = helper.getLevel();
        int coal = probe.burn(level, new ItemStack(Items.COAL)), charcoal = probe.burn(level, new ItemStack(Items.CHARCOAL));
        int block = probe.burn(level, new ItemStack(Items.COAL_BLOCK)), plank = probe.burn(level, new ItemStack(Items.OAK_PLANKS));
        DominionGameTests.check(helper, coal == 12 * 200, "coal burns " + coal + " ticks, want 2400 (12 items)");
        DominionGameTests.check(helper, charcoal == 6 * 200, "charcoal burns " + charcoal + " ticks, want 1200 (6 items)");
        DominionGameTests.check(helper, block == 108 * 200, "a coal block burns " + block + " ticks, want 21600 (108 items)");
        DominionGameTests.check(helper, plank == 300, "oak planks burn " + plank + " ticks, want vanilla's 300");
        helper.succeed();
    }
}
