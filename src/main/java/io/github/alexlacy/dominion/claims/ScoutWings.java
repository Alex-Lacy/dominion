package io.github.alexlacy.dominion.claims;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * The scout's start: a new player begins high above the spawn with Slow Falling and worn wings, so they can look
 * over the land before they found. The wings have about two minutes of gliding, can't be repaired at an anvil,
 * and crumble when the territory is founded, so they're no shortcut to a real elytra.
 */
public final class ScoutWings {
    private ScoutWings() {}

    static final String NAME = "Scout's Wings";
    /** Durability left: an elytra loses 1 a second of gliding. */
    static final int GLIDE_SECONDS = 120;
    static final int HEIGHT = 96;

    public static ItemStack make() {
        ItemStack st = new ItemStack(Items.ELYTRA);
        st.setDamageValue(Math.max(0, st.getMaxDamage() - GLIDE_SECONDS));
        st.set(DataComponents.CUSTOM_NAME, Component.literal(NAME));
        st.set(DataComponents.REPAIR_COST, 10_000); // "Too expensive" at any anvil
        return st;
    }

    public static boolean is(ItemStack st) {
        return st.is(Items.ELYTRA) && st.has(DataComponents.CUSTOM_NAME)
                && NAME.equals(st.get(DataComponents.CUSTOM_NAME).getString()) && st.getOrDefault(DataComponents.REPAIR_COST, 0) >= 10_000;
    }

    static void start(ServerPlayer p) {
        ItemStack wings = make();
        if (p.getItemBySlot(EquipmentSlot.CHEST).isEmpty()) {
            p.setItemSlot(EquipmentSlot.CHEST, wings);
        } else {
            p.getInventory().add(wings);
        }
        int top = p.level().getHeight(Heightmap.Types.MOTION_BLOCKING, p.getBlockX(), p.getBlockZ());
        p.teleportTo(p.getX(), Math.min(p.level().getMaxY() - 2, top + HEIGHT), p.getZ());
        p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 90 * 20, 0));
        p.sendSystemMessage(Component.literal("You start in the sky with Scout's Wings: jump and press jump again to glide (about two minutes of flight)."
                + " Slow Falling keeps you safe for 90 seconds. Look for a place to live; the wings crumble when you found your territory.")
                .withStyle(net.minecraft.ChatFormatting.AQUA));
    }

    /** Takes the wings back (on founding), wherever the player carries them. */
    static void crumble(ServerPlayer p) {
        boolean any = false;
        if (is(p.getItemBySlot(EquipmentSlot.CHEST))) {
            p.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
            any = true;
        }
        var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (is(inv.getItem(i))) {
                inv.setItem(i, ItemStack.EMPTY);
                any = true;
            }
        }
        if (any) p.sendSystemMessage(Component.literal("Your Scout's Wings crumble: you've found your home.").withStyle(net.minecraft.ChatFormatting.GRAY));
    }
}
