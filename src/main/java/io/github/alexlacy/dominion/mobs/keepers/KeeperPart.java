package io.github.alexlacy.dominion.mobs.keepers;

import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.entity.PartEntity;

/**
 * A piece of the Keeper of the Sea that can be hit: its head, tail or flukes. The whale is some 20 blocks long
 * and its own hitbox covers only the middle of it, so without these most swings and arrows at it passed
 * through. A hit on a part is a hit on the whale. along: blocks ahead (+) or behind (-) of its middle; up: blocks
 * above its feet.
 */
public final class KeeperPart extends PartEntity<KeeperOfTheSea> {
    final float along, up;
    private final EntityDimensions size;

    KeeperPart(KeeperOfTheSea parent, float along, float up, float width, float height) {
        super(parent);
        this.along = along;
        this.up = up;
        this.size = EntityDimensions.scalable(width, height);
        refreshDimensions();
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {}

    @Override
    protected void readAdditionalSaveData(ValueInput in) {}

    @Override
    protected void addAdditionalSaveData(ValueOutput out) {}

    @Override
    public boolean isPickable() {
        return true;
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        return !isInvulnerableToBase(source) && getParent().hurtServer(level, source, amount);
    }

    @Override
    public boolean is(Entity other) {
        return this == other || getParent() == other;
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        return size.scale(getParent().getScale());
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }
}
