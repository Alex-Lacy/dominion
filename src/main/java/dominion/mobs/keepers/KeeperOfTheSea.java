package dominion.mobs.keepers;

import dominion.Dominion;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Keeper of the Sea: a vast pale whale with long wing-like fins that hunts players far out at sea. A boss fight in
 * three phases (the Hunt, the Song, Sounding), with a tell before every blow and an opening after it; the design is
 * dominion-design/keeper-fight/keeper-of-the-sea-fight-spec.md.
 *
 * <ul>
 * <li>The Hunt: it circles under the waves, then spouts and rams through its prey, turns at the surface, slams its
 * flukes if the prey is close, and now and then breaches from a ring of foam under the prey, crashes onto its side
 * (a wave rolls out) and wallows at the surface, open to melee.</li>
 * <li>The Song (60%): it sings rings of sound across the water that hurt anyone touching it and ground fliers, and
 * looses its brood.</li>
 * <li>Sounding (25%): every blow is harder, it rams more often, opens whirlpools that end in a deep breach, and
 * breaches in pairs.</li>
 * <li>The Elder (strength x2 and up): its brood guard it (half damage while two are about), and it swallows.</li>
 * </ul>
 * All its damage is {@code dominion:keeper}, which ignores armour points but not Protection, and no blow is over
 * maxHit. Its health grows with the players fighting it, phases are gated, and after enrageMinutes it enrages. It
 * passes through every block but bedrock and breaks them only when it rams, breaches, crashes or slams its flukes.
 * It gives up on anyone who heads back toward land, sinks away when nobody is left, and is not saved with the world.
 */
public class KeeperOfTheSea extends Monster {
    // ---- Phases and actions (synced, so the client can show every tell) ----
    public static final int HUNT = 1, SONG_PHASE = 2, SOUNDING = 3;
    public static final int CIRCLE = 0, SPOUT = 1, RAM = 2, TURN = 3, FLUKE = 4, BREACH_TELL = 5, BREACH = 6, WALLOW = 7,
            SONG = 8, SOUND = 9, UNDERTOW = 10, SWALLOW = 11, TRANSITION = 12, LEAVE = 13;

