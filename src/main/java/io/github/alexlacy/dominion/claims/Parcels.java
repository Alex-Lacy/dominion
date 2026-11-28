package io.github.alexlacy.dominion.claims;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/**
 * Goods owed to a player who wasn't there to take them: a visitor's side of a trading post that was taken down.
 * Handed over at once if they're online, else the next time they log in. Nothing is ever dropped on someone
 * else's land for its owner to pick up.
 */
public final class Parcels {
    private Parcels() {}

    public static final class Data extends SavedData {
        public static final Codec<Data> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.unboundedMap(Codec.STRING, ItemStack.CODEC.listOf()).fieldOf("owed").forGetter(d -> d.owed)
        ).apply(i, Data::new));
        public static final SavedDataType<Data> TYPE = new SavedDataType<>(Identifier.parse("dominion:parcels"), Data::new, CODEC);

        final Map<String, List<ItemStack>> owed = new HashMap<>();

        public Data() {}

        Data(Map<String, List<ItemStack>> saved) {
            saved.forEach((k, v) -> owed.put(k, new ArrayList<>(v)));
        }
    }

    static Data data(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(Data.TYPE);
    }

    /** Sends goods to a player: into their pack now if online (at their feet if it's full), else on their next login. */
    public static void send(MinecraftServer server, UUID to, List<ItemStack> goods, String why) {
        List<ItemStack> real = new ArrayList<>();
        for (ItemStack s : goods) if (!s.isEmpty()) real.add(s);
        if (real.isEmpty()) return;
        ServerPlayer p = server.getPlayerList().getPlayer(to);
        if (p != null) {
            hand(p, real, why);
            return;
        }
        Data d = data(server);
        d.owed.computeIfAbsent(to.toString(), k -> new ArrayList<>()).addAll(real);
        d.setDirty();
    }

    /** Owed goods waiting for this player, if any. */
    public static int waiting(MinecraftServer server, UUID who) {
        List<ItemStack> l = data(server).owed.get(who.toString());
        return l == null ? 0 : l.size();
    }

    public static void onLogin(ServerPlayer p) {
        Data d = data(p.level().getServer());
        List<ItemStack> l = d.owed.remove(p.getUUID().toString());
        if (l == null || l.isEmpty()) return;
        d.setDirty();
        hand(p, l, "what was owed you while you were away (goods from a trading post that was taken down, or a deed won by siege)");
    }

    private static void hand(ServerPlayer p, List<ItemStack> goods, String why) {
        for (ItemStack s : goods) {
            Deeds.give(p, s);
        }
        p.sendSystemMessage(Component.literal("Delivered to you: " + why + ".").withStyle(ChatFormatting.YELLOW));
    }
}
