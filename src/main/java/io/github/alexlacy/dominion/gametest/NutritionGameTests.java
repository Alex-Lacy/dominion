package io.github.alexlacy.dominion.gametest;

import io.github.alexlacy.dominion.diet.ComboFoods;
import io.github.alexlacy.dominion.diet.LunchBox;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;

/** The nutrition rework: combo foods and their buffs, the Feast, the lunch box and its recipes. */
final class NutritionGameTests {
    private NutritionGameTests() {}

    /** Combos give one buff for 5 minutes, the Feast all three for 10; Hearty steps aside while Haste is on. */
    static void combosGiveBuffs(GameTestHelper helper) {
        Player p = helper.makeMockPlayer(GameType.SURVIVAL);
        ComboFoods.afterEating(p, new ItemStack(ComboFoods.BEEF_AND_BEET_STEW.get()));
        MobEffectInstance hearty = p.getEffect(ComboFoods.HEARTY);
        DominionGameTests.check(helper, hearty != null && hearty.getDuration() == ComboFoods.COMBO_TICKS && hearty.getAmplifier() == 0, "stew gave " + hearty);
        double base = p.getAttributeValue(Attributes.MOVEMENT_SPEED);
        ComboFoods.afterEating(p, new ItemStack(ComboFoods.FEAST.get()));
        for (var e : java.util.List.of(ComboFoods.HEARTY, ComboFoods.BRISK, ComboFoods.SUSTAINED)) {
            MobEffectInstance i = p.getEffect(e);
            DominionGameTests.check(helper, i != null && i.getAmplifier() == 1 && i.getDuration() == ComboFoods.FEAST_TICKS, "the Feast gave " + i);
        }
        ComboFoods.BRISK.get().applyEffectTick(helper.getLevel(), p, 1);
        double brisk = p.getAttributeValue(Attributes.MOVEMENT_SPEED);
        DominionGameTests.check(helper, Math.abs(brisk / base - 1.15) < 0.01, "Feast Brisk moved speed " + base + " -> " + brisk);
        p.addEffect(new MobEffectInstance(MobEffects.SPEED, 200, 0));
        ComboFoods.BRISK.get().applyEffectTick(helper.getLevel(), p, 1);
        p.removeEffect(MobEffects.SPEED);
        double stepped = p.getAttributeValue(Attributes.MOVEMENT_SPEED);
        DominionGameTests.check(helper, Math.abs(stepped - base) < 1e-6, "Brisk didn't step aside for Speed: " + stepped + " vs " + base);
        // Sustained from a Feast: two thirds of the drain (the mixin multiplies each bit of exhaustion by this).
        DominionGameTests.check(helper, ComboFoods.drainFactor(p) == 0.67f, "Feast Sustained drain factor " + ComboFoods.drainFactor(p));
        helper.succeed();
    }

    /** The lunch box holds food only, 4 stacks, and feeds the lowest group without waste. */
    static void lunchBoxFeeds(GameTestHelper helper) {
        Player p = helper.makeMockPlayer(GameType.SURVIVAL);
        ItemStack box = new ItemStack(ComboFoods.LUNCH_BOX.get());
        LunchBox.insert(box, new ItemStack(Items.ROTTEN_FLESH, 4));
        DominionGameTests.check(helper, LunchBox.contents(box).isEmpty(), "rotten flesh went in");
        for (var food : java.util.List.of(Items.BREAD, Items.COOKED_BEEF, Items.APPLE, Items.BAKED_POTATO, Items.COOKED_COD)) {
            LunchBox.insert(box, new ItemStack(food, 3));
        }
        DominionGameTests.check(helper, LunchBox.contents(box).size() == 4, "box holds " + LunchBox.contents(box).size() + " stacks, want 4");
        p.getFoodData().setFoodLevel(18);
        DominionGameTests.check(helper, !LunchBox.feed(p, box, false), "fed at 18 when nothing fits");
        p.getFoodData().setFoodLevel(10);
        DominionGameTests.check(helper, LunchBox.feed(p, box, false), "didn't feed at 10");
        DominionGameTests.check(helper, p.getFoodData().getFoodLevel() > 10, "hunger still " + p.getFoodData().getFoodLevel());
        int left = LunchBox.contents(box).stream().mapToInt(ItemStack::getCount).sum();
        DominionGameTests.check(helper, left == 11, "box has " + left + " items left, want 11");
        helper.succeed();
    }

    /** The recipes load: 3 combos make 2 Feasts, and with no tin the lunch box takes iron. */
    static void recipesLoad(GameTestHelper helper) {
        var recipes = helper.getLevel().getServer().getRecipeManager();
        for (String id : new String[] {"beef_and_beet_stew", "honey_glazed_salmon", "fruit_loaf_from_melon", "feast", "lunch_box_iron"}) {
            var r = recipes.byKey(ResourceKey.create(Registries.RECIPE, Identifier.fromNamespaceAndPath("dominion", id)));
            DominionGameTests.check(helper, r.isPresent(), "recipe dominion:" + id + " didn't load");
        }
        // Glow berries share a band with wheat (temperate lush caves), so the loaf takes melon only.
        DominionGameTests.check(helper, recipes.byKey(ResourceKey.create(Registries.RECIPE, Identifier.fromNamespaceAndPath("dominion", "fruit_loaf_from_glow_berries"))).isEmpty(),
                "the glow berry fruit loaf recipe is back");
        boolean tin = !net.minecraft.core.registries.BuiltInRegistries.ITEM.getTagOrEmpty(net.minecraft.tags.TagKey.create(Registries.ITEM, Identifier.parse("c:ingots/tin"))).iterator().hasNext();
        var tinRecipe = recipes.byKey(ResourceKey.create(Registries.RECIPE, Identifier.fromNamespaceAndPath("dominion", "lunch_box_tin")));
        DominionGameTests.check(helper, tin != tinRecipe.isPresent(), "the tin lunch box recipe loaded " + tinRecipe.isPresent() + " with no tin " + tin);
        helper.succeed();
    }
}
