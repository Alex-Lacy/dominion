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
    public static final DeferredItem<OutpostStoneItem> OUTPOST_STONE =
            ITEMS.registerItem("outpost_stone", OutpostStoneItem::new, p -> p.stacksTo(1).rarity(net.minecraft.world.item.Rarity.EPIC));
    public static final DeferredItem<DowsingRodItem> DOWSING_ROD =
            ITEMS.registerItem("dowsing_rod", DowsingRodItem::new, p -> p.durability(DowsingRodItem.USES));
    public static final DeferredItem<DeedItem> DEED = ITEMS.registerItem("land_deed", DeedItem::new, p -> p.stacksTo(1));
    public static final DeferredItem<Treaties.TreatyItem> TREATY = ITEMS.registerItem("treaty", Treaties.TreatyItem::new, p -> p.stacksTo(1));
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Dominion.MODID);
    public static final net.neoforged.neoforge.registries.DeferredBlock<ClaimTableBlock> CLAIM_TABLE =
            BLOCKS.registerBlock("claim_table", ClaimTableBlock::new, p -> p.mapColor(net.minecraft.world.level.material.MapColor.WOOD)
                    .strength(2.5f).noOcclusion().sound(net.minecraft.world.level.block.SoundType.WOOD));
    /** Explosion-proof (like bedrock), mined with a pickaxe like stone. Pistons can't move it: its place is on record. */
    public static final net.neoforged.neoforge.registries.DeferredBlock<FoundingAltarBlock> FOUNDING_ALTAR =
            BLOCKS.registerBlock("founding_altar", FoundingAltarBlock::new, p -> p.mapColor(net.minecraft.world.level.material.MapColor.STONE)
                    .strength(3.0f, 3600000f).requiresCorrectToolForDrops().noOcclusion().lightLevel(st -> 7)
                    .pushReaction(net.minecraft.world.level.material.PushReaction.IMMOVEABLE)
                    .sound(net.minecraft.world.level.block.SoundType.LODESTONE));
    /** An outpost's altar: the Outpost Stone set down. Like the Founding Altar, explosion-proof; mining it gives the stone back. */
    public static final net.neoforged.neoforge.registries.DeferredBlock<FoundingAltarBlock> OUTPOST_ALTAR =
            BLOCKS.registerBlock("outpost_altar", FoundingAltarBlock::new, p -> p.mapColor(net.minecraft.world.level.material.MapColor.COLOR_PURPLE)
                    .strength(3.0f, 3600000f).requiresCorrectToolForDrops().noOcclusion().lightLevel(st -> 9)
                    .pushReaction(net.minecraft.world.level.material.PushReaction.IMMOVEABLE)
                    .sound(net.minecraft.world.level.block.SoundType.LODESTONE));
    public static final net.neoforged.neoforge.registries.DeferredBlock<TradingPostBlock> TRADING_POST =
            BLOCKS.registerBlock("trading_post", TradingPostBlock::new, p -> p.mapColor(net.minecraft.world.level.material.MapColor.WOOD)
                    .strength(2.5f, 1200f).noOcclusion().sound(net.minecraft.world.level.block.SoundType.WOOD));
    public static final DeferredItem<net.minecraft.world.item.BlockItem> TRADING_POST_ITEM = ITEMS.registerSimpleBlockItem("trading_post", TRADING_POST);
    public static final net.neoforged.neoforge.registries.DeferredBlock<TreatyTableBlock> TREATY_TABLE =
            BLOCKS.registerBlock("treaty_table", TreatyTableBlock::new, p -> p.mapColor(net.minecraft.world.level.material.MapColor.WOOD)
                    .strength(2.5f, 1200f).noOcclusion().sound(net.minecraft.world.level.block.SoundType.WOOD));
    public static final DeferredItem<net.minecraft.world.item.BlockItem> TREATY_TABLE_ITEM = ITEMS.registerSimpleBlockItem("treaty_table", TREATY_TABLE);
    /** Siege camps: behind the siegeCamps config switch (see io.github.alexlacy.dominion.siege.Sieges). */
    public static final net.neoforged.neoforge.registries.DeferredBlock<io.github.alexlacy.dominion.siege.SiegeCampBlock> SIEGE_CAMP =
            BLOCKS.registerBlock("siege_camp", io.github.alexlacy.dominion.siege.SiegeCampBlock::new, p -> p.mapColor(net.minecraft.world.level.material.MapColor.PODZOL)
                    .strength(5.0f, 6.0f).sound(net.minecraft.world.level.block.SoundType.WOOD).noOcclusion().lightLevel(st -> 15));
    public static final DeferredItem<net.minecraft.world.item.BlockItem> SIEGE_CAMP_ITEM = ITEMS.registerSimpleBlockItem("siege_camp", SIEGE_CAMP);
    public static final net.neoforged.neoforge.registries.DeferredBlock<TradeLog.BoardBlock> MARKET_BOARD =
            BLOCKS.registerBlock("market_board", TradeLog.BoardBlock::new, p -> p.mapColor(net.minecraft.world.level.material.MapColor.WOOD)
                    .strength(2.0f).noOcclusion().sound(net.minecraft.world.level.block.SoundType.WOOD));
    public static final DeferredItem<net.minecraft.world.item.BlockItem> MARKET_BOARD_ITEM = ITEMS.registerSimpleBlockItem("market_board", MARKET_BOARD);
    /** /unstuck's temporary climbing block: crumbles after a few minutes, drops nothing, can't be moved or blasted into a shield. */
    public static final net.neoforged.neoforge.registries.DeferredBlock<UnstuckBlock> UNSTUCK_BLOCK =
            BLOCKS.registerBlock("unstuck_block", UnstuckBlock::new, p -> p.mapColor(net.minecraft.world.level.material.MapColor.COLOR_LIGHT_GRAY)
                    .strength(0.5f, 0.0f).sound(net.minecraft.world.level.block.SoundType.STONE).noLootTable()
                    .pushReaction(net.minecraft.world.level.material.PushReaction.IMMOVEABLE)
                    .isRedstoneConductor((st, l, pos) -> false).isValidSpawn((st, l, pos, type) -> false));
    public static final DeferredItem<UnstuckItem> UNSTUCK_ITEM =
            ITEMS.registerItem("unstuck_block", p -> new UnstuckItem(UNSTUCK_BLOCK.get(), p), p -> p.useBlockDescriptionPrefix());
    public static final DeferredRegister<net.minecraft.world.level.block.entity.BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(net.minecraft.core.registries.Registries.BLOCK_ENTITY_TYPE, Dominion.MODID);
    public static final java.util.function.Supplier<net.minecraft.world.level.block.entity.BlockEntityType<ClaimTableBlockEntity>> CLAIM_TABLE_ENTITY =
            BLOCK_ENTITIES.register("claim_table", () -> new net.minecraft.world.level.block.entity.BlockEntityType<>(ClaimTableBlockEntity::new, CLAIM_TABLE.get()));
    public static final java.util.function.Supplier<net.minecraft.world.level.block.entity.BlockEntityType<TradingPostBlockEntity>> TRADING_POST_ENTITY =
            BLOCK_ENTITIES.register("trading_post", () -> new net.minecraft.world.level.block.entity.BlockEntityType<>(TradingPostBlockEntity::new, TRADING_POST.get()));
    public static final java.util.function.Supplier<net.minecraft.world.level.block.entity.BlockEntityType<TreatyTableBlockEntity>> TREATY_TABLE_ENTITY =
            BLOCK_ENTITIES.register("treaty_table", () -> new net.minecraft.world.level.block.entity.BlockEntityType<>(TreatyTableBlockEntity::new, TREATY_TABLE.get()));
    public static final java.util.function.Supplier<net.minecraft.world.level.block.entity.BlockEntityType<io.github.alexlacy.dominion.siege.SiegeCampBlockEntity>> SIEGE_CAMP_ENTITY =
            BLOCK_ENTITIES.register("siege_camp", () -> new net.minecraft.world.level.block.entity.BlockEntityType<>(io.github.alexlacy.dominion.siege.SiegeCampBlockEntity::new, SIEGE_CAMP.get()));
    public static final java.util.function.Supplier<net.minecraft.world.level.block.entity.BlockEntityType<UnstuckBlockEntity>> UNSTUCK_ENTITY =
            BLOCK_ENTITIES.register("unstuck_block", () -> new net.minecraft.world.level.block.entity.BlockEntityType<>(UnstuckBlockEntity::new, UNSTUCK_BLOCK.get()));
    public static final DeferredRegister<net.minecraft.world.inventory.MenuType<?>> MENUS = DeferredRegister.create(net.minecraft.core.registries.Registries.MENU, Dominion.MODID);
    public static final java.util.function.Supplier<net.minecraft.world.inventory.MenuType<TradingPostMenu>> TRADING_POST_MENU =
            MENUS.register("trading_post", () -> net.neoforged.neoforge.common.extensions.IMenuTypeExtension.create(TradingPostMenu::new));
    public static final java.util.function.Supplier<net.minecraft.world.inventory.MenuType<TreatyTableMenu>> TREATY_TABLE_MENU =
            MENUS.register("treaty_table", () -> net.neoforged.neoforge.common.extensions.IMenuTypeExtension.create(TreatyTableMenu::new));
    public static final DeferredItem<net.minecraft.world.item.BlockItem> CLAIM_TABLE_ITEM = ITEMS.registerSimpleBlockItem("claim_table", CLAIM_TABLE);

    private ClaimEvents() {}


    public static void register(IEventBus modBus, IEventBus gameBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        MENUS.register(modBus);
        modBus.addListener(ClaimEvents::onPayloads);
        gameBus.addListener((ServerStartedEvent e) -> {
            Claims.start(e.getServer());
            if (Claims.session() != null) Treaties.start(e.getServer());
        });
        gameBus.addListener((ServerStoppedEvent e) -> {
            Claims.stop();
            Treaties.stop();
            ClaimTable.clear();
            LandReverts.forgetAll();
            Villagers.clear();
            TerritoryOutline.clear();
            TerritorySync.clear();
            START_MAP_DUE.clear();
        });
        gameBus.addListener(ClaimCommands::register);
        gameBus.addListener(Unstuck::register);
        gameBus.addListener(DeedItem::onDeath);
        gameBus.addListener(Deeds::onLeave);
        gameBus.addListener(Deeds::onJoin);
        gameBus.addListener(Deeds::onStoneHurt);
        gameBus.addListener(Deeds::onTick);
        gameBus.addListener(Treaties::register);
        gameBus.addListener(ClaimEvents::onLogin);
        gameBus.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            var s = Claims.session();
            if (s != null) s.state().seen(e.getEntity().getUUID(), System.currentTimeMillis());
            ClaimTable.forget(e.getEntity().getUUID());
        });
        gameBus.addListener(ClaimEvents::onRespawn);
        gameBus.addListener(ClaimEvents::onServerTick);
    }

    /** Claim table messages. Clients without Dominion can't join anyway: its blocks, items and mobs must match. */
    private static void onPayloads(net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent event) {
        event.registrar("1")
                .playToClient(ClaimMapPayload.TYPE, ClaimMapPayload.CODEC, (msg, ctx) -> io.github.alexlacy.dominion.client.ClaimTableClient.open(msg))
                .playToClient(TerritoryPayload.TYPE, TerritoryPayload.CODEC, (msg, ctx) -> io.github.alexlacy.dominion.client.ClientTerritories.update(msg))
                .playToServer(ClaimPayPayload.TYPE, ClaimPayPayload.CODEC, (msg, ctx) -> {
                    if (ctx.player() instanceof ServerPlayer p) ClaimTable.onPay(p, msg);
                })
                .playToServer(ClaimActionPayload.TYPE, ClaimActionPayload.CODEC, (msg, ctx) -> {
                    if (ctx.player() instanceof ServerPlayer p) ClaimTable.onAction(p, msg);
                })
                .playToServer(ClaimViewPayload.TYPE, ClaimViewPayload.CODEC, (msg, ctx) -> {
                    if (ctx.player() instanceof ServerPlayer p) ClaimTable.onView(p, msg);
                })
                .playToClient(TreatyDraftPayload.TYPE, TreatyDraftPayload.CODEC, (msg, ctx) -> io.github.alexlacy.dominion.client.TreatyTableScreen.onDraft(msg))
                .playToServer(TreatyEditPayload.TYPE, TreatyEditPayload.CODEC, (msg, ctx) -> {
                    if (ctx.player().containerMenu instanceof TreatyTableMenu m) m.draft(ctx.player(), msg.tier(), msg.terms());
                })
                .playToServer(ClaimTrayPayload.TYPE, ClaimTrayPayload.CODEC, (msg, ctx) -> {
                    if (ctx.player() instanceof ServerPlayer p) ClaimTable.onTray(p);
                });
    }

    private static void onServerTick(net.neoforged.neoforge.event.tick.ServerTickEvent.Post event) {
        var server = event.getServer();
        TerritoryOutline.tick(server);
        TerritorySync.tick(server);
        DowsingRodItem.tick(server);
        ClaimTable.tick(server);
        Unstuck.tick(server); // in every world, Dominion or not
        if (Claims.session() == null) return;
        // A new player's start map opens a few seconds after they join, once their client has the world on screen.
        if (!START_MAP_DUE.isEmpty()) {
            START_MAP_DUE.entrySet().removeIf(e -> {
                if (server.getTickCount() < e.getValue()) return false;
                ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
                if (p != null) ClaimTable.openStart(p);
                return true;
            });
        }
        if (server.getTickCount() % 20 == 0) {
            // Scouting: a player holding their Founding Stone sees whether they may found here and where others are.
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                if (!p.getMainHandItem().is(FOUNDING_STONE.get()) && !p.getOffhandItem().is(FOUNDING_STONE.get())) continue;
                if (!Claims.session().state().map().cellsOf(p.getUUID()).isEmpty()) continue;
                String hint = Claims.scoutHint(p);
                if (hint != null) p.sendOverlayMessage(Component.literal(hint).withStyle(hint.startsWith("Too close") || hint.startsWith("At sea")
                        ? net.minecraft.ChatFormatting.RED : net.minecraft.ChatFormatting.GREEN));
            }
        }
        if (server.getTickCount() % 100 != 0) return;
        var level = server.overworld();
        if (server.getTickCount() % 600 == 0) Villagers.scan(level);
        Wilderness.of(level).decay(level, level.getGameTime());
    }

    /** Players whose start map opens at a given server tick. */
    private static final java.util.Map<java.util.UUID, Integer> START_MAP_DUE = new java.util.HashMap<>();

    private static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) {
            var s = Claims.session();
            if (s != null) s.state().setName(p.getUUID(), p.getName().getString());
            if (s != null) s.state().seen(p.getUUID(), System.currentTimeMillis());
            giveStoneIfHomeless(p, true);
            TerritorySync.onLogin(p);
            if (s != null) Parcels.onLogin(p);
            if (s != null) io.github.alexlacy.dominion.siege.Sieges.onLogin(p);
        }
    }

    private static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) giveStoneIfHomeless(p, false);
    }

    /** A player with no territory and no stone gets one: the first time they join, and again if they lose it. */
    static void giveStoneIfHomeless(ServerPlayer p, boolean greet) {
        var s = Claims.session();
        if (s == null || !s.state().map().cellsOf(p.getUUID()).isEmpty()) return;
        if (Claims.count(p.getInventory(), FOUNDING_STONE.get()) > 0) return;
        Deeds.give(p, new ItemStack(FOUNDING_STONE.get())); // at their feet if their pack is full
        boolean first = !s.state().hasHadStone(p.getUUID());
        s.state().markStoneGiven(p.getUUID());
        int dirt = io.github.alexlacy.dominion.DominionConfig.STARTER_DIRT.getAsInt();
        if (first && dirt > 0) p.getInventory().add(new ItemStack(net.minecraft.world.item.Items.DIRT, dirt));
        // The dowsing rod comes with the stone, so the hunt for a home can use it (it used to come with founding).
        if (first) Deeds.give(p, new ItemStack(DOWSING_ROD.get()));
        if (first && io.github.alexlacy.dominion.DominionConfig.START_MAP.getAsBoolean()) START_MAP_DUE.put(p.getUUID(), p.level().getServer().getTickCount() + 60);
        if (greet || first) {
            p.sendSystemMessage(Component.literal("You have a Founding Stone. Explore first: /claim tells you what grows, breeds and lies underground "
                    + "wherever you stand. Then use the stone on the ground where you want to live: it claims a block of 3 x 3 cells ("
                    + 3 * s.layout().cellBlocks() + " blocks across) and gives you settler's supplies. Until then the land is "
                    + "wilderness: you can't dig it (the dirt you carry is for climbing out of holes). The claims map (the button in your inventory, or /claim map) shows whose land is where.").withStyle(net.minecraft.ChatFormatting.YELLOW));
        }
    }

    public static Item stone() {
        return FOUNDING_STONE.get();
    }
}
