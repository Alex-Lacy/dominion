package io.github.alexlacy.dominion.worldgen;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.dimension.LevelStem;
import net.neoforged.neoforge.common.world.BiomeModifier;
import net.neoforged.neoforge.common.world.ModifiableBiomeInfo;

/**
 * Wraps another biome modifier so it applies only when the server's overworld is a Dominion world,
 * so normal worlds keep their ore while the mod is installed.
 */
public record OnlyInDominionWorlds(BiomeModifier modifier) implements BiomeModifier {
    public static final MapCodec<OnlyInDominionWorlds> CODEC =
            BiomeModifier.DIRECT_CODEC.fieldOf("modifier").xmap(OnlyInDominionWorlds::new, OnlyInDominionWorlds::modifier);

    public static boolean isDominion(RegistryAccess access) {
        return access.lookupOrThrow(Registries.LEVEL_STEM).get(LevelStem.OVERWORLD)
                .map(stem -> stem.value().generator().getBiomeSource() instanceof DominionBiomeSource)
                .orElse(false);
    }

    @Override
    public void modify(RegistryAccess access, Holder<Biome> biome, Phase phase, ModifiableBiomeInfo.BiomeInfo.Builder builder) {
        if (isDominion(access)) {
            modifier.modify(access, biome, phase, builder);
        }
    }

    @Override
    public MapCodec<? extends BiomeModifier> codec() {
        return CODEC;
    }
}
