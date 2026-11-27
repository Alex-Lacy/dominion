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
    }

    static void onBreak(BreakBlockEvent event) {
        if (!Territory.canBuild(event.getPos(), event.getPlayer())) {
            event.setNotifyClient(true);
            event.setCanceled(true);
        }
    }

    static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (!Territory.canBuild(event.getPos(), event.getEntity())) {
            event.setCanceled(true);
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

    static void onEnderPearl(EntityTeleportEvent.EnderPearl event) {
        // Allowed by design: landing in foreign land makes the player a trespasser (PvP rules apply).
    }
}
