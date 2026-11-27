package io.github.alexlacy.dominion.scarcity;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.alexlacy.dominion.Dominion;
import io.github.alexlacy.dominion.planner.HomeLocator;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.loot.LootModifier;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * Global loot modifier: chest loot, mob drops, fishing and gifts drop a homed item only at its home
 * (an iron ingot from a zombie only in the iron biomes, diamonds in a chest only in diamond country).
 * Block drops are left alone: what's in the ground is already where worldgen put it.
 */
public final class HomeOnlyLoot extends LootModifier {
    public static final MapCodec<HomeOnlyLoot> CODEC = RecordCodecBuilder.mapCodec(i -> codecStart(i).apply(i, HomeOnlyLoot::new));

    private static final DeferredRegister<MapCodec<? extends net.neoforged.neoforge.common.loot.IGlobalLootModifier>> SERIALIZERS =
            DeferredRegister.create(NeoForgeRegistries.Keys.GLOBAL_LOOT_MODIFIER_SERIALIZERS, Dominion.MODID);

    static {
        SERIALIZERS.register("home_only", () -> CODEC);
    }

    public HomeOnlyLoot(Optional<Holder<LootItemCondition>> condition, int priority) {
        super(condition, priority);
    }

    public static void register(IEventBus modBus) {
        SERIALIZERS.register(modBus);
    }

    @Override
    protected ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> loot, LootContext context) {
        if (context.hasParameter(LootContextParams.BLOCK_STATE)) return loot;
        Vec3 origin = context.getOptional(LootContextParams.ORIGIN);
        HomeLocator loc = GrowthRules.locator(context.getLevel());
        if (origin == null || loc == null) return loot;
        filter(loot, loc, origin.x, origin.z);
        return loot;
    }

    /** Removes homed items that aren't at home here. Returns how many stacks went. */
    public static int filter(List<ItemStack> loot, HomeLocator loc, double x, double z) {
        int before = loot.size();
        loot.removeIf(stack -> {
            List<String> homes = GrowthRules.scarcity().itemHomes(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
            return homes != null && !loc.isHome(homes, x, z);
        });
        return before - loot.size();
    }

    @Override
    public MapCodec<? extends LootModifier> codec() {
        return CODEC;
    }
}
