package io.github.alexlacy.dominion.event;

import io.github.alexlacy.dominion.Territory;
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
    }

    static void onBreak(BreakBlockEvent event) {
        if (!Territory.canBreak(event.getLevel(), event.getPos(), event.getPlayer())) {
            event.setNotifyClient(true);
            event.setCanceled(true);
            if (event.getPlayer() instanceof net.minecraft.server.level.ServerPlayer p) {
                p.sendOverlayMessage(net.minecraft.network.chat.Component.literal(
                        Territory.isClaimed(event.getPos()) ? "This land is claimed." : "Wilderness: only blocks players placed can be broken. Claim land to mine it."));
            }
        } else if (event.getLevel() instanceof net.minecraft.server.level.ServerLevel sl && Territory.wildernessRules(sl)
                && !Territory.isClaimed(event.getPos())) {
            io.github.alexlacy.dominion.claims.Wilderness.of(sl).forget(event.getPos());
        }
    }

    static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (!Territory.canPlace(event.getLevel(), event.getPos(), event.getEntity())) {
            event.setCanceled(true);
            if (event.getEntity() instanceof net.minecraft.server.level.ServerPlayer p) {
                p.sendOverlayMessage(net.minecraft.network.chat.Component.literal(
                        Territory.isClaimed(event.getPos()) ? "This land is claimed." : "Containers can't be placed in the wilderness."));
            }
        } else if (event.getLevel() instanceof net.minecraft.server.level.ServerLevel sl && Territory.wildernessRules(sl)
                && !Territory.isClaimed(event.getPos()) && !(event.getEntity() instanceof net.minecraft.world.entity.player.Player pl && pl.isCreative())) {
            io.github.alexlacy.dominion.claims.Wilderness.of(sl).placed(event.getPos(), sl.getGameTime());
        }
    }

    static void onExplosion(ExplosionEvent.Detonate event) {
        Entity cause = event.getExplosion().getIndirectSourceEntity();
        event.getAffectedBlocks().removeIf(pos -> !Territory.explosionMayBreak(pos, cause));
    }

    static void onPiston(PistonEvent.Pre event) {
        // TODO(M4): also check every block in event.getStructureHelper() so slime machines stop at borders.
        if (!Territory.sameOwner(event.getPos(), event.getFaceOffsetPos())) {
            event.setCanceled(true);
        }
    }

    static void onMobGriefing(EntityMobGriefingEvent event) {
        if (Territory.isClaimed(event.getEntity().blockPosition())) {
            event.setCanGrief(false);
        }
    }

    /** Chests, doors, buttons, beds and the like in someone else's land. */
    static void onUseBlock(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock event) {
        if (!Territory.canUse(event.getLevel(), event.getPos(), event.getEntity())) {
            event.setCanceled(true);
            event.setCancellationResult(net.minecraft.world.InteractionResult.FAIL);
            if (event.getEntity() instanceof net.minecraft.server.level.ServerPlayer p) {
                p.sendOverlayMessage(net.minecraft.network.chat.Component.literal("This land is claimed."));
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
        if (attacker != null && !Territory.canHurt(event.getEntity().level(), event.getEntity(), attacker)) {
            event.setCanceled(true);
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
}
