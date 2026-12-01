package io.github.alexlacy.dominion.gametest;

import com.mojang.serialization.MapCodec;
import io.github.alexlacy.dominion.Dominion;
import io.github.alexlacy.dominion.DominionConfig;
import io.github.alexlacy.dominion.Territory;
import io.github.alexlacy.dominion.core.ClaimPricing;
import io.github.alexlacy.dominion.core.PriceConfig;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInstance;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * In-game checks run by `./gradlew runGameTestServer` in CI. Each test drives the real NeoForge hooks
 * (block break, explosions, mob griefing) so the listeners are exercised the way the game calls them.
 */
public final class DominionGameTests {
    private static final DeferredRegister<MapCodec<? extends GameTestInstance>> TYPES =
            DeferredRegister.create(Registries.TEST_INSTANCE_TYPE, Dominion.MODID);

    static {
        TYPES.register("function", () -> Instance.CODEC);
    }

    private DominionGameTests() {}

    public static void register(IEventBus modBus) {
        TYPES.register(modBus);
        modBus.addListener(DominionGameTests::onRegister);
    }

    private static void onRegister(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> env = event.registerEnvironment(id("default"));
        add(event, env, "pricing_matches_audit", DominionGameTests::pricingMatchesAudit);
        add(event, env, "outsider_cannot_break_in_claim", DominionGameTests::outsiderCannotBreak);
        add(event, env, "explosions_spare_claims", DominionGameTests::explosionsSpareClaims);
        add(event, env, "mobs_cannot_grief_claims", DominionGameTests::mobsCannotGrief);
        add(event, env, "break_permission_for_absent_players", DominionGameTests::breakPermissionFor);
        add(event, env, "keepers_break_all_but_unbreakable", KeeperGameTests::breakAllButUnbreakable);
        add(event, env, "keeper_of_the_void_cannot_be_hurt", KeeperGameTests::voidCannotBeHurt);
        add(event, env, "keeper_of_the_sea_doubles", KeeperGameTests::seaDoubles);
    }

    private static void add(RegisterGameTestsEvent event, Holder<TestEnvironmentDefinition<?>> env, String name, Consumer<GameTestHelper> body) {
        TestData<Holder<TestEnvironmentDefinition<?>>> data = new TestData<>(
                env, Level.OVERWORLD, id("empty3x3x3"), 100, 0, true, Rotation.NONE, false, 1, 1, false, 0);
        event.registerTest(id(name), new Instance(data, name, body));
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(Dominion.MODID, path);
    }

    // ------------------------------------------------------------------ tests

    static void pricingMatchesAudit(GameTestHelper helper) {
        ClaimPricing pricing = new ClaimPricing(PriceConfig.defaults());
        double p0 = pricing.calibrateP0(607.0 / 6.0);
        check(helper, Math.abs(p0 - 4.3522) < 1e-3, "P0 was " + p0);
        helper.succeed();
    }

    static void outsiderCannotBreak(GameTestHelper helper) {
        withClaim(helper, owner -> {
            ServerLevel level = helper.getLevel();
            BlockPos rel = new BlockPos(1, 1, 1);
            helper.setBlock(rel, Blocks.DIRT);
            BlockPos abs = helper.absolutePos(rel);

            Player outsider = helper.makeMockPlayer(GameType.SURVIVAL);
            var denied = CommonHooks.fireBlockBreak(level, GameType.SURVIVAL, outsider, abs, level.getBlockState(abs));
            check(helper, denied.isCanceled(), "outsider was allowed to break a block in a claim");

            Territory.claims().releaseAll(owner);
            claimAround(helper, outsider.getUUID());
            var allowed = CommonHooks.fireBlockBreak(level, GameType.SURVIVAL, outsider, abs, level.getBlockState(abs));
            check(helper, !allowed.isCanceled(), "owner was not allowed to break a block in their own claim");
            Territory.claims().releaseAll(outsider.getUUID());
        });
        helper.succeed();
    }

