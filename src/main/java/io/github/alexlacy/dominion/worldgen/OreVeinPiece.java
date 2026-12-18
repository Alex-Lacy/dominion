package io.github.alexlacy.dominion.worldgen;

import io.github.alexlacy.dominion.planner.OreEconomy;
import io.github.alexlacy.dominion.planner.VeinSpec;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;

/**
 * A tilted ellipsoid of ore inside the stone: an upright ore body (the default) or a flat seam, by the
 * world's vein shape setting. Which blocks become ore depends only on the
 * block position and the world seed, so a vein is the same whichever chunk generates first.
 */
public final class OreVeinPiece extends StructurePiece {
    /** Where a vein sits and how big it is. Pure numbers, so tests can check it without a world. */
    public record Shape(String vein, int x, int y, int z, int radius, int halfHeight, double width, double angle, long salt, double peak) {
        static final Map<String, Integer> DEPTH = OreEconomy.VEIN_DEPTH;

        /** Ground clearance: the top of a vein stays at least this many blocks below the lowest ground over it. */
        public static final int COVER = 12;
        /** Lowest a vein reaches: just above the bedrock layers. */
        public static final int FLOOR = -56;

        public static Shape of(String vein, VeinSpec spec, int chunkMiddleX, int chunkMiddleZ, long seed) {
            return of(vein, spec, chunkMiddleX, chunkMiddleZ, seed, Integer.MAX_VALUE);
        }

        /** As above, moved down if needed so the whole vein stays COVER blocks under {@code lowestGround}. */
        public static Shape of(String vein, VeinSpec spec, int chunkMiddleX, int chunkMiddleZ, long seed, int lowestGround) {
            Shape s = preferred(vein, spec, chunkMiddleX, chunkMiddleZ, seed);
            if (lowestGround == Integer.MAX_VALUE) return s;
            // A tall vein under low ground (a coast, a valley) is squashed to fit and made richer to keep its ore.
            int room = lowestGround - COVER - FLOOR;
            int hh = s.halfHeight();
            double peak = s.peak();
            if (2 * hh > room) {
                hh = Math.max(3, room / 2);
                peak = Math.min(OreEconomy.MAX_CORE_DENSITY, OreEconomy.density(spec.oreBlocks(), spec.radius(), hh, spec.width()));
            }
            int maxY = lowestGround - COVER - hh;
            int y = Math.max(FLOOR + hh, Math.min(s.y(), maxY));
            return new Shape(s.vein(), s.x(), y, s.z(), s.radius(), hh, s.width(), s.angle(), s.salt(), peak);
        }

        private static Shape preferred(String vein, VeinSpec spec, int chunkMiddleX, int chunkMiddleZ, long seed) {
            long h = mix(seed ^ mix(chunkMiddleX * 341873128712L + chunkMiddleZ * 132897987541L) ^ vein.hashCode());
            int y = DEPTH.getOrDefault(vein, 0) + (int) Math.floorMod(h, 17) - 8;
            double angle = (Math.floorMod(h >>> 20, 360)) * Math.PI / 180.0;
            double peak = Math.min(OreEconomy.MAX_CORE_DENSITY, OreEconomy.coreDensity(spec));
            return new Shape(vein, chunkMiddleX, y, chunkMiddleZ, spec.radius(), spec.halfHeight(), spec.width(), angle, h, peak);
        }

        public BoundingBox box() {
            return new BoundingBox(x - radius, y - halfHeight, z - radius, x + radius, y + halfHeight, z + radius);
        }

        /** Ellipsoid distance squared from the vein's centre: 0 at the centre, 1 on its rim. */
        public double distance(int bx, int by, int bz) {
            double dx = bx - x, dz = bz - z;
            double along = dx * Math.cos(angle) + dz * Math.sin(angle);
            double across = -dx * Math.sin(angle) + dz * Math.cos(angle);
            double u = along / radius, w = across / (radius * width), v = (by - y) / (double) halfHeight;
            return u * u + w * w + v * v;
        }

        /** Chance in [0, 1) that the block here is ore: 0 outside the vein, highest along its spine. */
        public double oreChance(int bx, int by, int bz) {
            double d = distance(bx, by, bz);
            return d >= 1 ? 0 : peak * (1 - d);
        }

        /**
         * Which ore an ore block here is: the vein's own, or for the emerald and redstone vein, emerald with a chance
         * that falls from 70% at the heart to 20% at the rim ({@link OreEconomy#emeraldShare}).
         */
        public String oreAt(int bx, int by, int bz) {
            if (!MIXED.containsKey(vein)) return vein;
            long r = mix(salt ^ 0x5DEECE66DL ^ (bx * 73856093L) ^ (by * 19349663L) ^ ((long) bz << 24));
            return (r >>> 11) * 0x1.0p-53 < OreEconomy.emeraldShare(distance(bx, by, bz)) ? MIXED.get(vein) : vein;
        }

        public boolean isOre(int bx, int by, int bz) {
            double chance = oreChance(bx, by, bz);
            if (chance <= 0) return false;
            long r = mix(salt ^ (bx * 3129871L) ^ (by * 116129781L) ^ ((long) bz << 20));
            return (r >>> 11) * 0x1.0p-53 < chance;
        }

