package io.github.alexlacy.dominion.mobs;

import io.github.alexlacy.dominion.core.TokenMobs;
import io.github.alexlacy.dominion.planner.ContinentPlan;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * CI checks for token mobs in a real server: each type exists, is its base mob's class with the table's
 * stats, keeps its lasting effect, passes its hit effect on, has a loot table, and replaces a natural
 * spawn of its base in its biome (at a forced roll).
 */
public final class TokenMobSmoke {
    private TokenMobSmoke() {}

    public static boolean run(ServerLevel level, ContinentPlan plan, StringBuilder out) {
        List<String> bad = new ArrayList<>();
        int swapped = 0, biomesFound = 0;
        BlockPos rig = new BlockPos(0, level.getMaxY() - 20, 0);
        for (TokenMobs.Token t : TokenMobRegistry.TABLE.naturalTokens()) {
            EntityType<?> type = TokenMobRegistry.TYPES.get(t.id()).get();
            EntityType<?> base = TokenMobRegistry.baseType(t.base());
            var e = type.create(level, EntitySpawnReason.COMMAND);
            var b = base.create(level, EntitySpawnReason.COMMAND);
            if (!(e instanceof Mob mob) || !(b instanceof LivingEntity baseMob)) {
                bad.add(t.id() + " can't be created");
                continue;
            }
            if (mob.getClass() != baseMob.getClass()) bad.add(t.id() + " is a " + mob.getClass().getSimpleName() + ", not a " + baseMob.getClass().getSimpleName());
            double hp = mob.getAttributeValue(Attributes.MAX_HEALTH), baseHp = baseMob.getAttributeValue(Attributes.MAX_HEALTH);
            if (Math.abs(hp - baseHp * t.hp()) > 0.01) bad.add(t.id() + " health " + hp + " (want " + baseHp * t.hp() + ")");
            if (mob.getAttributeValue(Attributes.ARMOR) < baseMob.getAttributeValue(Attributes.ARMOR) + t.armor() - 0.01) bad.add(t.id() + " armor");
            var loot = type.getDefaultLootTable();
            if (loot.isEmpty() || level.getServer().reloadableRegistries().getLootTable(loot.get()) == net.minecraft.world.level.storage.loot.LootTable.EMPTY) {
                bad.add(t.id() + " has no loot table");
            }
            mob.snapTo(rig.getX() + 0.5, rig.getY(), rig.getZ() + 0.5, 0, 0);
            mob.setNoAi(true);
            level.addFreshEntity(mob);
            if (t.spawn() != null) {
                var effect = TokenMobEvents.effect(t.spawn().id());
                if (effect == null || !mob.hasEffect(effect)) bad.add(t.id() + " lacks its lasting " + t.spawn().id());
            }
            if (t.hit() != null) {
                var cow = net.minecraft.world.entity.EntityTypes.COW.create(level, EntitySpawnReason.COMMAND);
                cow.snapTo(rig.getX() + 2.5, rig.getY(), rig.getZ() + 0.5, 0, 0);
                level.addFreshEntity(cow);
                cow.hurtServer(level, level.damageSources().mobAttack(mob), 1f);
                var effect = TokenMobEvents.effect(t.hit().id());
                if (effect == null || !cow.hasEffect(effect)) bad.add(t.id() + " didn't pass on " + t.hit().id());
                cow.discard();
            }
            mob.discard();
            // A natural spawn of the base mob in the token's biome turns into the token.
            BlockPos where = findBiome(level, plan, t.biome());
            if (where == null) continue;
            biomesFound++;
            // Usually the token's own base; a Peak Stray stands in for skeletons.
            EntityType<?> from = TokenMobRegistry.baseType(t.from());
            if (TokenMobEvents.tokenFor(level, where, from) != t) {
                bad.add(t.id() + " not chosen for a " + t.from() + " in " + t.biome());
                continue;
            }
            Mob natural = (Mob) from.create(level, EntitySpawnReason.NATURAL);
            natural.snapTo(where.getX() + 0.5, where.getY(), where.getZ() + 0.5, 0, 0);
            Mob token = TokenMobEvents.swap(level, natural, t);
            if (token != null && token.getType() == type) swapped++;
            else bad.add(t.id() + " swap failed");
            if (token != null) token.discard();
        }
        // A token with split= crumbles into its split token, a baby, when it dies.
        String split = "none";
        for (TokenMobs.Token t : TokenMobRegistry.TABLE.tokens()) {
            if (t.split() == null) continue;
            var e = TokenMobRegistry.TYPES.get(t.id()).get().create(level, EntitySpawnReason.COMMAND);
            if (!(e instanceof Mob parent)) continue;
            parent.snapTo(rig.getX() + 0.5, rig.getY(), rig.getZ() + 0.5, 0, 0);
            parent.setNoAi(true);
            level.addFreshEntity(parent);
            parent.hurtServer(level, level.damageSources().genericKill(), Float.MAX_VALUE);
            var childType = TokenMobRegistry.TYPES.get(t.split()).get();
            var kids = level.getEntities(childType, new net.minecraft.world.phys.AABB(rig).inflate(3), x -> true);
            boolean babyOk = kids.size() == 1 && kids.get(0) instanceof Mob kid && kid.isBaby();
            split = t.id() + " -> " + kids.size() + " " + t.split() + (babyOk ? " (baby)" : "");
            if (!babyOk) bad.add(t.id() + " didn't split into one baby " + t.split());
            kids.forEach(net.minecraft.world.entity.Entity::discard);
            parent.discard();
        }
        // aftershock=: a token creeper's blast schedules a smaller one.
        String shock = "none";
        for (TokenMobs.Token t : TokenMobRegistry.TABLE.tokens()) {
            if (t.aftershock() <= 0) continue;
            var c = TokenMobRegistry.TYPES.get(t.id()).get().create(level, EntitySpawnReason.COMMAND);
            if (c == null) continue;
            c.snapTo(rig.getX() + 0.5, rig.getY(), rig.getZ() + 0.5, 0, 0);
            int before = TokenMobEvents.pendingAftershocks();
            level.explode(c, net.minecraft.world.level.Explosion.getDefaultDamageSource(level, c), null, c.getX(), c.getY(), c.getZ(), 1f, false,
                    net.minecraft.world.level.Level.ExplosionInteraction.NONE);
            boolean queued = TokenMobEvents.pendingAftershocks() == before + 1;
            shock = t.id() + (queued ? " queued an aftershock" : " queued nothing");
            if (!queued) bad.add(t.id() + " queued no aftershock");
        }
        out.append("token mobs: aftershock ").append(shock).append('\n');
        out.append("token mobs: split ").append(split).append('\n');
        out.append(String.format("token mobs: %d types, %d biomes found in this world, %d natural spawns swapped; problems: %s%n",
                TokenMobRegistry.TABLE.tokens().size(), biomesFound, swapped, bad.isEmpty() ? "none" : bad));
        return bad.isEmpty() && TokenMobRegistry.TABLE.tokens().size() >= 40 && swapped > 0;
    }

    /** A surface spot in that biome: its region centre, if the plan has the biome (ocean biomes: any ocean sample). */
    private static BlockPos findBiome(ServerLevel level, ContinentPlan plan, String biome) {
        for (var r : plan.regions()) {
            if (r.biome().equals(biome)) {
                BlockPos p = new BlockPos((int) r.x(), 0, (int) r.z());
                BlockPos top = p.atY(level.getHeight(Heightmap.Types.MOTION_BLOCKING, p.getX(), p.getZ()));
                if (level.getBiome(top).is(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BIOME,
                        net.minecraft.resources.Identifier.parse(biome)))) return top;
            }
        }
        return null;
    }
}