    static void explosionsSpareClaims(GameTestHelper helper) {
        withClaim(helper, owner -> {
            BlockPos rel = new BlockPos(1, 1, 1);
            helper.setBlock(rel, Blocks.DIRT);
            Vec3 at = helper.absoluteVec(new Vec3(1.5, 2.5, 1.5));
            Player outsider = helper.makeMockPlayer(GameType.SURVIVAL);
            helper.getLevel().explode(outsider, null, null, at, 3f, false, Level.ExplosionInteraction.TNT);
            check(helper, helper.getBlockState(rel).is(Blocks.DIRT), "an outsider's explosion broke a block inside a claim");
        });
        helper.succeed();
    }

    /** Territory.mayBreakFor, which Dark Torch asks before Abaddon carves: the owner yes, an outsider no, the wilderness never. */
    static void breakPermissionFor(GameTestHelper helper) {
        BlockPos abs = helper.absolutePos(new BlockPos(1, 1, 1));
        java.util.UUID stranger = java.util.UUID.randomUUID();
        withClaim(helper, owner -> {
            check(helper, Territory.mayBreakFor(helper.getLevel(), abs, owner), "the owner may break their own land");
            check(helper, !Territory.mayBreakFor(helper.getLevel(), abs, stranger), "a stranger may not break someone's land");
            check(helper, !Territory.mayBreakFor(helper.getLevel(), abs, null), "nobody may break someone's land");
            check(helper, !Territory.mayBreakFor(helper.getLevel(), abs.offset(100000, 0, 100000), owner), "the wilderness is never broken on someone's behalf");
        });
        helper.succeed();
    }

    static void mobsCannotGrief(GameTestHelper helper) {
        withClaim(helper, owner -> {
            Zombie zombie = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(1, 1, 1));
            check(helper, !EventHooks.canEntityGrief(helper.getLevel(), zombie), "a zombie may grief inside a claim");
            zombie.discard();
        });
        helper.succeed();
    }

    // ------------------------------------------------------------------ helpers

    /** Turns protection on, claims the cells under the test area for a random owner, runs the body, then cleans up. */
    private static void withClaim(GameTestHelper helper, Consumer<UUID> body) {
        boolean before = DominionConfig.ENFORCE_PROTECTION.getAsBoolean();
        DominionConfig.ENFORCE_PROTECTION.set(true);
        UUID owner = UUID.randomUUID();
        try {
            claimAround(helper, owner);
            body.accept(owner);
        } finally {
            Territory.claims().releaseAll(owner);
            DominionConfig.ENFORCE_PROTECTION.set(before);
        }
    }

    private static void claimAround(GameTestHelper helper, UUID owner) {
        for (int x = -4; x <= 6; x++) {
            for (int z = -4; z <= 6; z++) {
                Territory.claims().forceClaim(owner, Territory.cellAt(helper.absolutePos(new BlockPos(x, 0, z))));
            }
        }
    }

    static void check(GameTestHelper helper, boolean ok, String message) {
        if (!ok) {
            throw helper.assertionException(Component.literal(message));
        }
    }

    /** A game test that runs a plain Java function. */
    static final class Instance extends GameTestInstance {
        static final MapCodec<Instance> CODEC = MapCodec.unit(() -> {
            throw new UnsupportedOperationException("Dominion game tests are registered in code");
        });

        private final String name;
        private final Consumer<GameTestHelper> body;

        Instance(TestData<Holder<TestEnvironmentDefinition<?>>> data, String name, Consumer<GameTestHelper> body) {
            super(data);
            this.name = name;
            this.body = body;
        }

        @Override
        public void run(GameTestHelper helper) {
            body.accept(helper);
        }

        @Override
        public MapCodec<? extends GameTestInstance> codec() {
            return CODEC;
        }

        @Override
        protected MutableComponent typeDescription() {
            return Component.literal("Dominion: " + name);
        }
    }
}
