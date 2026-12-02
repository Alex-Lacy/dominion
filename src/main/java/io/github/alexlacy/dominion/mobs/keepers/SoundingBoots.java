package io.github.alexlacy.dominion.mobs.keepers;

import io.github.alexlacy.dominion.Dominion;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.EquipmentAsset;
import net.minecraft.world.item.equipment.EquipmentAssets;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.jspecify.annotations.Nullable;

/**
 * Pale Hide, from the Keeper of the Sea, and the Sounding Boots made from it ("sounding" is a whale's deep dive).
 *
 * A player wearing the boots finds bedrock (block tag dominion:sounding_passable) has no collision: they stand
 * on nothing and fall straight through it, in any dimension. Inside it they take no suffocation damage and the
 * client doesn't push them out (its push-out asks the same collision, BlockStateBaseMixin). No floor, no
 * cooldown, no warning, no claim check: falling into the void is the wearer's own business.
 */
public final class SoundingBoots {
    private SoundingBoots() {}

    /** Blocks the boots pass through. Bedrock; packs may add more. */
    public static final TagKey<Block> PASSABLE = TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath(Dominion.MODID, "sounding_passable"));

    /** Worn look: assets/dominion/equipment/sounding.json. */
    public static final ResourceKey<EquipmentAsset> ASSET = ResourceKey.create(EquipmentAssets.ROOT_ID, Identifier.fromNamespaceAndPath(Dominion.MODID, "sounding"));

    /** Leather's numbers (armour 1, leather's durability and enchantability, mended with leather) with their own look. */
    public static final ArmorMaterial MATERIAL = new ArmorMaterial(5, Map.of(ArmorType.BOOTS, 1), 15, SoundEvents.ARMOR_EQUIP_LEATHER,
            0.0f, 0.0f, ItemTags.REPAIRS_LEATHER_ARMOR, ASSET);

    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Dominion.MODID);
    public static final DeferredItem<Item> PALE_HIDE = ITEMS.registerSimpleItem("pale_hide",
            p -> p.rarity(net.minecraft.world.item.Rarity.UNCOMMON));
    public static final DeferredItem<Item> SOUNDING_BOOTS = ITEMS.registerItem("sounding_boots", Item::new,
            p -> p.humanoidArmor(MATERIAL, ArmorType.BOOTS).rarity(net.minecraft.world.item.Rarity.UNCOMMON));

    public static void register(IEventBus modBus, IEventBus gameBus) {
        ITEMS.register(modBus);
        gameBus.addListener(SoundingBoots::onIncoming);
    }

    /** Whether this entity is a player with Sounding Boots on their feet. */
    public static boolean wearing(@Nullable Entity entity) {
        return entity instanceof Player player && player.getItemBySlot(EquipmentSlot.FEET).is(SOUNDING_BOOTS.get());
    }

    /**
     * Suffocation (IN_WALL) is cancelled when every block the wearer's eyes are inside is passable to them.
     * Mirrors Entity.isInWall, so a wearer with their head in stone beside the bedrock still chokes.
     */
    static void onIncoming(LivingIncomingDamageEvent event) {
        if (!event.getSource().is(DamageTypes.IN_WALL) || !wearing(event.getEntity())) return;
        if (!suffocatingOutsideTag(event.getEntity())) event.setCanceled(true);
    }

    /** Whether the entity's eyes are in a suffocating block that isn't in the passable tag. */
    public static boolean suffocatingOutsideTag(Entity entity) {
        Level level = entity.level();
        float width = entity.getBbWidth() * 0.8f;
        AABB eyes = AABB.ofSize(entity.getEyePosition(), width, 1.0E-6, width);
        for (BlockPos pos : BlockPos.betweenClosed(eyes)) {
            BlockState state = level.getBlockState(pos);
            if (state.isAir() || state.is(PASSABLE) || !state.isSuffocating(level, pos)) continue;
            if (Shapes.joinIsNotEmpty(state.getCollisionShape(level, pos).move(pos), Shapes.create(eyes), BooleanOp.AND)) return true;
        }
        return false;
    }
}
