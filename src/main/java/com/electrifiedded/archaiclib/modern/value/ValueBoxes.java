/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.value;

import com.electrifiedded.archaiclib.v1710.api.network.AbstractPacket;
import com.electrifiedded.archaiclib.v1710.api.network.ArchaicChannel;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.*;
import net.minecraft.util.math.*;
import net.minecraft.world.World;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.eventhandler.*;
import net.minecraftforge.fml.relauncher.Side;

/** Input of {@link IValueBox} tiles. Call {@link #install} in preInit of a mod that has them. */
public final class ValueBoxes {
    private ValueBoxes() {}
    private static ArchaicChannel channel;

    public static synchronized void install() {
        if (channel != null) return;
        channel = new ArchaicChannel("archaiclib_value", SetValue.class);
        MinecraftForge.EVENT_BUS.register(ValueBoxes.class);
        if (FMLCommonHandler.instance().getSide() == Side.CLIENT) com.electrifiedded.archaiclib.modern.value.client.ValueBoxClient.install();
    }

    /** a point made for the south side (pixels) turned to another side */
    public static Vec3d onSide(EnumFacing side, double x, double y, double z) {
        double a = x / 16 - .5, b = y / 16 - .5, c = z / 16 - .5;
        switch (side) {
            case NORTH: a = -a; c = -c; break;
            case EAST: { double t = a; a = c; c = -t; break; }
            case WEST: { double t = a; a = -c; c = t; break; }
            case UP: { double t = b; b = c; c = -t; break; }
            case DOWN: { double t = b; b = -c; c = t; break; }
            default:
        }
        return new Vec3d(a + .5, b + .5, c + .5);
    }

    public static boolean mayUse(EntityPlayer p) { return p != null && !p.isSpectator() && !p.isSneaking() && p.capabilities.allowEdit; }

    /** @param hit point relative to the block */
    public static boolean isHit(IValueBox b, EnumFacing side, Vec3d hit) {
        Vec3d s = side == null ? null : b.valueSpot(side);
        return s != null && s.distanceTo(hit) < b.valueReach();
    }

    /** @return number of the field that is hit, the nearest of several; -1 = none */
    public static int hit(@javax.annotation.Nullable TileEntity t, EnumFacing side, Vec3d hit) {
        if (!(t instanceof IValueHost) || side == null) return -1;
        IValueBox[] l = ((IValueHost) t).valuesOn(side);
        int best = -1;
        for (int i = 0; i < l.length; i++)
            if (isHit(l[i], side, hit) && (best < 0 || l[i].valueSpot(side).squareDistanceTo(hit) < l[best].valueSpot(side).squareDistanceTo(hit))) best = i;
        return best;
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onUse(PlayerInteractEvent.RightClickBlock e) {
        World w = e.getWorld();
        EntityPlayer p = e.getEntityPlayer();
        if (!mayUse(p) || p instanceof FakePlayer || e.getHitVec() == null || e.getFace() == null) return;
        TileEntity t = w.getTileEntity(e.getPos());
        BlockPos o = e.getPos();
        int n = hit(t, e.getFace(), e.getHitVec().subtract(o.getX(), o.getY(), o.getZ()));
        if (n < 0 || !((IValueHost) t).valuesOn(e.getFace())[n].valueTakes(p.getHeldItem(e.getHand()))) return;
        e.setCanceled(true);
        e.setCancellationResult(EnumActionResult.SUCCESS);
        if (w.isRemote) com.electrifiedded.archaiclib.modern.value.client.ValueBoxClient.press(o, e.getFace(), n, e.getHand());
    }

    public static void send(BlockPos pos, EnumFacing side, int number, int row, int column) {
        SetValue m = new SetValue();
        m.pos = pos; m.side = side; m.number = number; m.row = row; m.column = column;
        channel.sendToServer(m);
    }

    /** a short press; row -1 = main hand, -2 = off hand */
    public static void sendTap(BlockPos pos, EnumFacing side, int number, EnumHand hand) { send(pos, side, number, hand == EnumHand.MAIN_HAND ? -1 : -2, 0); }

    public static final class SetValue extends AbstractPacket {
        BlockPos pos;
        EnumFacing side;
        int number, row, column;

        @Override public void writeTo(ByteBuf b, Side s) { b.writeLong(pos.toLong()); b.writeByte(side.getIndex()); b.writeByte(number); b.writeByte(row); b.writeInt(column); }
        @Override public void readFrom(ByteBuf b, Side s) { pos = BlockPos.fromLong(b.readLong()); side = EnumFacing.byIndex(b.readUnsignedByte()); number = b.readUnsignedByte(); row = b.readByte(); column = b.readInt(); }

        @Override
        public void execute(Side s, EntityPlayer p) {
            // the screen was opened by a hit within reach; a little more for a player pushed away meanwhile
            if (s != Side.SERVER || !mayUse(p) || !p.world.isBlockLoaded(pos) || p.getDistanceSqToCenter(pos) > 10 * 10 || !p.world.isBlockModifiable(p, pos)) return;
            TileEntity t = p.world.getTileEntity(pos);
            IValueBox[] l = t instanceof IValueHost ? ((IValueHost) t).valuesOn(side) : IValueHost.NO_VALUES;
            if (number >= l.length) return;
            IValueBox v = l[number];
            if (row < 0) { v.valueTapped(p, row == -1 ? EnumHand.MAIN_HAND : EnumHand.OFF_HAND); return; }
            if (!v.valueSlides() || row >= v.valueRows().length) return;
            int c = MathHelper.clamp(column, 0, v.valueColumns());
            if (row == v.valueRow() && c == v.valueColumn()) return;
            v.applyValue(row, c);
            p.world.playSound(null, pos, net.minecraft.init.SoundEvents.ENTITY_ITEMFRAME_ADD_ITEM, SoundCategory.BLOCKS, .25f, .1f);
        }
    }
}
