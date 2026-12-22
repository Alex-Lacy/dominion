package dominion.mobs.keepers;

import dominion.Dominion;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/**
 * Server to client: the Keeper of the Sea has just loosed a ring of its song. One message for each ring, sent as it
 * is released to everyone near the fight; the client grows the ring itself from then on (client/SongRings), at
 * the speed the server grows the real one, so everyone sees the whole ring wherever they stand.
 *
 * <p>x, y, z is the ring's centre, with y the sea level as the keeper counts it. index is the ring's place in the
 * song (0 first), which gives each ring its own voice. reach and speed are in blocks and blocks a tick.
 */
@EventBusSubscriber(modid = Dominion.MODID)
public record SongRingPayload(double x, double y, double z, int index, float reach, float speed) implements CustomPacketPayload {
    /** How far from the ring's centre players are told of it: the ring's reach and a long look beyond. */
    static final double TOLD_WITHIN = 160;

    public static final Type<SongRingPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(Dominion.MODID, "song_ring"));
    public static final StreamCodec<FriendlyByteBuf, SongRingPayload> CODEC = StreamCodec.of(SongRingPayload::write, SongRingPayload::read);

    static void write(FriendlyByteBuf buf, SongRingPayload p) {
        buf.writeDouble(p.x);
        buf.writeDouble(p.y);
        buf.writeDouble(p.z);
        buf.writeVarInt(p.index);
        buf.writeFloat(p.reach);
        buf.writeFloat(p.speed);
    }

    static SongRingPayload read(FriendlyByteBuf buf) {
        return new SongRingPayload(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readVarInt(), buf.readFloat(), buf.readFloat());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    /** Tells everyone near the fight that a ring has left the keeper. */
    static void send(ServerLevel level, double x, double y, double z, int index, double reach, double speed) {
        PacketDistributor.sendToPlayersNear(level, null, x, y, z, TOLD_WITHIN, new SongRingPayload(x, y, z, index, (float) reach, (float) speed));
    }

    @SubscribeEvent
    static void onPayloads(RegisterPayloadHandlersEvent event) {
        // The lambda's body is only linked when a message arrives, which is only ever on a client.
        event.registrar("1").playToClient(TYPE, CODEC, (msg, ctx) -> dominion.client.SongRings.add(msg));
    }
}
