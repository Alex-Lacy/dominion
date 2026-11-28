package io.github.alexlacy.dominion.mobs;

import io.github.alexlacy.dominion.Dominion;
import io.github.alexlacy.dominion.core.TokenMobs;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.skeleton.AbstractSkeleton;
import net.minecraft.world.entity.monster.skeleton.Bogged;
import net.minecraft.world.entity.monster.skeleton.Skeleton;
import net.minecraft.world.entity.monster.skeleton.Stray;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.entity.monster.zombie.Drowned;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Registers one entity type per row of token_mobs.txt. Each is the vanilla class of its base mob (so it
 * behaves like one) with its own stats, name, loot table and tint. The table is read once at startup.
 */
public final class TokenMobRegistry {
    private TokenMobRegistry() {}

    public static final TokenMobs TABLE = load();
    public static final DeferredRegister<EntityType<?>> ENTITY_TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, Dominion.MODID);
    /** Token id to its entity type. */
    public static final Map<String, DeferredHolder<EntityType<?>, EntityType<?>>> TYPES = new LinkedHashMap<>();
    /** One spawn egg per token (creative menu and testing), named <id>_spawn_egg. */
    public static final DeferredRegister.Items EGGS = DeferredRegister.createItems(Dominion.MODID);
    public static final Map<String, net.neoforged.neoforge.registries.DeferredItem<net.minecraft.world.item.SpawnEggItem>> EGG_ITEMS = new LinkedHashMap<>();

    static {
        for (TokenMobs.Token t : TABLE.tokens()) {
            DeferredHolder<EntityType<?>, EntityType<?>> type =
                    ENTITY_TYPES.register(t.id(), id -> builder(t.base()).build(ResourceKey.create(Registries.ENTITY_TYPE, id)));
            TYPES.put(t.id(), type);
            // Entity types register before items, so the type exists when the egg is built.
            EGG_ITEMS.put(t.id(), EGGS.registerItem(t.id() + "_spawn_egg", net.minecraft.world.item.SpawnEggItem::new,
                    p -> p.spawnEgg(type.get())));
        }
    }

    private static TokenMobs load() {
        try (InputStream in = TokenMobRegistry.class.getResourceAsStream("/data/dominion/token_mobs/token_mobs.txt")) {
            if (in == null) throw new IOException("token_mobs.txt is missing");
            TokenMobs t = TokenMobs.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            if (!t.problems().isEmpty()) Dominion.LOGGER.warn("token_mobs.txt problems: {}", t.problems());
            return t;
        } catch (IOException e) {
            Dominion.LOGGER.error("Could not read token mobs", e);
            return TokenMobs.parse("");
        }
    }

    /** The vanilla base type a token stands in for. */
    public static EntityType<?> baseType(String base) {
        return switch (base) {
            case "zombie" -> net.minecraft.world.entity.EntityTypes.ZOMBIE;
            case "husk" -> net.minecraft.world.entity.EntityTypes.HUSK;
            case "drowned" -> net.minecraft.world.entity.EntityTypes.DROWNED;
            case "skeleton" -> net.minecraft.world.entity.EntityTypes.SKELETON;
            case "stray" -> net.minecraft.world.entity.EntityTypes.STRAY;
            case "bogged" -> net.minecraft.world.entity.EntityTypes.BOGGED;
            case "spider" -> net.minecraft.world.entity.EntityTypes.SPIDER;
            case "creeper" -> net.minecraft.world.entity.EntityTypes.CREEPER;
            default -> throw new IllegalArgumentException(base);
        };
    }

    private static EntityType.Builder<?> builder(String base) {
        return switch (base) {
            case "zombie" -> EntityType.Builder.<Zombie>of(Zombie::new, MobCategory.MONSTER).sized(0.6f, 1.95f).eyeHeight(1.74f).clientTrackingRange(8);
            case "husk" -> EntityType.Builder.<Husk>of(Husk::new, MobCategory.MONSTER).sized(0.6f, 1.95f).eyeHeight(1.74f).clientTrackingRange(8);
            case "drowned" -> EntityType.Builder.<Drowned>of(Drowned::new, MobCategory.MONSTER).sized(0.6f, 1.95f).eyeHeight(1.74f).clientTrackingRange(8);
            case "skeleton" -> EntityType.Builder.<Skeleton>of(Skeleton::new, MobCategory.MONSTER).sized(0.6f, 1.99f).eyeHeight(1.74f).clientTrackingRange(8);
            case "stray" -> EntityType.Builder.<Stray>of(Stray::new, MobCategory.MONSTER).sized(0.6f, 1.99f).eyeHeight(1.74f).clientTrackingRange(8);
            case "bogged" -> EntityType.Builder.<Bogged>of(Bogged::new, MobCategory.MONSTER).sized(0.6f, 1.99f).eyeHeight(1.74f).clientTrackingRange(8);
            case "spider" -> EntityType.Builder.<Spider>of(Spider::new, MobCategory.MONSTER).sized(1.4f, 0.9f).eyeHeight(0.65f).clientTrackingRange(8);
            case "creeper" -> EntityType.Builder.<Creeper>of(Creeper::new, MobCategory.MONSTER).sized(0.6f, 1.7f).clientTrackingRange(8);
            default -> throw new IllegalArgumentException(base);
        };
    }

    private static AttributeSupplier baseAttributes(String base) {
        return switch (base) {
            case "zombie", "husk" -> Zombie.createAttributes().build();
            case "drowned" -> Drowned.createAttributes().build();
            case "skeleton", "stray" -> AbstractSkeleton.createAttributes().build();
            case "bogged" -> Bogged.createAttributes().build();
            case "spider" -> Spider.createAttributes().build();
            case "creeper" -> Creeper.createAttributes().build();
            default -> throw new IllegalArgumentException(base);
        };
    }

    /** The token's attributes: its base mob's, scaled by the table. */
    public static AttributeSupplier attributes(TokenMobs.Token t) {
        AttributeSupplier base = baseAttributes(t.base());
        AttributeSupplier.Builder b = new AttributeSupplier.Builder(base);
        b.add(Attributes.MAX_HEALTH, base.getBaseValue(Attributes.MAX_HEALTH) * t.hp());
        b.add(Attributes.MOVEMENT_SPEED, base.getBaseValue(Attributes.MOVEMENT_SPEED) * t.speed());
        if (base.hasAttribute(Attributes.ATTACK_DAMAGE)) b.add(Attributes.ATTACK_DAMAGE, base.getBaseValue(Attributes.ATTACK_DAMAGE) * t.damage());
        if (base.hasAttribute(Attributes.ARMOR)) b.add(Attributes.ARMOR, base.getBaseValue(Attributes.ARMOR) + t.armor());
        if (base.hasAttribute(Attributes.KNOCKBACK_RESISTANCE)) b.add(Attributes.KNOCKBACK_RESISTANCE, Math.max(base.getBaseValue(Attributes.KNOCKBACK_RESISTANCE), t.knockback()));
        if (base.hasAttribute(Attributes.SCALE)) b.add(Attributes.SCALE, t.scale());
        return b.build();
    }

    @SuppressWarnings("unchecked")
    private static void onAttributes(EntityAttributeCreationEvent event) {
        for (TokenMobs.Token t : TABLE.tokens()) {
            event.put((EntityType<? extends LivingEntity>) TYPES.get(t.id()).get(), attributes(t));
        }
    }

    public static void register(IEventBus modBus) {
        ENTITY_TYPES.register(modBus);
        EGGS.register(modBus);
        modBus.addListener(TokenMobRegistry::onAttributes);
    }
}
