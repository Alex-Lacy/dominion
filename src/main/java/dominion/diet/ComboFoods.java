package dominion.diet;

import dominion.Dominion;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeMap;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * The combo foods (two food groups each, from two bands, so every one needs a neighbour or a trade), the Feast made
 * from all three, the lunch box, and the three buffs they give: Hearty, Brisk and Sustained. A combo gives its one
 * buff for 5 minutes at amplifier 0; the Feast gives all three for 10 minutes at amplifier 1, a little stronger.
 * Hearty steps aside while a real Haste or Conduit Power is active, Brisk while Speed is, so food never stacks with
 * a potion, beacon or conduit.
 */
public final class ComboFoods {
    private ComboFoods() {}

    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Dominion.MODID);
    public static final DeferredRegister<MobEffect> EFFECTS = DeferredRegister.create(Registries.MOB_EFFECT, Dominion.MODID);

    /** Ticks a combo's buff lasts, and a Feast's. */
    public static final int COMBO_TICKS = 5 * 60 * 20, FEAST_TICKS = 10 * 60 * 20;

    public static final DeferredItem<Item> BEEF_AND_BEET_STEW = ITEMS.registerItem("beef_and_beet_stew", Item::new,
            p -> p.food(food(10, 0.7f)).stacksTo(16).usingConvertsTo(Items.BOWL).craftRemainder(Items.BOWL));
    public static final DeferredItem<Item> HONEY_GLAZED_SALMON = ITEMS.registerItem("honey_glazed_salmon", Item::new,
            p -> p.food(food(10, 0.6f)).stacksTo(16));
    public static final DeferredItem<Item> FRUIT_LOAF = ITEMS.registerItem("fruit_loaf", Item::new, p -> p.food(food(8, 0.6f)));
    public static final DeferredItem<Item> FEAST = ITEMS.registerItem("feast", Item::new, p -> p.food(food(14, 0.8f)).stacksTo(16));
    public static final DeferredItem<LunchBoxItem> LUNCH_BOX = ITEMS.registerItem("lunch_box", LunchBoxItem::new, p -> p.stacksTo(1));

    public static final DeferredHolder<MobEffect, Buff> HEARTY = EFFECTS.register("hearty", () -> new Buff(0xC0602A, List.of(MobEffects.HASTE, MobEffects.CONDUIT_POWER),
            new Part(Attributes.BLOCK_BREAK_SPEED, "hearty_mining", AttributeModifier.Operation.ADD_MULTIPLIED_BASE, 0.10, 0.15),
            new Part(Attributes.ATTACK_SPEED, "hearty_attack", AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL, 0.05, 0.075)));
    public static final DeferredHolder<MobEffect, Buff> BRISK = EFFECTS.register("brisk", () -> new Buff(0x6FC3E0, List.of(MobEffects.SPEED),
            new Part(Attributes.MOVEMENT_SPEED, "brisk_speed", AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL, 0.10, 0.15)));
    public static final DeferredHolder<MobEffect, Buff> SUSTAINED = EFFECTS.register("sustained", () -> new Buff(0xD9B44A, List.of()));

    private static FoodProperties food(int nutrition, float saturationModifier) {
        return new FoodProperties.Builder().nutrition(nutrition).saturationModifier(saturationModifier).build();
    }

    public static void register(IEventBus modBus, IEventBus gameBus) {
        ITEMS.register(modBus);
        EFFECTS.register(modBus);
        gameBus.addListener(ComboFoods::onEaten);
    }

    /** How much of the usual hunger drain a player with Sustained has: 75% from a combo, 67% from a Feast. */
    public static float drainFactor(Player p) {
        MobEffectInstance e = p.getEffect(SUSTAINED);
        if (e == null) return 1;
        return e.getAmplifier() >= 1 ? 0.67f : 0.75f;
    }

    /** Buffs for eating this (nothing for other foods). Public for the lunch box, which feeds without item use. */
    public static void afterEating(LivingEntity who, ItemStack food) {
        if (food.is(FEAST.get())) {
            for (Holder<MobEffect> e : List.<Holder<MobEffect>>of(HEARTY, BRISK, SUSTAINED)) who.addEffect(new MobEffectInstance(e, FEAST_TICKS, 1));
        } else if (food.is(BEEF_AND_BEET_STEW.get())) {
            who.addEffect(new MobEffectInstance(HEARTY, COMBO_TICKS, 0));
        } else if (food.is(HONEY_GLAZED_SALMON.get())) {
            who.addEffect(new MobEffectInstance(BRISK, COMBO_TICKS, 0));
        } else if (food.is(FRUIT_LOAF.get())) {
            who.addEffect(new MobEffectInstance(SUSTAINED, COMBO_TICKS, 0));
        }
    }

    private static void onEaten(LivingEntityUseItemEvent.Finish event) {
        if (event.getEntity() instanceof ServerPlayer p) afterEating(p, event.getItem());
    }

    /** One attribute a buff changes: by combo (amplifier 0) and by Feast (amplifier 1 or more). */
    record Part(Holder<Attribute> attribute, String id, AttributeModifier.Operation op, double combo, double feast) {
        Identifier key() {
            return Identifier.fromNamespaceAndPath(Dominion.MODID, id);
        }
    }

    /**
     * A food buff. Its attribute changes are kept by hand each tick rather than by MobEffect's own modifiers, so
     * they can be taken off while the matching vanilla effect (rival) is active and put back when it ends.
     */
    public static final class Buff extends MobEffect {
        private final List<Holder<MobEffect>> rivals;
        private final List<Part> parts;

        Buff(int colour, List<Holder<MobEffect>> rivals, Part... parts) {
            super(MobEffectCategory.BENEFICIAL, colour);
            this.rivals = rivals;
            this.parts = List.of(parts);
        }

        @Override
        public boolean shouldApplyEffectTickThisTick(int remaining, int amplifier) {
            return !parts.isEmpty() && remaining % 10 == 0;
        }

        @Override
        public boolean applyEffectTick(net.minecraft.server.level.ServerLevel level, LivingEntity who, int amplifier) {
            boolean steppedAside = rivals.stream().anyMatch(who::hasEffect);
            for (Part part : parts) {
                var inst = who.getAttribute(part.attribute());
                if (inst == null) continue;
                if (steppedAside) {
                    inst.removeModifier(part.key());
                } else {
                    double amount = amplifier >= 1 ? part.feast() : part.combo();
                    var now = inst.getModifier(part.key());
                    if (now == null || now.amount() != amount) {
                        inst.removeModifier(part.key());
                        inst.addTransientModifier(new AttributeModifier(part.key(), amount, part.op()));
                    }
                }
            }
            return true;
        }

        @Override
        public void removeAttributeModifiers(AttributeMap map) {
            super.removeAttributeModifiers(map);
            for (Part part : parts) {
                var inst = map.getInstance(part.attribute());
                if (inst != null) inst.removeModifier(part.key());
            }
        }
    }
}
