package io.github.alexlacy.dominion.claims;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.alexlacy.dominion.DominionConfig;
import io.github.alexlacy.dominion.core.CellPos;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jspecify.annotations.Nullable;

/**
 * Contesting land with a Siege Standard. Plant it in a cell of someone else's land that shares an edge with
 * yours. If it still stands after siegeMinutes of time with the defender online (or an ally of theirs with an
 * Alliance treaty), the cell becomes yours. Anyone may break a standard, so defenders can end a siege by
 * fighting their way to it. One siege at a time per attacker; nobody can lose their last cell this way.
 */
public final class Sieges {
    private Sieges() {}

    public record Siege(BlockPos pos, UUID attacker, UUID defender, CellPos cell, int ticks) {
        String format() {
            return pos.getX() + " " + pos.getY() + " " + pos.getZ() + " " + attacker + " " + defender + " " + cell.x() + " " + cell.z() + " " + ticks;
        }

        static @Nullable Siege parse(String line) {
            String[] f = line.strip().split(" ");
            if (f.length != 8) return null;
            try {
                return new Siege(new BlockPos(Integer.parseInt(f[0]), Integer.parseInt(f[1]), Integer.parseInt(f[2])), UUID.fromString(f[3]),
                        UUID.fromString(f[4]), new CellPos(Integer.parseInt(f[5]), Integer.parseInt(f[6])), Integer.parseInt(f[7]));
            } catch (IllegalArgumentException e) {
                return null;
            }
        }
    }