    private static final EntityDataAccessor<Integer> DATA_PHASE = SynchedEntityData.defineId(KeeperOfTheSea.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_ACTION = SynchedEntityData.defineId(KeeperOfTheSea.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_ENRAGED = SynchedEntityData.defineId(KeeperOfTheSea.class, EntityDataSerializers.BOOLEAN);

    public static final ResourceKey<DamageType> KEEPER_DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE, Identifier.fromNamespaceAndPath(Dominion.MODID, "keeper"));

    // ---- Tuning (raw damage at the default 16 base; every attack scales with ramDamage) ----
    /** Blocks per tick. */
    static final double CRUISE = 0.9, CHARGE = 2.1, CIRCLE_RADIUS = 34;
    static final float RAM_HIT = 16, FLUKE_SLAM = 14, BREACH_HIT = 20, CRASH = 9, THRASH = 3, SONG_RING = 7, UNDERTOW_HIT = 3, DEEP_BREACH = 18,
            SWALLOWED = 4, BASE_BROOD_BITE = 5;
    static final float SONG_AT = 0.6f, SOUNDING_AT = 0.25f, SECOND_BROOD_AT = 0.4f;
    static final float WALLOW_TAKEN = 1.5f, BACK_TAKEN = 1.25f, GUARD_TAKEN = 0.5f, SWALLOWED_HITS = 2f;
    static final float SOUNDING_FURY = 1.35f, ENRAGED_FURY = 1.25f;
    static final int TRANSITION_TICKS = 60, SPOUT_TICKS = 30, TURN_TICKS = 40, FLUKE_RAISE = 20, FLUKE_REST = 30, BREACH_TELL_TICKS = 40,
            HANG_TICKS = 10, SONG_TELL = 20, RING_GAP = 20, SOUND_TICKS = 60, UNDERTOW_TICKS = 80, SWALLOW_TELL = 20, LUNGE_TICKS = 15,
            SWALLOW_HOLD = 60;
    static final double FLUKE_REACH = 14, FLUKE_RADIUS = 6, BREACH_RADIUS = 5, CRASH_RADIUS = 12, THRASH_REACH = 5, SONG_RADIUS = 40,
            WHIRL_RADIUS = 10, WHIRL_CORE = 3, FIGHTER_RANGE = 96;
    static final int MAX_FIGHTERS = 4;
    static final float SWALLOW_SPIT_DAMAGE = 40;

    private final ServerBossEvent bossEvent = new ServerBossEvent(UUID.randomUUID(), Component.translatable("entity.dominion.keeper_of_the_sea"),
            BossEvent.BossBarColor.WHITE, BossEvent.BossBarOverlay.NOTCHED_10);

    // ---- Server state ----
    private int actionTicks, stage;
    private int fightTicks;
    private int ramCd = 110, flukeCd, breachCd = 200, songCd = 100, undertowCd = 160, swallowCd = 200;
    private Vec3 chargeAim = Vec3.ZERO, chargeDir = Vec3.ZERO, spot = Vec3.ZERO;
    private int orbitSign = 1;
    private boolean deepBreach, secondBreachDue, doubleBreachWallow, gateOff, secondBrood;
    private int strength = 1;
    /** Base damage (ramDamage) times the tier's damage multiplier. */
    private float damageScale = 1;
    /** Health with one fighter (the tier's), and its actual max health (no more than 1000: the attribute caps at 1024). */
    private double tierHealth = 800;
    private int fighters = 1;
    private final Set<UUID> damagers = new HashSet<>();
    /** Brood released so far, and the game time of the last; the ones still about (gone with it). */
    private int broodReleased;
    private long lastBrood;
    private final List<KeeperBrood> brood = new ArrayList<>();
    /** Game time each entity was last rammed or slammed, so one pass hits once. */
    private final Map<Integer, Long> lastRam = new HashMap<>();
    /** Who the breach under way struck: its crash wave spares them, so the two can't add up to a one-shot. */
    private final Set<Integer> breachStruck = new HashSet<>();
    private final List<Ring> rings = new ArrayList<>();
    /** Fliers grounded by a song ring, until this game time. */
    private final Map<UUID, Long> grounded = new HashMap<>();
    private @Nullable Player swallowed;
    private int swallowTicks;
    private float swallowDealt;

    public KeeperOfTheSea(EntityType<? extends Monster> type, Level level) {
        super(type, level);
        // Vanilla's look control levels a mob's pitch every tick, which threw away the nose-up and nose-down it
        // steers by: the model never pitched and its parts stayed level. It steers its own heading.
        this.lookControl = KeeperPitch.keepPitch(this);
        this.noPhysics = true;
        this.setNoGravity(true);
        this.xpReward = 500;
        this.setPersistenceRequired();
        // Made straight after the whale itself, so their ids follow its own (see recreateFromPacket).
        this.parts = new KeeperPart[] {
                new KeeperPart(this, KeeperPart.HEAD, 6.5f, 0.0f, 6.0f, 4.4f),
                new KeeperPart(this, KeeperPart.TAIL, -5.0f, 0.6f, 4.0f, 3.0f),
                new KeeperPart(this, KeeperPart.FLUKES, -9.3f, 1.2f, 5.0f, 1.6f),
                new KeeperPart(this, KeeperPart.BACK, 0.0f, 4.0f, 6.0f, 1.5f)};
    }

    /** Head, tail, flukes and the harpoon-scarred back: the rest of the body that the hitbox doesn't reach (KeeperPart). */
    private final KeeperPart[] parts;

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_PHASE, HUNT);
        builder.define(DATA_ACTION, CIRCLE);
        builder.define(DATA_ENRAGED, false);
    }

    public int phase() { return entityData.get(DATA_PHASE); }
    public int action() { return entityData.get(DATA_ACTION); }
    public boolean enraged() { return entityData.get(DATA_ENRAGED); }
    public boolean elder() { return strength > 1; }
    public int strength() { return strength; }
    public int fighterCount() { return fighters; }
    public @Nullable Player swallowed() { return swallowed; }

    private void setAction(int action) {
        entityData.set(DATA_ACTION, action);
        actionTicks = 0;
        stage = 0;
    }

    /** For game tests: put it straight into an action. */
    public void forceAction(int action) {
        setAction(action);
    }

    /** For game tests: put it straight into a phase. */
    public void forcePhase(int phase) {
        entityData.set(DATA_PHASE, phase);
    }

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
        // It appears facing its heading: vanilla starts the body off on the head's yaw, which a new whale hasn't set yet.
        yBodyRot = yBodyRotO = yHeadRot = yHeadRotO = getYRot();
    }

    /** Height above its feet the model pitches about (the renderer's 7/16 of the model's size), at scale 1. */
    static final float PITCH_PIVOT = 7.0f / 16.0f * 4.6f;

    /**
     * Keeps each part where the model draws it: ahead of or behind the middle along the whale's heading, swung up
     * or down with its pitch about the same point the model pitches about.
     */
    private void placeParts() {
        float yaw = yBodyRot * Mth.DEG_TO_RAD, pitch = getXRot() * Mth.DEG_TO_RAD, scale = getScale();
        double fx = -Mth.sin(yaw), fz = Mth.cos(yaw);
        double cp = Mth.cos(pitch), sp = Mth.sin(pitch);
        double pivot = PITCH_PIVOT * scale;
        for (KeeperPart part : parts) {
            double ox = part.getX(), oy = part.getY(), oz = part.getZ();
            // The part's middle, relative to the pivot: along the heading and up from it, then pitched.
            double along = part.along * scale, half = part.getBbHeight() * 0.5, up = part.up * scale + half - pivot;
            double flat = along * cp + up * sp, rise = -along * sp + up * cp;
            part.setPos(getX() + fx * flat, getY() + pivot + rise - half, getZ() + fz * flat);
            part.xo = ox;
            part.yo = oy;
            part.zo = oz;
            part.xOld = ox;
            part.yOld = oy;
            part.zOld = oz;
        }
    }

    KeeperPart head() {
        return parts[0];
    }

    /** Whether the flukes can be hit: only raised for the slam, resting after it, or while it wallows. */
    boolean flukesOpen() {
        int a = action();
        return a == FLUKE || a == WALLOW;
    }

    /** Whether the back (the harpoon scars) is above water: while it spouts, turns at the surface, wallows or sings. */
    boolean backOpen() {
        int a = action();
        return a == SPOUT || a == TURN || a == WALLOW || a == SONG;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 800.0)
                .add(Attributes.ARMOR, 12.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
                .add(Attributes.FOLLOW_RANGE, 128.0)
                .add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.ATTACK_DAMAGE, 16.0);
    }

    // ------------------------------------------------------------------ strength, fighters, tolls

    private static double cfg(java.util.function.DoubleSupplier value, double fallback) {
        try {
            return value.getAsDouble();
        } catch (IllegalStateException e) {
            return fallback;
        }
    }

    /** The tier's health and damage multipliers: x1 for the first keeper, the Elder's for x2, and tierScale more per doubling after. */
    public static double[] tierMultipliers(int strength, double elderHealth, double elderDamage, double tierScale) {
        if (strength <= 1) return new double[] {1, 1};
        int doublings = 31 - Integer.numberOfLeadingZeros(strength); // 2 -> 1, 4 -> 2, 8 -> 3
        double more = Math.pow(tierScale, doublings - 1);
        return new double[] {elderHealth * more, elderDamage * more};
    }

    /** Sets this keeper's strength (1, 2, 4, ...) and stats from the config; armour doesn't scale. */
    public void configure(int strength, double health, double armor, double baseDamage) {
        this.strength = Math.max(1, strength);
        double[] tier = tierMultipliers(this.strength, cfg(KeeperConfig.SEA_ELDER_HEALTH::getAsDouble, 1.2),
                cfg(KeeperConfig.SEA_ELDER_DAMAGE::getAsDouble, 1.1), cfg(KeeperConfig.SEA_TIER_SCALE::getAsDouble, 1.41421));
        this.tierHealth = Math.min(1_000_000.0, health * tier[0]);
        this.damageScale = (float) (baseDamage / RAM_HIT * tier[1]);
        var hp = getAttribute(Attributes.MAX_HEALTH);
        if (hp != null) hp.setBaseValue(Math.min(tierHealth, 1000.0));
        var ar = getAttribute(Attributes.ARMOR);
        if (ar != null) ar.setBaseValue(armor);
        var dmg = getAttribute(Attributes.ATTACK_DAMAGE);
        if (dmg != null) dmg.setBaseValue(baseDamage * tier[1]);
        gateOff = true;
        setHealth(getMaxHealth());
        gateOff = false;
        // The Elder and the tiers after it are 30% bigger (their hitbox too).
        var scale = getAttribute(Attributes.SCALE);
        if (scale != null) scale.setBaseValue(this.strength > 1 ? 1.3 : 1.0);
        refreshDimensions();
        retitle();
    }

    /** What its health is worth with the fighters it has counted: +fighterHealthShare for each after the first, up to 4. */
    public double healthWorth() {
        return tierHealth * (1 + cfg(KeeperConfig.SEA_FIGHTER_SHARE::getAsDouble, 0.5) * (fighters - 1));
    }

    /**
     * The share of a blow that lands. Health can't go past 1024 (the attribute's cap), so a tougher keeper, or one
     * facing more fighters, takes a smaller share of each hit instead, which comes to the same fight and boss bar.
     */
    public float toll() {
        return (float) (getMaxHealth() / healthWorth());
    }

    /** Health as hits see it: actual health divided by the share of each hit it takes. */
    public double effectiveMaxHealth() {
        return getMaxHealth() / toll();
    }

    /** A player who has hurt it: it grows at once to meet them if that makes more fighters than it has counted (never shrinks). */
    public void noteFighter(UUID player) {
        if (!damagers.add(player)) return;
        fighters = Math.max(fighters, Mth.clamp(damagers.size(), 1, MAX_FIGHTERS));
    }

    /** Counts its fighters: players it hunts or who have hurt it, within FIGHTER_RANGE (never fewer than before). */
    private void countFighters(ServerLevel level, @Nullable Player prey) {
        int n = 0;
        for (ServerPlayer p : level.players()) {
            if (!p.isAlive() || p.isSpectator() || p.isCreative() || p.distanceToSqr(this) > FIGHTER_RANGE * FIGHTER_RANGE) continue;
            if (p == prey || damagers.contains(p.getUUID())) n++;
        }
        fighters = Math.max(fighters, Mth.clamp(n, 1, MAX_FIGHTERS));
    }

    private static float maxHit() {
        return (float) cfg(KeeperConfig.SEA_MAX_HIT::getAsDouble, 40);
    }

    /** One blow of an attack whose raw damage (at the default base) is raw: tier, Sounding and enrage applied, then capped at maxHit. */
    public float blow(float raw) {
        float k = damageScale;
        if (phase() == SOUNDING) k *= SOUNDING_FURY;
        if (enraged()) k *= ENRAGED_FURY;
        return Math.min(raw * k, maxHit());
    }

    /** A dominion:keeper damage source (ignores armour points, not Protection) from this keeper or its brood. */
    public static DamageSource keeperDamage(ServerLevel level, Entity from) {
        return new DamageSource(level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(KEEPER_DAMAGE), from);
    }

    private boolean strike(ServerLevel level, LivingEntity e, float raw) {
        if (e instanceof Player p && (p.isCreative() || p.isSpectator())) return false;
        return e.hurtServer(level, keeperDamage(level, this), blow(raw));
    }

    // ------------------------------------------------------------------ taking damage

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        return hurtFrom(level, source, amount, -1);
    }

    /** A blow on the whale or one of its parts (KeeperPart kinds; -1 the middle). */
    boolean hurtFrom(ServerLevel level, DamageSource source, float amount, int part) {
        if (source.is(DamageTypes.IN_WALL) || source.is(DamageTypes.DROWN) || source.is(DamageTypes.FALL)
                || source.is(DamageTypes.FLY_INTO_WALL) || source.is(DamageTypes.CRAMMING) || source.is(DamageTypes.DRY_OUT)
                || source.is(DamageTypes.FREEZE) || source.is(DamageTypes.IN_FIRE) || source.is(DamageTypes.ON_FIRE) || source.is(DamageTypes.LAVA)) {
            return false;
        }
        Entity by = source.getEntity();
        if (by == this || by instanceof KeeperBrood) return false;
        // /kill still kills outright.
        if (source.is(DamageTypes.GENERIC_KILL)) {
            gateOff = true;
            try {
                return super.hurtServer(level, source, amount);
            } finally {
                gateOff = false;
            }
        }
        if (action() == TRANSITION) return false;
        if (by instanceof ServerPlayer p && !p.isCreative()) noteFighter(p.getUUID());
        amount = amount * takenFrom(source) + impaling(level, source);
        float raw = Math.min(amount, maxHit());
        if (swallowed != null && by == swallowed && source.getDirectEntity() == swallowed) {
            raw *= SWALLOWED_HITS;
            swallowDealt += raw;
        }
        if (action() == WALLOW) raw *= WALLOW_TAKEN;
        if (part == KeeperPart.BACK) raw *= BACK_TAKEN;
        if (broodGuarding()) {
            raw *= GUARD_TAKEN;
            level.sendParticles(ParticleTypes.BUBBLE_POP, getX(), getY() + getBbHeight(), getZ(), 12, 2, 1, 2, 0.05);
        }
        return super.hurtServer(level, source, raw * toll());
    }

    /** Projectiles (not thrown tridents) hurt less: x0.75 in the Hunt, x0.6 after. */
    static final float RANGED_HUNT = 0.75f, RANGED_LATE = 0.6f;
    /** Melee from a player whose head is underwater hurts more. */
    static final float DIVER_MELEE = 1.15f;
    /** Impaling's bonus per level against it: half the usual 2.5. */
    static final float IMPALING_PER_LEVEL = 1.25f;

    /** Multiplier on a blow for how it was dealt: from range, or by a diver. */
    public float takenFrom(DamageSource source) {
        Entity direct = source.getDirectEntity();
        if (direct instanceof ThrownTrident || source.is(DamageTypes.TRIDENT)) return 1.0f;
        // Crossbow fireworks count as ranged too (their blast isn't tagged as a projectile).
        boolean crossbowRocket = direct instanceof net.minecraft.world.entity.projectile.FireworkRocketEntity rocket && rocket.isShotAtAngle();
        if (source.is(DamageTypeTags.IS_PROJECTILE) || crossbowRocket) return phase() == HUNT ? RANGED_HUNT : RANGED_LATE;
        if (direct instanceof Player p && source.getEntity() == p && p.isUnderWater()) return DIVER_MELEE;
        return 1.0f;
    }

    /**
     * Impaling's bonus (thrown or in hand), at half strength: Impaling V adds 6.25. In hand it scales with the
     * swing's charge, as vanilla scales enchantment damage, so spam-clicking doesn't keep the full bonus.
     */
    public static float impaling(ServerLevel level, DamageSource source) {
        ItemStack weapon = source.getWeaponItem();
        if (weapon == null || weapon.isEmpty()) return 0;
        int lvl = EnchantmentHelper.getItemEnchantmentLevel(
                level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.IMPALING), weapon);
        float charge = 1;
        if (source.getDirectEntity() instanceof Player p && source.getEntity() == p) {
            Swing swing = SWINGS.get(p.getUUID());
            if (swing != null && swing.time() == level.getGameTime()) charge = swing.charge();
        }
        return lvl * IMPALING_PER_LEVEL * charge;
    }

    /** A player's last melee swing: its charge (0 to 1) and game time. Read in the same tick, by impaling. */
    record Swing(float charge, long time) {}

    private static final java.util.Map<java.util.UUID, Swing> SWINGS = new java.util.concurrent.ConcurrentHashMap<>();

    /** Notes the swing's charge before vanilla resets it (it's gone by the time the blow lands). */
    static void noteSwing(net.neoforged.neoforge.event.entity.player.AttackEntityEvent event) {
        Player p = event.getEntity();
        if (!(p.level() instanceof ServerLevel level)) return;
        Entity target = event.getTarget();
        if (!(target instanceof KeeperOfTheSea || target instanceof KeeperPart)) return;
        if (SWINGS.size() > 256) SWINGS.clear();
        SWINGS.put(p.getUUID(), new Swing(p.getAttackStrengthScale(0.5f), level.getGameTime()));
    }

    /** The Elder's Brood Guard: while two or more of its brood are about, it takes half damage. */
    public boolean broodGuarding() {
        if (!elder()) return false;
        int alive = 0;
        for (KeeperBrood b : brood) if (b.isAlive() && !b.isRemoved()) alive++;
        return alive >= 2;
    }

    /** Phase gates: no single blow carries it past a phase threshold it hasn't reached. */
    @Override
    public void setHealth(float health) {
        if (!gateOff && level() != null && !level().isClientSide() && health < getHealth()) {
            float gate = 0;
            if (entityData.get(DATA_ACTION) == TRANSITION) gate = getHealth();
            else if (entityData.get(DATA_PHASE) == HUNT) gate = SONG_AT * getMaxHealth();
            else if (entityData.get(DATA_PHASE) == SONG_PHASE) gate = SOUNDING_AT * getMaxHealth();
            health = Math.max(health, Math.min(gate, getHealth()));
        }
        super.setHealth(health);
    }

    @Override
    public boolean addEffect(MobEffectInstance effect, @Nullable Entity source) {
        return false;
    }

    @Override
    public boolean canBeAffected(MobEffectInstance effect) {
        return false;
    }

    // ------------------------------------------------------------------ brain

    @Override
    public void tick() {
        this.noPhysics = true;
        if (level().isClientSide() && firstTick) {
            // It starts out facing the way it was sent, not turning there from zero.
            drawnYaw = getYRot();
            drawnPitch = getXRot();
        }
        super.tick();
        this.noPhysics = true;
        this.setNoGravity(true);
        if (level().isClientSide()) {
            // The model turns with the yaw the server sends, not with vanilla's body-turn guesswork, which let
            // it snap between headings. That comes in notches of 1.4 degrees, so it is eased.
            drawnYaw = dominion.core.KeeperEase.ease(drawnYaw, getYRot());
            yBodyRot = drawnYaw;
            yHeadRot = drawnYaw;
            drawnPitchO = drawnPitch;
            drawnPitch = dominion.core.KeeperEase.ease(drawnPitch, getXRot());
            placeDrawnParts();
        } else {
            placeParts();
        }
        // For the model: what it is doing, what it was doing before, and since when (client clock).
        if (level().isClientSide() && action() != shownAction) {
            lastAction = shownAction < 0 ? action() : shownAction;
            shownAction = action();
            shownSince = tickCount;
        }
    }

    /** Client only: the action being shown, the one before it, and the tick the change was seen. */
    public int shownAction = -1, lastAction, shownSince;

    /** Client only: the heading and pitch it is drawn at, eased toward the ones the server sends, and last tick's pitch. */
    private float drawnYaw, drawnPitch, drawnPitchO;

    /** Client only: the pitch to draw this frame (the yaw is in yBodyRot). Before its first tick, the pitch it was sent with. */
    public float drawnPitch(float partial) {
        return firstTick ? getXRot(partial) : Mth.lerp(partial, drawnPitchO, drawnPitch);
    }

    /** Client only: the parts go where the body is drawn, so the crosshair finds what the player sees. The received pitch is kept. */
    private void placeDrawnParts() {
        float received = getXRot();
        setXRot(drawnPitch);
        placeParts();
        setXRot(received);
    }

    /** It steers itself: no gravity, drag or water physics, just its own velocity. */
    @Override
    public void travel(Vec3 input) {
        move(net.minecraft.world.entity.MoverType.SELF, getDeltaMovement());
    }

    private int sea() {
        return level().getSeaLevel();
    }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        bossEvent.setProgress(getHealth() / getMaxHealth());
        tickSwallow(level);
        tickGrounded(level);
        tickRings(level);
        Player prey = choosePrey(level);
        if (prey == null) {
            if (action() != LEAVE) setAction(LEAVE);
        } else {
            if (getTarget() != prey) setTarget(prey);
            if (action() == LEAVE) setAction(CIRCLE);
        }
        actionTicks++;
        if (prey != null && action() != LEAVE) {
            fightTicks++;
            if (tickCount % 20 == 0) countFighters(level, prey);
            int enrageAt = (int) cfg(() -> KeeperConfig.SEA_ENRAGE.getAsInt(), 10) * 1200;
            if (!enraged() && enrageAt > 0 && fightTicks >= enrageAt) enrage(level);
            int cool = enraged() ? 2 : 1;
            ramCd -= cool;
            flukeCd -= cool;
            breachCd -= cool;
            songCd -= cool;
            undertowCd -= cool;
            swallowCd -= cool;
            checkPhase(level);
        }
        steer(level, prey);
        smash(level);
        if (prey != null) releaseBrood(level, prey);
        if (action() == LEAVE && actionTicks >= 200) discard();
    }

    /** One tick of its course: what the current action wants, eased in, held to its turn rate, and faced. */
    private void steer(ServerLevel level, @Nullable Player prey) {
        Vec3 desired;
        double turn = 0.12;
        switch (action()) {
            case CIRCLE -> desired = circle(level, prey);
            case SPOUT -> desired = spout(level, prey);
            case RAM -> {
                desired = ram(level, prey);
                turn = 0.35;
            }
            case TURN -> desired = surfacedTurn(level, prey);
            case FLUKE -> desired = fluke(level);
            case BREACH_TELL -> {
                desired = breachTell(level, prey);
                turn = 0.4;
            }
            case BREACH -> {
                desired = breach(level, prey);
                turn = 1.0;
            }
            case WALLOW -> desired = wallow(level);
            case SONG -> desired = song(level, prey);
            case SOUND -> {
                desired = sound(level, prey);
                turn = 0.3;
            }
            case UNDERTOW -> desired = undertow(level);
            case SWALLOW -> {
                desired = swallow(level, prey);
                turn = stage == 1 ? 0.5 : 0.15;
            }
            case TRANSITION -> desired = transition(level);
            default -> desired = leave(level);
        }
        Vec3 v = getDeltaMovement().add(desired.subtract(getDeltaMovement()).scale(turn));
        v = steady(v);
        // Not into the bedrock floor.
        if (getY() + v.y < level.getMinY() + 6) v = new Vec3(v.x, Math.max(0, v.y), v.z);
        setDeltaMovement(v);
        face(v);
    }

    /**
     * Test hook: a ram at a flier straight from the circle, facing along its orbit (90 degrees off the prey), run
     * tick by tick with the real steering until the ram ends. Returns whether the prey was hit.
     */
    /** For the game tests: living things a ram has run into, and the closest its box came to the prey. */
    public int testRamContacts;
    public double testRamClosest = Double.MAX_VALUE;

    public boolean testAirRam(ServerLevel level, Player prey) {
        Vec3 to = prey.position().subtract(position());
        Vec3 along = new Vec3(-to.z, 0, to.x).normalize();
        setYRot((float) (Mth.atan2(along.z, along.x) * Mth.RAD_TO_DEG) - 90.0f);
        setXRot(0);
        setDeltaMovement(along.scale(CRUISE));
        float before = prey.getHealth();
        startRam(prey, true);
        for (int i = 0; i < 120 && action() == RAM; i++) {
            actionTicks++;
            steer(level, prey);
            move(net.minecraft.world.entity.MoverType.SELF, getDeltaMovement());
            AABB a = getBoundingBox(), b = prey.getBoundingBox();
            double dx = Math.max(0, Math.max(a.minX - b.maxX, b.minX - a.maxX)), dy = Math.max(0, Math.max(a.minY - b.maxY, b.minY - a.maxY)),
                    dz = Math.max(0, Math.max(a.minZ - b.maxZ, b.minZ - a.maxZ));
            testRamClosest = Math.min(testRamClosest, Math.sqrt(dx * dx + dy * dy + dz * dz));
            if (prey.getHealth() < before) return true;
        }
        return prey.getHealth() < before;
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
        int sea = sea();
        return airborne(prey, sea) ? prey.getY() : Math.min(sea - 7, prey.getY() - 2);
    }

    /** Feet height that puts its back just above the water. */
    private double surfaceY() {
        return sea() - 4 * getScale();
    }

    private Vec3 toward(Vec3 goal, double speed) {
        Vec3 d = goal.subtract(position());
        double len = d.length();
        return len < 1e-3 ? Vec3.ZERO : d.scale(Math.min(speed, len) / len);
    }

    private double flatDist(Entity e) {
        double dx = e.getX() - getX(), dz = e.getZ() - getZ();
        return Math.sqrt(dx * dx + dz * dz);
    }

    // ------------------------------------------------------------------ phases, enrage

    private void checkPhase(ServerLevel level) {
        if (action() == TRANSITION) return;
        float frac = getHealth() / getMaxHealth();
        if (phase() == HUNT && frac <= SONG_AT + 1e-4f) beginTransition(level);
        else if (phase() == SONG_PHASE && frac <= SOUNDING_AT + 1e-4f) beginTransition(level);
    }

    private void beginTransition(ServerLevel level) {
        setAction(TRANSITION);
        level.playSound(null, getX(), getY(), getZ(), SoundEvents.ELDER_GUARDIAN_CURSE, SoundSource.HOSTILE, 6f, 0.4f);
        level.sendParticles(ParticleTypes.BUBBLE_COLUMN_UP, getX(), sea(), getZ(), 120, 4, 1, 4, 0.2);
    }

    /** Three seconds rolling under, untouchable; then the next phase. */
    private Vec3 transition(ServerLevel level) {
        if (actionTicks % 5 == 0) level.sendParticles(ParticleTypes.BUBBLE, getX(), getY() + 2, getZ(), 20, 3, 2, 3, 0.1);
        if (actionTicks < TRANSITION_TICKS) return new Vec3(0, -0.15, 0);
        entityData.set(DATA_PHASE, phase() + 1);
        if (phase() == SONG_PHASE) {
            songCd = 40;
            breachCd = Math.max(breachCd, 120);
            if (!elder()) looseBroodPair(level);
        } else {
            undertowCd = 60;
            ramCd = Math.min(ramCd, 60);
        }
        retitle();
        setAction(CIRCLE);
        return Vec3.ZERO;
    }

    private void enrage(ServerLevel level) {
        entityData.set(DATA_ENRAGED, true);
        level.playSound(null, getX(), getY(), getZ(), SoundEvents.ELDER_GUARDIAN_CURSE, SoundSource.HOSTILE, 8f, 0.3f);
        retitle();
    }

    private void retitle() {
        Component name = strength > 1 ? Component.translatable("entity.dominion.keeper_of_the_sea.strong", strength)
                : Component.translatable("entity.dominion.keeper_of_the_sea");
        // Just the name: the bar's colour tells the phase, and red tells it has enraged.
        bossEvent.setName(name);
        bossEvent.setColor(enraged() ? BossEvent.BossBarColor.RED : switch (phase()) {
            case SONG_PHASE -> BossEvent.BossBarColor.BLUE;
            case SOUNDING -> BossEvent.BossBarColor.PURPLE;
            default -> BossEvent.BossBarColor.WHITE;
        });
    }

    // ------------------------------------------------------------------ the hunt: circling, spout and ram, turn

    private Vec3 circle(ServerLevel level, @Nullable Player prey) {
        if (prey == null) return getDeltaMovement();
        Vec3 to = new Vec3(prey.getX() - getX(), 0, prey.getZ() - getZ());
        double dist = to.length();
        if (dist > 70) {
            // Far behind (it fled, or it just rose): close in fast before circling.
            // Straight at them, nose up or down as needed, but not out of the water after a swimmer.
            double y = airborne(prey, sea()) ? prey.getY() : Math.min(prey.getY() + prey.getBbHeight() * 0.5, surfaceY());
            return toward(new Vec3(prey.getX(), y, prey.getZ()), CHARGE * 0.85);
        }
        if (actionTicks > 20) choose(level, prey, dist);
        Vec3 radial = dist < 1e-3 ? new Vec3(1, 0, 0) : to.scale(1 / dist);
        Vec3 tangent = new Vec3(-radial.z * orbitSign, 0, radial.x * orbitSign);
        // Pull towards the orbit radius while sweeping round.
        double pull = (dist - CIRCLE_RADIUS) / CIRCLE_RADIUS;
        Vec3 flat = tangent.add(radial.scale(Mth.clamp(pull, -1, 1))).normalize().scale(CRUISE);
        double dy = Mth.clamp((cruiseY(prey) - getY()) * 0.1, -0.6, 0.6);
        return new Vec3(flat.x, dy, flat.z);
    }

    /** Picks its next attack from the circle, once one is ready. */
    private void choose(ServerLevel level, Player prey, double dist) {
        boolean air = airborne(prey, sea());
        int p = phase();
        if (!air && breachCd <= 0) {
            breachCd = p == SONG_PHASE ? 240 : 290;
            deepBreach = false;
            secondBreachDue = p == SOUNDING;
            doubleBreachWallow = false;
            beginBreachTell(level, prey);
        } else if (!air && p == SOUNDING && undertowCd <= 0) {
            undertowCd = 290;
            setAction(SOUND);
            level.playSound(null, getX(), getY(), getZ(), SoundEvents.ELDER_GUARDIAN_AMBIENT, SoundSource.HOSTILE, 6f, 0.3f);
        } else if (elder() && p >= SONG_PHASE && swallowCd <= 0 && dist < 24) {
            swallowCd = 400;
            setAction(SWALLOW);
        } else if (p >= SONG_PHASE && songCd <= 0 && dist > 15 && dist < 45) {
            songCd = 180;
            setAction(SONG);
            level.playSound(null, getX(), getY(), getZ(), SoundEvents.CONDUIT_AMBIENT, SoundSource.HOSTILE, 6f, 0.5f);
        } else if (ramCd <= 0 && dist < 55) {
            ramCd = p == SOUNDING ? 90 : 110;
            setAction(air ? RAM : SPOUT);
            if (air) startRam(prey, true);
        }
    }

    /** Tell: it surfaces on the orbit and spouts, then a wake of foam runs from it toward the prey. */
    private Vec3 spout(ServerLevel level, @Nullable Player prey) {
        if (prey == null) {
            setAction(CIRCLE);
            return Vec3.ZERO;
        }
        if (actionTicks == 1) level.playSound(null, getX(), sea(), getZ(), SoundEvents.ELDER_GUARDIAN_AMBIENT, SoundSource.HOSTILE, 8f, 0.4f);
        if (actionTicks % 3 == 0) {
            Vec3 blow = head().position().add(0, 2 * getScale(), 0);
            level.sendParticles(KeeperParticles.SPOUT_MIST.get(), blow.x, Math.max(blow.y, sea() + 1), blow.z, 12, 0.4, 2.5, 0.4, 0.15);
            level.sendParticles(KeeperParticles.SEA_SPRAY.get(), blow.x, Math.max(blow.y, sea() + 1), blow.z, 20, 0.6, 3, 0.6, 0.3);
        }
        if (actionTicks > SPOUT_TICKS / 2) wake(level, prey);
        if (actionTicks >= SPOUT_TICKS) startRam(prey, false);
        Vec3 to = new Vec3(prey.getX() - getX(), 0, prey.getZ() - getZ()).normalize();
        return new Vec3(to.x * 0.2, Mth.clamp((surfaceY() - getY()) * 0.2, -0.8, 0.8), to.z * 0.2);
    }

    /** The wake: a line of bubbles and foam on the water from it to the prey, where the ram will pass. */
    private void wake(ServerLevel level, Player prey) {
        Vec3 from = new Vec3(getX(), sea() + 0.1, getZ()), to = new Vec3(prey.getX(), sea() + 0.1, prey.getZ());
        double len = from.distanceTo(to);
        for (double d = 0; d < len; d += 1.5) {
            Vec3 at = from.add(to.subtract(from).scale(d / len));
            level.sendParticles(KeeperParticles.SEA_FOAM.get(), at.x, at.y, at.z, 1, 0.3, 0, 0.3, 0);
            if (d % 4.5 < 1.5) level.sendParticles(KeeperParticles.SEA_SPRAY.get(), at.x, at.y, at.z, 2, 0.3, 0, 0.3, 0);
        }
    }

    /**
     * Starts a ram. From a spout it already faces the prey; at a flier it rams straight from the circle, side-on, so
     * it turns at its cruising rate for the first AIR_RAM_TURN_IN ticks before the ram commits.
     */
    private void startRam(Player prey, boolean fromCircle) {
        airRam = fromCircle;
        // Aim a little ahead of where they're going, and through them.
        chargeAim = prey.position().add(0, prey.getBbHeight() * 0.5, 0).add(prey.getDeltaMovement().scale(8));
        chargeDir = chargeAim.subtract(position()).normalize();
        setAction(RAM);
        level().playSound(null, getX(), getY(), getZ(), SoundEvents.ELDER_GUARDIAN_AMBIENT, SoundSource.HOSTILE, 6.0f, 0.5f);
    }

    private Vec3 ram(ServerLevel level, @Nullable Player prey) {
        // Straight on, with a slight correction while still well short of the aim.
        Vec3 toAim = chargeAim.subtract(position());
        if (prey != null && toAim.dot(chargeDir) > 12) {
            Vec3 fresh = prey.position().add(0, prey.getBbHeight() * 0.5, 0).subtract(position()).normalize();
            chargeDir = turnToward(chargeDir, fresh, RAM_TURN);
        }
        KeeperBlocks.clear(level, this, 0.5);
        ramHits(level);
        // Overshoot by about 20 blocks, then turn.
        if (toAim.dot(chargeDir) < -20 || actionTicks >= 100) {
            orbitSign = getRandom().nextBoolean() ? 1 : -1;
            if (prey != null && maybeFluke(level, prey)) return chargeDir.scale(0.3);
            setAction(TURN);
        }
        return chargeDir.scale(CHARGE);
    }

    /** Hits whatever living thing it rams through, once per pass; a boat it hits breaks and throws its rider. */
    private void ramHits(ServerLevel level) {
        long now = level.getGameTime();
        for (Entity e : level.getEntities(this, getBoundingBox().inflate(0.75))) {
            if (e instanceof AbstractBoat boat) {
                boat.ejectPassengers();
                boat.hurtServer(level, keeperDamage(level, this), 1000.0f);
                continue;
            }
            if (!(e instanceof LivingEntity living) || e instanceof KeeperOfTheSea || e instanceof KeeperBrood) continue;
            Long last = lastRam.get(e.getId());
            if (last != null && now - last < 20) continue;
            lastRam.put(e.getId(), now);
            testRamContacts++;
            if (strike(level, living, RAM_HIT)) {
                Vec3 push = getDeltaMovement().lengthSqr() < 1e-4 ? living.position().subtract(position()) : getDeltaMovement();
                Vec3 flat = new Vec3(push.x, 0, push.z).normalize();
                living.push(flat.x * 2.4, 0.6, flat.z * 2.4);
                living.needsSync = true;
            }
        }
        if (now % 200 == 0) lastRam.entrySet().removeIf(en -> now - en.getValue() > 200);
    }

    /** Opening: a wide turn at the surface, back above water. */
    private Vec3 surfacedTurn(ServerLevel level, @Nullable Player prey) {
        if (prey != null && actionTicks < TURN_TICKS / 2 && maybeFluke(level, prey)) return Vec3.ZERO;
        if (actionTicks >= TURN_TICKS) setAction(CIRCLE);
        Vec3 h = new Vec3(getDeltaMovement().x, 0, getDeltaMovement().z);
        if (h.lengthSqr() < 1e-4) h = new Vec3(chargeDir.x, 0, chargeDir.z);
        h = h.normalize();
        Vec3 side = new Vec3(-h.z * orbitSign, 0, h.x * orbitSign);
        Vec3 flat = h.add(side.scale(0.25)).normalize().scale(0.6);
        return new Vec3(flat.x, Mth.clamp((surfaceY() - getY()) * 0.2, -0.6, 0.6), flat.z);
    }

    // ------------------------------------------------------------------ fluke slam

    private boolean maybeFluke(ServerLevel level, Player prey) {
        if (flukeCd > 0 || airborne(prey, sea()) || flatDist(prey) > FLUKE_REACH) return false;
        flukeCd = 220;
        spot = new Vec3(prey.getX(), sea(), prey.getZ());
        setAction(FLUKE);
        level.playSound(null, spot.x, spot.y, spot.z, SoundEvents.PLAYER_SPLASH_HIGH_SPEED, SoundSource.HOSTILE, 4f, 0.5f);
        return true;
    }

    /** Tell: flukes raised and a ring of splash marks the impact; then the slam; then the flukes rest on the water. */
    private Vec3 fluke(ServerLevel level) {
        if (actionTicks < FLUKE_RAISE) {
            if (actionTicks % 3 == 0) ringParticles(level, spot, FLUKE_RADIUS, KeeperParticles.SEA_FOAM.get());
        } else if (actionTicks == FLUKE_RAISE) {
            level.playSound(null, spot.x, spot.y, spot.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 4f, 0.6f);
            level.sendParticles(KeeperParticles.SEA_SPRAY.get(), spot.x, spot.y + 0.5, spot.z, 200, FLUKE_RADIUS * 0.6, 0.5, FLUKE_RADIUS * 0.6, 0.6);
            clearSphere(level, spot, 3);
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(spot, spot).inflate(FLUKE_RADIUS, 5, FLUKE_RADIUS))) {
                if (e instanceof KeeperOfTheSea || e instanceof KeeperBrood) continue;
                double dx = e.getX() - spot.x, dz = e.getZ() - spot.z;
                if (dx * dx + dz * dz > FLUKE_RADIUS * FLUKE_RADIUS) continue;
                if (strike(level, e, FLUKE_SLAM)) {
                    Vec3 out = new Vec3(dx, 0, dz);
                    out = out.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : out.normalize();
                    e.push(out.x * 2.5, 0.9, out.z * 2.5);
                    e.needsSync = true;
                }
            }
        } else if (actionTicks >= FLUKE_RAISE + FLUKE_REST) {
            setAction(CIRCLE);
        }
        return getDeltaMovement().scale(0.5);
    }

    // ------------------------------------------------------------------ breach, crash, wallow

    private void beginBreachTell(ServerLevel level, Player prey) {
        spot = new Vec3(prey.getX(), sea(), prey.getZ());
        breachStruck.clear();
        setAction(BREACH_TELL);
        level.playSound(null, getX(), getY(), getZ(), SoundEvents.ELDER_GUARDIAN_AMBIENT, SoundSource.HOSTILE, 4f, 0.3f);
    }

    /** Tell: it sounds deep under the spot while a ring of foam boils up there; then it rises. */
    private Vec3 breachTell(ServerLevel level, @Nullable Player prey) {
        if (actionTicks > 10 && actionTicks % 3 == 0) {
            ringParticles(level, spot, BREACH_RADIUS, KeeperParticles.SEA_FOAM.get());
            level.sendParticles(ParticleTypes.BUBBLE_COLUMN_UP, spot.x, spot.y - 1, spot.z, 10, BREACH_RADIUS * 0.5, 0.2, BREACH_RADIUS * 0.5, 0.05);
        }
        if (actionTicks >= BREACH_TELL_TICKS) {
            setAction(BREACH);
            setPos(spot.x, Math.min(getY(), sea() - 16), spot.z);
            setDeltaMovement(new Vec3(0, 1.6, 0));
            level.playSound(null, spot.x, spot.y, spot.z, SoundEvents.PLAYER_SPLASH_HIGH_SPEED, SoundSource.HOSTILE, 8f, 0.4f);
            return new Vec3(0, 1.6, 0);
        }
        return toward(new Vec3(spot.x, sea() - 16, spot.z), 1.8);
    }

    /** Rise (striking the spot), hang at the top, fall onto its side (the crash wave), then wallow (or rise again). */
    private Vec3 breach(ServerLevel level, @Nullable Player prey) {
        double top = sea() + 6;
        switch (stage) {
            case 0 -> {
                KeeperBlocks.clear(level, this, 0.5);
                if (getY() + getBbHeight() >= sea() - 1) breachStrikeAll(level);
                setXRot(-60);
                if (getY() >= top || actionTicks > 40) {
                    stage = 1;
                    actionTicks = 0;
                }
                return new Vec3(0, 1.6, 0);
            }
            case 1 -> {
                if (actionTicks >= HANG_TICKS) {
                    stage = 2;
                    actionTicks = 0;
                }
                return Vec3.ZERO;
            }
            default -> {
                KeeperBlocks.clear(level, this, 0.5);
                if (getY() > surfaceY() && actionTicks < 30) return new Vec3(0, -1.2, 0);
                crash(level);
                if (secondBreachDue && prey != null && !airborne(prey, sea())) {
                    // Sounding: the second of the pair rises under where the prey has gone.
                    secondBreachDue = false;
                    doubleBreachWallow = true;
                    beginBreachTell(level, prey);
                    return Vec3.ZERO;
                }
                setAction(WALLOW);
                return Vec3.ZERO;
            }
        }
    }

    private void breachStrikeAll(ServerLevel level) {
        float dmg = deepBreach ? DEEP_BREACH : BREACH_HIT;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(spot, spot).inflate(BREACH_RADIUS, 8, BREACH_RADIUS))) {
            if (e instanceof KeeperOfTheSea || e instanceof KeeperBrood || breachStruck.contains(e.getId())) continue;
            double dx = e.getX() - spot.x, dz = e.getZ() - spot.z;
            if (dx * dx + dz * dz > BREACH_RADIUS * BREACH_RADIUS) continue;
            breachStrike(level, e, dmg);
        }
    }

    /** The breach strikes e (it's then spared that breach's crash wave). */
    public boolean breachStrike(ServerLevel level, LivingEntity e, float raw) {
        breachStruck.add(e.getId());
        boolean hurt = strike(level, e, raw);
        if (hurt) {
            e.push(0, 1.2, 0);
            e.needsSync = true;
        }
        return hurt;
    }

    /** The crash wave strikes e, unless the breach before it already did. */
    public boolean crashStrike(ServerLevel level, LivingEntity e) {
        if (breachStruck.contains(e.getId())) return false;
        return strike(level, e, CRASH);
    }

    /** The start of a breach (for game tests): forgets who the last one struck. */
    public void newBreach() {
        breachStruck.clear();
    }

    private void crash(ServerLevel level) {
        level.playSound(null, getX(), sea(), getZ(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 6f, 0.5f);
        level.playSound(null, getX(), sea(), getZ(), SoundEvents.PLAYER_SPLASH_HIGH_SPEED, SoundSource.HOSTILE, 8f, 0.3f);
        level.sendParticles(KeeperParticles.SEA_SPRAY.get(), getX(), sea() + 0.5, getZ(), 300, 6, 0.5, 6, 0.8);
        KeeperBlocks.clear(level, this, 1.5);
        rings.add(new Ring(Ring.CRASH, new Vec3(getX(), sea(), getZ()), CRASH_RADIUS, 1.0, 0));
    }

    /** Opening, the main one: on its side at the surface, taking x1.5, its fins thrashing anyone close. */
    private Vec3 wallow(ServerLevel level) {
        int length = (doubleBreachWallow ? 100 : 80) - (elder() ? 20 : 0);
        if (actionTicks % 20 == 0) {
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(THRASH_REACH))) {
                if (e instanceof KeeperOfTheSea || e instanceof KeeperBrood) continue;
                strike(level, e, THRASH);
            }
            level.sendParticles(KeeperParticles.SEA_SPRAY.get(), getX(), sea() + 0.5, getZ(), 60, 4, 0.5, 4, 0.3);
        }
        if (actionTicks >= length) {
            doubleBreachWallow = false;
            setAction(CIRCLE);
        }
        return new Vec3(0, Mth.clamp((surfaceY() + 1 - getY()) * 0.2, -0.4, 0.4), 0);
    }

    // ------------------------------------------------------------------ the song, and grounding

    /** Tell: it surfaces and drops its jaw; then rings of sound spread across the water, a second apart. */
    private Vec3 song(ServerLevel level, @Nullable Player prey) {
        int count = elder() ? 4 : 3;
        int t = actionTicks - SONG_TELL;
        if (t >= 0 && t % RING_GAP == 0 && t / RING_GAP < count) {
            Vec3 centre = new Vec3(getX(), sea(), getZ());
            rings.add(new Ring(Ring.SONG, centre, SONG_RADIUS, 2.0, 0));
            SongRingPayload.send(level, centre);
            level.playSound(null, getX(), sea(), getZ(), SoundEvents.WARDEN_SONIC_BOOM, SoundSource.HOSTILE, 5f, 0.6f);
        }
        if (actionTicks >= SONG_TELL + count * RING_GAP) setAction(CIRCLE);
        return new Vec3(0, Mth.clamp((surfaceY() - getY()) * 0.2, -0.6, 0.6), 0);
    }

    /** Whether e is touching water: in it, or floating on it (a boat counts), but not standing on a block. */
    public static boolean touchingWater(Entity e) {
        Entity base = e.getVehicle() != null ? e.getVehicle() : e;
        if (base.isInWater()) return true;
        Level l = e.level();
        if (l.getFluidState(BlockPos.containing(base.getX(), base.getY() + 0.1, base.getZ())).is(FluidTags.WATER)) return true;
        if (e.onGround()) return false;
        return l.getFluidState(BlockPos.containing(base.getX(), base.getY() - 0.3, base.getZ())).is(FluidTags.WATER);
    }

    static boolean flying(Entity e) {
        return e instanceof Player p && (p.getAbilities().flying || p.isFallFlying());
    }

    /** A song ring reaching e: it hurts anyone touching water, and a flier it hits is grounded. */
    public boolean songStrike(ServerLevel level, LivingEntity e) {
        boolean fly = flying(e);
        if (!fly && !touchingWater(e)) return false;
        boolean hurt = strike(level, e, SONG_RING);
        if (fly && e instanceof Player p) ground(p);
        return hurt;
    }

    /** No flight or gliding for songGroundSeconds; wings and mayfly are left alone, so they come back afterwards. */
    public void ground(Player p) {
        int seconds = (int) cfg(() -> KeeperConfig.SEA_SONG_GROUND.getAsInt(), 5);
        if (seconds <= 0) return;
        grounded.put(p.getUUID(), level().getGameTime() + seconds * 20L);
        clip(p);
        p.sendOverlayMessage(Component.translatable("message.dominion.keeper_grounds"));
    }

    public boolean isGrounded(Player p) {
        Long until = grounded.get(p.getUUID());
        return until != null && level().getGameTime() < until;
    }

    private static void clip(Player p) {
        if (p.isFallFlying()) p.stopFallFlying();
        if (p.getAbilities().flying) {
            p.getAbilities().flying = false;
            p.onUpdateAbilities();
        }
    }

    private void tickGrounded(ServerLevel level) {
        if (grounded.isEmpty()) return;
        long now = level.getGameTime();
        grounded.entrySet().removeIf(en -> now >= en.getValue());
        for (UUID id : grounded.keySet()) {
            Player p = level.getPlayerByUUID(id);
            if (p != null) clip(p);
        }
    }

    // ------------------------------------------------------------------ sounding: undertow and the deep breach

    /** It sounds deep and out of sight under the prey. */
    private Vec3 sound(ServerLevel level, @Nullable Player prey) {
        if (prey == null) {
            setAction(CIRCLE);
            return Vec3.ZERO;
        }
        if (actionTicks >= SOUND_TICKS) {
            spot = new Vec3(prey.getX(), sea(), prey.getZ());
            setAction(UNDERTOW);
            level.playSound(null, spot.x, spot.y, spot.z, SoundEvents.BUBBLE_COLUMN_WHIRLPOOL_AMBIENT, SoundSource.HOSTILE, 6f, 0.5f);
        }
        return toward(new Vec3(prey.getX(), sea() - 22, prey.getZ()), 1.2);
    }

    /** A whirlpool at the prey pulls swimmers and boats in and down; then the deep breach from its centre. */
    private Vec3 undertow(ServerLevel level) {
        double spin = actionTicks * 0.35;
        for (int i = 0; i < 3; i++) {
            double a = spin + i * Math.PI * 2 / 3, r = WHIRL_RADIUS * (1 - (actionTicks % 20) / 20.0);
            level.sendParticles(ParticleTypes.BUBBLE, spot.x + Math.cos(a) * r, spot.y, spot.z + Math.sin(a) * r, 4, 0.3, 0.1, 0.3, 0);
            level.sendParticles(KeeperParticles.SEA_FOAM.get(), spot.x + Math.cos(a) * r, spot.y + 0.3, spot.z + Math.sin(a) * r, 2, 0.3, 0, 0.3, 0);
        }
        for (Entity e : level.getEntities(this, new AABB(spot, spot).inflate(WHIRL_RADIUS, 6, WHIRL_RADIUS))) {
            if (e instanceof KeeperBrood || e instanceof KeeperPart) continue;
            boolean boat = e instanceof AbstractBoat;
            if (!boat && !(e instanceof LivingEntity && touchingWater(e))) continue;
            if (e.getVehicle() != null) continue; // the boat is pulled, and its rider with it
            double dx = spot.x - e.getX(), dz = spot.z - e.getZ(), d = Math.sqrt(dx * dx + dz * dz);
            if (d > WHIRL_RADIUS) continue;
            Vec3 in = d < 1e-3 ? Vec3.ZERO : new Vec3(dx / d, 0, dz / d);
            Vec3 swirl = new Vec3(-in.z, 0, in.x);
            e.push(in.x * 0.06 + swirl.x * 0.04, boat ? 0 : -0.03, in.z * 0.06 + swirl.z * 0.04);
            e.needsSync = true;
            if (d < WHIRL_CORE && actionTicks % 20 == 0 && e instanceof LivingEntity living) strike(level, living, UNDERTOW_HIT);
        }
        if (actionTicks >= UNDERTOW_TICKS) {
            deepBreach = true;
            secondBreachDue = false;
            doubleBreachWallow = false;
            breachStruck.clear();
            setAction(BREACH);
            setPos(spot.x, Math.min(getY(), sea() - 16), spot.z);
            return new Vec3(0, 1.6, 0);
        }
        return toward(new Vec3(spot.x, sea() - 22, spot.z), 1.0);
    }

    // ------------------------------------------------------------------ the Elder's swallow

    /** Tell: jaw open, suction pulling the prey to its mouth; then a lunge. Caught, the prey is held inside. */
    private Vec3 swallow(ServerLevel level, @Nullable Player prey) {
        if (prey == null) {
            setAction(CIRCLE);
            return Vec3.ZERO;
        }
        Vec3 mouth = head().position().add(0, head().getBbHeight() * 0.5, 0);
        if (stage == 0) {
            if (actionTicks % 2 == 0) {
                Vec3 from = prey.position().add(0, 1, 0);
                Vec3 step = mouth.subtract(from).scale(0.25);
                for (int i = 0; i < 4; i++) level.sendParticles(ParticleTypes.BUBBLE, from.x + step.x * i, from.y + step.y * i, from.z + step.z * i, 2, 0.2, 0.2, 0.2, 0);
            }
            Vec3 pull = mouth.subtract(prey.position());
            if (pull.length() < 24) {
                Vec3 k = pull.normalize().scale(0.12);
                prey.push(k.x, k.y, k.z);
                prey.needsSync = true;
            }
            if (actionTicks >= SWALLOW_TELL) {
                stage = 1;
                actionTicks = 0;
            }
            return toward(new Vec3(prey.getX(), surfaceY(), prey.getZ()), 0.2);
        }
        if (swallowed == null && head().getBoundingBox().inflate(1).intersects(prey.getBoundingBox()) && !prey.isCreative() && !prey.isSpectator()) {
            swallow(prey);
        }
        if (actionTicks >= LUNGE_TICKS || swallowed != null) setAction(TURN);
        return toward(prey.position(), 1.6);
    }

    /** Takes the player in: held inside for up to SWALLOW_HOLD ticks, in darkness, its hits from inside doubled. */
    public void swallow(Player p) {
        swallowed = p;
        swallowTicks = 0;
        swallowDealt = 0;
        p.sendOverlayMessage(Component.translatable("message.dominion.keeper_swallowed"));
        level().playSound(null, getX(), getY(), getZ(), SoundEvents.ELDER_GUARDIAN_CURSE, SoundSource.HOSTILE, 4f, 1.2f);
    }

    /** Holds the swallowed player at its head, hurting them a little each second; spits them out when it's time. */
    public void tickSwallow(ServerLevel level) {
        if (swallowed == null) return;
        Player p = swallowed;
        if (!p.isAlive() || p.isRemoved() || !isAlive() || swallowTicks >= SWALLOW_HOLD || swallowDealt >= SWALLOW_SPIT_DAMAGE) {
            spit();
            return;
        }
        swallowTicks++;
        Vec3 at = head().position();
        if (p.level() == level) p.teleportTo(at.x, at.y, at.z);
        p.setDeltaMovement(Vec3.ZERO);
        p.resetFallDistance();
        p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 40, 0), this);
        if (swallowTicks % 20 == 0) strike(level, p, SWALLOWED);
    }

    /** Out it comes, in front of the head with a push. */
    private void spit() {
        Player p = swallowed;
        swallowed = null;
        if (p == null || p.isRemoved()) return;
        float yaw = yBodyRot * Mth.DEG_TO_RAD;
        Vec3 fwd = new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw));
        Vec3 out = head().position().add(fwd.scale(4 * getScale())).add(0, 1, 0);
        if (p.level() == level()) p.teleportTo(out.x, out.y, out.z);
        p.push(fwd.x * 1.2, 0.5, fwd.z * 1.2);
        p.needsSync = true;
        level().playSound(null, out.x, out.y, out.z, SoundEvents.PLAYER_SPLASH_HIGH_SPEED, SoundSource.HOSTILE, 3f, 0.7f);
    }

    // ------------------------------------------------------------------ rings (crash waves and song)

    private static final class Ring {
        static final int CRASH = 0, SONG = 1;
        final int kind;
        final Vec3 centre;
        final double max, speed;
        double r;
        final Set<Integer> hit = new HashSet<>();

        Ring(int kind, Vec3 centre, double max, double speed, double r) {
            this.kind = kind;
            this.centre = centre;
            this.max = max;
            this.speed = speed;
            this.r = r;
        }
    }

    private void tickRings(ServerLevel level) {
        if (rings.isEmpty()) return;
        for (var it = rings.iterator(); it.hasNext(); ) {
            Ring ring = it.next();
            double before = ring.r;
            ring.r += ring.speed;
            if (ring.kind == Ring.CRASH) ringParticles(level, ring.centre, ring.r, KeeperParticles.SEA_SPRAY.get());
            double h = ring.kind == Ring.SONG ? 64 : 3;
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(ring.centre, ring.centre).inflate(ring.r + 1, h, ring.r + 1))) {
                if (e instanceof KeeperOfTheSea || e instanceof KeeperBrood || ring.hit.contains(e.getId())) continue;
                double dx = e.getX() - ring.centre.x, dz = e.getZ() - ring.centre.z, d = Math.sqrt(dx * dx + dz * dz);
                if (d <= before - 1 || d > ring.r) continue;
                ring.hit.add(e.getId());
                if (ring.kind == Ring.SONG) {
                    songStrike(level, e);
                } else {
                    // Jump it or dive under it: only what's at the waterline is struck.
                    double feet = e.getVehicle() != null ? e.getVehicle().getY() : e.getY();
                    if (feet > ring.centre.y + 1.2 || feet < ring.centre.y - 1.5) continue;
                    if (crashStrike(level, e)) {
                        Vec3 out = new Vec3(dx, 0, dz).normalize();
                        e.push(out.x * 0.8, 0.4, out.z * 0.8);
                        e.needsSync = true;
                    }
                }
            }
            if (ring.r >= ring.max) it.remove();
        }
    }

    private static void ringParticles(ServerLevel level, Vec3 c, double r, ParticleOptions particle) {
        int n = Mth.clamp((int) (r * 3), 8, 96);
        for (int i = 0; i < n; i++) {
            double a = i * Math.PI * 2 / n;
            level.sendParticles(particle, c.x + Math.cos(a) * r, c.y + 0.2, c.z + Math.sin(a) * r, 1, 0.1, 0.05, 0.1, 0);
        }
    }

    /** Breaks the blocks round a point (a fluke slam's impact), as its body would. */
    private void clearSphere(ServerLevel level, Vec3 c, int r) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int broken = 0;
        for (int dx = -r; dx <= r; dx++)
            for (int dy = -1; dy <= r; dy++)
                for (int dz = -r; dz <= r; dz++) {
                    if (dx * dx + dy * dy + dz * dz > r * r) continue;
                    pos.set(Mth.floor(c.x) + dx, Mth.floor(c.y) + dy, Mth.floor(c.z) + dz);
                    if (!level.isLoaded(pos)) continue;
                    var state = level.getBlockState(pos);
                    if (!KeeperBlocks.seaBreakable(level, pos, state)) continue;
                    level.removeBlock(pos, false);
                    if (++broken >= 256) return;
                }
    }

    // ------------------------------------------------------------------ leaving

    private Vec3 leave(ServerLevel level) {
        // Sinks away seaward.
        double[] out = dominion.core.KeeperRules.seaward(getX(), getZ(), 1);
        Vec3 dir = new Vec3(out[0] - getX(), 0, out[1] - getZ()).normalize().scale(CRUISE);
        double down = getY() > level.getMinY() + 24 ? -0.25 : 0;
        return new Vec3(dir.x, down, dir.z);
    }

    private void face(Vec3 v) {
        if (action() == BREACH && stage < 2) return; // nose up as it rises and hangs
        double h = Math.sqrt(v.x * v.x + v.z * v.z);
        if (h < 1e-4 && Math.abs(v.y) < 1e-4) return;
        if (h < 0.05 && (action() == WALLOW || action() == SONG || action() == FLUKE)) return; // lying still: keep its heading
        float pitch = (float) -(Mth.atan2(v.y, h) * Mth.RAD_TO_DEG);
        float step = maxTurn();
        // Straight up or down (falling from a breach) has no heading of its own: keep the one it has.
        float yaw = h < 0.05 ? getYRot() : Mth.approachDegrees(getYRot(), (float) (Mth.atan2(v.z, v.x) * Mth.RAD_TO_DEG) - 90.0f, step);
        setYRot(yaw);
        setXRot(Mth.approach(getXRot(), Mth.clamp(pitch, -60, 60), step));
        yBodyRot = yaw;
        yHeadRot = yaw;
    }

    /**
     * Most it turns in a tick, on yaw and on pitch: 6 degrees, 2 while ramming so a ram commits (after its first
     * AIR_RAM_TURN_IN ticks at a flier, which it starts side-on).
     */
    static final float TURN_RATE = 6.0f, RAM_TURN = 2.0f;
    static final int AIR_RAM_TURN_IN = 20;
    /** Whether the current ram started from the circle at a flier (no spout to turn it first). */
    private boolean airRam;

    private float maxTurn() {
        if (action() != RAM) return TURN_RATE;
        return airRam && actionTicks <= AIR_RAM_TURN_IN ? TURN_RATE : RAM_TURN;
    }

    /** Swimming actions whose heading is held to its turn rate (the rest are set pieces with their own motion). */
    private boolean steadyAction() {
        int a = action();
        return a == CIRCLE || a == RAM || a == TURN || a == LEAVE;
    }

    /** Keeps its course within its turn rate of where it faces, so it swims in arcs rather than snapping round. */
    private Vec3 steady(Vec3 v) {
        double speed = v.length();
        if (!steadyAction() || speed < 0.05) return v;
        return turnToward(Vec3.directionFromRotation(getXRot(), getYRot()), v.scale(1 / speed), maxTurn()).scale(speed);
    }

    /** Turns a unit vector towards another by at most maxDeg degrees (in 3D). */
    public static Vec3 turnToward(Vec3 from, Vec3 to, double maxDeg) {
        double dot = Mth.clamp(from.dot(to), -1, 1);
        double angle = Math.acos(dot);
        double max = maxDeg * Mth.DEG_TO_RAD;
        if (angle <= max) return to;
        // Slerp; for an exact about-face pick any perpendicular to turn through.
        Vec3 perp = to.subtract(from.scale(dot));
        if (perp.lengthSqr() < 1e-8) perp = Math.abs(from.y) < 0.9 ? from.cross(new Vec3(0, 1, 0)) : from.cross(new Vec3(1, 0, 0));
        perp = perp.normalize();
        return from.scale(Math.cos(max)).add(perp.scale(Math.sin(max))).normalize();
    }

    /** Its body breaks whatever it swims through, whatever it is doing (but not obsidian; see KeeperBlocks). */
    private void smash(ServerLevel level) {
        if (action() == LEAVE && actionTicks > 40) return; // sinking away out of the fight
        List<AABB> boxes = new ArrayList<>(parts.length + 1);
        boxes.add(getBoundingBox());
        for (KeeperPart part : parts) boxes.add(part.getBoundingBox());
        KeeperBlocks.clearAll(level, this, boxes);
    }

    // ------------------------------------------------------------------ brood

    /**
     * Brood: the first keeper looses two on entering the Song and two more at 40%. The Elder looses broodCount, one
     * at a time, broodIntervalSeconds apart, from the start, and its brood guard it.
     */
    private void releaseBrood(ServerLevel level, Player prey) {
        if (!elder()) {
            if (phase() == SONG_PHASE && !secondBrood && getHealth() / getMaxHealth() <= SECOND_BROOD_AT) {
                secondBrood = true;
                looseBroodPair(level);
            }
            return;
        }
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

    private void looseBroodPair(ServerLevel level) {
        if (!(getTarget() instanceof LivingEntity prey)) return;
        double bite = BASE_BROOD_BITE * cfg(KeeperConfig.SEA_RAM::getAsDouble, RAM_HIT) / RAM_HIT;
        for (int i = 0; i < 2; i++) looseBrood(level, prey, bite);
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
        if (!level().isClientSide()) spit();
        super.remove(reason);
        bossEvent.removeAllPlayers();
        // Its brood goes with it, however it went.
        for (KeeperBrood b : brood) if (!b.isRemoved()) b.discard();
        brood.clear();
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
