package io.github.alexlacy.dominion.border;

import io.github.alexlacy.dominion.Territory;
import io.github.alexlacy.dominion.core.CellGrid;
import io.github.alexlacy.dominion.core.CellPos;
import io.github.alexlacy.dominion.core.ClaimMap;
import io.github.alexlacy.dominion.event.ProtectionEvents;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.Fluids;

/**
 * CI checks for every border rule, run by WorldgenSmoke in a real server. Each check builds a small rig
 * in the air on both sides of a border and runs the vanilla code path (a fluid tick, fire ticks, a
 * piston event, a hopper tick, a dispenser tick, portal creation, a raid), with a control rig that must
 * work, so a Minecraft update that changes a patched method shows up as a failure here.
 *
 * Layout (a test claim map, bound only while the checks run): A owns three cells in a row, B the three
 * to the east. "wa" is A's first block west to east (wilderness just west of it); "ab" is B's first block
 * (A's land just west of it).
 */
public final class BorderSmoke {
    private BorderSmoke() {}

    private static final int FLAGS = Block.UPDATE_CLIENTS;

    public static boolean run(ServerLevel level, StringBuilder out) {
        CellGrid grid = Territory.grid();
        ClaimMap realMap = Territory.claims();
        var a = net.neoforged.neoforge.common.util.FakePlayerFactory.get(level,
                new com.mojang.authlib.GameProfile(UUID.nameUUIDFromBytes("dominion-border-a".getBytes()), "border_a"));
        var b = net.neoforged.neoforge.common.util.FakePlayerFactory.get(level,
                new com.mojang.authlib.GameProfile(UUID.nameUUIDFromBytes("dominion-border-b".getBytes()), "border_b"));
        int size = grid.cellBlocks();
        CellPos c = grid.cellOfBlock(size * 3 + size / 2, size / 2);
        ClaimMap test = new ClaimMap();
        test.found(a.getUUID(), c, 0);
        test.found(b.getUUID(), new CellPos(c.x() + 3, c.z()), 0);
        Territory.bind(test, grid);
        List<String> failed = new ArrayList<>();
        try {
            int wa = (c.x() - 1) * size, ab = (c.x() + 2) * size, z = c.z() * size + size / 2;
            // Rigs in a column of their own, from y 6 up, the same in every world whether or not the
            // chunks were loaded by earlier checks.
            int surface = 0;
            for (int x : new int[] {wa - 14, wa - 6, wa, wa + 4, ab - 6, ab, ab + 4}) {
                for (int dz = -2; dz <= 2; dz++) surface = Math.max(surface, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z + dz));
            }
            int y = 6;
            out.append(String.format("border: rigs at y %d, wilderness|A at x %d, A|B at x %d, z %d%n", y, wa, ab, z));
            level.getServer().getCommands().performPrefixedCommand(level.getServer().createCommandSourceStack().withSuppressedOutput(), "weather clear");

            check(out, failed, "fluid wilderness->A", fluid(level, wa, y, z));
            check(out, failed, "fluid A->B", fluid(level, ab, y + 8, z));
            check(out, failed, "fire wilderness->A", fire(level, wa, y + 16, z, true));
            check(out, failed, "fire A->B", fire(level, ab, y + 24, z, false));
            check(out, failed, "piston pushes into A", piston(level, wa, y + 32, z));
            check(out, failed, "piston A->B", piston(level, ab, y + 40, z));
            check(out, failed, "hopper wilderness->A", hopper(level, wa, y + 48, z));
            check(out, failed, "dispenser wilderness->A", dispenser(level, wa, y + 56, z));
            check(out, failed, "lava fire event", lavaFire(level, wa, y + 64, z));
            check(out, failed, "double chest A|B", chest(level, ab, y + 72, z, b));
            check(out, failed, "bucket at A", bucket(level, wa, y + 80, z, b, a));
            check(out, failed, "portal exit", portal(level, wa, z, a, b));
            check(out, failed, "raid", raid(level, wa, z, a, b));
            // For information: the same water rig in open air above the ground.
            int open = Math.min(surface + 6, level.getMaxY() - 12);
            out.append("border: (info) water in open air at y ").append(open).append(": ").append(fluid(level, wa, open, z)).append('\n');
        } catch (RuntimeException e) {
            failed.add("exception " + e);
            out.append("border: EXCEPTION ").append(e).append('\n');
        } finally {
            Territory.bind(realMap, grid);
        }
        out.append("border: ").append(failed.isEmpty() ? "all rules hold" : "FAILED " + failed).append('\n');
        return failed.isEmpty();
    }

    private static void check(StringBuilder out, List<String> failed, String name, String result) {
        boolean ok = result.startsWith("ok");
        out.append("border: ").append(name).append(": ").append(result).append('\n');
        if (!ok) failed.add(name);
    }

    /** Clears an 11 x 5 x 5 box around (x, y, z) and lays a floor of the given block under it. */
    private static void rig(ServerLevel level, int x, int y, int z, BlockState floor) {
        for (int dx = -7; dx <= 5; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                level.setBlock(new BlockPos(x + dx, y - 1, z + dz), floor, FLAGS);
                for (int dy = 0; dy <= 4; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.AIR.defaultBlockState(), FLAGS);
            }
        }
    }

    /** Water poured just outside a border spreads along its own side but not over the border. */
    private static String fluid(ServerLevel level, int border, int y, int z) {
        rig(level, border, y, z, Blocks.STONE.defaultBlockState());
        BlockPos source = new BlockPos(border - 1, y, z);
        level.setBlock(source, Blocks.WATER.defaultBlockState(), FLAGS);
        level.getFluidState(source).tick(level, source, level.getBlockState(source));
        boolean crossed = level.getFluidState(source.east()).is(Fluids.FLOWING_WATER) || level.getFluidState(source.east()).is(Fluids.WATER);
        boolean control = !level.getFluidState(source.west()).isEmpty();
        return (!crossed && control ? "ok" : "BAD") + " (over the border: " + crossed + ", own side: " + control
                + "; source now " + level.getBlockState(source) + ", west " + level.getBlockState(source.west()) + ", below " + level.getBlockState(source.below()) + ")";
    }

    /**
     * A burning fire on netherrack next to planks on both sides: the near side burns, the far side doesn't. In the
     * wilderness the near planks count as a player's (placed), and a natural plank beside the fire must not burn.
     */
    private static String fire(ServerLevel level, int border, int y, int z, boolean wild) {
        rig(level, border, y, z, Blocks.NETHERRACK.defaultBlockState());
        BlockPos fire = new BlockPos(border - 1, y, z), across = fire.east(), near = fire.west(), natural = fire.north();
        level.setBlock(across, Blocks.OAK_PLANKS.defaultBlockState(), FLAGS);
        level.setBlock(near, Blocks.OAK_PLANKS.defaultBlockState(), FLAGS);
        var wilderness = io.github.alexlacy.dominion.claims.Wilderness.of(level);
        boolean wildRules = wild && Territory.wildernessRules(level);
        if (wildRules) {
            wilderness.placed(near, level.getGameTime());
            level.setBlock(natural, Blocks.OAK_PLANKS.defaultBlockState(), FLAGS);
        }
        // Fire only spreads near players; the fake players in this test don't count, so lift the limit while it runs.
        var rules = level.getGameRules();
        int radius = rules.get(net.minecraft.world.level.gamerules.GameRules.FIRE_SPREAD_RADIUS_AROUND_PLAYER);
        rules.set(net.minecraft.world.level.gamerules.GameRules.FIRE_SPREAD_RADIUS_AROUND_PLAYER, -1, level.getServer());
        boolean canSpread = level.canSpreadFireAround(fire);
        for (int i = 0; i < 400; i++) {
            if (!level.getBlockState(fire).is(Blocks.FIRE)) level.setBlock(fire, Blocks.FIRE.defaultBlockState(), FLAGS);
            level.getBlockState(fire).tick(level, fire, level.getRandom());
        }
        rules.set(net.minecraft.world.level.gamerules.GameRules.FIRE_SPREAD_RADIUS_AROUND_PLAYER, radius, level.getServer());
        boolean acrossBurned = !level.getBlockState(across).is(Blocks.OAK_PLANKS);
        int fireAcross = 0;
        for (int dx = 0; dx <= 3; dx++)
            for (int dy = -1; dy <= 4; dy++)
                for (int dz = -2; dz <= 2; dz++)
                    if (level.getBlockState(new BlockPos(border + dx, y + dy, z + dz)).is(Blocks.FIRE)) fireAcross++;
        boolean nearBurned = !level.getBlockState(near).is(Blocks.OAK_PLANKS);
        boolean naturalBurned = wildRules && !level.getBlockState(natural).is(Blocks.OAK_PLANKS);
        if (wildRules) {
            wilderness.forget(near);
            level.setBlock(natural, Blocks.AIR.defaultBlockState(), FLAGS);
        }
        return (!acrossBurned && fireAcross == 0 && nearBurned && !naturalBurned ? "ok" : "BAD") + " (planks over the border burned: " + acrossBurned
                + ", fires over the border: " + fireAcross + ", own side burned: " + nearBurned
                + (wildRules ? ", natural wilderness plank burned: " + naturalBurned : "") + ", fire may spread here: " + canSpread + ")";
    }

    /**
     * A piston outside a border pushing two blocks whose front one would land over it (the piston head
     * itself stays on its own side, so only the whole-structure check catches this), and a control rig
     * further from the border.
     */
    private static String piston(ServerLevel level, int border, int y, int z) {
        rig(level, border, y, z, Blocks.STONE.defaultBlockState());
        boolean blocked = pushes(level, new BlockPos(border - 3, y, z));
        boolean control = pushes(level, new BlockPos(border - 7, y, z));
        return (!blocked && control ? "ok" : "BAD") + " (pushed over the border: " + blocked + ", control pushed: " + control + ")";
    }

    private static boolean pushes(ServerLevel level, BlockPos piston) {
        level.setBlock(piston.above(), Blocks.REDSTONE_BLOCK.defaultBlockState(), FLAGS);
        BlockState state = Blocks.PISTON.defaultBlockState().setValue(PistonBaseBlock.FACING, Direction.EAST);
        level.setBlock(piston, state, FLAGS);
        level.setBlock(piston.east(), Blocks.DIRT.defaultBlockState(), FLAGS);
        level.setBlock(piston.east(2), Blocks.DIRT.defaultBlockState(), FLAGS);
        level.getBlockState(piston).triggerEvent(level, piston, 0, Direction.EAST.get3DDataValue());
        return level.getBlockState(piston.east(3)).is(Blocks.MOVING_PISTON);
    }

    /** A hopper outside a border pointing into a chest over it keeps its items; one pointing at a chest on its own side doesn't. */
    private static String hopper(ServerLevel level, int border, int y, int z) {
        rig(level, border, y, z, Blocks.STONE.defaultBlockState());
        boolean across = feeds(level, new BlockPos(border - 1, y, z), Direction.EAST);
        boolean control = feeds(level, new BlockPos(border - 4, y, z), Direction.WEST);
        return (!across && control ? "ok" : "BAD") + " (fed a chest over the border: " + across + ", control fed: " + control + ")";
    }

    private static boolean feeds(ServerLevel level, BlockPos hopperPos, Direction facing) {
        BlockPos chestPos = hopperPos.relative(facing);
        level.setBlock(chestPos, Blocks.CHEST.defaultBlockState(), FLAGS);
        BlockState state = Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, facing);
        level.setBlock(hopperPos, state, FLAGS);
        if (!(level.getBlockEntity(hopperPos) instanceof net.minecraft.world.level.block.entity.HopperBlockEntity hopper)) return false;
        hopper.setItem(0, new ItemStack(Items.COBBLESTONE, 4));
        net.minecraft.world.level.block.entity.HopperBlockEntity.pushItemsTick(level, hopperPos, state, hopper);
        return level.getBlockEntity(chestPos) instanceof net.minecraft.world.Container chest && !chest.isEmpty();
    }

    /** A dispenser outside a border with a water bucket, facing over it, pours nothing; one facing its own side does. */
    private static String dispenser(ServerLevel level, int border, int y, int z) {
        rig(level, border, y, z, Blocks.STONE.defaultBlockState());
        boolean across = pours(level, new BlockPos(border - 1, y, z), Direction.EAST);
        boolean control = pours(level, new BlockPos(border - 4, y, z), Direction.WEST);
        return (!across && control ? "ok" : "BAD") + " (poured over the border: " + across + ", control poured: " + control + ")";
    }

    private static boolean pours(ServerLevel level, BlockPos pos, Direction facing) {
        BlockState state = Blocks.DISPENSER.defaultBlockState().setValue(DispenserBlock.FACING, facing);
        level.setBlock(pos, state, FLAGS);
        if (!(level.getBlockEntity(pos) instanceof net.minecraft.world.Container box)) return false;
        box.setItem(0, new ItemStack(Items.WATER_BUCKET));
        level.getBlockState(pos).tick(level, pos, level.getRandom());
        return !level.getFluidState(pos.relative(facing)).isEmpty();
    }

    /** NeoForge's fluid-places-block event (lava lighting fires, stone from lava and water) across a border. */
    private static String lavaFire(ServerLevel level, int border, int y, int z) {
        rig(level, border, y, z, Blocks.STONE.defaultBlockState());
        BlockPos lava = new BlockPos(border - 1, y, z);
        BlockState fire = Blocks.FIRE.defaultBlockState();
        BlockState across = net.neoforged.neoforge.event.EventHooks.fireFluidPlaceBlockEvent(level, lava.east(), lava, fire);
        BlockState own = net.neoforged.neoforge.event.EventHooks.fireFluidPlaceBlockEvent(level, lava.west(), lava, fire);
        boolean blocked = across != fire, allowed = own == fire;
        return (blocked && allowed ? "ok" : "BAD") + " (refused over the border: " + blocked + ", allowed on own side: " + allowed + ")";
    }

    /** B putting a chest against A's chest across their border must not make a shared double chest. */
    private static String chest(ServerLevel level, int border, int y, int z, Player b) {
        rig(level, border, y, z, Blocks.STONE.defaultBlockState());
        BlockPos mine = new BlockPos(border - 1, y, z), theirs = new BlockPos(border, y, z);
        // Facing north, the west half of a double chest is LEFT and the east half RIGHT... whichever, the
        // connected direction must point from B's half to A's; set both and let ChestBlock say.
        BlockState single = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH);
        BlockState left = single.setValue(ChestBlock.TYPE, ChestType.LEFT), right = single.setValue(ChestBlock.TYPE, ChestType.RIGHT);
        BlockState bHalf = ChestBlock.getConnectedDirection(left) == Direction.WEST ? left : right;
        level.setBlock(mine, single, FLAGS);
        level.setBlock(theirs, bHalf, FLAGS);
        var event = new net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent(
                net.neoforged.neoforge.common.util.BlockSnapshot.create(level.dimension(), level, theirs), single, b);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(event);
        boolean sameSide = ProtectionEvents.chestJoinsAcrossBorder(level, mine.west(), bHalf);
        return (event.isCanceled() && !sameSide ? "ok" : "BAD") + " (join refused: " + event.isCanceled() + ", same-owner join refused: " + sameSide + ")";
    }

    /** B in the wilderness aiming a bucket at a wall in A's land is refused; A aiming at it is fine. */
    private static String bucket(ServerLevel level, int border, int y, int z, Player b, Player a) {
        rig(level, border, y, z, Blocks.STONE.defaultBlockState());
        level.setBlock(new BlockPos(border + 1, y + 1, z), Blocks.STONE.defaultBlockState(), FLAGS);
        b.setPos(border - 2 + 0.5, y, z + 0.5);
        b.setYRot(-90f); // facing east (players look where their head points)
        b.setYHeadRot(-90f);
        b.yHeadRotO = -90f;
        b.setXRot(0f);
        a.setPos(border - 2 + 0.5, y, z + 0.5);
        a.setYRot(-90f);
        a.setYHeadRot(-90f);
        a.yHeadRotO = -90f;
        a.setXRot(0f);
        var bucket = (net.minecraft.world.item.BucketItem) Items.WATER_BUCKET;
        boolean bRefused = !ProtectionEvents.bucketMayReach(b, bucket), aAllowed = ProtectionEvents.bucketMayReach(a, bucket);
        var hit = ProtectionEvents.bucketTarget(b, bucket);
        return (bRefused && aAllowed ? "ok" : "BAD") + " (outsider refused: " + bRefused + ", owner allowed: " + aAllowed
                + "; aimed at " + hit.getType() + " " + hit.getBlockPos().toShortString() + " from eye " + b.getEyePosition() + " looking " + b.getViewVector(1f) + ")";
    }

    /** A new exit portal: refused in A's land for B, built for A, and one aimed just outside A's land stays outside it. */
    private static String portal(ServerLevel level, int border, int z, Player a, Player b) {
        var forcer = level.getPortalForcer();
        int inX = border + 40, outX = border - 2;
        BlockPos inside = new BlockPos(inX, level.getHeight(Heightmap.Types.MOTION_BLOCKING, inX, z), z);
        BlockPos outside = new BlockPos(outX, level.getHeight(Heightmap.Types.MOTION_BLOCKING, outX, z), z);
        boolean bRefused = BorderRules.withTraveller(b, () -> forcer.createPortal(inside, Direction.Axis.X)).isEmpty();
        var forA = BorderRules.withTraveller(a, () -> forcer.createPortal(inside.south(16), Direction.Axis.X));
        var nearBorder = BorderRules.withTraveller(b, () -> forcer.createPortal(outside, Direction.Axis.Z));
        boolean staysOut = nearBorder.isPresent();
        String where = "none";
        if (nearBorder.isPresent()) {
            BlockPos m = nearBorder.get().minCorner;
            where = m.toShortString();
            for (BlockPos p : BlockPos.betweenClosed(m.offset(-4, -2, -4), m.offset(4, 5, 4))) {
                var st = level.getBlockState(p);
                if ((st.is(Blocks.OBSIDIAN) || st.is(Blocks.NETHER_PORTAL)) && Territory.ownerAt(p).isPresent()) {
                    staysOut = false;
                    where += " (portal block at " + p.toShortString() + " is claimed)";
                    break;
                }
            }
        }
        return (bRefused && forA.isPresent() && staysOut ? "ok" : "BAD") + " (refused for an outsider: " + bRefused
                + ", built for the owner: " + forA.isPresent() + ", one aimed at the border stays outside: " + staysOut + " at " + where + ")";
    }

    /** B's bad omen can't start a raid in A's land or beside a village there; A's can, and so can B's in the plain wilderness (control raids are stopped at once). */
    private static String raid(ServerLevel level, int border, int z, net.minecraft.server.level.ServerPlayer a, net.minecraft.server.level.ServerPlayer b) {
        BlockPos inA = new BlockPos(border + 20, level.getHeight(Heightmap.Types.MOTION_BLOCKING, border + 20, z), z);
        var refused = level.getRaids().createOrExtendRaid(b, inA);
        var own = level.getRaids().createOrExtendRaid(a, inA);
        if (own != null) own.stop();
        // Standing in the wilderness beside A's village: refused while the bell is there, allowed once it's gone.
        BlockPos wild = new BlockPos(border - 12, level.getHeight(Heightmap.Types.MOTION_BLOCKING, border - 12, z), z);
        BlockPos bell = new BlockPos(border + 6, wild.getY() + 3, z);
        var before = level.getBlockState(bell);
        level.setBlock(bell, net.minecraft.world.level.block.Blocks.BELL.defaultBlockState(), 3);
        var besideVillage = level.getRaids().createOrExtendRaid(b, wild);
        if (besideVillage != null) besideVillage.stop();
        level.setBlock(bell, before, 3);
        var wildOnly = level.getRaids().createOrExtendRaid(b, wild);
        if (wildOnly != null) wildOnly.stop();
        boolean ok = refused == null && own != null && besideVillage == null && wildOnly != null;
        return (ok ? "ok" : "BAD") + " (outsider's raid refused: " + (refused == null) + ", owner's raid started: " + (own != null)
                + ", outsider beside A's village refused: " + (besideVillage == null) + ", outsider in the plain wilderness started: " + (wildOnly != null) + ")";
    }
}
