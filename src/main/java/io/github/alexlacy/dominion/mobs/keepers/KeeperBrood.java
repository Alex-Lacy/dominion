package io.github.alexlacy.dominion.mobs.keepers;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Keeper's Brood: a player-sized whale a doubled Keeper of the Sea looses at its prey. Faster than its keeper
 * cruises but slow enough to see coming and dodge (it was 2.8 blocks a tick, too fast to react to); it
 * darts at the prey, bites in passing (an enderman's hit), swings round and comes again. It swims through
 * blocks without breaking them, drops nothing, and is gone the moment its keeper dies or leaves (or if it
 * loses its keeper some other way). Not saved with the world.
 */
public class KeeperBrood extends Monster {
    static final double DART = 1.1, TURN = 0.2;

    private @Nullable KeeperOfTheSea parent;
    private int passTicks;
    private long lastBite;

    public KeeperBrood(EntityType<? extends Monster> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.setNoGravity(true);
        this.xpReward = 0;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 20.0)
                .add(Attributes.ARMOR, 4.0)
                .add(Attributes.ATTACK_DAMAGE, 7.0)
                .add(Attributes.FOLLOW_RANGE, 96.0)
                .add(Attributes.MOVEMENT_SPEED, 0.5);
    }

    public void setParent(KeeperOfTheSea parent) {
        this.parent = parent;
    }

    @Override
    public void tick() {
        this.noPhysics = true;
        super.tick();
        this.noPhysics = true;
        this.setNoGravity(true);
    }

    @Override
    public void travel(Vec3 input) {
        move(net.minecraft.world.entity.MoverType.SELF, getDeltaMovement());
    }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        if (parent == null || !parent.isAlive() || parent.isRemoved() || parent.level() != level) {
            discard();
            return;
        }
        LivingEntity prey = parent.getTarget() != null ? parent.getTarget() : getTarget();
        if (prey == null || !prey.isAlive()) {
            // Back to its keeper.
            steer(parent.position().subtract(position()).normalize().scale(DART * 0.5));
            return;
        }
        if (getTarget() != prey) setTarget(prey);
        Vec3 aim = prey.position().add(0, prey.getBbHeight() * 0.5, 0).add(prey.getDeltaMovement().scale(2));
        Vec3 to = aim.subtract(position());
        Vec3 desired;
        if (passTicks > 0) {
            // Just bit or overshot: carry on and swing round.
            passTicks--;
            desired = getDeltaMovement().normalize().scale(DART).add(to.normalize().scale(0.6));
        } else {
            desired = to.normalize().scale(DART);
            if (to.lengthSqr() < 4) passTicks = 12;
        }
        steer(desired);
        bite(level, prey);
    }

    private void steer(Vec3 desired) {
        Vec3 v = getDeltaMovement().add(desired.subtract(getDeltaMovement()).scale(TURN));
        if (v.length() > DART) v = v.normalize().scale(DART);
        if (getY() + v.y < level().getMinY() + 6) v = new Vec3(v.x, Math.max(0, v.y), v.z);
        setDeltaMovement(v);
        double h = Math.sqrt(v.x * v.x + v.z * v.z);
        if (h < 1e-4 && Math.abs(v.y) < 1e-4) return;
        float yaw = (float) (Mth.atan2(v.z, v.x) * Mth.RAD_TO_DEG) - 90.0f;
        setYRot(yaw);
        setXRot(Mth.clamp((float) -(Mth.atan2(v.y, h) * Mth.RAD_TO_DEG), -70, 70));
        yBodyRot = yaw;
        yHeadRot = yaw;
    }

    /** One bite per second at most, swept over this tick's move so a dart can't slip past. */
    private void bite(ServerLevel level, LivingEntity prey) {
        long now = level.getGameTime();
        if (now - lastBite < 20) return;
        if (prey instanceof Player p && (p.isCreative() || p.isSpectator())) return;
        if (!getBoundingBox().expandTowards(getDeltaMovement().scale(-1)).inflate(0.4).intersects(prey.getBoundingBox())) return;
        lastBite = now;
        float dmg = (float) getAttributeValue(Attributes.ATTACK_DAMAGE);
        if (prey.hurtServer(level, KeeperOfTheSea.keeperDamage(level, this), dmg)) {
            Vec3 v = getDeltaMovement();
            Vec3 flat = new Vec3(v.x, 0, v.z);
            if (flat.lengthSqr() > 1e-4) flat = flat.normalize().scale(0.6);
            prey.push(flat.x, 0.2, flat.z);
            prey.needsSync = true;
        }
        passTicks = 12;
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        if (source.is(DamageTypes.IN_WALL) || source.is(DamageTypes.DROWN) || source.is(DamageTypes.FALL)
                || source.is(DamageTypes.FLY_INTO_WALL) || source.is(DamageTypes.CRAMMING) || source.is(DamageTypes.DRY_OUT)) {
            return false;
        }
        Entity by = source.getEntity();
        if (by instanceof KeeperOfTheSea || by instanceof KeeperBrood) return false;
        return super.hurtServer(level, source, amount);
    }

    @Override
    public boolean addEffect(MobEffectInstance effect, @Nullable Entity source) {
        return false;
    }

    @Override
    public void checkDespawn() {}

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    public boolean canBreatheUnderwater() {
        return true;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean isPushedByFluid() {
        return false;
    }

    @Override
    public boolean canUsePortal(boolean allowPassengers) {
        return false;
    }

    @Override
    public boolean isSensitiveToWater() {
        return false;
    }

    @Override
    protected @Nullable SoundEvent getAmbientSound() {
        return SoundEvents.DOLPHIN_AMBIENT_WATER;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.DOLPHIN_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.DOLPHIN_DEATH;
    }

    @Override
    public float getVoicePitch() {
        return 0.6f + getRandom().nextFloat() * 0.2f;
    }

    /** Drops nothing, ever. */
    @Override
    protected void dropAllDeathLoot(ServerLevel level, DamageSource source) {}

    @Override
    public boolean shouldDropExperience() {
        return false;
    }
}
