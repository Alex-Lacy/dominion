package dominion.gametest;

import dominion.DominionConfig;
import dominion.Territory;
import dominion.claims.LandAccess;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;

/** Access to containers follows the land when it changes hands (Tin Golems audit, Dec 19: H1 note, L3, L5). */
final class LandAccessGameTests {
    private LandAccessGameTests() {}

    /** A chest pair astride a cell border is split into two single chests when the cell on one side changes hands. */
    static void splitsBorderChests(GameTestHelper helper) {
        DominionGameTests.withClaim(helper, owner -> {
            ServerLevel level = helper.getLevel();
            BlockPos base = helper.absolutePos(new BlockPos(1, 6, 1));
            int cb = Territory.grid().cellBlocks();
            int west = Math.floorDiv(base.getX(), cb) * cb, east = west + cb;
            int edge = base.getX() - west < east - base.getX() ? west : east;
            BlockPos left = new BlockPos(edge - 1, base.getY(), base.getZ()), right = left.east();
            var leftCell = Territory.cellAt(left);
            var rightCell = Territory.cellAt(right);
            Territory.claims().forceClaim(owner, leftCell);
            Territory.claims().forceClaim(owner, rightCell);
            BlockState chest = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH);
            try {
                level.setBlock(left, chest.setValue(ChestBlock.TYPE, ChestType.LEFT), 3);
                level.setBlock(right, chest.setValue(ChestBlock.TYPE, ChestType.RIGHT), 3);
                DominionGameTests.check(helper, level.getBlockState(left).getValue(ChestBlock.TYPE) == ChestType.LEFT
                        && level.getBlockState(right).getValue(ChestBlock.TYPE) == ChestType.RIGHT, "the test pair didn't pair");
                Territory.claims().forceClaim(UUID.randomUUID(), rightCell);
                DominionGameTests.check(helper, level.getBlockState(left).getValue(ChestBlock.TYPE) == ChestType.SINGLE
                        && level.getBlockState(right).getValue(ChestBlock.TYPE) == ChestType.SINGLE, "the pair astride the new border is still a pair");
            } finally {
                level.setBlock(left, Blocks.AIR.defaultBlockState(), 3);
                level.setBlock(right, Blocks.AIR.defaultBlockState(), 3);
                Territory.claims().release(rightCell);
            }
        });
        helper.succeed();
    }

    /** An open chest screen closes once the land under the chest is someone else's. */
    static void closesLostScreens(GameTestHelper helper) {
        boolean before = DominionConfig.ENFORCE_PROTECTION.getAsBoolean();
        DominionConfig.ENFORCE_PROTECTION.set(true);
        ServerLevel level = helper.getLevel();
        var p = helper.makeMockServerPlayerInLevel();
        UUID other = UUID.randomUUID();
        BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
        try {
            p.setGameMode(GameType.SURVIVAL);
            DominionGameTests.claimAround(helper, p.getUUID());
            level.setBlock(pos, Blocks.CHEST.defaultBlockState(), 3);
            p.openMenu(level.getBlockState(pos).getMenuProvider(level, pos));
            DominionGameTests.check(helper, p.containerMenu != p.inventoryMenu, "the chest didn't open");
            LandAccess.watch(p, p.containerMenu, pos);
            LandAccess.closeLostScreens(level.getServer());
            DominionGameTests.check(helper, p.containerMenu != p.inventoryMenu, "the owner's own chest screen closed");
            Territory.claims().forceClaim(other, Territory.cellAt(pos));
            LandAccess.closeLostScreens(level.getServer());
            DominionGameTests.check(helper, p.containerMenu == p.inventoryMenu, "the screen stayed open after the land changed hands");
        } finally {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
            Territory.claims().releaseAll(p.getUUID());
            Territory.claims().releaseAll(other);
            level.getServer().getPlayerList().remove(p);
            DominionConfig.ENFORCE_PROTECTION.set(before);
        }
        helper.succeed();
    }

    /** A copper golem built on someone's land uses only containers on that land: not a neighbour's, not the wild's. */
    static void copperGolemsKeepToTheirLand(GameTestHelper helper) {
        DominionGameTests.withClaim(helper, owner -> {
            var golem = helper.spawn(net.minecraft.world.entity.EntityTypes.COPPER_GOLEM, new BlockPos(1, 1, 1));
            BlockPos mine = helper.absolutePos(new BlockPos(1, 1, 2));
            BlockPos far = mine.offset(5000, 0, 0);
            var farCell = Territory.cellAt(far);
            try {
                DominionGameTests.check(helper, LandAccess.copperGolemMayUse(golem, mine), "the golem can't use a chest on its own land");
                DominionGameTests.check(helper, !LandAccess.copperGolemMayUse(golem, far), "the golem uses a chest in the wilderness");
                Territory.claims().forceClaim(UUID.randomUUID(), farCell);
                DominionGameTests.check(helper, !LandAccess.copperGolemMayUse(golem, far), "the golem uses a chest on a neighbour's land");
            } finally {
                Territory.claims().release(farCell);
                golem.discard();
            }
        });
        helper.succeed();
    }
}
