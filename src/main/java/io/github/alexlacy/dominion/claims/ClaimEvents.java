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
    public static final DeferredItem<DeedItem> DEED = ITEMS.registerItem("land_deed", DeedItem::new, p -> p.stacksTo(1));
    public static final DeferredItem<Treaties.TreatyItem> TREATY = ITEMS.registerItem("treaty", Treaties.TreatyItem::new, p -> p.stacksTo(1));
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Dominion.MODID);
    public static final net.neoforged.neoforge.registries.DeferredBlock<ClaimTableBlock> CLAIM_TABLE =
            BLOCKS.registerBlock("claim_table", ClaimTableBlock::new, p -> p.mapColor(net.minecraft.world.level.material.MapColor.WOOD)
                    .strength(2.5f).sound(net.minecraft.world.level.block.SoundType.WOOD));
    /** Explosion-proof (like bedrock), mined with a pickaxe like stone. */
    public static final net.neoforged.neoforge.registries.DeferredBlock<FoundingAltarBlock> FOUNDING_ALTAR =
            BLOCKS.registerBlock("founding_altar", FoundingAltarBlock::new, p -> p.mapColor(net.minecraft.world.level.material.MapColor.STONE)
                    .strength(3.0f, 3600000f).requiresCorrectToolForDrops().noOcclusion().lightLevel(st -> 7)
                    .sound(net.minecraft.world.level.block.SoundType.LODESTONE));
    /** An outpost's altar: the Outpost Stone set down. Like the Founding Altar, explosion-proof; mining it gives the stone back. */
    public static final net.neoforged.neoforge.registries.DeferredBlock<FoundingAltarBlock> OUTPOST_ALTAR =
            BLOCKS.registerBlock("outpost_altar", FoundingAltarBlock::new, p -> p.mapColor(net.minecraft.world.level.material.MapColor.COLOR_PURPLE)
                    .strength(3.0f, 3600000f).requiresCorrectToolForDrops().noOcclusion().lightLevel(st -> 9)
                    .sound(net.minecraft.world.level.block.SoundType.LODESTONE));
    public static final DeferredRegister<net.minecraft.world.level.block.entity.BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(net.minecraft.core.registries.Registries.BLOCK_ENTITY_TYPE, Dominion.MODID);
    public static final java.util.function.Supplier<net.minecraft.world.level.block.entity.BlockEntityType<ClaimTableBlockEntity>> CLAIM_TABLE_ENTITY =
            BLOCK_ENTITIES.register("claim_table", () -> new net.minecraft.world.level.block.entity.BlockEntityType<>(ClaimTableBlockEntity::new, CLAIM_TABLE.get()));
    public static final DeferredItem<net.minecraft.world.item.BlockItem> CLAIM_TABLE_ITEM = ITEMS.registerSimpleBlockItem("claim_table", CLAIM_TABLE);

    private ClaimEvents() {}

    public static void register(IEventBus modBus, IEventBus gameBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        modBus.addListener(ClaimEvents::onPayloads);
        gameBus.addListener((ServerStartedEvent e) -> {
            Claims.start(e.getServer());
            if (Claims.session() != null) Treaties.start(e.getServer());
        });
        gameBus.addListener((ServerStoppedEvent e) -> {
            Claims.stop();
            Treaties.stop();
            ClaimTable.clear();
            TerritoryOutline.clear();
            TerritorySync.clear();
        });
        gameBus.addListener(ClaimCommands::register);
        gameBus.addListener(DeedItem::onDeath);
        gameBus.addListener(Deeds::onLeave);
        gameBus.addListener(Deeds::onTick);
        gameBus.addListener(Treaties::register);
        gameBus.addListener(ClaimEvents::onLogin);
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
                .playToServer(ClaimViewPayload.TYPE, ClaimViewPayload.CODEC, (msg, ctx) -> {
                    if (ctx.player() instanceof ServerPlayer p) ClaimTable.onView(p, msg);
                })
                .playToServer(ClaimTrayPayload.TYPE, ClaimTrayPayload.CODEC, (msg, ctx) -> {
                    if (ctx.player() instanceof ServerPlayer p) ClaimTable.onTray(p);
                });
    }

    private static void onServerTick(net.neoforged.neoforge.event.tick.ServerTickEvent.Post event) {
        var server = event.getServer();
        TerritoryOutline.tick(server);
        TerritorySync.tick(server);
        if (Claims.session() == null || server.getTickCount() % 100 != 0) return;
        var level = server.overworld();
        Wilderness.of(level).decay(level, level.getGameTime());
    }

    private static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) {
            var s = Claims.session();
            if (s != null) s.state().setName(p.getUUID(), p.getName().getString());
            giveStoneIfHomeless(p, true);
            TerritorySync.onLogin(p);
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
        p.getInventory().add(new ItemStack(FOUNDING_STONE.get()));
        boolean first = !s.state().hasHadStone(p.getUUID());
        s.state().markStoneGiven(p.getUUID());
        if (greet || first) {
            p.sendSystemMessage(Component.literal("You have a Founding Stone. Explore first: /claim tells you what grows, breeds and lies underground "
                    + "wherever you stand. Then use the stone on the ground where you want to live: it claims a block of 3 x 3 cells ("
                    + 3 * s.layout().cellBlocks() + " blocks across) and gives you settler's supplies. Until then the land is "
                    + "wilderness: you can't dig it.").withStyle(net.minecraft.ChatFormatting.YELLOW));
        }
    }

    public static Item stone() {
        return FOUNDING_STONE.get();
    }
}
