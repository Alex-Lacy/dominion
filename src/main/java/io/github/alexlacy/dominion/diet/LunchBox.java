package io.github.alexlacy.dominion.diet;

import io.github.alexlacy.dominion.core.Diet;
import io.github.alexlacy.dominion.core.LunchPick;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemContainerContents;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * The lunch box's rules: what it holds (food without a harmful or special effect), and feeding. Out of combat (no
 * damage taken or dealt for COMBAT_TICKS) the first lunch box in the inventory with auto-feed on feeds one food when
 * it won't be wasted, chosen by {@link LunchPick}. Feeding counts toward the diet like a meal (Nutrition.meal is
 * called directly: its own listener only sees item use) and gives a combo food's buff.
 */
public final class LunchBox {
    private LunchBox() {}

    public static final int SLOTS = 4;
    /** No damage taken or dealt for this long before the box feeds on its own. */
    public static final int COMBAT_TICKS = 10 * 20;

    /** Foods with a harmful or special effect stay out (golden apples are eaten by hand). */
    private static final Set<Item> EXCLUDED = Set.of(Items.ROTTEN_FLESH, Items.SPIDER_EYE, Items.PUFFERFISH, Items.POISONOUS_POTATO,
            Items.SUSPICIOUS_STEW, Items.GOLDEN_APPLE, Items.ENCHANTED_GOLDEN_APPLE, Items.CHICKEN, Items.CHORUS_FRUIT);
    /** What eating leaves in hand. */
    private static final Map<Item, Item> LEAVES = Map.of(Items.MUSHROOM_STEW, Items.BOWL, Items.BEETROOT_SOUP, Items.BOWL, Items.RABBIT_STEW, Items.BOWL,
            Items.HONEY_BOTTLE, Items.GLASS_BOTTLE);

    /** Server tick of each player's last hit, given or taken. */
    private static final Map<UUID, Integer> LAST_COMBAT = new HashMap<>();

    public static void register(IEventBus gameBus) {
        gameBus.addListener(LunchBox::onDamage);
        gameBus.addListener(LunchBox::onTick);
        gameBus.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> LAST_COMBAT.remove(e.getEntity().getUUID()));
    }

    public static boolean accepts(ItemStack stack) {
        return !stack.isEmpty() && stack.has(DataComponents.FOOD) && !EXCLUDED.contains(stack.getItem()) && !(stack.getItem() instanceof LunchBoxItem);
    }

    public static List<ItemStack> contents(ItemStack box) {
        return new ArrayList<>(box.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).nonEmptyItemCopyStream().toList());
    }

    static void setContents(ItemStack box, List<ItemStack> stacks) {
        List<ItemStack> kept = stacks.stream().filter(s -> !s.isEmpty()).toList();
        box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(kept));
    }

    /** Puts as much of food into the box as fits (shrinking food), merging with stacks already there. */
    public static void insert(ItemStack box, ItemStack food) {
        if (!accepts(food)) return;
        List<ItemStack> in = contents(box);
        for (ItemStack s : in) {
            if (food.isEmpty()) break;
            if (ItemStack.isSameItemSameComponents(s, food) && s.getCount() < s.getMaxStackSize()) {
                int move = Math.min(food.getCount(), s.getMaxStackSize() - s.getCount());
                s.grow(move);
                food.shrink(move);
            }
        }
        if (!food.isEmpty() && in.size() < SLOTS) in.add(food.split(food.getCount()));
        setContents(box, in);
    }

    /** Takes the last stack out (empty if there's none). */
    public static ItemStack takeLast(ItemStack box) {
        List<ItemStack> in = contents(box);
        if (in.isEmpty()) return ItemStack.EMPTY;
        ItemStack out = in.remove(in.size() - 1);
        setContents(box, in);
        return out;
    }

    public static boolean autoFeed(ItemStack box) {
        CustomData d = box.get(DataComponents.CUSTOM_DATA);
        return d == null || !d.copyTag().getBooleanOr("autofeed_off", false);
    }

    public static void setAutoFeed(ItemStack box, boolean on) {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("autofeed_off", !on);
        box.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
    }

    static void rustle(Player player) {
        player.playSound(SoundEvents.BUNDLE_REMOVE_ONE, 0.8f, 0.8f + player.level().getRandom().nextFloat() * 0.4f);
    }

    /**
     * Feeds the player one food from the box, if the pick rule finds one. manual: they asked (right-click), so the
     * hungry-enough floor doesn't apply. Returns whether it fed them.
     */
    public static boolean feed(Player p, ItemStack box, boolean manual) {
        if (!p.canEat(false)) return false;
        List<ItemStack> in = contents(box);
        List<LunchPick.Food> foods = new ArrayList<>();
        for (ItemStack s : in) {
            var food = s.get(DataComponents.FOOD);
            Set<Diet.Group> groups = FoodGroups.of(s);
            foods.add(new LunchPick.Food(food == null ? 0 : food.nutrition(), groups == null ? Set.of() : groups));
        }
        Diet.State diet = Nutrition.active() && p instanceof ServerPlayer sp ? Nutrition.state(sp) : Diet.State.fresh();
        int i = LunchPick.pick(foods, diet, p.getFoodData().getFoodLevel(), manual);
        if (i < 0) return false;
        ItemStack one = in.get(i).split(1);
        setContents(box, in);
        var food = one.get(DataComponents.FOOD);
        if (food == null) return false;
        p.getFoodData().eat(food);
        Set<Diet.Group> groups = FoodGroups.of(one);
        if (Nutrition.active() && groups != null && p instanceof ServerPlayer sp) Nutrition.meal(sp, groups, food.nutrition(), food.saturation());
        ComboFoods.afterEating(p, one);
        Item left = one.is(ComboFoods.BEEF_AND_BEET_STEW.get()) ? Items.BOWL : LEAVES.get(one.getItem());
        if (left != null) {
            ItemStack rest = new ItemStack(left);
            if (!p.getInventory().add(rest) && !rest.isEmpty()) p.level().addFreshEntity(new net.minecraft.world.entity.item.ItemEntity(p.level(), p.getX(), p.getY(), p.getZ(), rest));
        }
        p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.GENERIC_EAT.value(), SoundSource.PLAYERS, 0.6f, 1.0f);
        p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_BURP, SoundSource.PLAYERS, 0.5f, 1.0f);
        return true;
    }

    private static void onDamage(LivingDamageEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer p) LAST_COMBAT.put(p.getUUID(), p.level().getServer().getTickCount());
        if (event.getSource().getEntity() instanceof ServerPlayer p) LAST_COMBAT.put(p.getUUID(), p.level().getServer().getTickCount());
    }

    /** Ticks since the player's last hit, given or taken (a large number if none). */
    static int sinceCombat(ServerPlayer p) {
        Integer last = LAST_COMBAT.get(p.getUUID());
        return last == null ? Integer.MAX_VALUE : p.level().getServer().getTickCount() - last;
    }

    private static void onTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || p.tickCount % 20 != 0) return;
        if (!p.isAlive() || p.isSpectator() || p.isCreative() || p.isUsingItem() || sinceCombat(p) < COMBAT_TICKS) return;
        var inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (s.getItem() instanceof LunchBoxItem && autoFeed(s)) {
                feed(p, s, false);
                return; // only the first box (with auto-feed on) works
            }
        }
    }
}
