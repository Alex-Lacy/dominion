package io.github.alexlacy.dominion.gametest;

import io.github.alexlacy.dominion.mobs.keepers.SoundingBoots;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Game tests for Sounding Boots (mobs.keepers.SoundingBoots), registered by DominionGameTests. */
final class SoundingBootsGameTests {
    private SoundingBootsGameTests() {}

    /** Standing on bedrock, a step down: without the boots the bedrock holds; with them the player sinks into it. Stone holds either way. */
    static void fallThroughBedrock(GameTestHelper helper) {
        helper.setBlock(new BlockPos(1, 1, 1), Blocks.BEDROCK);
        helper.setBlock(new BlockPos(0, 1, 1), Blocks.STONE);
        Vec3 onBedrock = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
        Vec3 onStone = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(0, 2, 1)));
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);

        DominionGameTests.check(helper, dropFrom(player, onBedrock) == 0, "bedrock didn't hold a player without Sounding Boots");
        player.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.LEATHER_BOOTS));
        DominionGameTests.check(helper, dropFrom(player, onBedrock) == 0, "bedrock didn't hold a player in leather boots");
        player.setItemSlot(EquipmentSlot.FEET, new ItemStack(SoundingBoots.SOUNDING_BOOTS.get()));
        double sank = dropFrom(player, onBedrock);
        DominionGameTests.check(helper, sank > 0.49, "a player in Sounding Boots sank only " + sank + " into bedrock");
        DominionGameTests.check(helper, dropFrom(player, onStone) == 0, "stone didn't hold a player in Sounding Boots");
        helper.succeed();
    }

    /** How far the player gets moving half a block down from the given spot. */
    private static double dropFrom(Player player, Vec3 at) {
        player.setPos(at);
        player.move(MoverType.SELF, new Vec3(0, -0.5, 0));
        return at.y - player.getY();
    }

    /** Eyes inside bedrock: a wearer takes no suffocation damage; without the boots, or with the eyes in stone, they do. */
    static void noSuffocationInBedrock(GameTestHelper helper) {
        helper.setBlock(new BlockPos(1, 1, 1), Blocks.BEDROCK);
        helper.setBlock(new BlockPos(1, 2, 1), Blocks.BEDROCK);
        helper.setBlock(new BlockPos(0, 1, 1), Blocks.STONE);
        helper.setBlock(new BlockPos(0, 2, 1), Blocks.STONE);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setItemSlot(EquipmentSlot.FEET, new ItemStack(SoundingBoots.SOUNDING_BOOTS.get()));

        player.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 1, 1))));
        DominionGameTests.check(helper, player.isInWall(), "test setup: the player's eyes aren't in the bedrock");
        DominionGameTests.check(helper, !SoundingBoots.suffocatingOutsideTag(player), "bedrock counts as suffocating for a wearer");
        float hp = player.getHealth();
        player.hurtServer(helper.getLevel(), player.damageSources().inWall(), 1.0f);
        DominionGameTests.check(helper, player.getHealth() == hp, "a wearer suffocated in bedrock");

        player.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(0, 1, 1))));
        DominionGameTests.check(helper, SoundingBoots.suffocatingOutsideTag(player), "stone doesn't count as suffocating for a wearer");
        player.hurtServer(helper.getLevel(), player.damageSources().inWall(), 1.0f);
        DominionGameTests.check(helper, player.getHealth() < hp, "a wearer didn't suffocate in stone");

        Player bare = helper.makeMockPlayer(GameType.SURVIVAL);
        bare.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 1, 1))));
        float bareHp = bare.getHealth();
        bare.hurtServer(helper.getLevel(), bare.damageSources().inWall(), 1.0f);
        DominionGameTests.check(helper, bare.getHealth() < bareHp, "a player without the boots didn't suffocate in bedrock");
        helper.succeed();
    }

    /** Leather, Pale Hide, leather over leather, gap, leather makes Sounding Boots; vanilla leather boots still craft. */
    static void recipe(GameTestHelper helper) {
        ItemStack l = new ItemStack(Items.LEATHER), h = new ItemStack(SoundingBoots.PALE_HIDE.get()), e = ItemStack.EMPTY;
        ItemStack boots = craft(helper, List.of(e, e, e, l, h, l, l, e, l));
        DominionGameTests.check(helper, boots.is(SoundingBoots.SOUNDING_BOOTS.get()), "hide recipe made " + boots);
        ItemStack leather = craft(helper, List.of(e, e, e, l, e, l, l, e, l));
        DominionGameTests.check(helper, leather.is(Items.LEATHER_BOOTS), "leather boots recipe made " + leather);
        helper.succeed();
    }

    private static ItemStack craft(GameTestHelper helper, List<ItemStack> grid) {
        CraftingInput input = CraftingInput.of(3, 3, new ArrayList<>(grid));
        return helper.getLevel().recipeAccess().getRecipeFor(RecipeType.CRAFTING, input, helper.getLevel())
                .map(r -> r.value().assemble(input)).orElse(ItemStack.EMPTY);
    }
}
