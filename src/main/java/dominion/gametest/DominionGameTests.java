package dominion.gametest;

import com.mojang.serialization.MapCodec;
import dominion.Dominion;
import dominion.DominionConfig;
import dominion.Territory;
import dominion.core.ClaimPricing;
import dominion.core.PriceConfig;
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
        add(event, env, "tnt_answers_for_where_it_was_primed", DominionGameTests::tntAnswersForItsHome);
        add(event, env, "ownerless_shots_stop_at_the_border", DominionGameTests::ownerlessShotsStopAtBorder);
        add(event, env, "explosions_are_vanilla_outside_the_overworld", DominionGameTests::explosionsVanillaElsewhere);
        add(event, env, "harmful_potions_respect_claims", DominionGameTests::harmfulPotionsRespectClaims);
        add(event, env, "keepers_break_all_but_unbreakable", KeeperGameTests::breakAllButUnbreakable);
        add(event, env, "keeper_of_the_void_cannot_be_hurt", KeeperGameTests::voidCannotBeHurt);
        add(event, env, "sea_keeper_tier_stats", SeaKeeperGameTests::tierStats);
        add(event, env, "sea_keeper_phase_gate", SeaKeeperGameTests::phaseGate);
        add(event, env, "sea_keeper_fighters", SeaKeeperGameTests::fighters);
        add(event, env, "sea_keeper_song_needs_water", SeaKeeperGameTests::songNeedsWater);
        add(event, env, "sea_keeper_song_grounds_fliers", SeaKeeperGameTests::songGroundsFliers);
        add(event, env, "sea_keeper_openings", SeaKeeperGameTests::openings);
        add(event, env, "sea_keeper_brood_guard", SeaKeeperGameTests::broodGuard);
        add(event, env, "sea_keeper_swallow", SeaKeeperGameTests::swallow);
        add(event, env, "sea_keeper_damage_taken", SeaKeeperFixGameTests::damageTaken);
        add(event, env, "sea_keeper_turning_and_blocks", SeaKeeperFixGameTests::turningAndBlocks);
        add(event, env, "sea_keeper_loot_chest", SeaKeeperFixGameTests::lootChest);
        add(event, env, "sea_keeper_loot_chest_goes_when_emptied", SeaKeeperFixGameTests::lootChestGoesWhenEmptied);
        add(event, env, "sea_keeper_keeps_pitch", SeaKeeperFixGameTests::keepsPitch);
        add(event, env, "sea_keeper_blow_cap", SeaKeeperGameTests::blowCap);
        add(event, env, "sea_keeper_breach_spares_crash", SeaKeeperGameTests::breachSparesCrash);
        add(event, env, "sea_keeper_ram_reaches_flier", 2000, SeaKeeperGameTests::ramReachesFlier); // waits for land to load
        add(event, env, "sounding_boots_fall_through_bedrock", SoundingBootsGameTests::fallThroughBedrock);
        add(event, env, "sounding_boots_no_suffocation_in_bedrock", SoundingBootsGameTests::noSuffocationInBedrock);
        add(event, env, "sounding_boots_recipe", SoundingBootsGameTests::recipe);
        add(event, env, "loot_tables_load", LootGameTests::allTablesLoad);
        add(event, env, "loot_token_emerald_needs_a_player", LootGameTests::tokenEmeraldNeedsAPlayer);
        add(event, env, "loot_keeper_stacks_and_trident", LootGameTests::keeperStacksAndTrident);
        add(event, env, "world_type_knows_every_plan_biome", WorldgenGameTests::presetKnowsEveryPlanBiome);
        add(event, env, "world_type_reads_biomes_after_loading", WorldgenGameTests::biomesReadAfterLoading);
        add(event, env, "unstuck_cooldown", UnstuckGameTests::cooldown);
        add(event, env, "unstuck_stacks_expire", UnstuckGameTests::stacksExpire);
        add(event, env, "unstuck_block_crumbles", UnstuckGameTests::blockCrumbles);
        add(event, env, "unstuck_placement_rules", UnstuckGameTests::placementRules);
        add(event, env, "unstuck_in_someone_elses_land", UnstuckGameTests::inSomeoneElsesLand);
        add(event, env, "unstuck_not_storable_open_to_all", UnstuckGameTests::notStorableAndOpenToAll);
        add(event, env, "frozen_ice_drops_to_any_pickaxe", FrozenStartGameTests::iceDropsToAnyPickaxe);
        add(event, env, "frozen_goats_drop_mutton", FrozenStartGameTests::goatsDropMutton);
        add(event, env, "frozen_goats_eat_carrots", FrozenStartGameTests::goatsEatCarrots);
        add(event, env, "coal_outburns_charcoal", FuelGameTests::coalOutburnsCharcoal);
        add(event, env, "nutrition_combos_give_buffs", NutritionGameTests::combosGiveBuffs);
        add(event, env, "nutrition_lunch_box_feeds", NutritionGameTests::lunchBoxFeeds);
        add(event, env, "nutrition_lunch_box_eats_like_a_meal", NutritionGameTests::lunchBoxEatsLikeAMeal);
        add(event, env, "land_access_splits_border_chests", LandAccessGameTests::splitsBorderChests);
        add(event, env, "land_access_closes_lost_screens", LandAccessGameTests::closesLostScreens);
        add(event, env, "land_access_copper_golems_keep_to_their_land", LandAccessGameTests::copperGolemsKeepToTheirLand);
        add(event, env, "nutrition_recipes_load", NutritionGameTests::recipesLoad);
        add(event, env, "charcoal_makes_two_torches", FuelGameTests::charcoalMakesTwoTorches);
    }

    private static void add(RegisterGameTestsEvent event, Holder<TestEnvironmentDefinition<?>> env, String name, Consumer<GameTestHelper> body) {
        add(event, env, name, 100, body);
    }

    private static void add(RegisterGameTestsEvent event, Holder<TestEnvironmentDefinition<?>> env, String name, int maxTicks, Consumer<GameTestHelper> body) {
        TestData<Holder<TestEnvironmentDefinition<?>>> data = new TestData<>(
                env, Level.OVERWORLD, id("empty3x3x3"), maxTicks, 0, true, Rotation.NONE, false, 1, 1, false, 0);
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

    /**
     * Redstone-lit TNT has no one behind it. Primed in the owner's land it breaks blocks there; primed outside and
     * thrown in (a TNT cannon), it breaks nothing.
     */
    static void tntAnswersForItsHome(GameTestHelper helper) {
        withClaim(helper, owner -> {
            ServerLevel level = helper.getLevel();
            BlockPos rel = new BlockPos(1, 1, 1);
            Vec3 at = helper.absoluteVec(new Vec3(1.5, 2.5, 1.5));
            BlockPos outside = helper.absolutePos(rel).offset(100000, 0, 100000);

            helper.setBlock(rel, Blocks.DIRT);
            var thrown = new net.minecraft.world.entity.item.PrimedTnt(level, outside.getX() + 0.5, outside.getY(), outside.getZ() + 0.5, null);
            level.addFreshEntity(thrown);
            var home = dominion.event.ProtectionEvents.homeOf(thrown);
            check(helper, home != null && home.isEmpty(), "TNT primed in unclaimed land wasn't noted as coming from there");
            level.explode(thrown, null, null, at, 3f, false, Level.ExplosionInteraction.TNT);
            thrown.discard();
            check(helper, helper.getBlockState(rel).is(Blocks.DIRT), "TNT thrown in from outside broke a block inside a claim");

            var own = new net.minecraft.world.entity.item.PrimedTnt(level, at.x, at.y, at.z, null);
            level.addFreshEntity(own);
            check(helper, java.util.Optional.of(owner).equals(dominion.event.ProtectionEvents.homeOf(own)), "TNT primed in a claim wasn't noted as its owner's");
            level.explode(own, null, null, at, 3f, false, Level.ExplosionInteraction.TNT);
            own.discard();
            check(helper, !helper.getBlockState(rel).is(Blocks.DIRT), "the owner's own redstone-lit TNT didn't break a block in their land");
        });
        helper.succeed();
    }

    /** A dispenser's arrow (no one behind it) fired from outside a claim does nothing in it; one fired inside lands. */
    static void ownerlessShotsStopAtBorder(GameTestHelper helper) {
        withClaim(helper, owner -> {
            ServerLevel level = helper.getLevel();
            BlockPos abs = helper.absolutePos(new BlockPos(1, 1, 1));
            BlockPos outside = abs.offset(100000, 0, 100000);
            var hit = new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(abs), net.minecraft.core.Direction.UP, abs, false);

            var foreign = EntityTypes.ARROW.create(level, net.minecraft.world.entity.EntitySpawnReason.TRIGGERED);
            foreign.setPos(outside.getX() + 0.5, outside.getY(), outside.getZ() + 0.5);
            level.addFreshEntity(foreign);
            check(helper, EventHooks.onProjectileImpact(foreign, hit), "an ownerless arrow from outside landed in a claim");
            foreign.discard();

            var own = EntityTypes.ARROW.create(level, net.minecraft.world.entity.EntitySpawnReason.TRIGGERED);
            own.setPos(abs.getX() + 0.5, abs.getY() + 2, abs.getZ() + 0.5);
            level.addFreshEntity(own);
            check(helper, !EventHooks.onProjectileImpact(own, hit), "an ownerless arrow fired inside a claim was stopped there");
            own.discard();
        });
        helper.succeed();
    }

    /** A thrown or lingering poison from an outsider doesn't take hold in someone's land; a helpful one does. */
    static void harmfulPotionsRespectClaims(GameTestHelper helper) {
        withClaim(helper, owner -> {
            ServerLevel level = helper.getLevel();
            var cow = helper.spawn(EntityTypes.COW, new BlockPos(1, 1, 1));
            Player outsider = helper.makeMockPlayer(GameType.SURVIVAL);
            var poison = new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.POISON, 200);
            check(helper, !cow.addEffect(new net.minecraft.world.effect.MobEffectInstance(poison), outsider), "an outsider's poison took hold of an animal in a claim");
            var cloud = new net.minecraft.world.entity.AreaEffectCloud(level, cow.getX(), cow.getY(), cow.getZ());
            cloud.setOwner(outsider);
            check(helper, !cow.addEffect(new net.minecraft.world.effect.MobEffectInstance(poison), cloud), "an outsider's lingering poison took hold in a claim");
            check(helper, cow.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.REGENERATION, 200), outsider),
                    "a helpful potion from an outsider was refused");
            check(helper, cow.addEffect(new net.minecraft.world.effect.MobEffectInstance(poison), null), "poison with no one behind it was refused");
            cow.discard();
        });
        helper.succeed();
    }

    /** The Nether and the End have no claims and no wilderness: explosions there are vanilla's, whatever lies above in the overworld. */
    static void explosionsVanillaElsewhere(GameTestHelper helper) {
        withClaim(helper, owner -> {
            BlockPos abs = helper.absolutePos(new BlockPos(1, 1, 1));
            Vec3 at = Vec3.atCenterOf(abs);
            ServerLevel nether = helper.getLevel().getServer().getLevel(Level.NETHER);
            check(helper, nether != null, "the test server has no Nether");
            check(helper, Territory.explosionMayBreak(nether, abs, null, at, null), "a bed or TNT in the Nether broke nothing under a claim");
            check(helper, Territory.explosionMayBreak(nether, abs.offset(100000, 0, 100000), null, at, null), "a bed or TNT in the Nether broke nothing");
            check(helper, !Territory.explosionMayBreak(helper.getLevel(), abs, null, at, java.util.Optional.empty()), "ownerless TNT from the wilderness broke a claim");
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
    static void withClaim(GameTestHelper helper, Consumer<UUID> body) {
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

    static void claimAround(GameTestHelper helper, UUID owner) {
        for (int x = -4; x <= 6; x++) {
            for (int z = -4; z <= 6; z++) {
                Territory.claims().forceClaim(owner, Territory.cellAt(helper.absolutePos(new BlockPos(x, 0, z))));
            }
        }
    }

    /**
     * A logged-in survival player for tests that need one to take damage or lose access: the game's own mock
     * server player is always in creative mode. Remove it from the player list when done.
     */
    static net.minecraft.server.level.ServerPlayer survivalPlayer(GameTestHelper helper) {
        var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(
                new com.mojang.authlib.GameProfile(UUID.randomUUID(), "test-survival"), false);
        var server = helper.getLevel().getServer();
        var player = new net.minecraft.server.level.ServerPlayer(server, helper.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        var connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        // Until its client says it has loaded the world, a player can't be hurt.
        player.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket());
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        return player;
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
