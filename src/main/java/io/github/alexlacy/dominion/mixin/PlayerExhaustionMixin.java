package io.github.alexlacy.dominion.mixin;

import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Sustained (from a fruit loaf or a Feast): hunger drains more slowly. The game has no attribute for it. */
@Mixin(Player.class)
abstract class PlayerExhaustionMixin {
    @ModifyVariable(method = "causeFoodExhaustion(F)V", at = @At("HEAD"), argsOnly = true)
    private float dominion$sustained(float exhaustion) {
        return exhaustion * io.github.alexlacy.dominion.diet.ComboFoods.drainFactor((Player) (Object) this);
    }
}
