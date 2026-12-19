package dominion.gametest;

import dominion.diet.ComboFoods;
import dominion.diet.LunchBox;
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

    /**
     * Only a fight stops the box feeding: starving or poison doesn't, a hit from a mob does. And it feeds the normal
     * way: honey cures poison, stew leaves its bowl, foods that give effects stay out.
     */
    static void lunchBoxEatsLikeAMeal(GameTestHelper helper) {
        var p = DominionGameTests.survivalPlayer(helper);
        var level = helper.getLevel();
        // Each blow bigger than the last, so the hurt cooldown lets it through.
        p.hurtServer(level, p.damageSources().starve(), 1);
        p.hurtServer(level, p.damageSources().magic(), 2);
        DominionGameTests.check(helper, LunchBox.sinceCombat(p) > LunchBox.COMBAT_TICKS, "starving or poison counted as combat");
        var zombie = helper.spawn(net.minecraft.world.entity.EntityTypes.ZOMBIE, new net.minecraft.core.BlockPos(1, 1, 1));
        var thorns = p.damageSources().thorns(zombie); // an attacker, and no difficulty scaling
        float hp = p.getHealth();
        boolean hurt = p.hurtServer(level, thorns, 3);
        DominionGameTests.check(helper, LunchBox.sinceCombat(p) < 20, "a zombie's hit didn't count as combat (hurt " + hurt + ", health " + hp + " to "
                + p.getHealth() + ", mode " + p.gameMode() + ", invulnerable " + p.isInvulnerableTo(level, thorns) + ", loaded "
                + p.connection.hasClientLoaded() + ", changing dimension " + p.isChangingDimension() + ", difficulty " + level.getDifficulty() + ")");
        zombie.discard();
        for (var bad : java.util.List.of(Items.CHICKEN, Items.SPIDER_EYE, Items.CHORUS_FRUIT, Items.GOLDEN_APPLE, Items.SUSPICIOUS_STEW, Items.PUFFERFISH))
            DominionGameTests.check(helper, !LunchBox.accepts(new ItemStack(bad)), bad + " is accepted");
        DominionGameTests.check(helper, LunchBox.accepts(new ItemStack(Items.HONEY_BOTTLE)), "honey isn't accepted");
        ItemStack box = new ItemStack(ComboFoods.LUNCH_BOX.get());
        LunchBox.insert(box, new ItemStack(Items.HONEY_BOTTLE));
        p.addEffect(new MobEffectInstance(MobEffects.POISON, 200));
        p.getFoodData().setFoodLevel(2);
        DominionGameTests.check(helper, LunchBox.feed(p, box, true), "didn't feed honey");
        DominionGameTests.check(helper, !p.hasEffect(MobEffects.POISON), "honey from the box didn't cure poison");
        DominionGameTests.check(helper, p.getInventory().countItem(Items.GLASS_BOTTLE) == 1, "honey left no bottle");
        LunchBox.insert(box, new ItemStack(Items.MUSHROOM_STEW));
        DominionGameTests.check(helper, LunchBox.feed(p, box, true), "didn't feed stew");
        DominionGameTests.check(helper, p.getInventory().countItem(Items.BOWL) == 1, "stew left no bowl");
        // Auto-feed off and on again keeps the box's other custom data.
        net.minecraft.world.item.component.CustomData.update(net.minecraft.core.component.DataComponents.CUSTOM_DATA, box, t -> t.putString("note", "kept"));
        LunchBox.setAutoFeed(box, false);
        LunchBox.setAutoFeed(box, true);
        var data = box.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
        DominionGameTests.check(helper, LunchBox.autoFeed(box) && data != null && data.copyTag().getStringOr("note", "").equals("kept"), "switching auto-feed lost other data");
        helper.getLevel().getServer().getPlayerList().remove(p);
        helper.succeed();
    }

    /** The recipes load: 3 combos make 2 Feasts, and the one lunch box recipe takes iron (or tin, where there is tin). */
    static void recipesLoad(GameTestHelper helper) {
        var recipes = helper.getLevel().getServer().getRecipeManager();
        for (String id : new String[] {"beef_and_beet_stew", "honey_glazed_salmon", "fruit_loaf_from_melon", "feast", "lunch_box"}) {
            var r = recipes.byKey(ResourceKey.create(Registries.RECIPE, Identifier.fromNamespaceAndPath("dominion", id)));
            DominionGameTests.check(helper, r.isPresent(), "recipe dominion:" + id + " didn't load");
        }
        // Glow berries share a band with wheat (temperate lush caves), so the loaf takes melon only.
        DominionGameTests.check(helper, recipes.byKey(ResourceKey.create(Registries.RECIPE, Identifier.fromNamespaceAndPath("dominion", "fruit_loaf_from_glow_berries"))).isEmpty(),
                "the glow berry fruit loaf recipe is back");
        for (String gone : new String[] {"lunch_box_iron", "lunch_box_tin"})
            DominionGameTests.check(helper, recipes.byKey(ResourceKey.create(Registries.RECIPE, Identifier.fromNamespaceAndPath("dominion", gone))).isEmpty(), "old recipe " + gone + " is back");
        var box = (net.minecraft.world.item.crafting.CraftingRecipe) recipes.byKey(ResourceKey.create(Registries.RECIPE, Identifier.fromNamespaceAndPath("dominion", "lunch_box"))).orElseThrow().value();
        java.util.function.Function<net.minecraft.world.item.Item, Boolean> crafts = metal -> {
            ItemStack m = new ItemStack(metal), l = new ItemStack(net.minecraft.world.item.Items.LEATHER), e = ItemStack.EMPTY;
            var input = net.minecraft.world.item.crafting.CraftingInput.of(3, 3, java.util.List.of(e, l, e, m, e, m.copy(), m.copy(), m.copy(), m.copy()));
            return box.matches(input, helper.getLevel());
        };
        DominionGameTests.check(helper, crafts.apply(net.minecraft.world.item.Items.IRON_INGOT), "the lunch box doesn't take iron");
        DominionGameTests.check(helper, !crafts.apply(net.minecraft.world.item.Items.GOLD_INGOT), "the lunch box takes gold");
        for (var tin : net.minecraft.core.registries.BuiltInRegistries.ITEM.getTagOrEmpty(net.minecraft.tags.TagKey.create(Registries.ITEM, Identifier.parse("c:ingots/tin"))))
            DominionGameTests.check(helper, crafts.apply(tin.value()), "the lunch box doesn't take " + tin.getRegisteredName());
        helper.succeed();
    }
}
