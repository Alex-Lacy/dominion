package io.github.alexlacy.dominion.mixin;

import io.github.alexlacy.dominion.border.BorderRules;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.raid.Raid;
import net.minecraft.world.entity.raid.Raids;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A player can't bring a raid down on a village in someone else's land (vanilla returns null for "no raid"). */
@Mixin(Raids.class)
abstract class RaidsMixin {
    @Inject(method = "createOrExtendRaid", at = @At("HEAD"), cancellable = true)
    private void dominion$notInOthersLand(ServerPlayer player, BlockPos pos, CallbackInfoReturnable<Raid> cir) {
        if (!BorderRules.raidMayStart(player, pos)) cir.setReturnValue(null);
    }
}
