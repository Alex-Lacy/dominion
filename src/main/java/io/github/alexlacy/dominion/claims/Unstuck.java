package io.github.alexlacy.dominion.claims;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.alexlacy.dominion.DominionConfig;
import io.github.alexlacy.dominion.core.UnstuckRules;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import org.jspecify.annotations.Nullable;

/**
 * /unstuck: Dominion's rules can trap a player (wilderness ground can't be broken, other players' land can't be
 * built in), so any player may ask for a stack of Unstuck Blocks every two hours. The stack crumbles out of the
 * inventory five minutes after it's issued, and each placed block crumbles five minutes after it's placed. They
 * go into other players' land and the wilderness, but only into open air, never where they could flood, trap,
 * trample, lock in or block anything, and only within 24 blocks of where the command was used.
 */
public final class Unstuck {
    private Unstuck() {}

    /** How far (horizontally) from where /unstuck was used the blocks may go. */
    public static final int REACH = 24;

    // ------------------------------------------------------------------ settings

    public static int lifetimeTicks() {
        return DominionConfig.UNSTUCK_LIFETIME_SECONDS.getAsInt() * 20;
    }

    public static int nextTick(long age, int life) {
        return UnstuckRules.nextTick(age, life);
    }

    public static int crackStage(long age, int life) {
        return UnstuckRules.crackStage(age, life);
    }

    // ------------------------------------------------------------------ cooldowns, saved with the world

