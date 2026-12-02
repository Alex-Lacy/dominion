package io.github.alexlacy.dominion;

import io.github.alexlacy.dominion.core.CellGrid;
import io.github.alexlacy.dominion.core.CellPos;
import io.github.alexlacy.dominion.core.ClaimMap;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;

/**
 * Server-side view of the claim map, and the one place that answers "may this actor do that here?". In a
 * Dominion world it is bound to the claims saved with the world (see claims.Claims); otherwise (game tests,
 * other worlds) it is an empty in-memory map with the configured cell size. Rules apply in the overworld only.
 */
public final class Territory {
    private static final ClaimMap UNBOUND = new ClaimMap();
    private static volatile ClaimMap claims = UNBOUND;
    private static volatile CellGrid boundGrid;

    private Territory() {}

    public static ClaimMap claims() {
        return claims;
    }

    public static void bind(ClaimMap map, CellGrid grid) {
        claims = map;
        boundGrid = grid;
    }

    public static void unbind() {
        claims = UNBOUND;
        boundGrid = null;
    }

    public static CellGrid grid() {
        CellGrid g = boundGrid;
        return g != null ? g : new CellGrid(DominionConfig.CELL_CHUNKS.getAsInt());
    }

    public static CellPos cellAt(BlockPos pos) {
        return grid().cellOfBlock(pos.getX(), pos.getZ());
    }

    public static Optional<UUID> ownerAt(BlockPos pos) {
        return claims.owner(cellAt(pos));
    }

    /** The bare ownership rule, without treaties, altars or the wilderness (the smoke test checks it against the full rules). */
    public static boolean canBuild(BlockPos pos, @Nullable Entity actor) {
        if (!DominionConfig.ENFORCE_PROTECTION.getAsBoolean()) {
            return true;
        }
        Optional<UUID> owner = ownerAt(pos);
        if (owner.isEmpty()) {
            return true;
        }
        return actor != null && owner.get().equals(actor.getUUID());
    }

    /** Whether claim and wilderness rules apply in this level: the overworld only (the Nether is open to all). */
    public static boolean rulesApply(net.minecraft.world.level.LevelAccessor level) {
        return DominionConfig.ENFORCE_PROTECTION.getAsBoolean()
                && level instanceof net.minecraft.world.level.Level l && l.dimension() == net.minecraft.world.level.Level.OVERWORLD;
    }

    /** Wilderness rules (no breaking natural blocks, placed blocks decay) apply in Dominion worlds only. */
    public static boolean wildernessRules(net.minecraft.world.level.LevelAccessor level) {
        return rulesApply(level) && DominionConfig.WILDERNESS_RULES.getAsBoolean()
                && io.github.alexlacy.dominion.claims.Claims.session() != null;
    }

    /** May the actor break the block at pos? Claims: owner only. Wilderness: only blocks players placed. */
    public static boolean canBreak(net.minecraft.world.level.LevelAccessor level, BlockPos pos, @Nullable Entity actor) {
        return bypass(actor) || canBreakAsSurvival(level, pos, actor);
    }

    /** canBreak without the creative-mode pass, to tell a creative player when they've skipped protection. */
    public static boolean canBreakAsSurvival(net.minecraft.world.level.LevelAccessor level, BlockPos pos, @Nullable Entity actor) {
        if (!rulesApply(level)) return true;
        // An altar is its founder's alone to lift, treaty or not (it's the deed to their founding cells).
        var here = level.getBlockState(pos);
        if (here.is(io.github.alexlacy.dominion.claims.ClaimEvents.FOUNDING_ALTAR.get()) || here.is(io.github.alexlacy.dominion.claims.ClaimEvents.OUTPOST_ALTAR.get())) {
            Optional<UUID> o = ownerAt(pos);
            return o.isEmpty() || (actor != null && o.get().equals(actor.getUUID()));
        }
        // Anyone may break a siege camp: that's the defence against it.
        if (here.is(io.github.alexlacy.dominion.claims.ClaimEvents.SIEGE_CAMP.get())) return true;
        // Under the wilderness, the shaft down to a stronghold's End portal room is open to everyone. Once
        // someone claims the land, the portal room is theirs to guard (or charge for).
        if (!isClaimed(pos) && level instanceof net.minecraft.server.level.ServerLevel shaftLevel
                && io.github.alexlacy.dominion.worldgen.StrongholdSites.mayDig(shaftLevel, pos)) return true;
        Optional<UUID> owner = ownerAt(pos);
        if (owner.isPresent()) {
            if (allowed(owner.get(), actor, io.github.alexlacy.dominion.core.Treaty.Tier.ALLIANCE)) return true;
            // A siege camp in the attacker's own land can't be walled in: its defenders may break anything in that cell.
            return actor instanceof net.minecraft.world.entity.player.Player && level instanceof net.minecraft.server.level.ServerLevel campLevel
                    && io.github.alexlacy.dominion.siege.Sieges.defenderMayBreak(campLevel, pos, owner.get(), actor.getUUID());
        }
        if (!wildernessRules(level) || !(level instanceof net.minecraft.server.level.ServerLevel sl)) return true;
        return io.github.alexlacy.dominion.claims.Wilderness.of(sl).isPlaced(pos);
    }

