package io.github.alexlacy.dominion.mobs.keepers;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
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
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Keeper of the Sea: a vast pale whale with long wing-like fins that hunts players far out at sea.
 *
 * It circles its prey at a distance, then rams straight through them, overshoots, turns and comes again.
 * While the prey is on or in the water it stays under the surface and breaches for the ram (boats don't
 * survive it); when the prey flies, it flies too, and its charge outruns a rocket-boosted elytra. It passes
 * through and breaks every block but bedrock. It gives up on anyone who heads back toward land, sinks away
 * when nobody is left, and is not saved with the world (Keepers sends another while someone is still out
 * there). Very tough but mortal; each kill counts toward stronger keepers (Keepers, KeeperState).
 */
public class KeeperOfTheSea extends Monster {
    enum Mode { CIRCLE, CHARGE, RECOVER, LEAVE }

    /**
     * Blocks per tick. It rises to a flier's height steadily, not instantly: a nimble player can kite it,
     * and a doubled keeper's brood (KeeperBrood, much faster) are the answer to that.
     */
    static final double CRUISE = 0.9, CHARGE = 2.1, CIRCLE_RADIUS = 34;

    private final ServerBossEvent bossEvent = new ServerBossEvent(UUID.randomUUID(), Component.translatable("entity.dominion.keeper_of_the_sea"),
            BossEvent.BossBarColor.WHITE, BossEvent.BossBarOverlay.NOTCHED_10);
    private Mode mode = Mode.CIRCLE;
    private int modeTicks, modeLength = 120;
    private Vec3 chargeAim = Vec3.ZERO, chargeDir = Vec3.ZERO;
    private int orbitSign = 1;
    private int lonelyTicks;
    private int strength = 1;
    private float ramDamage = 16;
    /**
     * Health can't go past 1024 (the attribute's cap), so a tougher keeper takes this fraction of
     * each hit instead: 1000 x 4 = 4000 effective health is 1000 health taking a quarter of every hit.
     */
    private float damageTaken = 1.0f;
    /** Brood released so far, and the game time of the last; the ones still about (gone with it). */
    private int broodReleased;
    private long lastBrood;
    private final java.util.List<KeeperBrood> brood = new java.util.ArrayList<>();
    /** Game time each entity was last rammed, so one pass hits once. */
    private final Map<Integer, Long> lastRam = new HashMap<>();

    public KeeperOfTheSea(EntityType<? extends Monster> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.setNoGravity(true);
        this.xpReward = 500;
        this.setPersistenceRequired();
        // Made straight after the whale itself, so their ids follow its own (see recreateFromPacket).
        this.parts = new KeeperPart[] {
                new KeeperPart(this, 6.5f, 0.0f, 6.0f, 4.4f),    // head
                new KeeperPart(this, -5.0f, 0.6f, 4.0f, 3.0f),   // tail
                new KeeperPart(this, -9.3f, 1.2f, 5.0f, 1.6f)};  // flukes
    }

    /** Head, tail and flukes: the rest of the body that the hitbox doesn't reach (KeeperPart). */
    private final KeeperPart[] parts;

    @Override
    public boolean isMultipartEntity() {
        return true;
    }

    @Override
    public net.neoforged.neoforge.entity.PartEntity<?>[] getParts() {
        return parts == null ? new net.neoforged.neoforge.entity.PartEntity<?>[0] : parts; // null while the constructor above runs
    }

    /** As the ender dragon does: on the client the parts take the ids after the whale's own. */
    @Override
    public void recreateFromPacket(net.minecraft.network.protocol.game.ClientboundAddEntityPacket packet) {
        super.recreateFromPacket(packet);
        for (int i = 0; i < parts.length; i++) parts[i].setId(i + packet.getId() + 1);
    }

