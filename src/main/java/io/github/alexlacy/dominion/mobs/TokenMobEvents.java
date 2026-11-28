package io.github.alexlacy.dominion.mobs;

import io.github.alexlacy.dominion.DominionConfig;
import io.github.alexlacy.dominion.core.TokenMobs;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.FinalizeSpawnEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingExperienceDropEvent;
import org.jspecify.annotations.Nullable;

/** Spawning (a rare swap for a natural spawn of the base mob in the token's biome), lasting effects, hit effects, xp. */
public final class TokenMobEvents {
    private TokenMobEvents() {}

    private static Map<EntityType<?>, TokenMobs.Token> byType;

    public static void register(IEventBus gameBus) {
        gameBus.addListener(TokenMobEvents::onFinalizeSpawn);
        gameBus.addListener(TokenMobEvents::onJoin);
        gameBus.addListener(TokenMobEvents::onHurt);
        gameBus.addListener(TokenMobEvents::onIncoming);
        gameBus.addListener(TokenMobEvents::onXp);
    }

    /** The token row for an entity type, or null if it isn't a token. */
    public static TokenMobs.@Nullable Token token(EntityType<?> type) {
        if (byType == null) {
            Map<EntityType<?>, TokenMobs.Token> m = new HashMap<>();
            for (TokenMobs.Token t : TokenMobRegistry.TABLE.tokens()) m.put(TokenMobRegistry.TYPES.get(t.id()).get(), t);
            byType = m;
        }
        return byType.get(type);
    }

    /** The token for a natural spawn of this type at pos, if this biome has one for it (before the chance roll). */
    public static TokenMobs.@Nullable Token tokenFor(ServerLevel level, BlockPos pos, EntityType<?> spawning) {
        Optional<String> biome = level.getBiome(pos).unwrapKey().map(k -> k.identifier().toString());
        if (biome.isEmpty()) return null;
        TokenMobs.Token t = TokenMobRegistry.TABLE.byBiome().get(biome.get());
        return t != null && TokenMobRegistry.baseType(t.from()) == spawning ? t : null;
    }

    /** Swaps a mob for its token: same place and facing. Returns the token, or null if it couldn't be made. */
    public static @Nullable Mob swap(ServerLevel level, Mob mob, TokenMobs.Token t) {
        Entity e = TokenMobRegistry.TYPES.get(t.id()).get().create(level, EntitySpawnReason.NATURAL);
        if (!(e instanceof Mob token)) return null;
        token.snapTo(mob.getX(), mob.getY(), mob.getZ(), mob.getYRot(), mob.getXRot());
        token.finalizeSpawn(level, level.getCurrentDifficultyAt(mob.blockPosition()), EntitySpawnReason.NATURAL, null);
        level.addFreshEntity(token);
        return token;
    }

    private static String parsedOverrides = null;
    private static Map<String, Double> overrides = Map.of();

    /** The chance a natural spawn becomes this token: its override in tokenMobChanceOverrides, else tokenMobChance. */
    public static double chance(TokenMobs.Token t) {
        String raw = DominionConfig.TOKEN_MOB_CHANCE_OVERRIDES.get();
        if (!raw.equals(parsedOverrides)) {
            Map<String, Double> m = new HashMap<>();
            for (String part : raw.split(";")) {
                String[] kv = part.strip().split("=", 2);
                if (kv.length != 2) continue;
                try {
                    m.put(kv[0].strip().replace("dominion:", ""), Math.max(0, Math.min(1, Double.parseDouble(kv[1].strip()))));
                } catch (NumberFormatException e) {
                    io.github.alexlacy.dominion.Dominion.LOGGER.warn("tokenMobChanceOverrides: bad chance in '{}'", part.strip());
                }
            }
            overrides = Map.copyOf(m);
            parsedOverrides = raw;
        }
        Double o = overrides.get(t.id());
        return o != null ? o : DominionConfig.TOKEN_MOB_CHANCE.getAsDouble();
    }

    static void onFinalizeSpawn(FinalizeSpawnEvent event) {
        if (!DominionConfig.TOKEN_MOBS.getAsBoolean() || event.getSpawnType() != EntitySpawnReason.NATURAL) return;
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        Mob mob = event.getEntity();
        if (token(mob.getType()) != null) return;
        TokenMobs.Token t = tokenFor(level, mob.blockPosition(), mob.getType());
        if (t == null || level.getRandom().nextDouble() >= chance(t)) return;
        event.setSpawnCancelled(true);
        swap(level, mob, t);
    }

    static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof LivingEntity living)) return;
        TokenMobs.Token t = token(living.getType());
        if (t == null || t.spawn() == null) return;
        Holder<MobEffect> effect = effect(t.spawn().id());
        if (effect != null && !living.hasEffect(effect)) {
            living.addEffect(new MobEffectInstance(effect, MobEffectInstance.INFINITE_DURATION, t.spawn().amplifier(), false, false));
        }
    }

    static void onHurt(LivingDamageEvent.Post event) {
        Entity attacker = event.getSource().getEntity();
        if (attacker == null) return;
        TokenMobs.Token t = token(attacker.getType());
        if (t == null || t.hit() == null) return;
        Holder<MobEffect> effect = effect(t.hit().id());
        if (effect != null) event.getEntity().addEffect(new MobEffectInstance(effect, t.hit().seconds() * 20, t.hit().amplifier()), attacker);
    }

    /**
     * Damage a token deals, times tokenMobStrength; arrows and other shots also get its damage multiplier
     * (the attack-damage attribute only covers melee).
     */
    static void onIncoming(net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent event) {
        Entity attacker = event.getSource().getEntity();
        if (attacker == null) return;
        TokenMobs.Token t = token(attacker.getType());
        if (t == null) return;
        double m = DominionConfig.TOKEN_MOB_STRENGTH.getAsDouble();
        if (event.getSource().getDirectEntity() != attacker) m *= t.damage();
        event.setAmount((float) (event.getAmount() * m));
    }

    static void onXp(LivingExperienceDropEvent event) {
        if (token(event.getEntity().getType()) != null && event.getAttackingPlayer() instanceof Player) {
            event.setDroppedExperience(event.getDroppedExperience() * 3);
        }
    }

    static @Nullable Holder<MobEffect> effect(String id) {
        return BuiltInRegistries.MOB_EFFECT.get(Identifier.parse(id)).map(h -> (Holder<MobEffect>) h).orElse(null);
    }
}