    /**
     * May blocks at pos be broken on behalf of this player, who needn't be online (for other mods: Dark Torch's
     * Abaddon carves only land its summoner could break)? Claimed land only: the owner's own, or land whose owner
     * has granted them an Alliance treaty. Altars stay their founder's alone. Never the wilderness. Where claim
     * rules don't apply (the Nether, protection off) the answer is yes, and the caller's own rules decide.
     */
    public static boolean mayBreakFor(net.minecraft.world.level.LevelAccessor level, BlockPos pos, @Nullable UUID actor) {
        if (!rulesApply(level)) return true;
        if (actor == null) return false;
        Optional<UUID> owner = ownerAt(pos);
        if (owner.isEmpty()) return false;
        if (owner.get().equals(actor)) return true;
        var here = level.getBlockState(pos);
        if (here.is(io.github.alexlacy.dominion.claims.ClaimEvents.FOUNDING_ALTAR.get()) || here.is(io.github.alexlacy.dominion.claims.ClaimEvents.OUTPOST_ALTAR.get())) return false;
        return io.github.alexlacy.dominion.claims.Treaties.tier(owner.get(), actor).atLeast(io.github.alexlacy.dominion.core.Treaty.Tier.ALLIANCE);
    }

    /** May the actor place a block at pos? Claims: owner only. Wilderness: yes (it will decay), but no containers. */
    public static boolean canPlace(net.minecraft.world.level.LevelAccessor level, BlockPos pos, @Nullable Entity actor) {
        if (!rulesApply(level) || bypass(actor)) return true;
        Optional<UUID> owner = ownerAt(pos);
        if (owner.isPresent()) return allowed(owner.get(), actor, io.github.alexlacy.dominion.core.Treaty.Tier.ALLIANCE);
        if (!wildernessRules(level)) return true;
        return !(level.getBlockEntity(pos) instanceof net.minecraft.world.Container);
    }

    /** May the actor open, press or use the block at pos (chests, doors, buttons, beds)? Owner only, in a claim. */
    public static boolean canUse(net.minecraft.world.level.LevelAccessor level, BlockPos pos, @Nullable Entity actor) {
        if (!rulesApply(level) || bypass(actor)) return true;
        if (!isClaimed(pos) && level instanceof net.minecraft.server.level.ServerLevel shaftLevel
                && io.github.alexlacy.dominion.worldgen.StrongholdSites.mayDig(shaftLevel, pos)) return true; // doors on the way to the End
        Optional<UUID> owner = ownerAt(pos);
        return owner.isEmpty() || allowed(owner.get(), actor, needed(level, pos));
    }

