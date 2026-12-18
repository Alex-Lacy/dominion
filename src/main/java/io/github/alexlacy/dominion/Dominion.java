package io.github.alexlacy.dominion;

import com.mojang.logging.LogUtils;
import io.github.alexlacy.dominion.claims.ClaimEvents;
import io.github.alexlacy.dominion.event.GrowthLockEvents;
import io.github.alexlacy.dominion.event.ProtectionEvents;
import io.github.alexlacy.dominion.gametest.DominionGameTests;
import io.github.alexlacy.dominion.probe.HookProbe;
import io.github.alexlacy.dominion.worldgen.DominionWorldgen;
import io.github.alexlacy.dominion.worldgen.WorldgenConfig;
import io.github.alexlacy.dominion.worldgen.WorldgenSmoke;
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
        container.registerConfig(ModConfig.Type.SYNCED, io.github.alexlacy.dominion.mobs.keepers.KeeperConfig.SPEC, "dominion-keepers.toml");
        container.registerConfig(ModConfig.Type.STARTUP, WorldgenConfig.SPEC, "dominion-worldgen.toml");
        if (setup && ServerSetup.prepare(game, firstStart)) ServerSetup.stopForSettings(game);
        container.registerConfig(ModConfig.Type.CLIENT, ClientConfig.SPEC);
        modBus.addListener(this::commonSetup);
        modBus.addListener(io.github.alexlacy.dominion.fuel.Fuels::modifyComponents);
        modBus.addListener(io.github.alexlacy.dominion.fuel.Fuels::addPacks);

        ProtectionEvents.register(NeoForge.EVENT_BUS);
        GrowthLockEvents.register(NeoForge.EVENT_BUS);
        DominionGameTests.register(modBus);
        DominionWorldgen.register(modBus, NeoForge.EVENT_BUS);
        ClaimEvents.register(modBus, NeoForge.EVENT_BUS);
        io.github.alexlacy.dominion.scarcity.HomeOnlyLoot.register(modBus);
        io.github.alexlacy.dominion.scarcity.TradeRules.register(NeoForge.EVENT_BUS);
        io.github.alexlacy.dominion.mobs.TokenMobRegistry.register(modBus);
        DominionTab.register(modBus);
        io.github.alexlacy.dominion.mobs.TokenMobEvents.register(NeoForge.EVENT_BUS);
        io.github.alexlacy.dominion.mobs.keepers.Keepers.register(modBus, NeoForge.EVENT_BUS);
        io.github.alexlacy.dominion.mobs.keepers.SoundingBoots.register(modBus, NeoForge.EVENT_BUS);
        io.github.alexlacy.dominion.log.PlaytestLog.register(NeoForge.EVENT_BUS);
        io.github.alexlacy.dominion.score.VictoryPoints.register(NeoForge.EVENT_BUS);
        io.github.alexlacy.dominion.diet.Nutrition.register(NeoForge.EVENT_BUS);
        io.github.alexlacy.dominion.diet.ComboFoods.register(modBus, NeoForge.EVENT_BUS);
        io.github.alexlacy.dominion.diet.LunchBox.register(NeoForge.EVENT_BUS);
        io.github.alexlacy.dominion.log.LagWatch.register(NeoForge.EVENT_BUS);
        if (net.neoforged.fml.ModList.get().isLoaded("bluemap")) {
            io.github.alexlacy.dominion.compat.BlueMapTerritories.register();
        }
        if (WorldgenSmoke.enabled()) {
            NeoForge.EVENT_BUS.addListener(WorldgenSmoke::onServerStarted);
        }
    }

    private void commonSetup(FMLCommonSetupEvent event) {
        LOGGER.info("Dominion loaded; {} worldgen and patch targets present", HookProbe.TARGETS.size());
    }
}
