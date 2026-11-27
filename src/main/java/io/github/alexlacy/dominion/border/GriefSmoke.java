package io.github.alexlacy.dominion.border;

import io.github.alexlacy.dominion.Territory;
import io.github.alexlacy.dominion.core.CellPos;
import io.github.alexlacy.dominion.core.ClaimMap;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * Red-team routes through entities: an outsider shearing, milking, leashing or riding someone's animals,
 * looting their item frames, armor stands and chest minecarts. Each is tried through the real interact event
 * on the game bus, in someone's land and in the wilderness, by the owner and by an outsider.
 */
public final class GriefSmoke {
    private GriefSmoke() {}

    public static boolean run(ServerLevel level, StringBuilder out) {
        var grid = Territory.grid();
        int size = grid.cellBlocks();
        var owner = net.neoforged.neoforge.common.util.FakePlayerFactory.get(level,
                new com.mojang.authlib.GameProfile(UUID.nameUUIDFromBytes("dominion-grief-owner".getBytes()), "grief_owner"));
        var outsider = net.neoforged.neoforge.common.util.FakePlayerFactory.get(level,
                new com.mojang.authlib.GameProfile(UUID.nameUUIDFromBytes("dominion-grief-outsider".getBytes()), "grief_outsider"));
        owner.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        outsider.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        CellPos mine = grid.cellOfBlock(-40 * size, -40 * size);
        BlockPos inLand = new BlockPos(mine.x() * size + size / 2, 230, mine.z() * size + size / 2);
        BlockPos inWild = inLand.offset(2 * size, 0, 0);
        ClaimMap real = Territory.claims();
        ClaimMap test = new ClaimMap();
        test.forceClaim(owner.getUUID(), mine);
        boolean ok = true;
        StringBuilder line = new StringBuilder("grief: entity use (outsider in land / owner in land / outsider in wilderness):");
        Territory.bind(test, grid);
        try {
            ok &= tryAll(level, "cow", EntityTypes.COW.create(level, EntitySpawnReason.COMMAND), owner, outsider, inLand, inWild, false, line);
            ok &= tryAll(level, "sheep", EntityTypes.SHEEP.create(level, EntitySpawnReason.COMMAND), owner, outsider, inLand, inWild, false, line);
            ok &= tryAll(level, "horse", EntityTypes.HORSE.create(level, EntitySpawnReason.COMMAND), owner, outsider, inLand, inWild, false, line);
            ok &= tryAll(level, "item frame", EntityTypes.ITEM_FRAME.create(level, EntitySpawnReason.COMMAND), owner, outsider, inLand, inWild, false, line);
            ok &= tryAll(level, "armor stand", EntityTypes.ARMOR_STAND.create(level, EntitySpawnReason.COMMAND), owner, outsider, inLand, inWild, false, line);
            ok &= tryAll(level, "chest minecart", EntityTypes.CHEST_MINECART.create(level, EntitySpawnReason.COMMAND), owner, outsider, inLand, inWild, false, line);
            // Traders stay open to everyone, so trade can happen in anyone's land.
            ok &= tryAll(level, "villager", EntityTypes.VILLAGER.create(level, EntitySpawnReason.COMMAND), owner, outsider, inLand, inWild, true, line);
        } finally {
            Territory.bind(real, grid);
        }
        out.append(line).append('\n');
        return ok;
    }

    private static boolean tryAll(ServerLevel level, String name, Entity e, Player owner, Player outsider, BlockPos inLand, BlockPos inWild,
                                  boolean openToAll, StringBuilder line) {
        if (e == null) {
            line.append(' ').append(name).append(" COULD NOT SPAWN;");
            return false;
        }
        e.setPos(inLand.getX() + 0.5, inLand.getY(), inLand.getZ() + 0.5);
        boolean outsiderIn = allowed(outsider, e);
        boolean ownerIn = allowed(owner, e);
        e.setPos(inWild.getX() + 0.5, inWild.getY(), inWild.getZ() + 0.5);
        boolean outsiderWild = allowed(outsider, e);
        e.discard();
        boolean ok = outsiderIn == openToAll && ownerIn && outsiderWild;
        line.append(' ').append(name).append(' ').append(yn(outsiderIn)).append('/').append(yn(ownerIn)).append('/').append(yn(outsiderWild))
                .append(ok ? "" : " FAIL").append(';');
        return ok;
    }

    /** Posts the real interact event and reports whether it went through. */
    private static boolean allowed(Player who, Entity target) {
        var ev = new PlayerInteractEvent.EntityInteract(who, InteractionHand.MAIN_HAND, target, target.position());
        NeoForge.EVENT_BUS.post(ev);
        return !ev.isCanceled();
    }

    private static String yn(boolean b) {
        return b ? "yes" : "no";
    }
}
