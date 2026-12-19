package dominion.mixin;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.food.FoodData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Sustained also slows the hunger that healing costs. Natural regeneration adds its exhaustion inside the food data
 * itself, not through Player.causeFoodExhaustion (checked in 26.3), so PlayerExhaustionMixin never sees it.
 */
@Mixin(FoodData.class)
abstract class FoodDataRegenMixin {
    @Unique
    private ServerPlayer dominion$player;

    @Inject(method = "tick(Lnet/minecraft/server/level/ServerPlayer;)V", at = @At("HEAD"))
    private void dominion$who(ServerPlayer player, CallbackInfo ci) {
        dominion$player = player;
    }

    @ModifyArg(method = "tick(Lnet/minecraft/server/level/ServerPlayer;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/food/FoodData;addExhaustion(F)V"))
    private float dominion$sustainedRegen(float exhaustion) {
        return dominion$player == null ? exhaustion : exhaustion * dominion.diet.ComboFoods.drainFactor(dominion$player);
    }
}
