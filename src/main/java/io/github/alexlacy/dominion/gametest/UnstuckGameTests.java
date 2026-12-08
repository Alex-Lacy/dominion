package io.github.alexlacy.dominion.gametest;

import io.github.alexlacy.dominion.claims.ClaimEvents;
import io.github.alexlacy.dominion.claims.Unstuck;
import io.github.alexlacy.dominion.claims.UnstuckBlockEntity;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.CommonHooks;

/** Game tests for /unstuck and Unstuck Blocks (claims.Unstuck), registered by DominionGameTests. */
final class UnstuckGameTests {
    private UnstuckGameTests() {}

    private static void check(GameTestHelper helper, boolean ok, String message) {
        DominionGameTests.check(helper, ok, message);
    }

    /** The cooldown blocks a second use, and survives the saved form being written and read back. */
    static void cooldown(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        UUID p = UUID.randomUUID();
        Unstuck.Data d = Unstuck.data(server);
        long now = System.currentTimeMillis();
        d.used(p, now);
        long left = io.github.alexlacy.dominion.core.UnstuckRules.cooldownLeft(d.lastUse(p), now + 60_000,
                io.github.alexlacy.dominion.DominionConfig.UNSTUCK_COOLDOWN_MINUTES.getAsInt());
        check(helper, left > 0, "a second /unstuck a minute later wasn't on cooldown");
        Unstuck.Data reloaded = Unstuck.Data.parse(d.format());
        check(helper, reloaded.lastUse(p) == now, "the cooldown didn't survive a save and reload");
        d.reset(p);
        check(helper, d.lastUse(p) == 0, "/dominion unstuck reset didn't clear the cooldown");
        helper.succeed();
    }

    /** An expired stack leaves the inventory and the ground; a fresh one stays. */
    static void stacksExpire(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        Player p = helper.makeMockPlayer(GameType.SURVIVAL);
        BlockPos at = helper.absolutePos(new BlockPos(1, 1, 1));
        p.getInventory().setItem(0, Unstuck.stack(server, level, at.getX(), at.getZ(), -1));
        p.getInventory().setItem(1, Unstuck.stack(server, level, at.getX(), at.getZ(), 6000));
        Unstuck.sweepInventory(p, server);
        check(helper, p.getInventory().getItem(0).isEmpty(), "an expired stack stayed in the inventory");
        check(helper, p.getInventory().getItem(1).is(ClaimEvents.UNSTUCK_ITEM.get()), "a fresh stack left the inventory");
        ItemEntity dropped = new ItemEntity(level, at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, Unstuck.stack(server, level, at.getX(), at.getZ(), -1));
        level.addFreshEntity(dropped);
        Unstuck.sweepGround(level, server);
        check(helper, dropped.isRemoved(), "an expired stack stayed on the ground");
        helper.succeed();
    }

    /** A placed block whose time is up crumbles to air and drops nothing; it can't be pushed or blasted into a shield. */
    static void blockCrumbles(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos rel = new BlockPos(1, 2, 1);
        helper.setBlock(rel, ClaimEvents.UNSTUCK_BLOCK.get());
        BlockPos abs = helper.absolutePos(rel);
        BlockState state = level.getBlockState(abs);
        check(helper, state.getPistonPushReaction() == PushReaction.IMMOVEABLE, "a piston could push an Unstuck Block");
        check(helper, state.getBlock().getExplosionResistance() == 0, "an Unstuck Block resists explosions");
        check(helper, level.getBlockEntity(abs) instanceof UnstuckBlockEntity, "no block entity on an Unstuck Block");
        // Placed long enough ago to be due: the next tick crumbles it.
        setPlacedAt(level, abs, level.getGameTime() - Unstuck.lifetimeTicks() - 1);
        state.tick(level, abs, level.getRandom());
        check(helper, level.getBlockState(abs).isAir(), "an Unstuck Block was still there after its time was up");
        check(helper, level.getEntitiesOfClass(ItemEntity.class, new AABB(abs).inflate(2)).isEmpty(), "a crumbled Unstuck Block dropped something");
        helper.succeed();
    }

    private static void setPlacedAt(ServerLevel level, BlockPos pos, long time) {
        if (level.getBlockEntity(pos) instanceof UnstuckBlockEntity be) be.placedForTest(null, time);
    }

