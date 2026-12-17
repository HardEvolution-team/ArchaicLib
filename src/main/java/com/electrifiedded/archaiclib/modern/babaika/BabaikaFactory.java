package com.electrifiedded.archaiclib.modern.babaika;

import com.electrifiedded.archaiclib.legacy.sound.LegacyModSounds;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.World;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.client.event.ConfigChangedEvent;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.event.FMLServerStartingEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.registry.EntityRegistry;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.File;
import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.List;

/**
 * One call turns a {@link BabaikaSpec} into a working Cave Dweller-style mod: config file, sounds from sounds.json,
 * entity + spawn egg, spawn/noise timers, the /&lt;modid&gt; test command and the geo renderer with the eyes glow.
 * <pre>
 * public static final BabaikaSpec SPEC = new BabaikaSpec("steve_dweller", "steve_dweller");
 * preInit: SPEC.UPSTREAM_16 = true; SPEC.HEALTH = 200; ... BabaikaFactory.register(this, e, SPEC, EntitySteveDweller.class);
 * public class EntitySteveDweller extends EntityBabaika { public EntitySteveDweller(World w) { super(w, MyMod.SPEC); } }
 * </pre>
 * The per-mod entity subclass only exists because Forge registers an entity class once.
 */
public final class BabaikaFactory {
    public static final Logger LOG = LogManager.getLogger("archaiclib/babaika");
    static final List<BabaikaSpec> SPECS = new ArrayList<>();
    private static boolean hooked;

    private BabaikaFactory() {}

    public static void register(Object mod, FMLPreInitializationEvent e, BabaikaSpec spec, Class<? extends EntityBabaika> cls) {
        Constructor<? extends EntityBabaika> c;
        try {
            c = cls.getConstructor(World.class);
        } catch (NoSuchMethodException ex) {
            throw new IllegalArgumentException(cls + " needs a public (World) constructor", ex);
        }
        spec.factory = w -> {
            try { return c.newInstance(w); } catch (ReflectiveOperationException ex) { throw new RuntimeException(ex); }
        };
        spec.cfg = new BabaikaConfig(spec);
        spec.cfg.load(new File(e.getModConfigurationDirectory(), spec.modid + ".cfg"));
        spec.spawner = new BabaikaSpawner(spec);
        LegacyModSounds.autoRegister(spec.modid);
        EntityRegistry.registerModEntity(new ResourceLocation(spec.modid, spec.NAME), cls, spec.modid + "." + spec.NAME,
                0, mod, 128, 3, true, spec.EGG_BG, spec.EGG_FG);
        MinecraftForge.EVENT_BUS.register(spec.spawner);
        com.electrifiedded.archaiclib.modern.horror.Hearing.enable();
        SPECS.add(spec);
        if (!hooked) { hooked = true; MinecraftForge.EVENT_BUS.register(BabaikaFactory.class); }
        if (FMLCommonHandler.instance().getSide().isClient()) com.electrifiedded.archaiclib.modern.babaika.client.BabaikaClient.register(spec, cls);
    }

    /** called by ArchaicLib's own serverStarting */
    public static void serverStarting(FMLServerStartingEvent e) {
        for (BabaikaSpec s : SPECS) {
            e.registerServerCommand(new BabaikaCommand(s));
            s.spawner.RELOAD_ALL = true;
        }
    }

    @SubscribeEvent
    public static void configChanged(ConfigChangedEvent.OnConfigChangedEvent e) {
        for (BabaikaSpec s : SPECS) if (s.modid.equals(e.getModID())) s.spawner.RELOAD_ALL = true;
    }
}
