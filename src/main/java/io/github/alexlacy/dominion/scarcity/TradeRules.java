package io.github.alexlacy.dominion.scarcity;

import io.github.alexlacy.dominion.planner.HomeLocator;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.trading.MerchantOffer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * Trade gates from the scarcity preset. Wandering traders never sell a homed item (they'd carry it everywhere).
 * Villagers sell a homed item only where it's at home (a cleric in the desert sells redstone, elsewhere not).
 * Offers are filtered when a player opens trading, so the rules hold for villagers moved later too.
 */
public final class TradeRules {
    private TradeRules() {}

    public static void register(IEventBus bus) {
        bus.addListener(TradeRules::onInteract);
    }

    static void onInteract(PlayerInteractEvent.EntityInteract event) {
        if (event.getLevel().isClientSide() || !(event.getTarget() instanceof AbstractVillager merchant)) return;
        filter(merchant);
    }

    /** Removes offers the merchant may not make here. Returns how many went. */
    public static int filter(AbstractVillager merchant) {
        HomeLocator loc = GrowthRules.locator(merchant.level());
        if (loc == null) return 0;
        net.minecraft.world.item.trading.MerchantOffers offers = merchant.getOffers();
        int before = offers.size();
        boolean wandering = merchant instanceof WanderingTrader;
        offers.removeIf(o -> !allowed(o, merchant, loc, wandering));
        return before - offers.size();
    }

    static boolean allowed(MerchantOffer offer, AbstractVillager merchant, HomeLocator loc, boolean wandering) {
        Item item = offer.getResult().getItem();
        // Ore items follow this world's placed veins, not every biome on the ore's list.
        List<String> homes = loc.homesHere(BuiltInRegistries.ITEM.getKey(item).toString(), GrowthRules.scarcity());
        if (homes == null) return true;
        if (wandering) return false;
        return loc.isHome(homes, merchant.getX(), merchant.getZ(), GrowthRules.biomeId(merchant.level(), merchant.blockPosition()));
    }
}