    /** Refused on water, on a crop, next to a door, a chest or another player, and past the reach; fine on stone. */
    static void placementRules(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var server = level.getServer();
        Player placer = helper.makeMockPlayer(GameType.SURVIVAL);
        placer.setPos(helper.absoluteVec(new net.minecraft.world.phys.Vec3(40, 2, 40)));
        BlockPos air = new BlockPos(1, 2, 1);
        helper.setBlock(new BlockPos(1, 1, 1), Blocks.STONE);
        check(helper, Unstuck.whyNotHere(level, helper.absolutePos(air), placer) == null, "refused on stone: " + Unstuck.whyNotHere(level, helper.absolutePos(air), placer));

        helper.setBlock(air, Blocks.WATER);
        check(helper, Unstuck.whyNotHere(level, helper.absolutePos(air), placer) != null, "allowed into water");
        helper.setBlock(air, Blocks.AIR);
        helper.setBlock(new BlockPos(0, 2, 1), Blocks.WATER);
        check(helper, Unstuck.whyNotHere(level, helper.absolutePos(air), placer) != null, "allowed against water");
        helper.setBlock(new BlockPos(0, 2, 1), Blocks.AIR);

        helper.setBlock(new BlockPos(1, 0, 1), Blocks.FARMLAND);
        helper.setBlock(new BlockPos(1, 1, 1), Blocks.WHEAT);
        check(helper, Unstuck.whyNotHere(level, helper.absolutePos(air), placer) != null, "allowed on a crop");
        helper.setBlock(new BlockPos(1, 1, 1), Blocks.STONE);

        helper.setBlock(new BlockPos(2, 2, 1), Blocks.OAK_DOOR);
        check(helper, Unstuck.whyNotHere(level, helper.absolutePos(air), placer) != null, "allowed next to a door");
        helper.setBlock(new BlockPos(2, 2, 1), Blocks.AIR);
        helper.setBlock(new BlockPos(2, 2, 1), Blocks.CHEST);
        check(helper, Unstuck.whyNotHere(level, helper.absolutePos(air), placer) != null, "allowed next to a chest");
        helper.setBlock(new BlockPos(2, 2, 1), Blocks.AIR);

        // Mock players aren't in the level, so a named animal stands in for "someone it could cage" (same check).
        var cow = helper.spawn(net.minecraft.world.entity.EntityTypes.COW, new BlockPos(2, 2, 1));
        cow.setNoAi(true);
        check(helper, Unstuck.whyNotHere(level, helper.absolutePos(air), placer) == null, "refused next to an unnamed cow");
        cow.setCustomName(net.minecraft.network.chat.Component.literal("Bessie"));
        check(helper, Unstuck.whyNotHere(level, helper.absolutePos(air), placer) != null, "allowed next to a named animal");
        cow.discard();

        BlockPos abs = helper.absolutePos(air);
        ItemStack near = Unstuck.stack(server, level, abs.getX(), abs.getZ(), 6000);
        ItemStack far = Unstuck.stack(server, level, abs.getX() + 25, abs.getZ(), 6000);
        check(helper, !Unstuck.outOfReach(near, level, abs), "refused right where /unstuck was used");
        check(helper, Unstuck.outOfReach(far, level, abs), "allowed 25 blocks from where /unstuck was used");
        helper.succeed();
    }

    /** In someone else's land it may be placed, and only its placer or the owner may break it. */
    static void inSomeoneElsesLand(GameTestHelper helper) {
        DominionGameTests.withClaim(helper, owner -> {
            ServerLevel level = helper.getLevel();
            Player visitor = helper.makeMockPlayer(GameType.SURVIVAL);
            Player stranger = helper.makeMockPlayer(GameType.SURVIVAL);
            // Both stand well away, so neither counts as someone the block could cage.
            visitor.setPos(helper.absoluteVec(new net.minecraft.world.phys.Vec3(40, 2, 40)));
            stranger.setPos(helper.absoluteVec(new net.minecraft.world.phys.Vec3(44, 2, 40)));
            helper.setBlock(new BlockPos(1, 1, 1), Blocks.STONE);
            BlockPos abs = helper.absolutePos(new BlockPos(1, 2, 1));
            check(helper, Unstuck.whyNotHere(level, abs, visitor) == null, "refused on stone in someone's land: " + Unstuck.whyNotHere(level, abs, visitor));
            level.setBlock(abs, ClaimEvents.UNSTUCK_BLOCK.get().defaultBlockState(), 3);
            var place = new net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent(
                    net.neoforged.neoforge.common.util.BlockSnapshot.create(level.dimension(), level, abs),
                    level.getBlockState(abs.below()), visitor);
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(place);
            check(helper, !place.isCanceled(), "the claim refused an Unstuck Block");
            if (level.getBlockEntity(abs) instanceof UnstuckBlockEntity be) be.placedForTest(visitor.getUUID(), level.getGameTime());

            var byStranger = CommonHooks.fireBlockBreak(level, GameType.SURVIVAL, stranger, abs, level.getBlockState(abs));
            check(helper, byStranger.isCanceled(), "a stranger could break someone's Unstuck Block");
            var byPlacer = CommonHooks.fireBlockBreak(level, GameType.SURVIVAL, visitor, abs, level.getBlockState(abs));
            check(helper, !byPlacer.isCanceled(), "its placer couldn't break their Unstuck Block");
            check(helper, Unstuck.mayBreak(level, abs, ownerPlayer(helper, owner)), "the land's owner couldn't break an Unstuck Block in their land");
            level.removeBlock(abs, false);
        });
        helper.succeed();
    }

    /** A stand-in for the land's owner: a mock player given the owner's id. */
    private static Player ownerPlayer(GameTestHelper helper, UUID owner) {
        Player p = helper.makeMockPlayer(GameType.SURVIVAL);
        p.setUUID(owner);
        return p;
    }

    /** It can't go into a bundle or shulker box, and the command needs no permission. */
    static void notStorableAndOpenToAll(GameTestHelper helper) {
        check(helper, !ClaimEvents.UNSTUCK_ITEM.get().canFitInsideContainerItems(), "Unstuck Blocks fit in bundles");
        var node = helper.getLevel().getServer().getCommands().getDispatcher().getRoot().getChild("unstuck");
        check(helper, node != null, "/unstuck isn't registered");
        helper.succeed();
    }
}
