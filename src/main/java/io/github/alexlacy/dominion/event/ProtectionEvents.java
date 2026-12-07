package io.github.alexlacy.dominion.event;

import io.github.alexlacy.dominion.Territory;
import io.github.alexlacy.dominion.border.BorderRules;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityMobGriefingEvent;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.level.PistonEvent;
import net.neoforged.neoforge.event.level.block.BreakBlockEvent;

/**
 * Claim protection through NeoForge 26.3 events. Each listener is typed against the real event class,
 * so a green CI build confirms these hooks exist with these signatures.
 * Note: 1.21's BlockEvent.BreakEvent is BreakBlockEvent in 26.3.
 */
public final class ProtectionEvents {
    private ProtectionEvents() {}

    public static void register(IEventBus bus) {
        bus.addListener(ProtectionEvents::onBreak);
        bus.addListener(ProtectionEvents::onPlace);
        bus.addListener(ProtectionEvents::onExplosion);
        bus.addListener(ProtectionEvents::onPiston);
        bus.addListener(ProtectionEvents::onMobGriefing);
        bus.addListener(ProtectionEvents::onEnderPearl);
        bus.addListener(ProtectionEvents::onUseBlock);
        bus.addListener(ProtectionEvents::onAttack);
        bus.addListener(ProtectionEvents::onDamage);
        bus.addListener(ProtectionEvents::onTreeGrow);
        bus.addListener(ProtectionEvents::onFluidPlace);
        bus.addListener(ProtectionEvents::onUseItem);
        bus.addListener(ProtectionEvents::onInteractEntity);
        bus.addListener(ProtectionEvents::onTrample);
        bus.addListener(ProtectionEvents::onProjectileHit);
        bus.addListener(ProtectionEvents::onFallingLanded);
        bus.addListener(ProtectionEvents::onCartTick);
        bus.addListener(ProtectionEvents::onLaunch);
        bus.addListener(ProtectionEvents::onEffect);
        bus.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent e) -> CREATIVE_NOTE.remove(e.getEntity().getUUID()));
        bus.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> CREATIVE_NOTE.clear());
    }

    /** Game time each creative player last saw the "survival can't break this" reminder. */
    private static final java.util.Map<java.util.UUID, Long> CREATIVE_NOTE = new java.util.HashMap<>();

    static void onBreak(BreakBlockEvent event) {
        // An Unstuck Block: its placer and the land's owner may break it, anywhere; nobody else, anywhere.
        if (event.getLevel().getBlockState(event.getPos()).is(io.github.alexlacy.dominion.claims.ClaimEvents.UNSTUCK_BLOCK.get())) {
            if (!io.github.alexlacy.dominion.claims.Unstuck.mayBreak(event.getLevel(), event.getPos(), event.getPlayer())) {
                event.setNotifyClient(true);
                event.setCanceled(true);
                if (event.getPlayer() instanceof net.minecraft.server.level.ServerPlayer p) {
                    p.sendOverlayMessage(net.minecraft.network.chat.Component.literal("Only whoever placed this Unstuck Block, or the land's owner, can break it. It crumbles soon.").withStyle(net.minecraft.ChatFormatting.RED));
                }
            }
            return;
        }
        var be = event.getLevel().getBlockEntity(event.getPos());
        if ((be instanceof io.github.alexlacy.dominion.claims.TradingPostBlockEntity post && post.open())
                || (be instanceof io.github.alexlacy.dominion.claims.TreatyTableBlockEntity table && table.open())) {
            event.setNotifyClient(true);
            event.setCanceled(true);
            if (event.getPlayer() instanceof net.minecraft.server.level.ServerPlayer p) {
                p.sendOverlayMessage(net.minecraft.network.chat.Component.literal("Someone is using this. Wait until they close it.").withStyle(net.minecraft.ChatFormatting.RED));
            }
            return;
        }
        if (!Territory.canBreak(event.getLevel(), event.getPos(), event.getPlayer())) {
            event.setNotifyClient(true);
            event.setCanceled(true);
            if (event.getPlayer() instanceof net.minecraft.server.level.ServerPlayer p) {
                p.sendOverlayMessage(net.minecraft.network.chat.Component.literal(
                        Territory.isClaimed(event.getPos()) ? "This land is claimed." : "Wilderness: only blocks players placed can be broken. Claim land to mine it.").withStyle(net.minecraft.ChatFormatting.RED));
            }
        } else {
            if (event.getPlayer() instanceof net.minecraft.server.level.ServerPlayer p && p.isCreative()
                    && !Territory.canBreakAsSurvival(event.getLevel(), event.getPos(), p)) {
                // A reminder for whoever builds in creative, at most once every 10 seconds, so it doesn't read as an error.
                long now = p.level().getGameTime();
                Long last = CREATIVE_NOTE.get(p.getUUID());
                if (last == null || now - last >= 200) {
                    CREATIVE_NOTE.put(p.getUUID(), now);
                    p.sendOverlayMessage(net.minecraft.network.chat.Component.literal(
                            (Territory.isClaimed(event.getPos()) ? "Creative mode: you can break blocks here. Survival players can't (claimed land)."
                                    : "Creative mode: you can break blocks here. Survival players can't (wilderness).")).withStyle(net.minecraft.ChatFormatting.GRAY));
                }
            }
            if (event.getLevel() instanceof net.minecraft.server.level.ServerLevel sl && Territory.wildernessRules(sl)
                    && !Territory.isClaimed(event.getPos())) {
                var wild = io.github.alexlacy.dominion.claims.Wilderness.of(sl);
                if (!wild.isPlaced(event.getPos()) && event.getPlayer() instanceof net.minecraft.server.level.ServerPlayer p && !p.isCreative()
                        && io.github.alexlacy.dominion.worldgen.StrongholdSites.mayDig(sl, event.getPos())) {
                    p.sendOverlayMessage(net.minecraft.network.chat.Component.literal("Stronghold shaft: anyone may dig here, it's the way down to the End.").withStyle(net.minecraft.ChatFormatting.YELLOW));
                }
                wild.forget(event.getPos());
            }
        }
    }

    static void onPlace(BlockEvent.EntityPlaceEvent event) {
        // Unstuck Blocks have their own rules (checked as they're placed) and go into anyone's land; in the
        // wilderness they aren't player-placed blocks: they crumble on their own.
        if (event.getPlacedBlock().is(io.github.alexlacy.dominion.claims.ClaimEvents.UNSTUCK_BLOCK.get())) return;
        // A bed (or any block placed in several parts) can't put a part over the border into land its placer may not build in.
        if (event instanceof BlockEvent.EntityMultiPlaceEvent multi) {
            for (var part : multi.getReplacedBlockSnapshots()) {
                if (Territory.isClaimed(part.getPos()) && !Territory.canPlace(event.getLevel(), part.getPos(), event.getEntity())) {
                    event.setCanceled(true);
                    claimedNotice(event.getEntity());
                    return;
                }
            }
        }
        if (chestJoinsAcrossBorder(event.getLevel(), event.getPos(), event.getPlacedBlock())) {
            event.setCanceled(true);
            if (event.getEntity() instanceof net.minecraft.server.level.ServerPlayer p) {
                p.sendOverlayMessage(net.minecraft.network.chat.Component.literal("That chest would join one in someone else's land.").withStyle(net.minecraft.ChatFormatting.RED));
            }
            return;
        }
        // A claims table holds bought deeds in its tray: in the wilderness it would wear away with them inside.
        if (event.getPlacedBlock().is(io.github.alexlacy.dominion.claims.ClaimEvents.CLAIM_TABLE.get())
                && Territory.wildernessRules(event.getLevel()) && !Territory.isClaimed(event.getPos())
                && !(event.getEntity() instanceof net.minecraft.world.entity.player.Player pl && pl.isCreative())) {
            event.setCanceled(true);
            if (event.getEntity() instanceof net.minecraft.server.level.ServerPlayer p) {
                p.sendOverlayMessage(net.minecraft.network.chat.Component.literal("Set a claims table down in your own land.").withStyle(net.minecraft.ChatFormatting.RED));
            }
            return;
        }
        if (!Territory.canPlace(event.getLevel(), event.getPos(), event.getEntity())) {
            event.setCanceled(true);
            if (event.getEntity() instanceof net.minecraft.server.level.ServerPlayer p) {
                p.sendOverlayMessage(net.minecraft.network.chat.Component.literal(
                        Territory.isClaimed(event.getPos()) ? "This land is claimed." : "Containers can't be placed in the wilderness.").withStyle(net.minecraft.ChatFormatting.RED));
            }
        } else if (event.getLevel() instanceof net.minecraft.server.level.ServerLevel sl && Territory.wildernessRules(sl)
                && !Territory.isClaimed(event.getPos()) && !(event.getEntity() instanceof net.minecraft.world.entity.player.Player pl && pl.isCreative())
                && !event.getPlacedBlock().is(io.github.alexlacy.dominion.claims.ClaimEvents.SIEGE_CAMP.get())) { // a camp stands until broken
            io.github.alexlacy.dominion.claims.Wilderness.of(sl).placed(event.getPos(), sl.getGameTime());
        }
    }

    static void onExplosion(ExplosionEvent.Detonate event) {
        var level = event.getLevel();
        if (!Territory.rulesApply(level)) return; // the Nether and the End have no claims and no wilderness
        Entity cause = event.getExplosion().getIndirectSourceEntity();
        var center = event.getExplosion().center();
        // With no one behind it, TNT answers for the land it was primed in, wherever a cannon has thrown it since.
        java.util.Optional<java.util.UUID> home = cause == null ? homeOf(event.getExplosion().getDirectSourceEntity()) : null;
        event.getAffectedBlocks().removeIf(pos -> !Territory.explosionMayBreak(level, pos, cause, center, home));
        if (cause instanceof net.minecraft.world.entity.player.Player) {
            // A player's blast (a wind charge, their TNT) doesn't fling someone else's animals, frames or carts about.
            event.getAffectedEntities().removeIf(e -> !Territory.canTouchEntity(e.level(), e, cause));
        } else if (home != null) {
            // Nor does TNT that came over the border hurt who or what lives there (monsters aside).
            event.getAffectedEntities().removeIf(e -> e.getType().getCategory() != net.minecraft.world.entity.MobCategory.MONSTER
                    && foreignTo(home, e.blockPosition()));
        }
    }

    /** The tag on things that act with no one behind them: the owner of the land they started in ("" for the wilderness). */
    static final String HOME_TAG = "dominion_home";

    /** Notes whose land an ownerless thing starts in, once. */
    static void stampHome(Entity e) {
        var data = e.getPersistentData();
        if (!data.contains(HOME_TAG)) data.putString(HOME_TAG, Territory.ownerAt(e.blockPosition()).map(java.util.UUID::toString).orElse(""));
    }

    /** Whose land the entity started in: empty for the wilderness, null if it was never noted. */
    public static java.util.@org.jspecify.annotations.Nullable Optional<java.util.UUID> homeOf(@org.jspecify.annotations.Nullable Entity e) {
        if (e == null || !e.getPersistentData().contains(HOME_TAG)) return null;
        String id = e.getPersistentData().getStringOr(HOME_TAG, "");
        if (id.isEmpty()) return java.util.Optional.empty();
        try {
            return java.util.Optional.of(java.util.UUID.fromString(id));
        } catch (IllegalArgumentException damaged) {
            return null;
        }
    }

    /** Is pos in claimed land other than the land home names? */
    static boolean foreignTo(java.util.Optional<java.util.UUID> home, net.minecraft.core.BlockPos pos) {
        var owner = Territory.ownerAt(pos);
        return owner.isPresent() && !owner.equals(home);
    }

    /**
     * Primed TNT, and shots with no one behind them (a dispenser's arrows and fire charges), remember the land they
     * started in. A dispenser set back from the border could otherwise shoot fire or arrows over it, and redstone-lit
     * TNT thrown over it by a cannon would count as the land it landed in.
     */
    static void onLaunch(net.neoforged.neoforge.event.entity.EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || event.loadedFromDisk() || !Territory.rulesApply(event.getLevel())) return;
        Entity e = event.getEntity();
        if (e instanceof net.minecraft.world.entity.item.PrimedTnt
                || (e instanceof net.minecraft.world.entity.projectile.Projectile shot && shot.getOwner() == null)) {
            stampHome(e);
        }
    }

    /**
     * Pistons move nothing into, out of or within someone else's land: every block the piston would push
     * or pull, where it lands, and every block it would break must pass the border rule.
     */
    static void onPiston(PistonEvent.Pre event) {
        if (!(event.getLevel() instanceof net.minecraft.world.level.Level level) || !BorderRules.applies(level)) return;
        net.minecraft.core.BlockPos piston = event.getPos();
        if (!BorderRules.mayAffect(level, piston, event.getFaceOffsetPos())) {
            event.setCanceled(true);
            return;
        }
        var structure = event.getStructureHelper();
        if (structure == null || !structure.resolve()) return; // vanilla won't move anything either
        net.minecraft.core.Direction move = event.getPistonMoveType() == PistonEvent.PistonMoveType.EXTEND
                ? event.getDirection() : event.getDirection().getOpposite();
        for (net.minecraft.core.BlockPos p : structure.getToPush()) {
            if (!BorderRules.mayAffect(level, piston, p) || !BorderRules.mayAffect(level, piston, p.relative(move))) {
                event.setCanceled(true);
                return;
            }
        }
        for (net.minecraft.core.BlockPos p : structure.getToDestroy()) {
            if (!BorderRules.mayAffect(level, piston, p)) {
                event.setCanceled(true);
                return;
            }
        }
    }

    /** Lava lighting fires and fluids turning blocks into stone or obsidian stay on their own side. */
    static void onFluidPlace(BlockEvent.FluidPlaceBlockEvent event) {
        // NeoForge 26.3 ignores cancelling this event and uses getNewState, so put the old block back instead.
        if (!BorderRules.mayAffect(event.getLevel(), event.getLiquidPos(), event.getPos())) {
            event.setNewState(event.getOriginalState());
            return;
        }
        // Stone, cobblestone and obsidian made where fluids meet in the wilderness count as placed: they can be
        // mined, and they wear away like a player's build (poured lava and water do too).
        var made = event.getNewState();
        if (event.getLevel() instanceof net.minecraft.server.level.ServerLevel sl && !made.isAir() && made.getFluidState().isEmpty()
                && !(made.getBlock() instanceof net.minecraft.world.level.block.BaseFireBlock)
                && Territory.wildernessRules(sl) && !Territory.isClaimed(event.getPos())) {
            io.github.alexlacy.dominion.claims.Wilderness.of(sl).placed(event.getPos(), sl.getGameTime());
        }
    }

    /** A chest that would join a chest of a different owner into a double chest (whose halves then share contents). */
    public static boolean chestJoinsAcrossBorder(net.minecraft.world.level.LevelAccessor level, net.minecraft.core.BlockPos pos,
                                                 net.minecraft.world.level.block.state.BlockState state) {
        if (!BorderRules.applies(level) || !(state.getBlock() instanceof net.minecraft.world.level.block.ChestBlock)
                || !state.hasProperty(net.minecraft.world.level.block.ChestBlock.TYPE)
                || state.getValue(net.minecraft.world.level.block.ChestBlock.TYPE) == net.minecraft.world.level.block.state.properties.ChestType.SINGLE) {
            return false;
        }
        var other = pos.relative(net.minecraft.world.level.block.ChestBlock.getConnectedDirection(state));
        return !Territory.ownerAt(other).equals(Territory.ownerAt(pos));
    }

    /**
     * Buckets aim at a block rather than using it, so the right-click-block rule doesn't see them: filling
     * or emptying one is refused when the block aimed at, or the space in front of it, is someone else's land.
     */
    static void onUseItem(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickItem event) {
        if (!(event.getItemStack().getItem() instanceof net.minecraft.world.item.BucketItem bucket) || bucketMayReach(event.getEntity(), bucket)) return;
        event.setCanceled(true);
        event.setCancellationResult(net.minecraft.world.InteractionResult.FAIL);
        if (event.getEntity() instanceof net.minecraft.server.level.ServerPlayer p) {
            p.sendOverlayMessage(net.minecraft.network.chat.Component.literal("This land is claimed.").withStyle(net.minecraft.ChatFormatting.RED));
        }
    }

    public static boolean bucketMayReach(net.minecraft.world.entity.player.Player player, net.minecraft.world.item.BucketItem bucket) {
        var level = player.level();
        if (!BorderRules.applies(level)) return true;
        var hit = bucketTarget(player, bucket);
        if (hit.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK) return true;
        return Territory.canUse(level, hit.getBlockPos(), player) && Territory.canUse(level, hit.getBlockPos().relative(hit.getDirection()), player);
    }

    public static net.minecraft.world.phys.BlockHitResult bucketTarget(net.minecraft.world.entity.player.Player player, net.minecraft.world.item.BucketItem bucket) {
        var level = player.level();
        var eye = player.getEyePosition();
        var end = eye.add(player.getViewVector(1f).scale(player.blockInteractionRange()));
        return level.clip(new net.minecraft.world.level.ClipContext(eye, end, net.minecraft.world.level.ClipContext.Block.OUTLINE,
                bucket.getFluidContext(), player));
    }

    /**
     * In claimed land, monsters can't grief (endermen taking blocks, zombies breaking doors, withers), except that
     * creepers and ghasts may explode as in vanilla: the explosion rule then picks which blocks break. Animals and
     * villagers act as in vanilla (sheep eat grass, villagers farm).
     */
    static void onMobGriefing(EntityMobGriefingEvent event) {
        var e = event.getEntity();
        if (e == null || e.getType().getCategory() != net.minecraft.world.entity.MobCategory.MONSTER || Territory.mobBlast(e)) return;
        if (!Territory.rulesApply(e.level())) return; // the Nether and the End have no claims
        if (claimedNear(e.blockPosition(), GRIEF_REACH)) event.setCanGrief(false);
    }

    /**
     * How far a monster's griefing may reach (Dark Torch's Abaddon burns out a sphere of radius 6 around where
     * it's summoned): a monster this close to claimed land can't grief at all, so one in the wilderness by a
     * border can't break blocks inside the claim.
     */
    static final int GRIEF_REACH = 8;

    static boolean claimedNear(net.minecraft.core.BlockPos pos, int reach) {
        for (int dx = -reach; dx <= reach; dx += reach) {
            for (int dz = -reach; dz <= reach; dz += reach) {
                if (Territory.isClaimed(pos.offset(dx, 0, dz))) return true;
            }
        }
        return false;
    }

    /** Chests, doors, buttons, beds and the like in someone else's land. */
    static void onUseBlock(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock event) {
        var held = event.getItemStack().getItem();
        // Unstuck Blocks may be set against anything in someone's land (the block's own rules decide), but the
        // block clicked isn't used: holding them opens no door or chest that the land's rules would keep shut.
        if (held == io.github.alexlacy.dominion.claims.ClaimEvents.UNSTUCK_ITEM.get()
                && !Territory.canUse(event.getLevel(), event.getPos(), event.getEntity())) {
            event.setUseBlock(net.neoforged.neoforge.common.util.TriState.FALSE);
            return;
        }
        // Flint and steel and fire charges light the space in front of the block clicked.
        boolean lights = held instanceof net.minecraft.world.item.FlintAndSteelItem || held instanceof net.minecraft.world.item.FireChargeItem;
        if (!Territory.canUse(event.getLevel(), event.getPos(), event.getEntity())
                || (lights && event.getFace() != null && !Territory.canUse(event.getLevel(), event.getPos().relative(event.getFace()), event.getEntity()))) {
            event.setCanceled(true);
            event.setCancellationResult(net.minecraft.world.InteractionResult.FAIL);
            if (event.getEntity() instanceof net.minecraft.server.level.ServerPlayer p) {
                p.sendOverlayMessage(net.minecraft.network.chat.Component.literal("This land is claimed.").withStyle(net.minecraft.ChatFormatting.RED));
            }
        }
    }

    /** Hitting someone's animals, villagers or item frames in their land. */
    static void onAttack(net.neoforged.neoforge.event.entity.player.AttackEntityEvent event) {
        if (!Territory.canHurt(event.getEntity().level(), event.getTarget(), event.getEntity())) {
            event.setCanceled(true);
        }
    }

    /** Arrows, tridents and other indirect damage follow the same rules as hitting. */
    static void onDamage(net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent event) {
        Entity attacker = event.getSource().getEntity();
        // A tamed wolf (or any pet) attacks for its owner, so it follows its owner's rules.
        if (attacker instanceof net.minecraft.world.entity.OwnableEntity pet && pet.getRootOwner() instanceof net.minecraft.world.entity.player.Player master) {
            attacker = master;
        }
        if (attacker != null && !Territory.canHurt(event.getEntity().level(), event.getEntity(), attacker)) {
            event.setCanceled(true);
        }
    }

    /**
     * Splash and lingering potions, tipped arrows and the like: a harmful effect from a player (or their shot,
     * cloud or pet) lands only where that player could hurt the target, so poison and slowness can't be thrown
     * at someone standing in their own land. Helpful effects always land.
     */
    static void onEffect(net.neoforged.neoforge.event.entity.living.MobEffectEvent.Applicable event) {
        if (event.getEffectInstance().getEffect().value().getCategory() != net.minecraft.world.effect.MobEffectCategory.HARMFUL) return;
        Entity from = event.getEffectSource();
        if (from instanceof net.minecraft.world.entity.projectile.Projectile shot) from = shot.getOwner();
        else if (from instanceof net.minecraft.world.entity.AreaEffectCloud cloud) from = cloud.getOwner();
        if (from instanceof net.minecraft.world.entity.OwnableEntity pet && pet.getRootOwner() instanceof net.minecraft.world.entity.player.Player master) from = master;
        if (from != null && from != event.getEntity() && !Territory.canHurt(event.getEntity().level(), event.getEntity(), from)) {
            event.setResult(net.neoforged.neoforge.event.entity.living.MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
        }
    }

    /** Shearing, milking, leashing, riding, item frames, armor stands and chest minecarts in someone else's land (26.3 folds the at-a-point interact into this event). */
    static void onInteractEntity(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract event) {
        if (!Territory.canTouchEntity(event.getLevel(), event.getTarget(), event.getEntity())) {
            event.setCanceled(true);
            event.setCancellationResult(net.minecraft.world.InteractionResult.FAIL);
            claimedNotice(event.getEntity());
        }
    }

    /** Outsiders can't trample a farm's soil. */
    static void onTrample(BlockEvent.FarmlandTrampleEvent event) {
        // On foot or in the saddle: a ridden horse tramples for its rider.
        Entity who = event.getEntity() instanceof net.minecraft.world.entity.player.Player ? event.getEntity() : event.getEntity().getControllingPassenger();
        if (who instanceof net.minecraft.world.entity.player.Player p && !Territory.canBreak(event.getLevel(), event.getPos(), p)) {
            event.setCanceled(true);
        }
    }

    /**
     * An outsider's arrows, snowballs and the like don't press buttons, hit targets, ring bells, light candles
     * and campfires, set off TNT, or break pots, dripstone and chorus in someone's land, and don't knock item frames,
     * paintings, boats or minecarts about there; their fishing hooks don't catch the animals there. (Hurting things there is handled in onDamage.)
     */
    static void onProjectileHit(net.neoforged.neoforge.event.entity.ProjectileImpactEvent event) {
        var projectile = event.getProjectile();
        Entity shooter = projectile.getOwner();
        var level = projectile.level();
        var hit = event.getRayTraceResult();
        if (shooter == null) {
            // No one behind it (a dispenser's arrow or fire charge): it does nothing in a claim other than the one it
            // was fired in. Where it started wasn't noted (an old save), it's taken as the owner's own.
            var home = homeOf(projectile);
            if (home == null || !Territory.rulesApply(level) || hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS) return;
            var at = hit instanceof net.minecraft.world.phys.EntityHitResult eh ? eh.getEntity().blockPosition() : net.minecraft.core.BlockPos.containing(hit.getLocation());
            if (foreignTo(home, at) || (hit instanceof net.minecraft.world.phys.BlockHitResult bh && foreignTo(home, bh.getBlockPos()))) {
                projectile.discard();
                event.setCanceled(true);
            }
            return;
        }
        if (hit instanceof net.minecraft.world.phys.BlockHitResult bh && hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
            var block = level.getBlockState(bh.getBlockPos()).getBlock();
            boolean reacts = block instanceof net.minecraft.world.level.block.ButtonBlock
                    || block instanceof net.minecraft.world.level.block.TargetBlock
                    || block instanceof net.minecraft.world.level.block.BellBlock
                    || block instanceof net.minecraft.world.level.block.DecoratedPotBlock
                    || block instanceof net.minecraft.world.level.block.PointedDripstoneBlock
                    || block instanceof net.minecraft.world.level.block.ChorusFlowerBlock
                    || block instanceof net.minecraft.world.level.block.CampfireBlock
                    || block instanceof net.minecraft.world.level.block.TntBlock
                    || block instanceof net.minecraft.world.level.block.AbstractCandleBlock;
            if (reacts && !Territory.canUse(level, bh.getBlockPos(), shooter)) {
                projectile.discard();
                event.setCanceled(true);
            }
        } else if (hit instanceof net.minecraft.world.phys.EntityHitResult eh
                // A fishing hook that catches an animal could reel it over the border, so it counts as touching it.
                && (!(eh.getEntity() instanceof net.minecraft.world.entity.LivingEntity) || projectile instanceof net.minecraft.world.entity.projectile.FishingHook)
                && !Territory.canTouchEntity(level, eh.getEntity(), shooter)) {
            projectile.discard();
            event.setCanceled(true);
        }
    }

    private static void claimedNotice(@org.jspecify.annotations.Nullable Entity who) {
        if (who instanceof net.minecraft.server.level.ServerPlayer p) {
            p.sendOverlayMessage(net.minecraft.network.chat.Component.literal("This land is claimed.").withStyle(net.minecraft.ChatFormatting.RED));
        }
    }

    /** Trees don't grow into a neighbour's land (replaces the planned code patch). */
    static void onTreeGrow(net.neoforged.neoforge.event.level.BlockGrowFeatureEvent event) {
        if (Territory.treeCrossesBorder(event.getLevel(), event.getPos())) {
            event.setCanceled(true);
        }
    }

    static void onEnderPearl(EntityTeleportEvent.EnderPearl event) {
        // Allowed by design: landing in foreign land makes the player a trespasser (PvP rules apply).
    }

    /**
     * Sand, gravel, anvils and the like that fall into a claim they didn't start in break into items instead of
     * landing (the block is placed just before the falling entity leaves, so it's taken back here).
     */
    static void onFallingLanded(net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent event) {
        if (!(event.getEntity() instanceof net.minecraft.world.entity.item.FallingBlockEntity fall)
                || !(event.getLevel() instanceof net.minecraft.server.level.ServerLevel level) || !Territory.rulesApply(level)) return;
        if (fall.getRemovalReason() != Entity.RemovalReason.DISCARDED) return; // landing discards it; unloading doesn't count
        net.minecraft.core.BlockPos at = fall.blockPosition();
        if (!Territory.isClaimed(at) || Territory.sameOwner(fall.getStartPos(), at)) return;
        if (!level.getBlockState(at).is(fall.getBlockState().getBlock())) return;
        level.removeBlock(at, false);
        net.minecraft.world.level.block.Block.dropResources(fall.getBlockState(), level, at);
    }

    /** TNT and hopper minecarts can't roll into a claim other than the one they were set down in. */
    static void onCartTick(net.neoforged.neoforge.event.tick.EntityTickEvent.Post event) {
        Entity e = event.getEntity();
        if (e.level().isClientSide() || (e.getType() != net.minecraft.world.entity.EntityTypes.TNT_MINECART
                && e.getType() != net.minecraft.world.entity.EntityTypes.HOPPER_MINECART)) return;
        if (!Territory.rulesApply(e.level())) return;
        var data = e.getPersistentData();
        String here = Territory.ownerAt(e.blockPosition()).map(java.util.UUID::toString).orElse("");
        if (!data.contains(HOME_TAG)) {
            data.putString(HOME_TAG, here);
            return;
        }
        String home = data.getStringOr(HOME_TAG, "");
        if (here.isEmpty() || here.equals(home)) return;
        // Over the border: back to where it was last tick, stopped.
        e.setPos(e.xo, e.yo, e.zo);
        e.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
    }
}
