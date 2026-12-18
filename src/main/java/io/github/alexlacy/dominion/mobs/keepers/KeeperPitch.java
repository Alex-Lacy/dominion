package io.github.alexlacy.dominion.mobs.keepers;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.control.LookControl;

/** A look control that leaves the mob's pitch alone, for the sea keepers, which set it from their swimming. */
public final class KeeperPitch {
    private KeeperPitch() {}

    public static LookControl keepPitch(Mob mob) {
        return new LookControl(mob) {
            @Override
            protected boolean resetXRotOnTick() {
                return false;
            }
        };
    }
}