    /** The treaty tier a visitor needs to use the block at pos: wooden doors need Passage, controls and storage Trust. */
    public static io.github.alexlacy.dominion.core.Treaty.Tier needed(net.minecraft.world.level.LevelAccessor level, BlockPos pos) {
        var state = level.getBlockState(pos);
        // Meeting places: anyone may open a trading post or treaty table (their own rules guard them).
        // A siege camp too, even in the attacker's land: raiding its supplies is the defence against it.
        if (state.is(io.github.alexlacy.dominion.claims.ClaimEvents.TRADING_POST.get())
                || state.is(io.github.alexlacy.dominion.claims.ClaimEvents.TREATY_TABLE.get())
                || state.is(io.github.alexlacy.dominion.claims.ClaimEvents.SIEGE_CAMP.get())) return io.github.alexlacy.dominion.core.Treaty.Tier.NONE;
        if (state.is(net.minecraft.tags.BlockTags.WOODEN_DOORS) || state.is(net.minecraft.tags.BlockTags.WOODEN_TRAPDOORS)
                || state.is(net.minecraft.tags.BlockTags.FENCE_GATES)) return io.github.alexlacy.dominion.core.Treaty.Tier.PASSAGE;
        if (state.is(net.minecraft.tags.BlockTags.BUTTONS) || state.is(net.minecraft.world.level.block.Blocks.LEVER)) return io.github.alexlacy.dominion.core.Treaty.Tier.TRUST;
        if (level.getBlockEntity(pos) instanceof net.minecraft.world.Container) return io.github.alexlacy.dominion.core.Treaty.Tier.TRUST;
        if (level instanceof net.minecraft.world.level.Level l && state.getMenuProvider(l, pos) != null) return io.github.alexlacy.dominion.core.Treaty.Tier.TRUST;
        return io.github.alexlacy.dominion.core.Treaty.Tier.ALLIANCE;
    }

    /** The owner, or someone whose treaty with the owner reaches the needed tier. */
    public static boolean allowed(UUID owner, @Nullable Entity actor, io.github.alexlacy.dominion.core.Treaty.Tier needed) {
        if (actor == null) return false;
        if (owner.equals(actor.getUUID())) return true;
        return actor instanceof net.minecraft.world.entity.player.Player
                && io.github.alexlacy.dominion.claims.Treaties.tier(owner, actor.getUUID()).atLeast(needed);
    }

    /**
     * May attacker hurt this entity? In a claim: players there are safe from outsiders, but the owner may hurt
     * trespassers; animals, villagers, item frames and the like are the owner's, so outsiders can't hurt them.
     * Monsters can always be fought.
     */
    public static boolean canHurt(net.minecraft.world.level.LevelAccessor level, Entity victim, @Nullable Entity attacker) {
        if (!rulesApply(level) || !(attacker instanceof net.minecraft.world.entity.player.Player) || bypass(attacker)) return true;
        if (victim.getType().getCategory() == net.minecraft.world.entity.MobCategory.MONSTER) return true;
        Optional<UUID> owner = ownerAt(victim.blockPosition());
        if (owner.isEmpty()) return true;
        // A guest (anyone the owner has granted a treaty) isn't a trespasser: nobody may hurt them here, the owner included.
        if (victim instanceof net.minecraft.world.entity.player.Player && !owner.get().equals(victim.getUUID())
                && io.github.alexlacy.dominion.claims.Treaties.tier(owner.get(), victim.getUUID()) != io.github.alexlacy.dominion.core.Treaty.Tier.NONE) return false;
        if (owner.get().equals(attacker.getUUID())) return true;
        // An ally (Alliance treaty) may tend and cull the owner's animals, but not hurt players there.
        if (!(victim instanceof net.minecraft.world.entity.player.Player) && allowed(owner.get(), attacker, io.github.alexlacy.dominion.core.Treaty.Tier.ALLIANCE)) return true;
        // An outsider: may hurt only trespassing players (not the owner, not non-player things in the claim).
        return victim instanceof net.minecraft.world.entity.player.Player && !owner.get().equals(victim.getUUID());
    }

    /**
     * May the actor use, shear, milk, leash, ride or loot this entity (item frames, armor stands, animals, boats,
     * chest minecarts)? In someone else's land, no; players, monsters and traders (villagers keep trading with
     * anyone) are always fair game, and so are the actor's own tamed pets.
     */
    public static boolean canTouchEntity(net.minecraft.world.level.LevelAccessor level, Entity target, @Nullable Entity actor) {
        if (!rulesApply(level) || bypass(actor)) return true;
        if (target instanceof net.minecraft.world.entity.player.Player) return true;
        if (target.getType().getCategory() == net.minecraft.world.entity.MobCategory.MONSTER) return true;
        if (target instanceof net.minecraft.world.item.trading.Merchant) return true;
        if (target instanceof net.minecraft.world.entity.TamableAnimal t && actor instanceof net.minecraft.world.entity.LivingEntity le && t.isOwnedBy(le)) return true;
        Optional<UUID> owner = ownerAt(target.blockPosition());
        return owner.isEmpty() || allowed(owner.get(), actor, io.github.alexlacy.dominion.core.Treaty.Tier.ALLIANCE);
    }

