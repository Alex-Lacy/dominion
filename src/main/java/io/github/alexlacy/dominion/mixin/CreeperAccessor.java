package io.github.alexlacy.dominion.mixin;

import net.minecraft.world.entity.monster.Creeper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Lets a token creeper have its own fuse and blast radius (token_mobs.txt fuse= and blast=). */
@Mixin(Creeper.class)
public interface CreeperAccessor {
    @Accessor("maxSwell")
    void dominion$setMaxSwell(int ticks);

    @Accessor("explosionRadius")
    void dominion$setExplosionRadius(int radius);
}
