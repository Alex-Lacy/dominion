package io.github.alexlacy.dominion.worldgen;

import com.mojang.serialization.MapCodec;
import io.github.alexlacy.dominion.Dominion;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Registers the ore-vein structure, its piece and its plan-driven placement. */
public final class VeinStructures {
    public static final DeferredRegister<StructureType<?>> TYPES = DeferredRegister.create(Registries.STRUCTURE_TYPE, Dominion.MODID);
    public static final DeferredRegister<StructurePieceType> PIECES = DeferredRegister.create(Registries.STRUCTURE_PIECE, Dominion.MODID);
    public static final DeferredRegister<MapCodec<? extends StructurePlacement>> PLACEMENTS =
            DeferredRegister.create(Registries.STRUCTURE_PLACEMENT, Dominion.MODID);

    public static final DeferredHolder<StructureType<?>, StructureType<OreVeinStructure>> ORE_VEIN =
            TYPES.register("ore_vein", () -> () -> OreVeinStructure.CODEC);
    public static final DeferredHolder<StructurePieceType, StructurePieceType> ORE_VEIN_PIECE =
            PIECES.register("ore_vein", () -> (StructurePieceType.ContextlessType) OreVeinPiece::new);

    static {
        PLACEMENTS.register("planned_vein", () -> PlannedVeinPlacement.CODEC);
    }

    private VeinStructures() {}

    public static void register(IEventBus modBus) {
        TYPES.register(modBus);
        PIECES.register(modBus);
        PLACEMENTS.register(modBus);
    }
}