    /** Each player's last /unstuck, in real time (epoch milliseconds): "uuid millis" per line. */
    public static final class Data extends SavedData {
        public static final Codec<Data> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("last_use").forGetter(Data::format)
        ).apply(i, Data::parse));
        public static final SavedDataType<Data> TYPE = new SavedDataType<>(Identifier.parse("dominion:unstuck"), Data::new, CODEC);

        final Map<UUID, Long> lastUse = new HashMap<>();

        public Data() {}

        public String format() {
            StringBuilder sb = new StringBuilder();
            lastUse.forEach((u, t) -> sb.append(u).append(' ').append(t).append('\n'));
            return sb.toString();
        }

        public static Data parse(String text) {
            Data d = new Data();
            for (String line : text.split("\n")) {
                String[] f = line.trim().split(" ");
                if (f.length != 2) continue;
                try {
                    d.lastUse.put(UUID.fromString(f[0]), Long.parseLong(f[1]));
                } catch (RuntimeException ignored) {
                    // a damaged line is skipped
                }
            }
            return d;
        }

        public long lastUse(UUID p) {
            return lastUse.getOrDefault(p, 0L);
        }

        public void used(UUID p, long millis) {
            lastUse.put(p, millis);
            setDirty();
        }

        public boolean reset(UUID p) {
            boolean had = lastUse.remove(p) != null;
            setDirty();
            return had;
        }
    }

    public static Data data(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(Data.TYPE);
    }

    // ------------------------------------------------------------------ the command

    public static void register(RegisterCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> d = event.getDispatcher();
        // Permission level 0: every player, on servers and in single player with cheats off.
        d.register(Commands.literal("unstuck").executes(c -> use(c.getSource().getPlayerOrException(), c.getSource())));
        d.register(Commands.literal("dominion")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.literal("unstuck").then(Commands.literal("reset")
                        .then(Commands.argument("player", net.minecraft.commands.arguments.EntityArgument.player()).executes(c -> {
                            ServerPlayer p = net.minecraft.commands.arguments.EntityArgument.getPlayer(c, "player");
                            boolean had = data(c.getSource().getServer()).reset(p.getUUID());
                            c.getSource().sendSuccess(() -> Component.literal(had ? p.getName().getString() + " may use /unstuck again."
                                    : p.getName().getString() + " had no /unstuck cooldown."), true);
                            return 1;
                        })))));
    }

    /** Gives the stack, unless the player is on cooldown. Returns 1 if given. */
    public static int use(ServerPlayer p, CommandSourceStack src) {
        long now = System.currentTimeMillis();
        Data d = data(p.level().getServer());
        long left = UnstuckRules.cooldownLeft(d.lastUse(p.getUUID()), now, DominionConfig.UNSTUCK_COOLDOWN_MINUTES.getAsInt());
        if (left > 0) {
            src.sendFailure(Component.literal("You can use /unstuck again in " + UnstuckRules.hoursMinutes(left) + "."));
            return 0;
        }
        d.used(p.getUUID(), now);
        give(p);
        src.sendSuccess(() -> Component.literal("Unstuck Blocks: climb out with them. They crumble in "
                + UnstuckRules.minutesSeconds(lifetimeTicks()) + " and can only go within " + REACH + " blocks of here.").withStyle(ChatFormatting.YELLOW), false);
        return 1;
    }

    /** Replaces any leftovers with a fresh stack, anchored where the player stands. */
    public static void give(ServerPlayer p) {
        removeAll(p);
        ItemStack stack = stack(p.level().getServer(), p.level(), p.getBlockX(), p.getBlockZ(), lifetimeTicks());
        Deeds.give(p, stack); // at their feet if the pack is full
    }

    static long overworldTime(MinecraftServer server) {
        return server.overworld().getGameTime();
    }

    /** Ticks until this stack crumbles; Long.MAX_VALUE for one with no expiry (a creative copy). */
    public static long ticksLeft(ItemStack stack, MinecraftServer server) {
        CustomData d = stack.get(DataComponents.CUSTOM_DATA);
        if (d == null) return Long.MAX_VALUE;
        CompoundTag t = d.copyTag();
        long expires = t.getLongOr("expires", 0);
        return expires == 0 ? Long.MAX_VALUE : expires - overworldTime(server);
    }

    static void label(ItemStack stack, long ticksLeft) {
        stack.set(DataComponents.LORE, new ItemLore(List.of(
                Component.literal("Crumbles in " + UnstuckRules.minutesSeconds(ticksLeft)).withStyle(ChatFormatting.GRAY),
                Component.literal("Only within " + REACH + " blocks of where /unstuck was used").withStyle(ChatFormatting.DARK_GRAY))));
    }

    static boolean isUnstuck(ItemStack stack) {
        return !stack.isEmpty() && stack.is(ClaimEvents.UNSTUCK_ITEM.get());
    }

    static void removeAll(ServerPlayer p) {
        var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) if (isUnstuck(inv.getItem(i))) inv.setItem(i, ItemStack.EMPTY);
        if (isUnstuck(p.containerMenu.getCarried())) p.containerMenu.setCarried(ItemStack.EMPTY);
    }

    // ------------------------------------------------------------------ once a second

    /**
     * Stacks crumble out of inventories and off the ground when their time is up; the countdown on the rest is
     * brought up to date; any put into a container (a chest, a trading post) goes back to the player.
     */
    public static void tick(MinecraftServer server) {
        if (server.getTickCount() % 20 != 0) return;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            sweepInventory(p, server);
            if (p.containerMenu != p.inventoryMenu) {
                for (var slot : p.containerMenu.slots) {
                    if (slot.container == p.getInventory() || !isUnstuck(slot.getItem())) continue;
                    ItemStack back = slot.getItem().copy();
                    slot.set(ItemStack.EMPTY);
                    if (ticksLeft(back, server) > 0) Deeds.give(p, back);
                    p.sendOverlayMessage(Component.literal("Unstuck Blocks can't be stored.").withStyle(ChatFormatting.RED));
                }
            }
        }
        for (ServerLevel level : server.getAllLevels()) sweepGround(level, server);
    }

    /** Expired stacks leave the player's inventory (and their cursor); the rest get their countdown brought up to date. */
    public static void sweepInventory(Player p, MinecraftServer server) {
        var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack st = inv.getItem(i);
            if (!isUnstuck(st)) continue;
            long left = ticksLeft(st, server);
            if (left <= 0) inv.setItem(i, ItemStack.EMPTY);
            else if (left != Long.MAX_VALUE) label(st, left);
        }
        ItemStack carried = p.containerMenu.getCarried();
        if (isUnstuck(carried) && ticksLeft(carried, server) <= 0) p.containerMenu.setCarried(ItemStack.EMPTY);
    }

    /** Expired stacks lying on the ground vanish. */
    public static void sweepGround(ServerLevel level, MinecraftServer server) {
        for (var item : level.getEntities(net.minecraft.world.entity.EntityTypes.ITEM, e -> isUnstuck(e.getItem()))) {
            if (ticksLeft(item.getItem(), server) <= 0) item.discard();
        }
    }

    /** A stack issued here and now, for the tests: expires in ticks (negative: already expired), anchored at x, z. */
    public static ItemStack stack(MinecraftServer server, Level level, int x, int z, long ticks) {
        ItemStack stack = new ItemStack(ClaimEvents.UNSTUCK_ITEM.get(), DominionConfig.UNSTUCK_BLOCKS.getAsInt());
        CompoundTag tag = new CompoundTag();
        tag.putLong("expires", overworldTime(server) + ticks);
        tag.putString("dim", level.dimension().identifier().toString());
        tag.putInt("x", x);
        tag.putInt("z", z);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        label(stack, Math.max(0, ticks));
        return stack;
    }

    // ------------------------------------------------------------------ placing and breaking

    /** Tells the player why the block won't go there, and puts the item back on their client. */
    static void refuse(ServerPlayer p, String why) {
        p.sendOverlayMessage(Component.literal(why).withStyle(ChatFormatting.RED));
        p.level().getServer().execute(() -> p.containerMenu.sendAllDataToRemote());
    }

    /** Why an Unstuck Block can't go at pos, or null if it can. */
    public static @Nullable String whyNot(ServerPlayer p, Level level, BlockPos pos, ItemStack stack) {
        MinecraftServer server = level.getServer();
        long left = ticksLeft(stack, server);
        if (left <= 0) {
            stack.setCount(0);
            return "These Unstuck Blocks have crumbled.";
        }
        if (outOfReach(stack, level, pos)) return "Unstuck Blocks only go within " + REACH + " blocks of where you used /unstuck.";
        return whyNotHere(level, pos, p);
    }

    /** Is pos more than REACH blocks (horizontally) from where the stack was issued, or in another dimension? */
    public static boolean outOfReach(ItemStack stack, Level level, BlockPos pos) {
        CustomData d = stack.get(DataComponents.CUSTOM_DATA);
        if (d == null) return false; // a creative copy goes anywhere
        CompoundTag t = d.copyTag();
        if (t.getLongOr("expires", 0) == 0) return false;
        return !t.getStringOr("dim", "").equals(level.dimension().identifier().toString())
                || UnstuckRules.horizontal(t.getIntOr("x", 0) + 0.5, t.getIntOr("z", 0) + 0.5, pos.getX() + 0.5, pos.getZ() + 0.5) > REACH;
    }

    /** The placement rules that don't depend on the stack (also used by the tests). */
    public static @Nullable String whyNotHere(Level level, BlockPos pos, @Nullable Entity placer) {
        BlockState here = level.getBlockState(pos);
        if (!here.isAir() || !level.getFluidState(pos).isEmpty()) return "Unstuck Blocks only go into open air.";
        for (Direction d : Direction.values()) {
            BlockPos n = pos.relative(d);
            BlockState ns = level.getBlockState(n);
            if (!level.getFluidState(n).isEmpty()) return "Not next to water or lava.";
            if (portal(ns)) return "Not next to a portal.";
            if (locksOrWorks(level, n, ns)) return "Not next to doors, containers, altars, beds or redstone.";
        }
        BlockState below = level.getBlockState(pos.below());
        if (fragile(level, pos.below(), below)) return "Not on crops, plants, carpets, rails or pressure plates.";
        AABB box = new AABB(pos).inflate(1.0);
        for (Entity e : level.getEntities(placer, box)) {
            if (e instanceof Player other && !other.isSpectator()) return "Not within a block of another player.";
            if ((e instanceof TamableAnimal pet && pet.isTame()) || (e instanceof net.minecraft.world.entity.animal.Animal && e.hasCustomName())) {
                return "Not within a block of someone's pet or named animal.";
            }
        }
        if (level instanceof ServerLevel sl && underSiege(sl, pos)) return "Not in a cell under siege.";
        return null;
    }

    static boolean portal(BlockState s) {
        return s.is(Blocks.NETHER_PORTAL) || s.is(Blocks.END_PORTAL) || s.is(Blocks.END_PORTAL_FRAME) || s.is(Blocks.END_GATEWAY);
    }

    /** Doors, gates, containers, claim blocks, beds, bells and redstone: things it could lock in, lock out or jam. */
    static boolean locksOrWorks(BlockGetter level, BlockPos pos, BlockState s) {
        if (s.isAir()) return false;
        if (s.is(BlockTags.DOORS) || s.is(BlockTags.TRAPDOORS) || s.is(BlockTags.FENCE_GATES) || s.is(BlockTags.BEDS)) return true;
        if (s.is(Blocks.BELL) || s.is(ClaimEvents.FOUNDING_ALTAR.get()) || s.is(ClaimEvents.OUTPOST_ALTAR.get()) || s.is(ClaimEvents.SIEGE_CAMP.get())
                || s.is(ClaimEvents.CLAIM_TABLE.get()) || s.is(ClaimEvents.TRADING_POST.get()) || s.is(ClaimEvents.TREATY_TABLE.get())) return true;
        if (s.isSignalSource() || s.is(Blocks.REDSTONE_WIRE) || s.is(Blocks.PISTON) || s.is(Blocks.STICKY_PISTON) || s.is(Blocks.PISTON_HEAD)
                || s.is(Blocks.REDSTONE_LAMP) || s.is(Blocks.NOTE_BLOCK)) return true;
        // Chests, furnaces, hoppers, signs and every other block that keeps something.
        return level.getBlockEntity(pos) != null && !s.is(ClaimEvents.UNSTUCK_BLOCK.get());
    }

    /** What it mustn't sit on: anything soft or trampled (crops, farmland, saplings, plants, carpets, rails, plates, tripwire). */
    static boolean fragile(BlockGetter level, BlockPos pos, BlockState s) {
        if (s.isAir()) return false;
        if (s.is(Blocks.FARMLAND) || s.is(Blocks.TRIPWIRE) || s.is(BlockTags.CROPS) || s.is(BlockTags.SAPLINGS) || s.is(BlockTags.WOOL_CARPETS)
                || s.is(BlockTags.RAILS) || s.is(BlockTags.PRESSURE_PLATES) || s.is(BlockTags.FLOWERS)) return true;
        // Grass, ferns, bushes and the like: no collision.
        return s.getCollisionShape(level, pos).isEmpty();
    }

    static boolean underSiege(ServerLevel level, BlockPos pos) {
        if (!io.github.alexlacy.dominion.siege.Sieges.enabled() || Claims.session() == null) return false;
        var cell = Claims.cellAt(pos);
        for (var camp : io.github.alexlacy.dominion.siege.Sieges.camps(level.getServer())) if (camp.target().equals(cell)) return true;
        return false;
    }

    /** May this player break the Unstuck Block at pos? Creative players, its placer, and the land's owner (or their allies). */
    public static boolean mayBreak(BlockGetter level, BlockPos pos, @Nullable Player player) {
        if (player == null) return false;
        if (player.isCreative()) return true;
        if (level.getBlockEntity(pos) instanceof UnstuckBlockEntity be && player.getUUID().equals(be.placer())) return true;
        var owner = io.github.alexlacy.dominion.Territory.ownerAt(pos);
        return owner.isPresent() && io.github.alexlacy.dominion.Territory.allowed(owner.get(), player, io.github.alexlacy.dominion.core.Treaty.Tier.ALLIANCE);
    }
}
