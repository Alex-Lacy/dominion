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
 * Emerald, the villagers' currency, is exempt: it is an ore good of the emerald and redstone vein for tributes only.
 * Block drops are left alone: what's in the ground is already where worldgen put it.
 * The Nether and the End are nobody's home: no homed item comes from their chests, mobs or bartering
 * (nether gold ore still drops its nuggets, the one slow gold source open to all).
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
        if (context.getLevel().dimension() != net.minecraft.world.level.Level.OVERWORLD) {
            if (io.github.alexlacy.dominion.worldgen.ActivePlan.get() != null) filterAll(loot);
            return loot;
        }
        Vec3 origin = context.getOptional(LootContextParams.ORIGIN);
        HomeLocator loc = GrowthRules.locator(context.getLevel());
        if (origin == null || loc == null) return loot;
        filter(loot, loc, origin.x, origin.z, GrowthRules.biomeId(context.getLevel(), net.minecraft.core.BlockPos.containing(origin)));
        // A mob killed at home drops its homed goods at a reduced rate, so owners can't flood their own resource.
        if (context.hasParameter(LootContextParams.DAMAGE_SOURCE)) thinMobDrops(loot, context.getRandom());
        return loot;
    }

    /**
     * Homed items from a mob's death loot: gold ingots and blocks go (zombified piglins: nuggets only); finite
     * world resources (ore goods such as iron, and the economy's finite items) are cut to homedMobDropRate,
     * rounded at random (an iron golem's 3 to 5 ingots become 1 to 3 at the default half). Renewable homed
     * goods (carrots and potatoes from zombies, slime balls, ink sacs) drop as in vanilla: they can be farmed anyway.
     */
    public static void thinMobDrops(List<ItemStack> loot, net.minecraft.util.RandomSource random) {
        double rate = io.github.alexlacy.dominion.DominionConfig.HOMED_MOB_DROP_RATE.getAsDouble();
        loot.removeIf(stack -> {
            String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
            if (GrowthRules.scarcity().itemHomes(id) == null || io.github.alexlacy.dominion.core.Scarcity.openLoot(id)) return false;
            if (id.equals("minecraft:gold_ingot") || id.equals("minecraft:gold_block")) return true;
            if (!finite(id)) return false;
            double want = stack.getCount() * rate;
            int n = (int) want + (random.nextDouble() < want - (int) want ? 1 : 0);
            if (n <= 0) return true;
            stack.setCount(n);
            return false;
        });
    }

    /** A finite world resource: an ore's goods, or an item the economy marks finite. */
    static boolean finite(String id) {
        return GrowthRules.scarcity().isOre(id) || io.github.alexlacy.dominion.claims.Claims.economy().finite(id);
    }

    /** Removes homed items that aren't at home here. Returns how many stacks went. */
    public static int filter(List<ItemStack> loot, HomeLocator loc, double x, double z) {
        return filter(loot, loc, x, z, null);
    }

    /** As filter, where ownBiome is the biome of the block the loot comes from (a cave counts as its own home). */
    public static int filter(List<ItemStack> loot, HomeLocator loc, double x, double z, @org.jspecify.annotations.Nullable String ownBiome) {
        int before = loot.size();
        loot.removeIf(stack -> {
            // Ore items follow this world's placed veins, not every biome on the ore's list.
            List<String> homes = loc.homesHere(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(), GrowthRules.scarcity());
            return homes != null && !loc.isHome(homes, x, z, ownBiome);
        });
        return before - loot.size();
    }

    /** Removes every homed item (loot from a dimension that is nobody's home). Returns how many stacks went. */
    public static int filterAll(List<ItemStack> loot) {
        int before = loot.size();
        loot.removeIf(stack -> {
            String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
            return GrowthRules.scarcity().itemHomes(id) != null && !io.github.alexlacy.dominion.core.Scarcity.openLoot(id);
        });
        return before - loot.size();
    }

    @Override
    public MapCodec<? extends LootModifier> codec() {
        return CODEC;
    }
}
