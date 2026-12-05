package io.github.alexlacy.dominion.mobs.keepers;

import io.github.alexlacy.dominion.Dominion;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * The two keepers' entity types. Neither is saved with the world (noSave): Keepers sends one again while
 * someone is still where it guards, so a restart or an unloaded chunk never leaves a stray or a duplicate.
 */
public final class KeeperRegistry {
    private KeeperRegistry() {}

    public static final DeferredRegister<EntityType<?>> ENTITY_TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, Dominion.MODID);

    public static final DeferredHolder<EntityType<?>, EntityType<KeeperOfTheVoid>> KEEPER_OF_THE_VOID = ENTITY_TYPES.register("keeper_of_the_void",
            id -> EntityType.Builder.<KeeperOfTheVoid>of(KeeperOfTheVoid::new, MobCategory.MONSTER)
                    .fireImmune().sized(0.9f, 3.5f).clientTrackingRange(10).noSave().noLootTable()
                    .build(ResourceKey.create(Registries.ENTITY_TYPE, id)));

    public static final DeferredHolder<EntityType<?>, EntityType<KeeperOfTheSea>> KEEPER_OF_THE_SEA = ENTITY_TYPES.register("keeper_of_the_sea",
            id -> EntityType.Builder.<KeeperOfTheSea>of(KeeperOfTheSea::new, MobCategory.MONSTER)
                    .fireImmune().sized(5.0f, 4.0f).eyeHeight(2.4f).clientTrackingRange(16).updateInterval(1).noSave()
                    .build(ResourceKey.create(Registries.ENTITY_TYPE, id)));

    public static final DeferredHolder<EntityType<?>, EntityType<KeeperBrood>> KEEPER_BROOD = ENTITY_TYPES.register("keeper_brood",
            id -> EntityType.Builder.<KeeperBrood>of(KeeperBrood::new, MobCategory.MONSTER)
                    .fireImmune().sized(0.9f, 0.8f).eyeHeight(0.4f).clientTrackingRange(10).updateInterval(1).noSave().noLootTable()
                    .build(ResourceKey.create(Registries.ENTITY_TYPE, id)));

    private static void onAttributes(EntityAttributeCreationEvent event) {
        event.put(KEEPER_OF_THE_VOID.get(), WitherBoss.createAttributes().build());
        event.put(KEEPER_OF_THE_SEA.get(), KeeperOfTheSea.createAttributes().build());
        event.put(KEEPER_BROOD.get(), KeeperBrood.createAttributes().build());
    }

    public static void register(IEventBus modBus) {
        ENTITY_TYPES.register(modBus);
        modBus.addListener(KeeperRegistry::onAttributes);
        KeeperParticles.register(modBus);
    }
}
