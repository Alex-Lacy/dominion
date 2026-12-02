package io.github.alexlacy.dominion.mobs.keepers;

import io.github.alexlacy.dominion.core.KeeperRules;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RangedAttackGoal;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Keeper of the Void: a wither in void colours that guards the Nether roof. It can't be hurt (only /kill
 * removes it), never goes below the roof, drifts through and breaks every block but bedrock, and hunts one
 * player on the roof at a time, reappearing beside them when they get away. When its prey dies or leaves the
 * roof it turns to the next player up there; when nobody is left it lingers a while, then is gone. Prey that
 * holds it off without being hurt (a greatshield wall) for switchAfterSeconds loses it to another player on the
 * roof, if there is one; a player alone up there may stall it as long as they like.
 * Not saved with the world: one comes again when someone is on the roof.
 */
public class KeeperOfTheVoid extends WitherBoss {
    private int lonelyTicks;
    /** Whom it is hunting, and the server tick when it turned to them (whoever set its target). */
    private java.util.@Nullable UUID huntingWho;
    private int huntingSince;

    public KeeperOfTheVoid(EntityType<? extends WitherBoss> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.setNoGravity(true);
        this.xpReward = 0;
    }

    @Override
    protected void registerGoals() {
        // A wither's attacks, a little quicker; no target goals: it hunts whom Keepers points it at.
        this.goalSelector.addGoal(2, new RangedAttackGoal(this, 1.0, 30, 30.0f));
        this.goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 16.0f));
    }

    /** The y it may not go below (the top of the Nether roof unless configured). */
    public int ceiling() {
        return KeeperRules.ceiling(Keepers.voidCeilingSetting(), level().dimensionType().logicalHeight());
    }

    /** Whether a player counts as on the roof: in this level, playing survival or adventure, at or above the ceiling. */
    public static boolean onRoof(Player p, int ceiling) {
        return p.isAlive() && !p.isCreative() && !p.isSpectator() && p.getY() >= ceiling;
    }

    @Override
    public void tick() {
        this.noPhysics = true;
        super.tick();
        this.noPhysics = true;
        this.setNoGravity(true);
        // Never below the roof, on either side, so it doesn't jitter for players watching.
        int ceiling = ceiling();
        if (getY() < ceiling) {
            setPos(getX(), ceiling, getZ());
            Vec3 v = getDeltaMovement();
            if (v.y < 0) setDeltaMovement(v.x, 0, v.z);
        }
    }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        int ceiling = ceiling();
        if (tickCount % 10 == 0) hunt(level, ceiling);
        KeeperBlocks.clear(level, this, 0.25);
        // Nothing heals or harms it, but keep its bar full in case something got through.
        if (getHealth() < getMaxHealth()) setHealth(getMaxHealth());
    }

    private void hunt(ServerLevel level, int ceiling) {
        Player prey = getTarget() instanceof Player p && p.level() == level && onRoof(p, ceiling) ? p : nearestOnRoof(level, ceiling);
        if (prey == null) {
            setTarget(null);
            lonelyTicks += 10;
            if (lonelyTicks >= Keepers.voidLingerTicks()) discard();
            return;
        }
        lonelyTicks = 0;
        int now = level.getServer().getTickCount();
        if (getTarget() != prey) setTarget(prey);
        if (!prey.getUUID().equals(huntingWho)) {
            huntingWho = prey.getUUID();
            huntingSince = now;
        }
        int switchTicks = Keepers.voidSwitchTicks();
        if (switchTicks > 0 && now - Math.max(huntingSince, Keepers.lastHurtByVoid(prey)) >= switchTicks) {
            Player other = nearestOnRoof(level, ceiling, prey);
            if (other != null) {
                setTarget(other);
                huntingWho = other.getUUID();
                huntingSince = now;
                appearBeside(level, other, ceiling);
                return;
            }
        }
        if (distanceTo(prey) > Keepers.voidTeleportDistance()) appearBeside(level, prey, ceiling);
    }

    private @Nullable Player nearestOnRoof(ServerLevel level, int ceiling) {
        return nearestOnRoof(level, ceiling, null);
    }

    /** The nearest player on the roof, other than but. */
    private @Nullable Player nearestOnRoof(ServerLevel level, int ceiling, @Nullable Player but) {
        Player best = null;
        double bestD = Double.MAX_VALUE;
        for (ServerPlayer p : level.players()) {
            if (p == but || !onRoof(p, ceiling)) continue;
            double d = p.distanceToSqr(this);
            if (d < bestD) {
                bestD = d;
                best = p;
            }
        }
        return best;
    }

    /** Moves to a spot 10 to 14 blocks from the prey and a little above it, never below the roof. */
    public void appearBeside(ServerLevel level, Entity prey, int ceiling) {
        double angle = getRandom().nextDouble() * Math.PI * 2;
        double r = 10 + getRandom().nextDouble() * 4;
        double x = prey.getX() + Math.cos(angle) * r, z = prey.getZ() + Math.sin(angle) * r;
        double y = Math.max(ceiling, prey.getY() + 4);
        teleportTo(x, y, z);
        setDeltaMovement(Vec3.ZERO);
        level.playSound(null, x, y, z, SoundEvents.WITHER_AMBIENT, SoundSource.HOSTILE, 2.0f, 0.5f);
    }

    /** Nothing hurts it except /kill (and the void, should it ever get there). */
    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        if (source.is(DamageTypes.GENERIC_KILL) || source.is(DamageTypes.FELL_OUT_OF_WORLD)) return super.hurtServer(level, source, amount);
        return false;
    }

    @Override
    public boolean addEffect(MobEffectInstance effect, @Nullable Entity source) {
        return false;
    }

    @Override
    public boolean canBeAffected(MobEffectInstance effect) {
        return false;
    }

    /** Stays in peaceful too, and never despawns by distance; it leaves on its own (see hunt). */
    @Override
    public void checkDespawn() {}

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean isPushedByFluid() {
        return false;
    }

    @Override
    public float getVoicePitch() {
        return 0.55f + getRandom().nextFloat() * 0.1f;
    }
}
