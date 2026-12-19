package dominion;

import com.mojang.logging.LogUtils;
import dominion.claims.ClaimEvents;
import dominion.event.GrowthLockEvents;
import dominion.event.ProtectionEvents;
import dominion.gametest.DominionGameTests;
import dominion.probe.HookProbe;
import dominion.worldgen.DominionWorldgen;
import dominion.worldgen.WorldgenConfig;
import dominion.worldgen.WorldgenSmoke;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

@Mod(Dominion.MODID)
public class Dominion {
    public static final String MODID = "dominion";
    public static final Logger LOGGER = LogUtils.getLogger();

    public Dominion(IEventBus modBus, ModContainer container, net.neoforged.api.distmarker.Dist dist) {
        java.nio.file.Path game = net.neoforged.fml.loading.FMLPaths.GAMEDIR.get();
        boolean setup = ServerSetup.applies(dist.isDedicatedServer());
        boolean firstStart = setup && ServerSetup.firstStart(game);
        container.registerConfig(ModConfig.Type.SYNCED, DominionConfig.SPEC);
        container.registerConfig(ModConfig.Type.SYNCED, dominion.mobs.keepers.KeeperConfig.SPEC, "dominion-keepers.toml");
        container.registerConfig(ModConfig.Type.STARTUP, WorldgenConfig.SPEC, "dominion-worldgen.toml");
        if (setup && ServerSetup.prepare(game, firstStart)) ServerSetup.stopForSettings(game);
        container.registerConfig(ModConfig.Type.CLIENT, ClientConfig.SPEC);
        modBus.addListener(this::commonSetup);
        modBus.addListener(dominion.fuel.Fuels::modifyComponents);
        modBus.addListener(dominion.fuel.Fuels::addPacks);

        ProtectionEvents.register(NeoForge.EVENT_BUS);
        GrowthLockEvents.register(NeoForge.EVENT_BUS);
        DominionGameTests.register(modBus);
        DominionWorldgen.register(modBus, NeoForge.EVENT_BUS);
        dominion.worldgen.TinOre.register(NeoForge.EVENT_BUS);
        dominion.claims.LandAccess.register(NeoForge.EVENT_BUS);
        ClaimEvents.register(modBus, NeoForge.EVENT_BUS);
        dominion.scarcity.HomeOnlyLoot.register(modBus);
        dominion.scarcity.TradeRules.register(NeoForge.EVENT_BUS);
        dominion.mobs.TokenMobRegistry.register(modBus);
        DominionTab.register(modBus);
        dominion.mobs.TokenMobEvents.register(NeoForge.EVENT_BUS);
        dominion.mobs.keepers.Keepers.register(modBus, NeoForge.EVENT_BUS);
        dominion.mobs.keepers.SoundingBoots.register(modBus, NeoForge.EVENT_BUS);
        dominion.log.PlaytestLog.register(NeoForge.EVENT_BUS);
        dominion.score.VictoryPoints.register(NeoForge.EVENT_BUS);
        dominion.diet.Nutrition.register(NeoForge.EVENT_BUS);
        dominion.diet.ComboFoods.register(modBus, NeoForge.EVENT_BUS);
        dominion.diet.LunchBox.register(NeoForge.EVENT_BUS);
        dominion.log.LagWatch.register(NeoForge.EVENT_BUS);
        if (net.neoforged.fml.ModList.get().isLoaded("bluemap")) {
            dominion.compat.BlueMapTerritories.register();
        }
        if (WorldgenSmoke.enabled()) {
            NeoForge.EVENT_BUS.addListener(WorldgenSmoke::onServerStarted);
        }
    }

    private void commonSetup(FMLCommonSetupEvent event) {
        LOGGER.info("Dominion loaded; {} worldgen and patch targets present", HookProbe.TARGETS.size());
    }
}
