package com.electrifiedded.archaiclib.modern.gui;

import com.electrifiedded.archaiclib.v1710.api.network.AbstractPacket;
import com.electrifiedded.archaiclib.v1710.api.network.ArchaicChannel;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import net.minecraftforge.fml.relauncher.Side;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * MCreator 1.20 "GUI with menu" replacement without containers: the server opens a client screen by id
 * ({@code NetworkHooks.openScreen(player, XMenu)}), remembers which one the player has open
 * ({@code player.containerMenu instanceof XMenu} -&gt; {@link #isOpen}), and receives its button presses
 * ({@code XButtonMessage.handleButtonAction}) through handlers registered per screen id.
 * Client screens are registered in {@code modern.client.ModernScreens}; extend {@code GuiModern} for them.
 * <pre>
 * ModernGuis.onButton("mymod:book", (p, id) -&gt; { if (id == 0) ModernGuis.close(p); });
 * ModernGuis.open(player, "mymod:book");
 * </pre>
 */
public final class ModernGuis {
    private static ArchaicChannel channel;
    private static final Map<String, BiConsumer<EntityPlayerMP, Integer>> BUTTONS = new HashMap<>();
    private static final Map<UUID, String> OPEN = new HashMap<>();

    private ModernGuis() {}

    public static synchronized void init() {
        if (channel != null) return;
        channel = new ArchaicChannel("archaiclib_gui", OpenPacket.class, ButtonPacket.class, ClosedPacket.class);
        MinecraftForge.EVENT_BUS.register(new Hook());
    }

    /** server: button handler of a screen id (button ids are the screen's own numbering) */
    public static void onButton(String screen, BiConsumer<EntityPlayerMP, Integer> handler) {
        init();
        BUTTONS.put(screen, handler);
    }

    /** server: open the client screen {@code screen} for the player (replaces the one open) */
    public static void open(EntityPlayer p, String screen) {
        if (!(p instanceof EntityPlayerMP)) return;
        init();
        OPEN.put(p.getUniqueID(), screen);
        OpenPacket pk = new OpenPacket();
        pk.id = screen;
        channel.sendToPlayer(pk, (EntityPlayerMP) p);
    }

    /** server: close any screen (1.20 player.closeContainer()) */
    public static void close(EntityPlayer p) {
        if (!(p instanceof EntityPlayerMP)) return;
        init();
        OPEN.remove(p.getUniqueID());
        OpenPacket pk = new OpenPacket();
        pk.id = "";
        channel.sendToPlayer(pk, (EntityPlayerMP) p);
    }

    /** the screen id the player has open (server: as last opened/closed; client: the current GuiModern) */
    public static String openId(EntityPlayer p) {
        if (p.world.isRemote) return ClientBridge.current();
        String s = OPEN.get(p.getUniqueID());
        return s == null ? "" : s;
    }

    public static boolean isOpen(EntityPlayer p, String screen) { return screen.equals(openId(p)); }

    /** client: press a button of the open screen; the server handler runs (also a client handler if given to GuiModern) */
    public static void pressButton(String screen, int button) {
        init();
        ButtonPacket pk = new ButtonPacket();
        pk.id = screen;
        pk.button = button;
        channel.sendToServer(pk);
    }

    /** client: tell the server the screen was closed by the player (Esc / Done) */
    public static void notifyClosed(String screen) {
        init();
        ClosedPacket pk = new ClosedPacket();
        pk.id = screen;
        channel.sendToServer(pk);
    }

    public static final class OpenPacket extends AbstractPacket {
        String id;
        @Override public void writeTo(ByteBuf b, Side s) { ByteBufUtils.writeUTF8String(b, id); }
        @Override public void readFrom(ByteBuf b, Side s) { id = ByteBufUtils.readUTF8String(b); }
        @Override public void execute(Side s, EntityPlayer p) { if (s == Side.CLIENT) ClientBridge.open(id); }
    }

    public static final class ButtonPacket extends AbstractPacket {
        String id;
        int button;
        @Override public void writeTo(ByteBuf b, Side s) { ByteBufUtils.writeUTF8String(b, id); b.writeInt(button); }
        @Override public void readFrom(ByteBuf b, Side s) { id = ByteBufUtils.readUTF8String(b); button = b.readInt(); }
        @Override public void execute(Side s, EntityPlayer p) {
            if (s != Side.SERVER || !(p instanceof EntityPlayerMP)) return;
            if (!id.equals(OPEN.get(p.getUniqueID()))) return; // stale or forged press
            BiConsumer<EntityPlayerMP, Integer> h = BUTTONS.get(id);
            if (h != null) h.accept((EntityPlayerMP) p, button);
        }
    }

    public static final class ClosedPacket extends AbstractPacket {
        String id;
        @Override public void writeTo(ByteBuf b, Side s) { ByteBufUtils.writeUTF8String(b, id); }
        @Override public void readFrom(ByteBuf b, Side s) { id = ByteBufUtils.readUTF8String(b); }
        @Override public void execute(Side s, EntityPlayer p) {
            if (s == Side.SERVER && p != null && id.equals(OPEN.get(p.getUniqueID()))) OPEN.remove(p.getUniqueID());
        }
    }

    public static final class Hook {
        @SubscribeEvent
        public void logout(PlayerEvent.PlayerLoggedOutEvent e) { OPEN.remove(e.player.getUniqueID()); }
        @SubscribeEvent
        public void dim(PlayerEvent.PlayerChangedDimensionEvent e) { OPEN.remove(e.player.getUniqueID()); }
    }

    /** indirection so the common class never loads client classes on a dedicated server */
    static final class ClientBridge {
        static void open(String id) { com.electrifiedded.archaiclib.modern.client.ModernScreens.openLocal(id); }
        static String current() { return com.electrifiedded.archaiclib.modern.client.ModernScreens.currentId(); }
    }
}
