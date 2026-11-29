package io.github.alexlacy.dominion.claims;

import io.github.alexlacy.dominion.planner.ContinentPlan;
import io.github.alexlacy.dominion.worldgen.ActivePlan;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * The dowsing rod: use it and pillars of light rise over every ore vein within {@link #RANGE} blocks for
 * {@link #SHOW_SECONDS} seconds, seen only by you. It doesn't say which ore. It breaks after {@link #USES} uses.
 */
public class DowsingRodItem extends Item {
    /** Uses before it breaks: a handful for finding a home and a few veins, then craft another. */
    public static final int USES = 12;
    public static final int RANGE = 192, SHOW_SECONDS = 20, PILLAR = 40;

    private record Showing(long until, List<long[]> spots) {}

    private static final Map<UUID, Showing> SHOWING = new HashMap<>();

    public DowsingRodItem(Item.Properties p) {
        super(p);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (!(player instanceof ServerPlayer p)) return InteractionResult.SUCCESS;
        ContinentPlan plan = ActivePlan.get();
        if (plan == null || p.level().dimension() != Level.OVERWORLD) {
            p.sendOverlayMessage(Component.literal("The rod only stirs in a Dominion overworld.").withStyle(ChatFormatting.GRAY));
            return InteractionResult.FAIL;
        }
        List<long[]> spots = new ArrayList<>();
        for (var set : plan.veinChunks().values()) {
            for (long c : set) {
                int x = (int) ContinentPlan.unpackX(c) * 16 + 8, z = (int) ContinentPlan.unpackZ(c) * 16 + 8;
                double dx = x - p.getX(), dz = z - p.getZ();
                if (dx * dx + dz * dz <= (double) RANGE * RANGE) spots.add(new long[] {x, z});
            }
        }
        p.getCooldowns().addCooldown(p.getItemInHand(hand), 40); // just enough to stop a double click spending two uses
        p.getItemInHand(hand).hurtAndBreak(1, p, hand == InteractionHand.MAIN_HAND
                ? net.minecraft.world.entity.EquipmentSlot.MAINHAND : net.minecraft.world.entity.EquipmentSlot.OFFHAND);
        if (spots.isEmpty()) {
            p.sendOverlayMessage(Component.literal("The rod is still: no ore vein within " + RANGE + " blocks.").withStyle(ChatFormatting.GRAY));
            return InteractionResult.SUCCESS_SERVER;
        }
        SHOWING.put(p.getUUID(), new Showing(p.level().getGameTime() + SHOW_SECONDS * 20L, spots));
        p.sendOverlayMessage(Component.literal("The rod tugs: " + spots.size() + (spots.size() == 1 ? " vein" : " veins")
                + " within " + RANGE + " blocks, marked by pillars of light.").withStyle(ChatFormatting.AQUA));
        return InteractionResult.SUCCESS_SERVER;
    }

    /** Every half second, redraws the pillars for whoever is dowsing. Called from the server tick. */
    public static void tick(MinecraftServer server) {
        if (SHOWING.isEmpty() || server.getTickCount() % 10 != 0) return;
        ServerLevel level = server.overworld();
        long now = level.getGameTime();
        SHOWING.entrySet().removeIf(e -> {
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            if (p == null || now > e.getValue().until() || p.level() != level) return true;
            for (long[] s : e.getValue().spots()) {
                int x = (int) s[0], z = (int) s[1];
                // Unloaded far columns have no height yet: start the pillar at sea level there.
                int y = level.hasChunk(x >> 4, z >> 4) ? level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) : level.getSeaLevel();
                for (int k = 0; k < PILLAR; k += 2) {
                    level.sendParticles(p, ParticleTypes.END_ROD, true, true, x + 0.5, y + k, z + 0.5, 1, 0.1, 0.5, 0.1, 0.0);
                }
            }
            return false;
        });
    }
}
