package io.github.alexlacy.dominion.claims;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/**
 * Recent trades at every trading post, without names: what went for what. A market board shows them, so the
 * group can see what things are worth. Keeps the last {@link #KEEP}.
 */
public final class TradeLog {
    private TradeLog() {}

    public static final int KEEP = 100, SHOW = 10;

    public static final class Data extends SavedData {
        public static final Codec<Data> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.listOf().fieldOf("trades").forGetter(d -> d.lines)
        ).apply(i, Data::new));
        public static final SavedDataType<Data> TYPE = new SavedDataType<>(Identifier.parse("dominion:trades"), Data::new, CODEC);

        final List<String> lines = new ArrayList<>();

        public Data() {}

        Data(List<String> saved) {
            lines.addAll(saved);
        }
    }

    static Data data(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(Data.TYPE);
    }

    /** "3 diamond, 1 iron ingot", or "nothing". */
    static String summary(SimpleContainer side) {
        Map<String, Integer> counts = new TreeMap<>();
        for (int i = 0; i < side.getContainerSize(); i++) {
            ItemStack st = side.getItem(i);
            if (st.isEmpty()) continue;
            String name = st.is(ClaimEvents.DEED.get()) ? "land deed" : BuiltInRegistries.ITEM.getKey(st.getItem()).getPath().replace('_', ' ');
            counts.merge(name, st.getCount(), Integer::sum);
        }
        if (counts.isEmpty()) return "nothing";
        List<String> parts = new ArrayList<>();
        counts.forEach((n, c) -> parts.add(c + " " + n));
        return String.join(", ", parts);
    }

    /** Called just before a swap: one side's goods for the other's. */
    public static void record(MinecraftServer server, SimpleContainer owner, SimpleContainer visitor) {
        Data d = data(server);
        d.lines.add(System.currentTimeMillis() + "|" + summary(owner) + "|" + summary(visitor));
        while (d.lines.size() > KEEP) d.lines.remove(0);
        d.setDirty();
    }

    public static List<String> recent(MinecraftServer server) {
        List<String> out = new ArrayList<>();
        List<String> lines = data(server).lines;
        long now = System.currentTimeMillis();
        for (int i = lines.size() - 1; i >= 0 && out.size() < SHOW; i--) {
            String[] f = lines.get(i).split("\\|", 3);
            if (f.length != 3) continue;
            long ago;
            try {
                ago = now - Long.parseLong(f[0]);
            } catch (NumberFormatException e) {
                continue;
            }
            out.add(f[1] + " for " + f[2] + " (" + ago(ago) + ")");
        }
        return out;
    }

    static String ago(long ms) {
        long m = ms / 60_000;
        if (m < 60) return m <= 1 ? "just now" : m + " minutes ago";
        long h = m / 60;
        if (h < 48) return h + (h == 1 ? " hour ago" : " hours ago");
        return h / 24 + " days ago";
    }

    public static void show(ServerPlayer p) {
        List<String> r = recent(p.level().getServer());
        StringBuilder sb = new StringBuilder("Market board: the last trades at trading posts");
        if (r.isEmpty()) sb.append("\n  None yet.");
        for (String line : r) sb.append("\n  ").append(line);
        p.sendSystemMessage(Component.literal(sb.toString()).withStyle(ChatFormatting.GOLD));
    }

    /** The market board block: right-click for recent trades. */
    public static final class BoardBlock extends net.minecraft.world.level.block.Block {
        public BoardBlock(Properties p) {
            super(p);
        }

        @Override
        protected net.minecraft.world.InteractionResult useWithoutItem(net.minecraft.world.level.block.state.BlockState state, net.minecraft.world.level.Level level,
                                                                       net.minecraft.core.BlockPos pos, net.minecraft.world.entity.player.Player player,
                                                                       net.minecraft.world.phys.BlockHitResult hit) {
            if (player instanceof ServerPlayer sp && Claims.session() != null) show(sp);
            return net.minecraft.world.InteractionResult.SUCCESS;
        }
    }
}
