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
 * A piece of the Keeper of the Sea that can be hit: its head, tail, flukes or back. The whale is some 20 blocks
 * long and its own hitbox covers only the middle of it, so without these most swings and arrows at it passed
 * through. A hit on a part is a hit on the whale. The flukes can be hit only while raised for a slam or while it
 * wallows; the back (the old harpoon scars, x1.25) only while it is surfaced. along: blocks ahead (+) or behind (-)
 * of its middle; up: blocks above its feet.
 */
public final class KeeperPart extends PartEntity<KeeperOfTheSea> {
    public static final int HEAD = 0, TAIL = 1, FLUKES = 2, BACK = 3;
    final int kind;
    final float along, up;
    private final EntityDimensions size;

    KeeperPart(KeeperOfTheSea parent, int kind, float along, float up, float width, float height) {
        super(parent);
        this.kind = kind;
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
        return switch (kind) {
            case FLUKES -> getParent().flukesOpen();
            case BACK -> getParent().backOpen();
            default -> true;
        };
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        return isPickable() && !isInvulnerableToBase(source) && getParent().hurtFrom(level, source, amount, kind);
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
