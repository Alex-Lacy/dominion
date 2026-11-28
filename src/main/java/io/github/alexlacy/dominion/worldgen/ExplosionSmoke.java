package io.github.alexlacy.dominion.worldgen;

import io.github.alexlacy.dominion.DominionConfig;
import io.github.alexlacy.dominion.Territory;
import io.github.alexlacy.dominion.core.CellPos;
import io.github.alexlacy.dominion.core.ClaimMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

import java.util.UUID;

/**
 * Explosions the way the game sets them off (TNT as PrimedTnt does it, a creeper as itself), in a real
 * Dominion world, against a 7x7x7 dirt cube in the sky: who may break what in their land, the wilderness and
 * across a border. Also checks protection is on, even with a config file from before build 40 that says off.
 */
public final class ExplosionSmoke {
    private ExplosionSmoke() {}

    private static final int R = 3;
    private static final int Y = 220;

    public static boolean run(ServerLevel level, StringBuilder out) {
        boolean on = DominionConfig.ENFORCE_PROTECTION.getAsBoolean();
        out.append("protection on at start: ").append(on).append(" (the smoke config file holds the old enforceProtection = false)\n");
        boolean ok = on;

        var grid = Territory.grid();
        int size = grid.cellBlocks();
        var ownerPlayer = net.neoforged.neoforge.common.util.FakePlayerFactory.get(level,
                new com.mojang.authlib.GameProfile(UUID.nameUUIDFromBytes("dominion-boom-owner".getBytes()), "boom_owner"));
        var outsider = net.neoforged.neoforge.common.util.FakePlayerFactory.get(level,
                new com.mojang.authlib.GameProfile(UUID.nameUUIDFromBytes("dominion-boom-outsider".getBytes()), "boom_outsider"));
        ownerPlayer.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        outsider.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        UUID neighbour = UUID.nameUUIDFromBytes("dominion-boom-neighbour".getBytes());

        // Far from the smoke's own claims: the owner's cell, a neighbour's cell east of it, wilderness two cells west.
        CellPos mine = grid.cellOfBlock(40 * size, 40 * size);
        CellPos theirs = new CellPos(mine.x() + 1, mine.z());
        int midX = mine.x() * size + size / 2, midZ = mine.z() * size + size / 2;
        BlockPos inLand = new BlockPos(midX, Y, midZ);
        BlockPos inWild = new BlockPos(midX - 2 * size, Y, midZ);
        BlockPos atBorder = new BlockPos(mine.x() * size + size - 2, Y, midZ);

        ClaimMap realMap = Territory.claims();
        ClaimMap test = new ClaimMap();
        test.forceClaim(ownerPlayer.getUUID(), mine);
        test.forceClaim(neighbour, theirs);
        boolean before = on;
        Territory.bind(test, grid);
        try {
            DominionConfig.ENFORCE_PROTECTION.set(true);
            ok &= expect(out, "owner's TNT in their land", level, inLand, tnt(level, inLand, ownerPlayer), true);
            ok &= expect(out, "outsider's TNT in someone's land", level, inLand, tnt(level, inLand, outsider), false);
            ok &= expect(out, "dispenser TNT (no one lit it) in someone's land", level, inLand, tnt(level, inLand, null), true);
            ok &= expect(out, "creeper chasing no one in someone's land", level, inLand, creeper(level, inLand, null), true);
            // Who it's chasing (real players only: fake ones can't be targeted), straight through the rule.
            boolean chasingOwner = Territory.mobBlastMayBreak(inLand, ownerPlayer.getUUID()), chasingOutsider = Territory.mobBlastMayBreak(inLand, outsider.getUUID());
            out.append("explosion: creeper chasing the owner may break their land ").append(chasingOwner)
                    .append(", chasing an outsider may break it ").append(chasingOutsider).append(chasingOwner && !chasingOutsider ? "" : " FAIL").append('\n');
            ok &= chasingOwner && !chasingOutsider;
            ok &= expect(out, "owner's TNT in the wilderness", level, inWild, tnt(level, inWild, ownerPlayer), false);
            ok &= expect(out, "outsider's TNT in the wilderness", level, inWild, tnt(level, inWild, outsider), false);
            ok &= expect(out, "dispenser TNT in the wilderness", level, inWild, tnt(level, inWild, null), false);
            ok &= expect(out, "creeper in the wilderness", level, inWild, creeper(level, inWild, null), true);
            // At the border: the owner's TNT may open their side, never the neighbour's.
            int[] mineSide = new int[1], theirSide = new int[1];
            boom(level, atBorder, tnt(level, atBorder, ownerPlayer), pos -> {
                if (grid.cellOfBlock(pos.getX(), pos.getZ()).equals(theirs)) theirSide[0]++; else mineSide[0]++;
            });
            out.append("explosion: owner's TNT 2 blocks from a neighbour's land: broke ").append(mineSide[0])
                    .append(" on their side, ").append(theirSide[0]).append(" on the neighbour's\n");
            ok &= mineSide[0] > 0 && theirSide[0] == 0;
            int dispTheirs[] = new int[1];
            boom(level, atBorder, tnt(level, atBorder, null), pos -> {
                if (grid.cellOfBlock(pos.getX(), pos.getZ()).equals(theirs)) dispTheirs[0]++;
            });
            out.append("explosion: dispenser TNT 2 blocks from a neighbour's land: broke ").append(dispTheirs[0]).append(" on the neighbour's\n");
            ok &= dispTheirs[0] == 0;
            // Control: with protection off the same blast does break, so the rig really tests something.
            DominionConfig.ENFORCE_PROTECTION.set(false);
            ok &= expect(out, "control, protection off: outsider's TNT in someone's land", level, inLand, tnt(level, inLand, outsider), true);
        } finally {
            DominionConfig.ENFORCE_PROTECTION.set(before);
            Territory.bind(realMap, grid);
        }
        return ok;
    }

