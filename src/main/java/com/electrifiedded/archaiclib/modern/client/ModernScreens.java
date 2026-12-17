package com.electrifiedded.archaiclib.modern.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/** client registry of {@code modern.gui.ModernGuis} screen ids -&gt; screen factories */
@SideOnly(Side.CLIENT)
public final class ModernScreens {
    private static final Map<String, Supplier<GuiScreen>> SCREENS = new HashMap<>();

    private ModernScreens() {}

    public static void register(String id, Supplier<GuiScreen> factory) { SCREENS.put(id, factory); }

    /** opens the screen id ("" or unknown closes) */
    public static void openLocal(String id) {
        Minecraft mc = Minecraft.getMinecraft();
        Supplier<GuiScreen> f = SCREENS.get(id);
        if (f == null) {
            if (mc.currentScreen instanceof GuiModern) {
                ((GuiModern) mc.currentScreen).closedByServer = true;
                mc.displayGuiScreen(null);
            }
            return;
        }
        if (mc.currentScreen instanceof GuiModern) ((GuiModern) mc.currentScreen).closedByServer = true;
        mc.displayGuiScreen(f.get());
    }

    public static String currentId() {
        GuiScreen s = Minecraft.getMinecraft().currentScreen;
        return s instanceof GuiModern ? ((GuiModern) s).id : "";
    }
}
