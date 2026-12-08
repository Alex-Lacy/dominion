package io.github.alexlacy.dominion.worldgen;

import io.github.alexlacy.dominion.claims.Claims;
import io.github.alexlacy.dominion.core.Scarcity;
import io.github.alexlacy.dominion.planner.ContinentPlan;
import io.github.alexlacy.dominion.planner.HomeLocator;
import io.github.alexlacy.dominion.scarcity.GrowthRules;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import org.jspecify.annotations.Nullable;

/**
 * Wild homes: every home supplies its own seeds. A patch of carrots, potatoes, beetroot or sweet berries
 * (and melons where vanilla places none) in a home biome of that crop, read from scarcity.txt at run time, so
 * the homes in the data are the homes in the world. About {@link #PER_REGION} patches per home region at every
 * world size: each chunk rolls region chunks / 6. Crops sit on a little farmland so they stay put; berries and
 * melons sit on the grass. Ground must be grass or podzol (snowy or not); a snow layer on top is replaced.
 * <p>
 * Cocoa: pods on the jungle logs of a cocoa home whose vanilla trees carry none (bamboo jungle).
 * Only in Dominion worlds (the biome modifier is wrapped) and only where the plan is active.
 */
public final class WildPatchFeature extends Feature<NoneFeatureConfiguration> {
    /** Patches per home region, whatever the region's size. */
    public static final double PER_REGION = 6;

    public enum Kind { CROP, BUSH, BLOCK, COCOA }

    /** Biomes whose vanilla features already place melons, berry bushes or cocoa-bearing jungle trees. */
    public static final Set<String> VANILLA_MELONS = Set.of("minecraft:jungle", "minecraft:sparse_jungle", "minecraft:bamboo_jungle");
    public static final Set<String> VANILLA_BERRIES = Set.of("minecraft:taiga", "minecraft:old_growth_pine_taiga",
            "minecraft:old_growth_spruce_taiga", "minecraft:snowy_taiga");
    public static final Set<String> VANILLA_COCOA = Set.of("minecraft:jungle", "minecraft:sparse_jungle");

    private final Kind kind;
    private final String item;
    private final Block block;
    /** Homes where vanilla already places this, so the patch isn't needed there. */
    private final Set<String> vanilla;

    public WildPatchFeature(Kind kind, String item, Block block, Set<String> vanilla) {
        super(NoneFeatureConfiguration.CODEC);
        this.kind = kind;
        this.item = item;
        this.block = block;
        this.vanilla = vanilla;
    }

    private static @Nullable HomeLocator locator;
    private static @Nullable ContinentPlan locatorPlan;

    private static @Nullable HomeLocator locator() {
        ContinentPlan plan = ActivePlan.get();
        if (plan == null) return null;
        if (locatorPlan != plan) {
            locator = new HomeLocator(plan, Claims.economy());
            locatorPlan = plan;
        }
        return locator;
    }

    /** This feature's homes: the crop's growing homes, or the item's homes. */
    public @Nullable List<String> homes() {
        Scarcity s = GrowthRules.scarcity();
        List<String> h = s.crops().get(item);
        return h != null ? h : s.itemHomes(item);
    }

    /** True if a patch may go in this home biome and band (it's a home, and vanilla doesn't place one there already). */
    public boolean wanted(String biome, String band) {
        List<String> h = homes();
        return h != null && Scarcity.isHome(h, biome, band) && !vanilla.contains(biome);
    }

    /** Chance per chunk: about {@link #PER_REGION} patches over a region of this size. */
    public static double chancePerChunk(int regionSizeBlocks) {
        double chunks = Math.max(1, (regionSizeBlocks / 16.0) * (regionSizeBlocks / 16.0));
        return Math.min(1, PER_REGION / chunks);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        HomeLocator loc = locator();
        ContinentPlan plan = ActivePlan.get();
        if (loc == null || plan == null) return false;
        WorldGenLevel level = ctx.level();
        RandomSource random = ctx.random();
        BlockPos origin = ctx.origin();
        if (kind == Kind.COCOA) {
            HomeLocator.Place p = loc.at(origin.getX() + 8, origin.getZ() + 8);
            return wanted(p.biome(), p.band()) && cocoa(level, random, origin);
        }
        if (random.nextDouble() >= chancePerChunk(plan.config().regionSizeBlocks())) return false;
        int x = origin.getX() + random.nextInt(16), z = origin.getZ() + random.nextInt(16);
        HomeLocator.Place p = loc.at(x, z);
        if (!wanted(p.biome(), p.band())) return false;
        int placed = 0, want = kind == Kind.BLOCK ? 3 + random.nextInt(3) : 6 + random.nextInt(5);
        for (int i = 0; i < want * 4 && placed < want; i++) {
            int px = x + random.nextInt(7) - 3, pz = z + random.nextInt(7) - 3;
            if (plant(level, random, px, pz)) placed++;
        }
        return placed > 0;
    }

    /** One plant at the top of this column, if the ground suits it. */
    private boolean plant(WorldGenLevel level, RandomSource random, int x, int z) {
        BlockPos at = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
        BlockPos ground = at.below();
        if (level.getBlockState(ground).is(Blocks.SNOW)) {
            at = ground;
            ground = at.below();
        }
        BlockState below = level.getBlockState(ground), here = level.getBlockState(at);
        if (!(below.is(Blocks.GRASS_BLOCK) || below.is(Blocks.PODZOL))) return false;
        if (!(here.isAir() || here.is(Blocks.SNOW))) return false;
        switch (kind) {
            case CROP -> {
                CropBlock crop = (CropBlock) block;
                int max = crop.getMaxAge();
                level.setBlock(ground, Blocks.FARMLAND.defaultBlockState(), 2);
                level.setBlock(at, crop.getStateForAge(max / 2 + random.nextInt(max - max / 2 + 1)), 2);
            }
            case BUSH -> level.setBlock(at, block.defaultBlockState().setValue(SweetBerryBushBlock.AGE, 2 + random.nextInt(2)), 2);
            default -> level.setBlock(at, block.defaultBlockState(), 2);
        }
        return true;
    }

    /** Cocoa pods on a few jungle logs in this chunk, as vanilla's jungle trees carry them. */
    private static boolean cocoa(WorldGenLevel level, RandomSource random, BlockPos origin) {
        int placed = 0;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < 64 && placed < 4; i++) {
            int x = origin.getX() + random.nextInt(16), z = origin.getZ() + random.nextInt(16);
            int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
            for (int y = top; y > top - 32 && placed < 4; y--) {
                pos.set(x, y, z);
                if (!level.getBlockState(pos).is(Blocks.JUNGLE_LOG)) continue;
                if (random.nextInt(6) != 0) continue;
                Direction side = Direction.Plane.HORIZONTAL.getRandomDirection(random);
                BlockPos pod = pos.relative(side);
                if (!level.getBlockState(pod).isAir()) continue;
                // A pod faces the log it hangs on.
                level.setBlock(pod, Blocks.COCOA.defaultBlockState().setValue(CocoaBlock.FACING, side.getOpposite())
                        .setValue(CocoaBlock.AGE, random.nextInt(3)), 2);
                placed++;
            }
        }
        return placed > 0;
    }
}
