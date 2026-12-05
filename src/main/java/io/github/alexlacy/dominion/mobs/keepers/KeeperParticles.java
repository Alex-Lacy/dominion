package io.github.alexlacy.dominion.mobs.keepers;

import io.github.alexlacy.dominion.Dominion;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.Registries;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * The Keeper of the Sea's own particles, in the white whale's colours, in place of vanilla stand-ins. Sea foam:
 * its wake, the ring that warns of a breach, the whirlpool. Sea spray: the crash wave, the fluke slam, the
 * splash of the spout. Spout mist: the plume from its blowhole. Song ripple: the rings of its song.
 * How each one moves is set on the client (client/KeeperRenderers).
 */
public final class KeeperParticles {
    private KeeperParticles() {}

    public static final DeferredRegister<ParticleType<?>> TYPES = DeferredRegister.create(Registries.PARTICLE_TYPE, Dominion.MODID);

    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> SEA_FOAM = simple("sea_foam");
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> SEA_SPRAY = simple("sea_spray");
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> SPOUT_MIST = simple("spout_mist");
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> SONG_RIPPLE = simple("song_ripple");

    private static DeferredHolder<ParticleType<?>, SimpleParticleType> simple(String name) {
        return TYPES.register(name, () -> new SimpleParticleType(false) {});
    }

    public static void register(IEventBus modBus) {
        TYPES.register(modBus);
    }
}
