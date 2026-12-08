package io.github.alexlacy.dominion.gametest;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.registries.datamaps.builtin.NeoForgeDataMaps;

/** Coal is the better fuel: it cooks 12 items (vanilla 8), charcoal 6, a block of coal 108. */
final class FuelGameTests {
    private FuelGameTests() {}

    private static int burn(Item item) {
        var fuel = item.builtInRegistryHolder().getData(NeoForgeDataMaps.FURNACE_FUELS);
        return fuel == null ? 0 : fuel.burnTime();
    }

    static void coalOutburnsCharcoal(GameTestHelper helper) {
        DominionGameTests.check(helper, burn(Items.COAL) == 12 * 200, "coal burns " + burn(Items.COAL) + " ticks, want 2400 (12 items)");
        DominionGameTests.check(helper, burn(Items.CHARCOAL) == 6 * 200, "charcoal burns " + burn(Items.CHARCOAL) + " ticks, want 1200 (6 items)");
        DominionGameTests.check(helper, burn(Items.COAL_BLOCK) == 108 * 200, "a coal block burns " + burn(Items.COAL_BLOCK) + " ticks, want 21600 (108 items)");
        helper.succeed();
    }
}
