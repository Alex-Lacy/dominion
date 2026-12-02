package io.github.alexlacy.dominion.event;

import io.github.alexlacy.dominion.scarcity.GrowthRules;
import net.minecraft.core.BlockPos;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.BabyEntitySpawnEvent;
import net.neoforged.neoforge.event.entity.player.BonemealEvent;
import net.neoforged.neoforge.event.level.BlockGrowFeatureEvent;
import net.neoforged.neoforge.event.level.block.CropGrowEvent;

/**
 * Growth and breeding lock from the scarcity preset (see {@link GrowthRules}). Players who plant something
 * outside its home, or try to breed an animal there, are told where it does grow.
 *
 * Coverage found in NeoForge 26.3 source:
 * - CropGrowEvent.Pre: crops, stems, sweet berries, cactus, sugar cane, bamboo, cocoa, chorus, nether wart,
 *   and growing-plant heads (kelp, vines, cave vines).
 * - BlockGrowFeatureEvent: saplings via TreeGrower (incl. azalea, mangrove), mushrooms, nether fungi.
 * - BonemealEvent: bone meal by hand and by dispenser.
 * - BabyEntitySpawnEvent: Animal breeding and foxes. Turtles and sniffers lay eggs instead, so their
 *   babies are caught on EntityJoinLevelEvent. Frogs lay frogspawn that hatches tadpoles, which aren't
 *   Animals: a tadpole only grows into a frog in a frog home (LivingConversionEvent.Pre), so a bucket of
 *   tadpoles carried off still grows up once brought home.
 */
public final class GrowthLockEvents {
    private GrowthLockEvents() {}

    public static void register(IEventBus bus) {
        bus.addListener(GrowthLockEvents::onCropGrow);
        bus.addListener(GrowthLockEvents::onTreeGrow);
        bus.addListener(GrowthLockEvents::onBonemeal);
        bus.addListener(GrowthLockEvents::onBreed);
        bus.addListener(GrowthLockEvents::onEntityJoin);
        bus.addListener(GrowthLockEvents::onConvert);
        bus.addListener(GrowthLockEvents::onPlant);
        bus.addListener(GrowthLockEvents::onWildSpawn);
    }

    /**
     * Wild animals respawn only where they breed. The herds a chunk is made with stay (chunk generation is a
     * different spawn reason), as do spawn eggs, spawners and breeding; only the slow natural respawn is stopped.
     */
    static void onWildSpawn(net.neoforged.neoforge.event.entity.living.FinalizeSpawnEvent event) {
        if (event.getSpawnType() != net.minecraft.world.entity.EntitySpawnReason.NATURAL
                || !io.github.alexlacy.dominion.DominionConfig.WILD_ANIMALS_AT_HOME_ONLY.getAsBoolean()) {
            return;
        }
        if (GrowthRules.respawnsOnlyAtHome(event.getEntity())
                && !GrowthRules.mayBreed(event.getLevel(), event.getEntity().blockPosition(), event.getEntity().getType())) {
            event.setSpawnCancelled(true);
        }
    }

    /** A hint when a player plants something that won't grow here. */
    static void onPlant(net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent event) {
        if (!(event.getEntity() instanceof net.minecraft.server.level.ServerPlayer p)) return;
        var state = event.getPlacedBlock();
        var homes = GrowthRules.growHomes(state);
        if (homes != null && !GrowthRules.mayGrow(event.getLevel(), event.getPos(), state)) {
            p.sendOverlayMessage(net.minecraft.network.chat.Component.literal(
                    state.getBlock().getName().getString() + " won't grow here. It grows in: " + GrowthRules.describe(homes) + ".").withStyle(net.minecraft.ChatFormatting.RED));
        }
    }

    static void onCropGrow(CropGrowEvent.Pre event) {
        if (!GrowthRules.mayGrow(event.getLevel(), event.getPos(), event.getState())) {
            event.setResult(CropGrowEvent.Pre.Result.DO_NOT_GROW);
        }
    }

    static void onTreeGrow(BlockGrowFeatureEvent event) {
        // Trees that would grow into a neighbour's land are stopped in ProtectionEvents.onTreeGrow.
        if (!GrowthRules.mayGrowFeature(event.getLevel(), event.getPos())) {
            event.setCanceled(true);
        }
    }

    static void onBonemeal(BonemealEvent event) {
        if (!GrowthRules.mayGrow(event.getLevel(), event.getPos(), event.getState())) {
            event.setCanceled(true);
        }
    }

    static void onBreed(BabyEntitySpawnEvent event) {
        BlockPos pos = event.getParentA().blockPosition();
        if (io.github.alexlacy.dominion.scarcity.Crowding.crowded(event.getParentA().level(), pos)) {
            event.setCanceled(true);
            if (event.getCausedByPlayer() instanceof net.minecraft.server.level.ServerPlayer p) {
                p.sendOverlayMessage(net.minecraft.network.chat.Component.literal("Too crowded to breed: " + io.github.alexlacy.dominion.DominionConfig.ANIMAL_CROWD.getAsInt()
                        + " or more animals within " + io.github.alexlacy.dominion.scarcity.Crowding.RADIUS + " blocks. Spread your herd out.").withStyle(net.minecraft.ChatFormatting.RED));
            }
            return;
        }
        if (!GrowthRules.mayBreed(event.getParentA().level(), pos, event.getParentA().getType())) {
            event.setCanceled(true);
            var homes = GrowthRules.scarcity().breedHomes(net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(event.getParentA().getType()).toString());
            if (event.getCausedByPlayer() instanceof net.minecraft.server.level.ServerPlayer p && homes != null) {
                p.sendOverlayMessage(net.minecraft.network.chat.Component.literal(
                        event.getParentA().getType().getDescription().getString() + "s won't breed here. They breed in: " + GrowthRules.describe(homes) + ".").withStyle(net.minecraft.ChatFormatting.RED));
            }
        }
    }

    /** Tadpoles grow into frogs only in frog homes; elsewhere they stay tadpoles (the check runs each tick once due). */
    static void onConvert(net.neoforged.neoforge.event.entity.living.LivingConversionEvent.Pre event) {
        if (event.getOutcome() != net.minecraft.world.entity.EntityTypes.FROG) return;
        var e = event.getEntity();
        if (!GrowthRules.mayBreed(e.level(), e.blockPosition(), net.minecraft.world.entity.EntityTypes.FROG)) {
            event.setCanceled(true);
        }
    }

    static void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.loadedFromDisk()) {
            return;
        }
        if (GrowthRules.isEggHatchling(event.getEntity()) && !GrowthRules.mayBreed(event.getLevel(), event.getEntity().blockPosition(), event.getEntity().getType())) {
            event.setCanceled(true);
        }
        // Hatchlings from thrown eggs (chickens) count against the crowd limit too.
        else if (event.getEntity() instanceof net.minecraft.world.entity.AgeableMob baby && baby.isBaby()
                && baby.getType().getCategory() == net.minecraft.world.entity.MobCategory.CREATURE
                && event.getLevel() instanceof net.minecraft.server.level.ServerLevel
                && io.github.alexlacy.dominion.scarcity.Crowding.crowded(event.getLevel(), baby.blockPosition())) {
            event.setCanceled(true);
        }
    }
}
