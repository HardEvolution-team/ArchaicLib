package com.electrifiedded.archaiclib;

import com.electrifiedded.archaiclib.proxy.IProxy;
import net.minecraft.client.Minecraft;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.SidedProxy;
import net.minecraftforge.fml.common.event.FMLConstructionEvent;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

@Mod(modid = Reference.MOD_ID, name = Reference.MOD_NAME, version = Reference.VERSION)
public class ExampleMod {

    @Mod.Instance(Reference.MOD_ID)
    public static ExampleMod INSTANCE;

    public static final Logger LOGGER = LogManager.getLogger(Reference.MOD_NAME);

    @SidedProxy(modId = Reference.MOD_ID, clientSide = "com.electrifiedded.archaiclib.proxy.ClientProxy", serverSide = "com.electrifiedded.archaiclib.proxy.CommonProxy")
    public static IProxy proxy;
    @Mod.EventHandler
    public void construct(FMLConstructionEvent event) {
        com.electrifiedded.archaiclib.original.OriginalModAssets.setGameDir(net.minecraftforge.fml.common.Loader.instance().getConfigDir().getParentFile());
        com.electrifiedded.archaiclib.original.OriginalDownloader.run(net.minecraftforge.fml.common.Loader.instance().getConfigDir().getParentFile());
        proxy.construct();
    }

    @Mod.EventHandler
    public void loadComplete(net.minecraftforge.fml.common.event.FMLLoadCompleteEvent event) {
        com.electrifiedded.archaiclib.original.OriginalDownloader.loadingFinished();
    }

    @Mod.EventHandler
    public void serverStarting(net.minecraftforge.fml.common.event.FMLServerStartingEvent event) {
        com.electrifiedded.archaiclib.modern.babaika.BabaikaFactory.serverStarting(event);
        if (Boolean.getBoolean("archaiclib.testCommands")) event.registerServerCommand(new com.electrifiedded.archaiclib.debug.GenTestCommand());
    }

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        com.electrifiedded.archaiclib.modern.entity.ModernSerializers.init();
        LOGGER.info("Hello From {}!", Reference.MOD_NAME);
        LOGGER.info("Proxy is {}", proxy);
        com.electrifiedded.archaiclib.original.OriginalModAssets.setGameDir(net.minecraftforge.fml.common.Loader.instance().getConfigDir().getParentFile());
        proxy.initLegacyRendering();
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(com.electrifiedded.archaiclib.modern.potion.ModernEffects.class);
        com.electrifiedded.archaiclib.ghost.GhostRecipeTransfer.initNetwork();
        com.electrifiedded.archaiclib.modern.data.PlayerVars.init();
        com.electrifiedded.archaiclib.modern.gui.ModernGuis.init();
        com.electrifiedded.archaiclib.modern.gui.ModernMenus.init();
        if (Boolean.getBoolean("archaiclib.keepEntitiesTicking")) {
            // test aid: 1.12 stops updating entities 300 ticks after the last player left, which makes
            // player-less server (RCON) tests of mob behaviour useless
            LOGGER.warn("archaiclib.keepEntitiesTicking is on: entities keep ticking without players (testing only)");
            net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(new Object() {
                @net.minecraftforge.fml.common.eventhandler.SubscribeEvent
                public void tick(net.minecraftforge.fml.common.gameevent.TickEvent.WorldTickEvent e) {
                    if (e.phase == net.minecraftforge.fml.common.gameevent.TickEvent.Phase.START && e.world instanceof net.minecraft.world.WorldServer)
                        ((net.minecraft.world.WorldServer) e.world).resetUpdateEntityTick();
                }
            });
        }
    }

}