    public static final class Data extends SavedData {
        public static final Codec<Data> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("sieges").forGetter(Data::format)
        ).apply(i, Data::parse));
        public static final SavedDataType<Data> TYPE = new SavedDataType<>(Identifier.parse("dominion:sieges"), Data::new, CODEC);

        final List<Siege> sieges = new ArrayList<>();

        public Data() {}

        String format() {
            StringBuilder sb = new StringBuilder();
            for (Siege s : sieges) sb.append(s.format()).append('\n');
            return sb.toString();
        }

        static Data parse(String text) {
            Data d = new Data();
            for (String line : text.split("\n")) {
                Siege s = Siege.parse(line);
                if (s != null) d.sieges.add(s);
            }
            return d;
        }
    }

    private static @Nullable Data data;

    public static void start(MinecraftServer server) {
        data = server.overworld().getDataStorage().computeIfAbsent(Data.TYPE);
    }

    public static void stop() {
        data = null;
    }

    public static List<Siege> active() {
        Data d = data;
        return d == null ? List.of() : List.copyOf(d.sieges);
    }

    static int neededTicks() {
        return DominionConfig.SIEGE_MINUTES.getAsInt() * 60 * 20;
    }

    static String clock(int ticks) {
        int s = ticks / 20;
        return (s / 60) + ":" + String.format("%02d", s % 60);
    }

    // ----- the item and the block -----

    public static final class StandardItem extends Item {
        public StandardItem(Properties p) {
            super(p);
        }

        @Override
        public InteractionResult useOn(UseOnContext context) {
            if (!(context.getPlayer() instanceof ServerPlayer p)) return InteractionResult.SUCCESS;
            BlockPos at = context.getClickedPos().relative(context.getClickedFace());
            String msg = plant(p, at);
            p.sendSystemMessage(Component.literal(msg).withStyle(msg.startsWith(PLANTED) ? ChatFormatting.GOLD : ChatFormatting.RED));
            if (!msg.startsWith(PLANTED)) return InteractionResult.FAIL;
            if (!p.isCreative()) context.getItemInHand().shrink(1);
            return InteractionResult.SUCCESS_SERVER;
        }
    }

    /** The planted standard: anyone may break it, and it drops nothing. */
    public static final class StandardBlock extends Block {
        public StandardBlock(Properties p) {
            super(p);
        }
    }

    static final String PLANTED = "Siege standard planted";

    /** Plants a standard for p at pos (in someone else's land), or says why not. Starts with "Siege standard planted" on success. */
    public static String plant(ServerPlayer p, BlockPos pos) {
        var s = Claims.session();
        Data d = data;
        if (s == null || d == null || !(p.level() instanceof ServerLevel level) || level != level.getServer().overworld()) return "Sieges only work in the overworld of a Dominion world.";
        if (DominionConfig.SIEGE_MINUTES.getAsInt() <= 0) return "Sieges are off on this server (siegeMinutes in the config).";
        var map = s.state().map();
        CellPos cell = Claims.cellAt(pos);
        UUID defender = map.owner(cell).orElse(null);
        UUID me = p.getUUID();
        if (defender == null) return "Plant a siege standard in someone else's land: wilderness you can simply claim.";
        if (defender.equals(me)) return "This is your own land.";
        if (Treaties.tier(defender, me) != io.github.alexlacy.dominion.core.Treaty.Tier.NONE) return "You have a treaty with " + Claims.nameOf(defender) + ". Tear it up first (/treaty end).";
        if (!DeedItem.touches(map, me, cell)) return "You can only besiege a cell that shares an edge with your land.";
        if (map.cellsOf(defender).size() <= 1) return "That's " + Claims.nameOf(defender) + "'s last cell; it can't be taken.";
        for (Siege other : d.sieges) {
            if (other.attacker().equals(me)) return "You already have a siege under way at " + other.pos().toShortString() + ".";
            if (other.cell().equals(cell)) return "That cell is already under siege.";
        }
        if (!level.getBlockState(pos).canBeReplaced()) return "There's no room for the standard there.";
        level.setBlockAndUpdate(pos, ClaimEvents.SIEGE_STANDARD_BLOCK.get().defaultBlockState());
        d.sieges.add(new Siege(pos.immutable(), me, defender, cell, 0));
        d.setDirty();
        String time = DominionConfig.SIEGE_MINUTES.getAsInt() + " minutes";
        ServerPlayer def = level.getServer().getPlayerList().getPlayer(defender);
        if (def != null) {
            def.sendSystemMessage(Component.literal(p.getName().getString() + " has planted a siege standard in your land at " + pos.toShortString()
                    + ". Break it, or after " + time + " of you being online the cell is theirs.").withStyle(ChatFormatting.RED));
        }
        return PLANTED + " at " + pos.toShortString() + ". If it still stands after " + time + " with " + Claims.nameOf(defender)
                + " online, the cell is yours. Anyone can break it, so guard it.";
    }

    static void onTick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % 20 == 0) tick(event.getServer(), false);
    }

    /** One second of every siege. forcePresent counts the defender as online (for tests with fake players). */
    public static void tick(MinecraftServer server, boolean forcePresent) {
        Data d = data;
        if (d == null || d.sieges.isEmpty()) return;
        ServerLevel level = server.overworld();
        var s = Claims.session();
        if (s == null) return;
        boolean changed = false;
        for (int i = d.sieges.size() - 1; i >= 0; i--) {
            Siege g = d.sieges.get(i);
            boolean present = forcePresent || defenderPresent(server, g);
            if (!level.isLoaded(g.pos())) {
                if (!present) continue;
                level.getChunk(g.pos()); // the defender is online: the siege runs, so its chunk must too
            }
            ServerPlayer att = server.getPlayerList().getPlayer(g.attacker()), def = server.getPlayerList().getPlayer(g.defender());
            String where = g.pos().toShortString();
            if (!level.getBlockState(g.pos()).is(ClaimEvents.SIEGE_STANDARD_BLOCK.get())
                    || !g.defender().equals(s.state().map().owner(g.cell()).orElse(null))) {
                d.sieges.remove(i);
                changed = true;
                if (att != null) att.sendSystemMessage(Component.literal("Your siege at " + where + " is over: the standard was broken.").withStyle(ChatFormatting.RED));
                if (def != null) def.sendSystemMessage(Component.literal("The siege at " + where + " is broken. Your land holds.").withStyle(ChatFormatting.GREEN));
                continue;
            }
            if (!present) continue;
            Siege next = new Siege(g.pos(), g.attacker(), g.defender(), g.cell(), g.ticks() + 20);
            d.sieges.set(i, next);
            changed = true;
            if (next.ticks() >= neededTicks()) {
                d.sieges.remove(i);
                level.removeBlock(g.pos(), false);
                if (s.state().map().cellsOf(g.defender()).size() > 1) {
                    s.state().map().forceClaim(g.attacker(), g.cell());
                    s.state().setDirty();
                    if (att != null) io.github.alexlacy.dominion.log.PlaytestLog.claim(att, "siege of " + Claims.nameOf(g.defender()), g.cell().x(), g.cell().z(),
                            s.state().map().cellsOf(g.attacker()).size(), 0, "siege");
                }
                server.getPlayerList().broadcastSystemMessage(Component.literal(Claims.nameOf(g.attacker()) + " took a cell from " + Claims.nameOf(g.defender())
                        + " by siege (at " + where + ").").withStyle(ChatFormatting.GOLD), false);
                continue;
            }
            // Progress for anyone near the standard, every few seconds.
            if (next.ticks() % 60 == 0) {
                Component bar = Component.literal("Siege: " + clock(next.ticks()) + " of " + clock(neededTicks()) + " (" + Claims.nameOf(g.attacker()) + " vs " + Claims.nameOf(g.defender()) + ")")
                        .withStyle(ChatFormatting.GOLD);
                for (ServerPlayer near : level.players()) if (near.blockPosition().closerThan(g.pos(), 48)) near.sendOverlayMessage(bar);
            }
            if (next.ticks() % (5 * 60 * 20) == 0 && def != null) {
                def.sendSystemMessage(Component.literal("Siege standard at " + where + ": " + clock(neededTicks() - next.ticks()) + " left to break it.").withStyle(ChatFormatting.RED));
            }
        }
        if (changed) d.setDirty();
    }

    /** The clock runs only while the defender, or an Alliance ally of theirs, is online. */
    static boolean defenderPresent(MinecraftServer server, Siege g) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p.getUUID().equals(g.defender())) return true;
            if (Treaties.tier(g.defender(), p.getUUID()) == io.github.alexlacy.dominion.core.Treaty.Tier.ALLIANCE) return true;
        }
        return false;
    }

    /** Test hook: run a siege's clock forward. */
    public static void advance(int ticks) {
        Data d = data;
        if (d == null) return;
        for (int i = 0; i < d.sieges.size(); i++) {
            Siege g = d.sieges.get(i);
            d.sieges.set(i, new Siege(g.pos(), g.attacker(), g.defender(), g.cell(), Math.min(g.ticks() + ticks, neededTicks() - 20)));
        }
    }
}
