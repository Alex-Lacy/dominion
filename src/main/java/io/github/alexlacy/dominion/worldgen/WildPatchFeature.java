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
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.Feature;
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
public record WildPatchFeature(String patch) implements Feature {
    /** {"type": "dominion:wild_patch", "patch": "carrot"}: carrot, potato, beetroot, sweet_berries, melon or cocoa. */
    public static final com.mojang.serialization.MapCodec<WildPatchFeature> CODEC =
            com.mojang.serialization.Codec.STRING.fieldOf("patch").xmap(WildPatchFeature::new, WildPatchFeature::patch);

    /** Patches per home region, whatever the region's size. */
    public static final double PER_REGION = 6;

    public enum Kind { CROP, BUSH, BLOCK, COCOA }

    /** Biomes whose vanilla features already place melons, berry bushes or cocoa-bearing jungle trees. */
    public static final Set<String> VANILLA_MELONS = Set.of("minecraft:jungle", "minecraft:sparse_jungle", "minecraft:bamboo_jungle");
    public static final Set<String> VANILLA_BERRIES = Set.of("minecraft:taiga", "minecraft:old_growth_pine_taiga",
            "minecraft:old_growth_spruce_taiga", "minecraft:snowy_taiga");
    public static final Set<String> VANILLA_COCOA = Set.of("minecraft:jungle", "minecraft:sparse_jungle");

    /**
     * One kind of patch: how it is placed, the scarcity item whose homes it follows, the block, and the homes where
     * vanilla already places it (so the patch isn't needed there).
     */
    record Spec(Kind kind, String item, Block block, Set<String> vanilla) {}

    static Spec spec(String patch) {
        return switch (patch) {
            case "carrot" -> new Spec(Kind.CROP, "minecraft:carrot", Blocks.CARROTS, Set.of());
            case "potato" -> new Spec(Kind.CROP, "minecraft:potato", Blocks.POTATOES, Set.of());
            case "beetroot" -> new Spec(Kind.CROP, "minecraft:beetroot", Blocks.BEETROOTS, Set.of());
            // Vanilla taigas already have berry bushes; the patches fill the other boreal homes.
            case "sweet_berries" -> new Spec(Kind.BUSH, "minecraft:sweet_berries", Blocks.SWEET_BERRY_BUSH, VANILLA_BERRIES);
            case "melon" -> new Spec(Kind.BLOCK, "minecraft:melon", Blocks.MELON, VANILLA_MELONS);
            case "cocoa" -> new Spec(Kind.COCOA, "minecraft:cocoa_beans", Blocks.COCOA, VANILLA_COCOA);
            default -> throw new IllegalArgumentException("no wild patch called " + patch);
        };
    }

    @Override
    public com.mojang.serialization.MapCodec<? extends Feature> codec() {
        return CODEC;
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
        String item = spec(patch).item();
        List<String> h = s.crops().get(item);
        return h != null ? h : s.itemHomes(item);
    }

    /** True if a patch may go in this home biome and band (it's a home, and vanilla doesn't place one there already). */
    public boolean wanted(String biome, String band) {
        List<String> h = homes();
        return h != null && Scarcity.isHome(h, biome, band) && !spec(patch).vanilla().contains(biome);
    }

    /** Chance per chunk: about {@link #PER_REGION} patches over a region of this size. */
    public static double chancePerChunk(int regionSizeBlocks) {
        double chunks = Math.max(1, (regionSizeBlocks / 16.0) * (regionSizeBlocks / 16.0));
        return Math.min(1, PER_REGION / chunks);
    }

    @Override
    public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin) {
        HomeLocator loc = locator();
        ContinentPlan plan = ActivePlan.get();
        if (loc == null || plan == null) return false;
        Spec spec = spec(patch);
        Kind kind = spec.kind();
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
            if (plant(level, random, spec, px, pz)) placed++;
        }
        return placed > 0;
    }

    /** One plant at the top of this column, if the ground suits it. */
    private static boolean plant(WorldGenLevel level, RandomSource random, Spec spec, int x, int z) {
        Block block = spec.block();
        BlockPos at = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
        BlockPos ground = at.below();
        if (level.getBlockState(ground).is(Blocks.SNOW)) {
            at = ground;
            ground = at.below();
        }
        BlockState below = level.getBlockState(ground), here = level.getBlockState(at);
        if (!(below.is(Blocks.GRASS_BLOCK) || below.is(Blocks.PODZOL))) return false;
        if (!(here.isAir() || here.is(Blocks.SNOW))) return false;
        switch (spec.kind()) {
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

    /** Room for a pod: air, or the vines that cover big jungle trunks. */
    private static boolean open(BlockState state) {
        return state.isAir() || state.is(Blocks.VINE);
    }

    /**
     * Cocoa pods on a few jungle logs in this chunk, as vanilla's jungle trees carry them: every column is looked
     * at (a jungle trunk is a few columns of the 256), from the top of the trunks down, then pods go on a random
     * handful of the exposed log faces found.
     */
    private static boolean cocoa(WorldGenLevel level, RandomSource random, BlockPos origin) {
        java.util.List<BlockPos> faces = new java.util.ArrayList<>();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = origin.getX(); x < origin.getX() + 16; x++) {
            for (int z = origin.getZ(); z < origin.getZ() + 16; z++) {
                int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                for (int y = top; y > top - 40; y--) {
                    pos.set(x, y, z);
                    if (!level.getBlockState(pos).is(Blocks.JUNGLE_LOG)) continue;
                    for (Direction side : Direction.Plane.HORIZONTAL) {
                        BlockPos pod = pos.relative(side);
                        // Stay inside this chunk, so the pod's block is one this feature may write.
                        if ((pod.getX() >> 4) != (origin.getX() >> 4) || (pod.getZ() >> 4) != (origin.getZ() >> 4)) continue;
                        if (open(level.getBlockState(pod))) faces.add(pod.immutable());
                    }
                }
            }
        }
        int placed = 0;
        for (int i = 0; i < 8 && placed < 4 && !faces.isEmpty(); i++) {
            BlockPos pod = faces.remove(random.nextInt(faces.size()));
            if (!open(level.getBlockState(pod))) continue;
            for (Direction side : Direction.Plane.HORIZONTAL) {
                // A pod faces the log it hangs on.
                if (!level.getBlockState(pod.relative(side)).is(Blocks.JUNGLE_LOG)) continue;
                level.setBlock(pod, Blocks.COCOA.defaultBlockState().setValue(CocoaBlock.FACING, side)
                        .setValue(CocoaBlock.AGE, random.nextInt(3)), 2);
                placed++;
                break;
            }
        }
        return placed > 0;
    }
}
