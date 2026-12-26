/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.gui;

import com.electrifiedded.archaiclib.v1710.api.network.*;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumHand;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import net.minecraftforge.fml.relauncher.Side;

/** From a screen to its open container, or to the item in a hand, on the server. Call {@link #install} in preInit. */
public final class MenuMessages {
    private MenuMessages() {}
    /** Implemented by an item. Everything in {@code t} was sent by a client: check it. */
    public interface Receiver { void heldMessage(EntityPlayer p, EnumHand hand, NBTTagCompound t); }
    private static ArchaicChannel channel;
    public static synchronized void install() { if (channel == null) channel = new ArchaicChannel("al_menumsg", Message.class); }

    /** to the open {@link GhostMenu} */
    public static void send(int window, NBTTagCompound t) { put(window, t); }
    /** to the item in the hand */
    public static void held(EnumHand h, NBTTagCompound t) { put(-1 - h.ordinal(), t); }
    private static void put(int to, NBTTagCompound t) { Message m = new Message(); m.to = to; m.data = t; channel.sendToServer(m); }

    public static final class Message extends AbstractPacket {
        int to;
        NBTTagCompound data;
        @Override public void writeTo(ByteBuf b, Side s) { b.writeInt(to); ByteBufUtils.writeTag(b, data); }
        @Override public void readFrom(ByteBuf b, Side s) { to = b.readInt(); data = ByteBufUtils.readTag(b); }
        @Override
        public void execute(Side s, EntityPlayer p) {
            if (s != Side.SERVER || p == null || data == null || p.isSpectator()) return;
            if (to >= 0) { if (p.openContainer instanceof GhostMenu && p.openContainer.windowId == to) ((GhostMenu) p.openContainer).message(data); return; }
            EnumHand h = to == -1 ? EnumHand.MAIN_HAND : EnumHand.OFF_HAND;
            if (p.getHeldItem(h).getItem() instanceof Receiver) ((Receiver) p.getHeldItem(h).getItem()).heldMessage(p, h, data);
        }
    }
}
