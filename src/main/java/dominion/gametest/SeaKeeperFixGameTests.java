package dominion.gametest;

import dominion.claims.Wilderness;
import dominion.mobs.keepers.KeeperBlocks;
import dominion.mobs.keepers.KeeperChest;
import dominion.mobs.keepers.KeeperOfTheSea;
import dominion.mobs.keepers.KeeperRegistry;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.Vec3;

/** The Keeper of the Sea playtest fixes (dominion-design/keeper-fight/keeper-playtest-fixes-spec.md). */
final class SeaKeeperFixGameTests {
    private SeaKeeperFixGameTests() {}

    private static KeeperOfTheSea keeper(GameTestHelper helper) {
        KeeperOfTheSea k = helper.spawn(KeeperRegistry.KEEPER_OF_THE_SEA.get(), new BlockPos(1, 1, 1));
        k.setNoAi(true);
        k.configure(1, 800, 0, 16);
        return k;
    }

    private static DamageSource source(ServerLevel level, net.minecraft.resources.ResourceKey<net.minecraft.world.damagesource.DamageType> type) {
        return new DamageSource(level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(type));
    }

    /** Arrows x0.75 in the Hunt and x0.6 after; tridents unreduced; Impaling V adds 6.25. */
    static void damageTaken(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        KeeperOfTheSea k = keeper(helper);
        try {
            DamageSource arrow = source(level, DamageTypes.ARROW);
            DominionGameTests.check(helper, Math.abs(k.takenFrom(arrow) - 0.75f) < 1e-4, "an arrow in the Hunt took x" + k.takenFrom(arrow));
            DominionGameTests.check(helper, k.takenFrom(source(level, DamageTypes.TRIDENT)) == 1.0f, "a thrown trident was reduced");
            DominionGameTests.check(helper, k.takenFrom(k.damageSources().magic()) == 1.0f, "magic was changed");
            k.forcePhase(KeeperOfTheSea.SONG_PHASE);
            DominionGameTests.check(helper, Math.abs(k.takenFrom(arrow) - 0.6f) < 1e-4, "an arrow in the Song took x" + k.takenFrom(arrow));
            Player p = helper.makeMockPlayer(GameType.SURVIVAL);
            ItemStack trident = new ItemStack(Items.TRIDENT);
            trident.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.IMPALING), 5);
            p.setItemInHand(InteractionHand.MAIN_HAND, trident);
            float bonus = KeeperOfTheSea.impaling(level, k.damageSources().playerAttack(p));
            DominionGameTests.check(helper, Math.abs(bonus - 6.25f) < 1e-4, "Impaling V added " + bonus + ", not 6.25");
            p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
            DominionGameTests.check(helper, KeeperOfTheSea.impaling(level, k.damageSources().playerAttack(p)) == 0, "a sword got an Impaling bonus");
        } finally {
            k.discard();
        }
        helper.succeed();
    }

    /** It turns at most 6 degrees a tick, in 3D; its parts swing with its pitch; it stops at obsidian. */
    static void turningAndBlocks(GameTestHelper helper) {
        Vec3 east = new Vec3(1, 0, 0), up = new Vec3(0, 1, 0);
        double deg = Math.toDegrees(Math.acos(KeeperOfTheSea.turnToward(east, up, 6).dot(east)));
        DominionGameTests.check(helper, Math.abs(deg - 6) < 0.01, "turned " + deg + " degrees, not 6");
        Vec3 near = new Vec3(Math.cos(0.05), Math.sin(0.05), 0);
        DominionGameTests.check(helper, KeeperOfTheSea.turnToward(east, near, 6).distanceTo(near) < 1e-6, "a small turn wasn't taken whole");
        ServerLevel level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(1, 1, 1));
        DominionGameTests.check(helper, !KeeperBlocks.seaBreakable(level, at, Blocks.OBSIDIAN.defaultBlockState()), "it may break obsidian");
        DominionGameTests.check(helper, !KeeperBlocks.seaBreakable(level, at, Blocks.CRYING_OBSIDIAN.defaultBlockState()), "it may break crying obsidian");
        DominionGameTests.check(helper, !KeeperBlocks.seaBreakable(level, at, Blocks.BEDROCK.defaultBlockState()), "it may break bedrock");
        DominionGameTests.check(helper, KeeperBlocks.seaBreakable(level, at, Blocks.ICE.defaultBlockState()), "it may not break ice");
        DominionGameTests.check(helper, KeeperBlocks.seaBreakable(level, at, Blocks.STONE.defaultBlockState()), "it may not break stone");
        KeeperOfTheSea k = keeper(helper);
        k.setXRot(45);
        helper.runAfterDelay(2, () -> {
            try {
                double headY = k.getParts()[0].getY();
                DominionGameTests.check(helper, headY < k.getY() - 3, "nose down, the head sat at " + (headY - k.getY()) + " from its feet");
            } finally {
                k.discard();
            }
            helper.succeed();
        });
    }

    /** Its pitch survives its look control (vanilla's levels it every tick), so the model can nose up and down. */
    static void keepsPitch(GameTestHelper helper) {
        KeeperOfTheSea k = helper.spawn(KeeperRegistry.KEEPER_OF_THE_SEA.get(), new BlockPos(1, 1, 1));
        try {
            k.setXRot(30);
            k.getLookControl().tick();
            DominionGameTests.check(helper, k.getXRot() == 30, "its look control levelled its pitch to " + k.getXRot());
        } finally {
            k.discard();
        }
        helper.succeed();
    }

    /** Its drops go in a chest at sea level, waterlogged, doubled when needed, and the wilderness doesn't take it. */
    static void lootChest(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos col = helper.absolutePos(new BlockPos(1, 1, 1));
        int surface = level.getSeaLevel() - 1;
        BlockPos target = new BlockPos(col.getX(), surface, col.getZ());
        BlockPos partner = target.east();
        List<BlockPos> touched = List.of(target, partner);
        for (BlockPos p : touched) level.setBlock(p, Blocks.WATER.defaultBlockState(), 3);
        try {
            List<ItemStack> drops = new ArrayList<>();
            // 30 kinds of thing: too many for one chest.
            Item[] kinds = {Items.BONE_BLOCK, Items.NAUTILUS_SHELL, Items.PRISMARINE_CRYSTALS, Items.HEART_OF_THE_SEA, Items.TRIDENT};
            for (int i = 0; i < 6; i++) for (Item kind : kinds) drops.add(new ItemStack(kind, kind == Items.TRIDENT ? 1 : 64));
            BlockPos at = KeeperChest.place(level, new BlockPos(col.getX(), surface - 8, col.getZ()), drops);
            DominionGameTests.check(helper, at.equals(target), "the chest went to " + at + ", not " + target);
            var left = level.getBlockState(target);
            var right = level.getBlockState(partner);
            DominionGameTests.check(helper, left.is(Blocks.CHEST) && right.is(Blocks.CHEST), "no double chest at sea level");
            DominionGameTests.check(helper, left.getValue(ChestBlock.WATERLOGGED), "the chest isn't waterlogged");
            int count = 0;
            for (BlockPos p : touched) {
                if (level.getBlockEntity(p) instanceof ChestBlockEntity c) {
                    for (int s = 0; s < c.getContainerSize(); s++) count += c.getItem(s).getCount();
                }
            }
            int expected = 6 * (4 * 64 + 1);
            DominionGameTests.check(helper, count == expected, "the chest held " + count + " items, not " + expected);
            DominionGameTests.check(helper, !Wilderness.of(level).isPlaced(target), "the wilderness will make the chest vanish");
        } finally {
            for (BlockPos p : touched) {
                if (level.getBlockEntity(p) instanceof ChestBlockEntity c) c.clearContent();
                level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
            }
        }
        helper.succeed();
    }

    /**
     * The loot chest is for carrying loot off: emptied, it disappears (back to water); broken open, it drops what's
     * in it but not the chest. Over a deck at sea level it sits on the deck, not down where the Keeper died.
     */
    static void lootChestGoesWhenEmptied(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos col = helper.absolutePos(new BlockPos(1, 1, 1));
        int surface = level.getSeaLevel() - 1;
        BlockPos sea = new BlockPos(col.getX(), surface, col.getZ());
        List<BlockPos> touched = List.of(sea, sea.above(), sea.above(2), sea.east(), sea.east().above());
        for (BlockPos p : touched) level.setBlock(p, Blocks.WATER.defaultBlockState(), 3);
        level.setBlock(sea.above(), Blocks.AIR.defaultBlockState(), 3);
        level.setBlock(sea.above(2), Blocks.AIR.defaultBlockState(), 3);
        try {
            // Emptied: gone, and the water is back.
            BlockPos at = KeeperChest.place(level, sea.below(8), List.of(new ItemStack(Items.NAUTILUS_SHELL, 3)));
            DominionGameTests.check(helper, KeeperChest.isLootChest(level, at), "the chest isn't marked as loot");
            ((ChestBlockEntity) level.getBlockEntity(at)).clearContent();
            KeeperChest.sweep(level);
            DominionGameTests.check(helper, level.getBlockState(at).is(Blocks.WATER), "the emptied chest is still there: " + level.getBlockState(at));
            // Broken open: the shells drop, the chest doesn't.
            at = KeeperChest.place(level, sea.below(8), List.of(new ItemStack(Items.NAUTILUS_SHELL, 3)));
            level.destroyBlock(at, true);
            var box = new net.minecraft.world.phys.AABB(at).inflate(3);
            int shells = 0, chests = 0;
            for (var item : level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, box)) {
                if (item.getItem().is(Items.NAUTILUS_SHELL)) shells += item.getItem().getCount();
                if (item.getItem().is(Items.CHEST)) chests += item.getItem().getCount();
                item.discard();
            }
            DominionGameTests.check(helper, shells == 3 && chests == 0, "breaking it dropped " + shells + " shells and " + chests + " chests");
            // A deck at sea level: on top of it, not down where it died.
            level.setBlock(sea, Blocks.OBSIDIAN.defaultBlockState(), 3);
            at = KeeperChest.place(level, sea.below(8), List.of(new ItemStack(Items.NAUTILUS_SHELL, 3)));
            DominionGameTests.check(helper, at.equals(sea.above()), "over a deck the chest went to " + at + ", not " + sea.above());
            // Died in the air above the sea: at sea level, not in mid-air.
            ((ChestBlockEntity) level.getBlockEntity(at)).clearContent();
            KeeperChest.sweep(level);
            level.setBlock(sea, Blocks.WATER.defaultBlockState(), 3);
            at = KeeperChest.place(level, sea.above(12), List.of(new ItemStack(Items.NAUTILUS_SHELL, 3)));
            DominionGameTests.check(helper, at.equals(sea), "dying in the air put the chest at " + at + ", not " + sea);
        } finally {
            for (BlockPos p : touched) {
                if (level.getBlockEntity(p) instanceof ChestBlockEntity c) c.clearContent();
                level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
            }
            KeeperChest.sweep(level);
        }
        helper.succeed();
    }
}