    /** Would a tree growing at pos reach into someone else's land? Checks a few blocks around it. */
    public static boolean treeCrossesBorder(net.minecraft.world.level.LevelAccessor level, BlockPos pos) {
        if (!rulesApply(level)) return false;
        Optional<UUID> here = ownerAt(pos);
        for (int dx = -4; dx <= 4; dx += 2) {
            for (int dz = -4; dz <= 4; dz += 2) {
                Optional<UUID> o = ownerAt(pos.offset(dx, 0, dz));
                if (o.isPresent() && !o.equals(here)) return true;
            }
        }
        return false;
    }

    /** Creative-mode players (admins testing) aren't stopped by protection. */
    private static boolean bypass(@Nullable Entity actor) {
        return actor instanceof net.minecraft.world.entity.player.Player p && p.isCreative();
    }

    /**
     * Explosions break blocks only in the land of whoever set them off: a player's own TNT in their own land.
     * With no player behind it (a dispenser, redstone, fire), it counts as the land it was primed in (home), or
     * failing that the land it went off in, so it can break that land and nothing across the border: TNT flung
     * over a border by a cannon breaks nothing where it lands. Other players' land is never damaged, nor is the
     * wilderness while its rules are on, and a mob (a creeper) breaks nothing unless mobExplosionsBreakBlocks
     * lets it. Outside the overworld (the Nether and the End have no claims) explosions are vanilla's.
     *
     * @param home the owner of the land the exploding thing started in (empty for the wilderness), or null if unknown
     */
    public static boolean explosionMayBreak(net.minecraft.world.level.LevelAccessor level, BlockPos pos, @Nullable Entity cause,
                                            net.minecraft.world.phys.Vec3 center, @Nullable Optional<UUID> home) {
        if (!rulesApply(level)) {
            return true;
        }
        Optional<UUID> owner = ownerAt(pos);
        if (cause != null && mobBlast(cause)) {
            // A creeper or ghast breaks blocks like vanilla, in the wilderness or in claims, except in land whose
            // people it isn't after: one led onto someone else's land by a player can't blow it open.
            Entity target = cause instanceof net.minecraft.world.entity.Mob m ? m.getTarget() : null;
            if (!(target instanceof net.minecraft.world.entity.player.Player)) {
                // Not chasing anyone (or a ghast's fireball): the nearest player stands in for whoever it was after.
                target = cause.level().getNearestPlayer(center.x, center.y, center.z, 16, false);
            }
            return mobBlastMayBreak(pos, target instanceof net.minecraft.world.entity.player.Player p ? p.getUUID() : null);
        }
        // Unclaimed land: spared as wilderness in a Dominion world; in any other world the mod leaves explosions alone.
        if (owner.isEmpty()) return !wildernessRules(level);
        if (cause != null) return owner.get().equals(cause.getUUID());
        return owner.equals(home != null ? home : ownerAt(BlockPos.containing(center)));
    }

    /** May a creeper or ghast blast, after the player chasing (or null), break this block? Not in land that isn't theirs. */
    public static boolean mobBlastMayBreak(BlockPos pos, @Nullable UUID chasing) {
        Optional<UUID> owner = ownerAt(pos);
        return owner.isEmpty() || chasing == null || owner.get().equals(chasing);
    }

    /** Creepers and ghasts (and a ghast's fireball), whose explosions break blocks while mobExplosionsBreakBlocks is on. */
    public static boolean mobBlast(@Nullable Entity e) {
        if (e == null || !DominionConfig.MOB_EXPLOSIONS_BREAK_BLOCKS.getAsBoolean()) return false;
        // Any creeper, modded ones included (Dark Torch's dark and abyssal creepers subclass Creeper).
        if (e instanceof net.minecraft.world.entity.monster.Creeper) return true;
        var t = e.getType();
        return t == net.minecraft.world.entity.EntityTypes.GHAST
                || t == net.minecraft.world.entity.EntityTypes.FIREBALL;
    }

    public static boolean isClaimed(BlockPos pos) {
        return ownerAt(pos).isPresent();
    }

    public static boolean sameOwner(BlockPos a, BlockPos b) {
        return ownerAt(a).equals(ownerAt(b));
    }
}