    /** Keeps each part where the model draws it: ahead of or behind the middle along the whale's heading. */
    private void placeParts() {
        float yaw = yBodyRot * Mth.DEG_TO_RAD, scale = getScale();
        double fx = -Mth.sin(yaw), fz = Mth.cos(yaw);
        for (KeeperPart part : parts) {
            double ox = part.getX(), oy = part.getY(), oz = part.getZ();
            part.setPos(getX() + fx * part.along * scale, getY() + part.up * scale, getZ() + fz * part.along * scale);
            part.xo = ox;
            part.yo = oy;
            part.zo = oz;
            part.xOld = ox;
            part.yOld = oy;
            part.zOld = oz;
        }
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 1000.0)
                .add(Attributes.ARMOR, 12.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
                .add(Attributes.FOLLOW_RANGE, 128.0)
                .add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.ATTACK_DAMAGE, 16.0);
    }

    /** Sets this keeper's strength (1, 2, 4, ...) from the config: health and ram damage scale, armour doesn't. */
    public void configure(int strength, double health, double armor, double ram) {
        this.strength = Math.max(1, strength);
        this.ramDamage = (float) (ram * this.strength);
        var hp = getAttribute(Attributes.MAX_HEALTH);
        double effective = Math.min(1_000_000.0, health * this.strength);
        double capped = Math.min(effective, 1000.0);
        if (hp != null) hp.setBaseValue(capped);
        this.damageTaken = (float) (capped / effective);
        var ar = getAttribute(Attributes.ARMOR);
        if (ar != null) ar.setBaseValue(armor);
        var dmg = getAttribute(Attributes.ATTACK_DAMAGE);
        if (dmg != null) dmg.setBaseValue(this.ramDamage);
        setHealth(getMaxHealth());
        // A doubled keeper is 30% bigger (its hitbox too).
        var scale = getAttribute(Attributes.SCALE);
        if (scale != null) scale.setBaseValue(this.strength > 1 ? 1.3 : 1.0);
        refreshDimensions();
        if (this.strength > 1) bossEvent.setName(Component.translatable("entity.dominion.keeper_of_the_sea.strong", this.strength));
    }

    public int strength() {
        return strength;
    }

    /** Health as hits see it: actual health divided by the share of each hit it takes. */
    public double effectiveMaxHealth() {
        return getMaxHealth() / damageTaken;
    }

    // ------------------------------------------------------------------ movement

    @Override
    public void tick() {
        this.noPhysics = true;
        super.tick();
        this.noPhysics = true;
        this.setNoGravity(true);
        placeParts();
    }

    /** It steers itself: no gravity, drag or water physics, just its own velocity. */
    @Override
    public void travel(Vec3 input) {
        move(net.minecraft.world.entity.MoverType.SELF, getDeltaMovement());
    }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        bossEvent.setProgress(getHealth() / getMaxHealth());
        Player prey = choosePrey(level);
        if (prey == null) {
            if (mode != Mode.LEAVE) setMode(Mode.LEAVE, 200);
        } else {
            lonelyTicks = 0;
            if (getTarget() != prey) setTarget(prey);
            if (mode == Mode.LEAVE) setMode(Mode.CIRCLE, 60);
        }
        modeTicks++;
        Vec3 desired = switch (mode) {
            case CIRCLE -> circle(prey);
            case CHARGE -> charge(level, prey);
            case RECOVER -> recover(prey);
            case LEAVE -> leave(level);
        };
        double turn = mode == Mode.CHARGE ? 0.35 : 0.12;
        Vec3 v = getDeltaMovement().add(desired.subtract(getDeltaMovement()).scale(turn));
        // Not into the bedrock floor.
        if (getY() + v.y < level.getMinY() + 6) v = new Vec3(v.x, Math.max(0, v.y), v.z);
        setDeltaMovement(v);
        face(v);
        KeeperBlocks.clear(level, this, 0.5);
        ram(level);
        if (prey != null) releaseBrood(level, prey);
        if (mode == Mode.LEAVE && modeTicks >= modeLength) discard();
    }

    private void setMode(Mode m, int length) {
        mode = m;
        modeTicks = 0;
        modeLength = length;
    }

    private @Nullable Player choosePrey(ServerLevel level) {
        if (getTarget() instanceof Player p && Keepers.huntableAtSea(level, p)) return p;
        Player best = null;
        double bestD = Double.MAX_VALUE;
        for (ServerPlayer p : level.players()) {
            if (!Keepers.huntableAtSea(level, p)) continue;
            double d = p.distanceToSqr(this);
            if (d < bestD) {
                bestD = d;
                best = p;
            }
        }
        return best;
    }

    /** Whether the prey is in the air (flying, gliding, or well above the waves) rather than on or in the sea. */
    static boolean airborne(Player p, int seaLevel) {
        if (p.getAbilities().flying || p.isFallFlying()) return true;
        if (p.isInWater() || p.getVehicle() != null) return false;
        return p.getY() > seaLevel + 6 && !p.onGround();
    }

    /** Height it circles at: under the waves, or level with a flying prey. */
    private double cruiseY(Player prey) {
        int sea = level().getSeaLevel();
        return airborne(prey, sea) ? prey.getY() : Math.min(sea - 7, prey.getY() - 2);
    }

    private Vec3 circle(@Nullable Player prey) {
        if (prey == null) return getDeltaMovement();
        Vec3 to = new Vec3(prey.getX() - getX(), 0, prey.getZ() - getZ());
        double dist = to.length();
        if (dist > 70) {
            // Far behind (it fled, or it just rose): close in fast before circling.
            Vec3 aim = new Vec3(prey.getX(), cruiseY(prey), prey.getZ()).subtract(position());
            return aim.normalize().scale(CHARGE * 0.85);
        }
        Vec3 radial = dist < 1e-3 ? new Vec3(1, 0, 0) : to.scale(1 / dist);
        Vec3 tangent = new Vec3(-radial.z * orbitSign, 0, radial.x * orbitSign);
        // Pull towards the orbit radius while sweeping round.
        double pull = (dist - CIRCLE_RADIUS) / CIRCLE_RADIUS;
        Vec3 flat = tangent.add(radial.scale(Mth.clamp(pull, -1, 1))).normalize().scale(CRUISE);
        double dy = Mth.clamp((cruiseY(prey) - getY()) * 0.1, -0.6, 0.6);
        if (modeTicks >= modeLength && dist < 55) startCharge(prey);
        return new Vec3(flat.x, dy, flat.z);
    }

    private void startCharge(Player prey) {
        // Aim a little ahead of where they're going, and through them.
        chargeAim = prey.position().add(0, prey.getBbHeight() * 0.5, 0).add(prey.getDeltaMovement().scale(8));
        chargeDir = chargeAim.subtract(position()).normalize();
        setMode(Mode.CHARGE, 100);
        level().playSound(null, getX(), getY(), getZ(), SoundEvents.ELDER_GUARDIAN_AMBIENT, SoundSource.HOSTILE, 6.0f, 0.5f);
    }

    private Vec3 charge(ServerLevel level, @Nullable Player prey) {
        // Straight on, with a slight correction while still well short of the aim.
        Vec3 toAim = chargeAim.subtract(position());
        if (prey != null && toAim.dot(chargeDir) > 12) {
            Vec3 fresh = prey.position().add(0, prey.getBbHeight() * 0.5, 0).subtract(position()).normalize();
            chargeDir = chargeDir.add(fresh.subtract(chargeDir).scale(0.08)).normalize();
        }
        // Overshoot by about 20 blocks, then turn.
        if (toAim.dot(chargeDir) < -20 || modeTicks >= modeLength) {
            orbitSign = getRandom().nextBoolean() ? 1 : -1;
            setMode(Mode.RECOVER, 30);
        }
        return chargeDir.scale(CHARGE);
    }

    private Vec3 recover(@Nullable Player prey) {
        if (modeTicks >= modeLength) setMode(Mode.CIRCLE, 80 + getRandom().nextInt(60));
        Vec3 v = getDeltaMovement().scale(0.9);
        if (prey != null) v = v.add(0, Mth.clamp((cruiseY(prey) - getY()) * 0.05, -0.3, 0.3), 0);
        return v;
    }

    private Vec3 leave(ServerLevel level) {
        // Sinks away seaward.
        double[] out = io.github.alexlacy.dominion.core.KeeperRules.seaward(getX(), getZ(), 1);
        Vec3 dir = new Vec3(out[0] - getX(), 0, out[1] - getZ()).normalize().scale(CRUISE);
        double down = getY() > level.getMinY() + 24 ? -0.25 : 0;
        return new Vec3(dir.x, down, dir.z);
    }

    private void face(Vec3 v) {
        double h = Math.sqrt(v.x * v.x + v.z * v.z);
        if (h < 1e-4 && Math.abs(v.y) < 1e-4) return;
        float yaw = (float) (Mth.atan2(v.z, v.x) * Mth.RAD_TO_DEG) - 90.0f;
        float pitch = (float) -(Mth.atan2(v.y, h) * Mth.RAD_TO_DEG);
        setYRot(yaw);
        setXRot(Mth.clamp(pitch, -60, 60));
        yBodyRot = yaw;
        yHeadRot = yaw;
    }

    // ------------------------------------------------------------------ damage

    /** Hits whatever living thing it passes through, once per pass; a boat it hits breaks and throws its rider. */
    private void ram(ServerLevel level) {
        long now = level.getGameTime();
        for (Entity e : level.getEntities(this, getBoundingBox().inflate(0.75))) {
            if (e instanceof AbstractBoat boat) {
                boat.ejectPassengers();
                boat.hurtServer(level, damageSources().mobAttack(this), 1000.0f);
                continue;
            }
            if (!(e instanceof LivingEntity living) || e instanceof KeeperOfTheSea || e instanceof KeeperBrood) continue;
            if (e instanceof Player p && (p.isCreative() || p.isSpectator())) continue;
            Long last = lastRam.get(e.getId());
            if (last != null && now - last < 20) continue;
            lastRam.put(e.getId(), now);
            float dmg = mode == Mode.CHARGE ? ramDamage : ramDamage * 0.5f;
            if (living.hurtServer(level, damageSources().mobAttack(this), dmg)) {
                Vec3 push = getDeltaMovement().lengthSqr() < 1e-4 ? living.position().subtract(position()) : getDeltaMovement();
                Vec3 flat = new Vec3(push.x, 0, push.z).normalize();
                double k = mode == Mode.CHARGE ? 2.4 : 1.2;
                living.push(flat.x * k, mode == Mode.CHARGE ? 0.6 : 0.3, flat.z * k);
                living.needsSync = true;
            }
        }
        if (now % 200 == 0) lastRam.entrySet().removeIf(en -> now - en.getValue() > 200);
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        if (source.is(DamageTypes.IN_WALL) || source.is(DamageTypes.DROWN) || source.is(DamageTypes.FALL)
                || source.is(DamageTypes.FLY_INTO_WALL) || source.is(DamageTypes.CRAMMING) || source.is(DamageTypes.DRY_OUT)
                || source.is(DamageTypes.FREEZE) || source.is(DamageTypes.IN_FIRE) || source.is(DamageTypes.ON_FIRE) || source.is(DamageTypes.LAVA)) {
            return false;
        }
        if (source.getEntity() == this) return false;
        // /kill still kills outright.
        if (source.is(DamageTypes.GENERIC_KILL)) return super.hurtServer(level, source, amount);
        return super.hurtServer(level, source, amount * damageTaken);
    }

    @Override
    public boolean addEffect(MobEffectInstance effect, @Nullable Entity source) {
        return false;
    }

    @Override
    public boolean canBeAffected(MobEffectInstance effect) {
        return false;
    }

    // ------------------------------------------------------------------ odds and ends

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
    public void startSeenByPlayer(ServerPlayer player) {
        super.startSeenByPlayer(player);
        bossEvent.addPlayer(player);
    }

    @Override
    public void stopSeenByPlayer(ServerPlayer player) {
        super.stopSeenByPlayer(player);
        bossEvent.removePlayer(player);
    }

    @Override
    public void remove(RemovalReason reason) {
        super.remove(reason);
        bossEvent.removeAllPlayers();
        // Its brood goes with it, however it went.
        for (KeeperBrood b : brood) if (!b.isRemoved()) b.discard();
        brood.clear();
    }

    /** A doubled keeper looses its brood at the prey, one at a time (broodCount in all, broodIntervalSeconds apart). */
    private void releaseBrood(ServerLevel level, Player prey) {
        if (strength <= 1) return;
        int count, interval;
        double bite;
        try {
            count = KeeperConfig.SEA_BROOD_COUNT.getAsInt();
            interval = KeeperConfig.SEA_BROOD_INTERVAL.getAsInt() * 20;
            bite = KeeperConfig.SEA_BROOD_DAMAGE.getAsDouble();
        } catch (IllegalStateException e) {
            return;
        }
        long now = level.getGameTime();
        if (broodReleased >= count) return;
        if (broodReleased == 0 ? tickCount < 100 : now - lastBrood < interval) return;
        if (looseBrood(level, prey, bite) != null) {
            broodReleased++;
            lastBrood = now;
        }
    }

    /** Looses one brood at the prey now; it's discarded with this keeper. Null if it couldn't be made. */
    public @Nullable KeeperBrood looseBrood(ServerLevel level, LivingEntity prey, double bite) {
        KeeperBrood b = KeeperRegistry.KEEPER_BROOD.get().create(level, net.minecraft.world.entity.EntitySpawnReason.MOB_SUMMONED);
        if (b == null) return null;
        b.snapTo(getX(), getY() + getBbHeight() * 0.5, getZ(), getYRot(), 0);
        b.setParent(this);
        var dmg = b.getAttribute(Attributes.ATTACK_DAMAGE);
        if (dmg != null) dmg.setBaseValue(bite);
        b.setTarget(prey);
        level.addFreshEntity(b);
        brood.add(b);
        level.playSound(null, getX(), getY(), getZ(), SoundEvents.DOLPHIN_AMBIENT_WATER, SoundSource.HOSTILE, 3.0f, 0.5f);
        return b;
    }

    @Override
    protected @Nullable SoundEvent getAmbientSound() {
        return SoundEvents.ELDER_GUARDIAN_AMBIENT;
    }

    @Override
    public int getAmbientSoundInterval() {
        return 240;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.ELDER_GUARDIAN_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.ELDER_GUARDIAN_DEATH;
    }

    @Override
    protected float getSoundVolume() {
        return 6.0f;
    }

    @Override
    public float getVoicePitch() {
        return 0.5f;
    }

    /** Loot rolls once per doubling of strength (a x4 keeper drops four times the loot); Pale Hide rolls once per kill. */
    @Override
    protected void dropCustomDeathLoot(ServerLevel level, DamageSource source, boolean killedByPlayer) {
        super.dropCustomDeathLoot(level, source, killedByPlayer);
        for (int i = 1; i < Math.min(strength, 8); i++) dropFromLootTable(level, source, killedByPlayer);
        if (getRandom().nextDouble() < paleHideChance()) spawnAtLocation(level, new net.minecraft.world.item.ItemStack(SoundingBoots.PALE_HIDE.get()));
    }

    /** Pale Hide's drop chance (paleHideChance in dominion-keepers.toml), 0.5 before the config loads. */
    static double paleHideChance() {
        try {
            return KeeperConfig.SEA_PALE_HIDE_CHANCE.getAsDouble();
        } catch (IllegalStateException e) {
            return 0.5;
        }
    }

    @Override
    protected int getBaseExperienceReward(ServerLevel level) {
        return 500 * Math.min(strength, 8);
    }
}
