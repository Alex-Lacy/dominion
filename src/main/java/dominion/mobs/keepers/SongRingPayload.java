package dominion.mobs.keepers;

import dominion.Dominion;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** One fixed origin per pulse. The Keeper can move away while the ring travels. */
@EventBusSubscriber(modid = Dominion.MODID)
public record SongRingPayload(Vec3 centre, long released) implements CustomPacketPayload {
    private static final Type<SongRingPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(Dominion.MODID, "song_ring"));
    private static final StreamCodec<FriendlyByteBuf, SongRingPayload> CODEC = StreamCodec.of(
            (buf, ring) -> {
                buf.writeDouble(ring.centre.x);
                buf.writeDouble(ring.centre.y);
                buf.writeDouble(ring.centre.z);
                buf.writeLong(ring.released);
            },
            buf -> new SongRingPayload(new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()), buf.readLong()));

    @Override
    public Type<SongRingPayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(TYPE, CODEC, (ring, context) -> dominion.client.SongRings.receive(ring));
    }

    static void send(ServerLevel level, Vec3 centre) {
        // Spherical range includes spectators 70 blocks out and 64 blocks up.
        PacketDistributor.sendToPlayersNear(level, null, centre.x, centre.y, centre.z, 112,
                new SongRingPayload(centre, level.getGameTime()));
    }
}
