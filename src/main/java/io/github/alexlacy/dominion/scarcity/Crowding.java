package io.github.alexlacy.dominion.scarcity;

import io.github.alexlacy.dominion.DominionConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

/** Too many farm animals in one place: no more breeding or hatching there, so a farm can't grow until it lags. */
public final class Crowding {
    public static final int RADIUS = 16;

    private Crowding() {}

    /** Farm animals (the creature category: cows, sheep, chickens and the like) within RADIUS blocks of pos. */
    public static int animalsNear(Level level, BlockPos pos) {
        AABB box = new AABB(pos).inflate(RADIUS, 8, RADIUS);
        return level.getEntitiesOfClass(LivingEntity.class, box, e -> e.isAlive() && e.getType().getCategory() == MobCategory.CREATURE).size();
    }

    /** True when breeding or hatching at pos would go over the limit. */
    public static boolean crowded(Level level, BlockPos pos) {
        int cap = DominionConfig.ANIMAL_CROWD.getAsInt();
        return cap > 0 && animalsNear(level, pos) >= cap;
    }
}