    private static boolean expect(StringBuilder out, String what, ServerLevel level, BlockPos at, Entity source, boolean shouldBreak) {
        int[] broke = new int[1];
        boom(level, at, source, pos -> broke[0]++);
        boolean ok = shouldBreak ? broke[0] > 0 : broke[0] == 0;
        out.append("explosion: ").append(what).append(": broke ").append(broke[0]).append(" of ")
                .append((2 * R + 1) * (2 * R + 1) * (2 * R + 1) - 1).append(shouldBreak ? " (should break some)" : " (should break none)")
                .append(ok ? "" : " FAIL").append('\n');
        return ok;
    }

    /** Builds the dirt cube, lets the source explode in its middle, reports each broken block, then clears up. */
    private static void boom(ServerLevel level, BlockPos at, Entity source, java.util.function.Consumer<BlockPos> broken) {
        level.getChunk(at.getX() >> 4, at.getZ() >> 4);
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-R, -R, -R), at.offset(R, R, R))) {
            level.setBlock(p, p.equals(at) ? Blocks.AIR.defaultBlockState() : Blocks.DIRT.defaultBlockState(), 2);
        }
        if (source instanceof PrimedTnt t) {
            level.explode(t, Explosion.getDefaultDamageSource(level, t), null, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 4.0f, false, Level.ExplosionInteraction.TNT);
        } else {
            level.explode(source, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 3.0f, Level.ExplosionInteraction.MOB);
        }
        source.discard();
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-R, -R, -R), at.offset(R, R, R))) {
            if (!p.equals(at) && !level.getBlockState(p).is(Blocks.DIRT)) broken.accept(p.immutable());
            level.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
        }
        for (var item : level.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(12))) item.discard();
    }

    private static PrimedTnt tnt(ServerLevel level, BlockPos at, net.minecraft.world.entity.LivingEntity litBy) {
        return new PrimedTnt(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, litBy);
    }

    private static Entity creeper(ServerLevel level, BlockPos at, net.minecraft.world.entity.LivingEntity target) {
        var c = EntityTypes.CREEPER.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        c.setPos(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        if (target != null) c.setTarget(target);
        return c;
    }
}
