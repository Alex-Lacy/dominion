package dominion.claims;

import dominion.Territory;
import dominion.core.CellPos;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

/**
 * Keeping access to containers in step with the land when it changes hands or a treaty ends:
 * <ul>
 * <li>A chest pair left astride a border (by a siege, a deed, land going back to the wild) is split into two single
 * chests, so neither owner opens the other's half. Done for the loaded chunks of a cell as it changes owner, and
 * for any other pair the moment someone uses it.
 * <li>An open container screen closes once its user may no longer use the block (the land changed owner, or a
 * treaty dropped below Trust).
 * <li>A copper golem keeps to the land it was built on, like a tin golem: it only takes from and delivers to
 * containers on that owner's land, and none in the wilderness.
 * </ul>
 */
public final class LandAccess {
    private LandAccess() {}

    public static void register(IEventBus gameBus) {
        dominion.core.ClaimMap.ownerChanged = LandAccess::cellChanged;
        gameBus.addListener(EventPriority.LOWEST, LandAccess::onUse);
        gameBus.addListener(LandAccess::onOpen);
        gameBus.addListener(LandAccess::onTick);
        gameBus.addListener(LandAccess::onJoin);
    }

    // ------------------------------------------------------------------ chest pairs astride a border

    private static void cellChanged(CellPos cell) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null || !server.isSameThread()) return;
        ServerLevel level = server.overworld();
        if (level == null || !Territory.rulesApply(level)) return;
        int cb = Territory.grid().cellBlocks();
        int x0 = cell.x() * cb, z0 = cell.z() * cb;
        for (int cx = x0 >> 4; cx <= (x0 + cb - 1) >> 4; cx++) {
            for (int cz = z0 >> 4; cz <= (z0 + cb - 1) >> 4; cz++) {
                var chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (BlockPos p : java.util.List.copyOf(chunk.getBlockEntities().keySet())) {
                    if (chunk.getBlockEntity(p) instanceof ChestBlockEntity) splitIfAstride(level, p);
                }
            }
        }
    }

    /** Splits the chest pair at pos into two single chests if its halves stand on different owners' land. */
    public static boolean splitIfAstride(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof ChestBlock) || state.getValue(ChestBlock.TYPE) == ChestType.SINGLE) return false;
        BlockPos other = ChestBlock.getConnectedBlockPos(pos, state);
        if (Territory.ownerAt(pos).equals(Territory.ownerAt(other))) return false;
        BlockState otherState = level.getBlockState(other);
        level.setBlock(pos, state.setValue(ChestBlock.TYPE, ChestType.SINGLE), 3);
        if (otherState.getBlock() instanceof ChestBlock) level.setBlock(other, otherState.setValue(ChestBlock.TYPE, ChestType.SINGLE), 3);
        return true;
    }

    // ------------------------------------------------------------------ open screens

    /** The screen a player opened by using a block, and that block. */
    private record Watched(AbstractContainerMenu menu, BlockPos pos) {}

    private static final Map<UUID, BlockPos> LAST_USED = new ConcurrentHashMap<>();
    private static final Map<UUID, Watched> OPEN = new ConcurrentHashMap<>();

    private static void onUse(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || event.isCanceled() || !Territory.rulesApply(event.getLevel())) return;
        splitIfAstride(event.getLevel(), event.getPos());
        LAST_USED.put(p.getUUID(), event.getPos().immutable());
    }

    private static void onOpen(PlayerContainerEvent.Open event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        BlockPos pos = LAST_USED.remove(p.getUUID());
        if (pos != null) watch(p, event.getContainer(), pos);
    }

    /** Watches an open screen: it closes once the player may no longer use the block at pos. */
    public static void watch(ServerPlayer player, AbstractContainerMenu menu, BlockPos pos) {
        OPEN.put(player.getUUID(), new Watched(menu, pos.immutable()));
    }

    private static void onTick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % 10 == 0) closeLostScreens(event.getServer());
    }

    /** Closes every watched screen whose player has lost the use of its block. */
    public static void closeLostScreens(MinecraftServer server) {
        if (OPEN.isEmpty()) return;
        for (var e : java.util.List.copyOf(OPEN.entrySet())) {
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            Watched w = e.getValue();
            if (p == null || p.containerMenu != w.menu()) {
                OPEN.remove(e.getKey());
                continue;
            }
            if (!Territory.canUse(p.level(), w.pos(), p)) {
                OPEN.remove(e.getKey());
                p.closeContainer();
            }
        }
    }

    // ------------------------------------------------------------------ copper golems

    /** Saved on each copper golem: the owner of the land it was built on ("" for the wilderness). */
    private static final String HOME_OWNER = "dominion_home_owner";

    private static void onJoin(EntityJoinLevelEvent event) {
        if (event.getEntity() instanceof CopperGolem golem && !event.getLevel().isClientSide()) homeOwner(golem);
    }

    /** The owner of the land the golem was built on, noted the first time it's seen; empty for the wilderness. */
    static Optional<UUID> homeOwner(Entity golem) {
        var data = golem.getPersistentData();
        if (!data.contains(HOME_OWNER)) {
            data.putString(HOME_OWNER, Territory.ownerAt(golem.blockPosition()).map(UUID::toString).orElse(""));
        }
        String s = data.getStringOr(HOME_OWNER, "");
        return s.isEmpty() ? Optional.empty() : Optional.of(UUID.fromString(s));
    }

    /**
     * May this copper golem take from or deliver to the container at pos? Only on the land of whoever owned the land
     * it was built on, as for tin golems; never in the wilderness. Always where claim rules don't apply.
     */
    public static boolean copperGolemMayUse(Entity golem, BlockPos pos) {
        if (!Territory.claimsLive(golem.level())) return true;
        Optional<UUID> home = homeOwner(golem);
        return home.isPresent() && home.equals(Territory.ownerAt(pos));
    }
}
