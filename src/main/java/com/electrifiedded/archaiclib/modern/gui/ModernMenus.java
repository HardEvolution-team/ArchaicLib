package com.electrifiedded.archaiclib.modern.gui;

import com.electrifiedded.archaiclib.ExampleMod;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.World;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.common.network.IGuiHandler;
import net.minecraftforge.fml.common.network.NetworkRegistry;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * MCreator 1.20 "GUI with slots" (XMenu + XScreen with SlotItemHandler slots, ImageButtons and the
 * "while GUI open" tick procedure) on a 1.12 container. A {@link Spec} lists the custom slots by their MCreator
 * index and position, the player inventory origin, background images and image buttons; {@link Logic} holds the
 * procedures. Register the same specs in the same order on both sides (common preInit).
 * <pre>
 * ModernMenus.register(new ModernMenus.Spec("mymod:trades", 276, 166).inventory(108, 84)
 *     .slot(0, 149, 37, Kind.INPUT).slot(1, 207, 38, Kind.OUTPUT).slot(2, 73, 20, Kind.DISPLAY)
 *     .background(new ResourceLocation("mymod:textures/screens/trades.png"))
 *     .imageButton(5, 18, 88, 20, new ResourceLocation("mymod:textures/screens/atlas/b.png"), 88, 40)
 *     .logic(myLogic));
 * ModernMenus.open(player, "mymod:trades", x, y, z);
 * </pre>
 * Slot ids in {@link ModernMenu#get}/{@link ModernMenu#set} are the MCreator indices ({@code _menu.getSlots().get(i)}).
 */
public final class ModernMenus {
    public enum Kind {
        /** player puts items in; returned to the player on close (MCreator "drop items on close") */
        INPUT,
        /** player can only take; {@link Logic#taken} runs */
        OUTPUT,
        /** shows an item, can't be taken nor filled (MCreator "disable pickup" + "disable placement") */
        DISPLAY
    }

    public interface Logic {
        /** "while this GUI is open" procedure, server side, every player tick */
        default void tick(EntityPlayerMP p, ModernMenu m) {}
        /** ImageButton press (index in spec order), server side */
        default void button(EntityPlayerMP p, ModernMenu m, int button) {}
        /** an OUTPUT slot was taken from (MCreator slot "on take" procedure) */
        default void taken(EntityPlayer p, ModernMenu m, int slot, ItemStack stack) {}
        /** "GUI closed" procedure */
        default void closed(EntityPlayer p, ModernMenu m) {}
    }

    public static final class SlotSpec {
        public final int index, x, y;
        public final Kind kind;
        SlotSpec(int index, int x, int y, Kind kind) { this.index = index; this.x = x; this.y = y; this.kind = kind; }
    }

    public static final class ButtonSpec {
        public final int x, y, w, h, texW, texH;
        public final ResourceLocation atlas;
        ButtonSpec(int x, int y, int w, int h, ResourceLocation atlas, int texW, int texH) {
            this.x = x; this.y = y; this.w = w; this.h = h; this.atlas = atlas; this.texW = texW; this.texH = texH;
        }
    }

    public static final class Spec {
        public final String id;
        public final int width, height;
        public int invX = -1, invY = -1;
        public final List<SlotSpec> slots = new ArrayList<>();
        public final List<ButtonSpec> buttons = new ArrayList<>();
        public final List<ResourceLocation> backgrounds = new ArrayList<>();
        public Logic logic = new Logic() {};
        int guiId;

        public Spec(String id, int width, int height) { this.id = id; this.width = width; this.height = height; }

        /** player inventory: 3 rows at (x, y), hotbar at y + 58 (MCreator default layout) */
        public Spec inventory(int x, int y) { invX = x; invY = y; return this; }
        public Spec slot(int index, int x, int y, Kind kind) { slots.add(new SlotSpec(index, x, y, kind)); return this; }
        /** drawn at (0,0) with the GUI size, in order */
        public Spec background(ResourceLocation tex) { backgrounds.add(tex); return this; }
        /** MCreator ImageButton: atlas texW x texH with the hovered sprite at v = h */
        public Spec imageButton(int x, int y, int w, int h, ResourceLocation atlas, int texW, int texH) {
            buttons.add(new ButtonSpec(x, y, w, h, atlas, texW, texH)); return this;
        }
        public Spec logic(Logic l) { logic = l; return this; }

        int size() { int n = 0; for (SlotSpec s : slots) n = Math.max(n, s.index + 1); return n; }
    }

    private static final List<Spec> BY_GUI = new ArrayList<>();
    private static final Map<String, Spec> BY_ID = new HashMap<>();
    private static boolean init;

    /** menu gui ids start here; ids below belong to the HaEv GUIs ({@code haev.blocks.CommonGuiHandler}) */
    private static final int BASE = 0x100000;

    private ModernMenus() {}

    // ---- containers of their own ----

    /** what {@link IGuiHandler} asks for; {@code x} is free for the caller */
    public interface Factory { Object make(EntityPlayer p, int x, int y, int z); }
    private static final int OWN = 0x200000;
    private static final List<Factory[]> FACTORIES = new ArrayList<>();
    private static final Map<String, Integer> OWN_IDS = new HashMap<>();
    /** Both sides, same order. The screen must not name client classes outside of a nested class. */
    public static synchronized void container(String id, Factory container, Factory screen) {
        if (OWN_IDS.containsKey(id)) return;
        OWN_IDS.put(id, OWN + FACTORIES.size());
        FACTORIES.add(new Factory[]{container, screen});
        init();
    }
    /** server */
    public static void openContainer(EntityPlayer p, String id, int x, int y, int z) {
        Integer n = OWN_IDS.get(id);
        if (n != null && !p.world.isRemote) p.openGui(ExampleMod.INSTANCE, n, p.world, x, y, z);
    }
    private static Object own(int id, int side, EntityPlayer p, int x, int y, int z) { return id - OWN < FACTORIES.size() ? FACTORIES.get(id - OWN)[side].make(p, x, y, z) : null; }

    public static synchronized void init() {
        if (init) return;
        init = true;
        NetworkRegistry.INSTANCE.registerGuiHandler(ExampleMod.INSTANCE, new Handler());
        MinecraftForge.EVENT_BUS.register(new Hook());
    }

    /** both sides, same order */
    public static synchronized Spec register(Spec s) {
        if (BY_ID.containsKey(s.id)) return BY_ID.get(s.id);
        s.guiId = BASE + BY_GUI.size();
        BY_GUI.add(s);
        BY_ID.put(s.id, s);
        return s;
    }

    public static Spec spec(String id) { return BY_ID.get(id); }

    /** server: NetworkHooks.openScreen(player, menu at pos) */
    public static void open(EntityPlayer p, String id, int x, int y, int z) {
        Spec s = BY_ID.get(id);
        if (s == null || p.world.isRemote) return;
        init();
        p.openGui(ExampleMod.INSTANCE, s.guiId, p.world, x, y, z);
    }

    /** the open menu of this spec id, or null ({@code player.containerMenu instanceof XMenu}) */
    public static ModernMenu openMenu(EntityPlayer p, String id) {
        if (p.openContainer instanceof ModernMenu && ((ModernMenu) p.openContainer).spec.id.equals(id)) return (ModernMenu) p.openContainer;
        return null;
    }

    static final class Handler implements IGuiHandler {
        private final IGuiHandler haev = new com.electrifiedded.archaiclib.haev.blocks.CommonGuiHandler();

        @Override
        public Object getServerGuiElement(int id, EntityPlayer p, World w, int x, int y, int z) {
            if (id >= OWN) return own(id, 0, p, x, y, z);
            if (id < BASE) return haev.getServerGuiElement(id, p, w, x, y, z);
            id -= BASE;
            if (id >= BY_GUI.size()) return null;
            return new ModernMenu(BY_GUI.get(id), p, x, y, z);
        }

        @Override
        public Object getClientGuiElement(int id, EntityPlayer p, World w, int x, int y, int z) {
            if (id >= OWN) return own(id, 1, p, x, y, z);
            if (id < BASE) return haev.getClientGuiElement(id, p, w, x, y, z);
            id -= BASE;
            if (id >= BY_GUI.size()) return null;
            return ClientBridge.screen(new ModernMenu(BY_GUI.get(id), p, x, y, z));
        }
    }

    static final class ClientBridge {
        static Object screen(ModernMenu m) { return new com.electrifiedded.archaiclib.modern.client.GuiModernMenu(m); }
    }

    public static final class Hook {
        @SubscribeEvent
        public void tick(TickEvent.PlayerTickEvent e) {
            if (e.phase != TickEvent.Phase.END || e.player.world.isRemote) return;
            if (e.player.openContainer instanceof ModernMenu && e.player instanceof EntityPlayerMP) {
                ModernMenu m = (ModernMenu) e.player.openContainer;
                m.spec.logic.tick((EntityPlayerMP) e.player, m);
                m.detectAndSendChanges();
            }
        }
    }
}
