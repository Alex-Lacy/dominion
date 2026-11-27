package io.github.alexlacy.dominion.claims;

import io.github.alexlacy.dominion.Dominion;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Registers the claim items, commands and the Founding Stone hand-out. */
public final class ClaimEvents {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Dominion.MODID);
    public static final DeferredItem<FoundingStoneItem> FOUNDING_STONE =
            ITEMS.registerItem("founding_stone", FoundingStoneItem::new, p -> p.stacksTo(1));

    private ClaimEvents() {}

    public static void register(IEventBus modBus, IEventBus gameBus) {
        ITEMS.register(modBus);
        gameBus.addListener((ServerStartedEvent e) -> Claims.start(e.getServer()));
        gameBus.addListener((ServerStoppedEvent e) -> Claims.stop());
        gameBus.addListener(ClaimCommands::register);
        gameBus.addListener(ClaimEvents::onLogin);
        gameBus.addListener(ClaimEvents::onRespawn);
        gameBus.addListener(ClaimEvents::onServerTick);
    }

    private static void onServerTick(net.neoforged.neoforge.event.tick.ServerTickEvent.Post event) {
        var server = event.getServer();
        if (Claims.session() == null || server.getTickCount() % 100 != 0) return;
        var level = server.overworld();
        Wilderness.of(level).decay(level, level.getGameTime());
    }

    private static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) giveStoneIfHomeless(p, true);
    }

    private static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) giveStoneIfHomeless(p, false);
    }

    /** A player with no territory and no stone gets one: the first time they join, and again if they lose it. */
    static void giveStoneIfHomeless(ServerPlayer p, boolean greet) {
        var s = Claims.session();
        if (s == null || !s.state().map().cellsOf(p.getUUID()).isEmpty()) return;
        if (Claims.count(p.getInventory(), FOUNDING_STONE.get()) > 0) return;
        p.getInventory().add(new ItemStack(FOUNDING_STONE.get()));
        boolean first = !s.state().hasHadStone(p.getUUID());
        s.state().markStoneGiven(p.getUUID());
        if (greet || first) {
            p.sendSystemMessage(Component.literal("You have a Founding Stone. Explore first: /claim tells you what grows, breeds and lies underground "
                    + "wherever you stand. Then use the stone on the ground where you want to live: it claims a block of 3 x 3 cells ("
                    + 3 * s.layout().cellBlocks() + " blocks across) and gives you settler's supplies. Until then the land is "
                    + "wilderness: you can't dig it."));
        }
    }

    public static Item stone() {
        return FOUNDING_STONE.get();
    }
}