        static long mix(long z) {
            z = (z ^ (z >>> 30)) * 0xbf58476d1ce4e5b9L;
            z = (z ^ (z >>> 27)) * 0x94d049bb133111ebL;
            return z ^ (z >>> 31);
        }
    }

    /** Veins that carry a second ore at their heart: the redstone vein carries emerald. */
    static final Map<String, String> MIXED = Map.of("redstone", "emerald");

    private static final Map<String, Block[]> ORES = Map.of(
            "emerald", new Block[] {Blocks.EMERALD_ORE, Blocks.DEEPSLATE_EMERALD_ORE},
            "coal", new Block[] {Blocks.COAL_ORE, Blocks.DEEPSLATE_COAL_ORE},
            "iron", new Block[] {Blocks.IRON_ORE, Blocks.DEEPSLATE_IRON_ORE},
            "copper", new Block[] {Blocks.COPPER_ORE, Blocks.DEEPSLATE_COPPER_ORE},
            "gold", new Block[] {Blocks.GOLD_ORE, Blocks.DEEPSLATE_GOLD_ORE},
            "redstone", new Block[] {Blocks.REDSTONE_ORE, Blocks.DEEPSLATE_REDSTONE_ORE},
            "lapis", new Block[] {Blocks.LAPIS_ORE, Blocks.DEEPSLATE_LAPIS_ORE},
            "diamond", new Block[] {Blocks.DIAMOND_ORE, Blocks.DEEPSLATE_DIAMOND_ORE});

    private final Shape shape;

    /**
     * A vein type a config may name (emerald has no veins of its own: it comes in the redstone vein). Tin too: its
     * blocks come from whichever tin mod is installed (see {@link TinOre}).
     */
    public static boolean knownOre(String vein) {
        return (ORES.containsKey(vein) || vein.equals("tin")) && !OreEconomy.CARRIED_BY.containsKey(vein);
    }

    public OreVeinPiece(Shape shape) {
        super(VeinStructures.ORE_VEIN_PIECE.get(), 0, shape.box());
        this.shape = shape;
    }

    public OreVeinPiece(CompoundTag tag) {
        super(VeinStructures.ORE_VEIN_PIECE.get(), tag);
        this.shape = new Shape(tag.getStringOr("vein", "coal"), tag.getIntOr("cx", 0), tag.getIntOr("cy", 0), tag.getIntOr("cz", 0),
                tag.getIntOr("radius", 8), tag.getIntOr("half_height", 4), tag.getDoubleOr("width", OreEconomy.FLAT_WIDTH), tag.getDoubleOr("angle", 0), tag.getLongOr("salt", 0), tag.getDoubleOr("peak", 0.4));
    }

    public Shape shape() {
        return shape;
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        tag.putString("vein", shape.vein());
        tag.putInt("cx", shape.x());
        tag.putInt("cy", shape.y());
        tag.putInt("cz", shape.z());
        tag.putInt("radius", shape.radius());
        tag.putInt("half_height", shape.halfHeight());
        tag.putDouble("width", shape.width());
        tag.putDouble("angle", shape.angle());
        tag.putLong("salt", shape.salt());
        tag.putDouble("peak", shape.peak());
    }

    /** Stone-like blocks a vein may replace. Air, water, dirt and the like stay as they are. */
    public static boolean replaceable(BlockState state) {
        return state.is(Blocks.STONE) || state.is(Blocks.DEEPSLATE) || state.is(Blocks.TUFF) || state.is(Blocks.GRANITE)
                || state.is(Blocks.DIORITE) || state.is(Blocks.ANDESITE);
    }

    /** The ore block replacing this stone, or null if there's none (tin with its mod since removed: stone stays). */
    public static @org.jspecify.annotations.Nullable BlockState oreFor(String vein, BlockState replaced) {
        boolean deep = replaced.is(Blocks.DEEPSLATE) || replaced.is(Blocks.TUFF);
        Block[] pair = vein.equals("tin") ? TinOre.blocks() : ORES.get(vein);
        if (pair == null) return null;
        return (deep ? pair[1] : pair[0]).defaultBlockState();
    }

    /** The ore block for one ore block of a vein; the mixed vein also takes the deepslate kind anywhere below y 0. */
    public static @org.jspecify.annotations.Nullable BlockState oreFor(String vein, String ore, BlockState replaced, int y) {
        if (MIXED.containsKey(vein) && y < 0) return ORES.get(ore)[1].defaultBlockState();
        return oreFor(ore, replaced);
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random,
                            BoundingBox chunkBox, ChunkPos chunkPos, BlockPos pivot) {
        BoundingBox box = shape.box();
        int x0 = Math.max(box.minX(), chunkBox.minX()), x1 = Math.min(box.maxX(), chunkBox.maxX());
        int y0 = Math.max(box.minY(), chunkBox.minY()), y1 = Math.min(box.maxY(), chunkBox.maxY());
        int z0 = Math.max(box.minZ(), chunkBox.minZ()), z1 = Math.min(box.maxZ(), chunkBox.maxZ());
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                for (int y = y0; y <= y1; y++) {
                    if (!shape.isOre(x, y, z)) continue;
                    pos.set(x, y, z);
                    BlockState here = level.getBlockState(pos);
                    if (replaceable(here)) {
                        BlockState ore = oreFor(shape.vein(), shape.oreAt(x, y, z), here, y);
                        if (ore != null) level.setBlock(pos, ore, 2);
                    }
                }
            }
        }
    }
}
