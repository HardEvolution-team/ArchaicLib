package com.electrifiedded.archaiclib.modern.entity;

import io.netty.buffer.ByteBuf;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinWorldEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.network.NetworkRegistry;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;
import net.minecraftforge.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import net.minecraftforge.fml.relauncher.Side;

/**
 * The size of a creature as a whole (what 1.20.5 does with the scale attribute): hit box, eye height and model.
 * The server says the size with {@link #set}; it is kept with the creature and sent to those who see it.
 * Call {@link #init} while the mod loads. Reach is up to the mod: blocks have {@code EntityPlayer.REACH_DISTANCE},
 * for creatures a player of a scale above 1 reaches 3 x scale.
 */
public final class EntityScale {
    private EntityScale() {}
    private static final String KEY = "ArchaicScale", WIDTH = "ArchaicScaleWidth", HEIGHT = "ArchaicScaleHeight", APPLIED_W = "ArchaicScaleAppliedW", APPLIED_H = "ArchaicScaleAppliedH";
    private static SimpleNetworkWrapper net;

    public static synchronized void init() {
        if (net != null) return;
        net = NetworkRegistry.INSTANCE.newSimpleChannel("archaic_scale");
        net.registerMessage(Handler.class, Packet.class, 0, Side.CLIENT);
        MinecraftForge.EVENT_BUS.register(new EntityScale.Events());
        if (FMLCommonHandler.instance().getSide() == Side.CLIENT) EntityScaleClient.init();
    }

    public static float get(Entity e) {
        float f = e.getEntityData().getFloat(KEY);
        return f <= 0 ? 1 : f;
    }

    /** the room that the creature would take at this size; its feet stay where they are */
    public static AxisAlignedBB boxAt(EntityLivingBase e, float scale) {
        AxisAlignedBB b = e.getEntityBoundingBox();
        double r = scale / get(e), x = (b.maxX - b.minX) * r / 2, z = (b.maxZ - b.minZ) * r / 2;
        return new AxisAlignedBB(e.posX - x, b.minY, e.posZ - z, e.posX + x, b.minY + (b.maxY - b.minY) * r, e.posZ + z);
    }

    public static void set(EntityLivingBase e, float scale) {
        if (e.world.isRemote || Math.abs(get(e) - scale) < 1e-4f) return;
        store(e, scale);
        Packet p = new Packet(e.getEntityId(), get(e));
        net.sendToAllTracking(p, e);
        if (e instanceof EntityPlayerMP && ((EntityPlayerMP) e).connection != null) net.sendTo(p, (EntityPlayerMP) e);
    }

    static void store(EntityLivingBase e, float scale) {
        if (Math.abs(scale - 1) < 1e-4f) e.getEntityData().removeTag(KEY);
        else e.getEntityData().setFloat(KEY, scale);
        apply(e);
    }

    /** the box of a player of this size; called by the mixin instead of {@code EntityPlayer.updateSize} */
    public static boolean sizePlayer(EntityPlayer p) {
        float s = get(p);
        if (s == 1) return false;
        float w = .6f, h = 1.8f;
        if (p.isElytraFlying()) h = .6f;
        else if (p.isPlayerSleeping()) { w = .2f; h = .2f; s = 1; }
        else if (p.isSneaking()) h = 1.65f;
        w *= s;
        h *= s;
        if (w != p.width || h != p.height) {
            AxisAlignedBB b = new AxisAlignedBB(p.posX - w / 2, p.getEntityBoundingBox().minY, p.posZ - w / 2, p.posX + w / 2, p.getEntityBoundingBox().minY + h, p.posZ + w / 2);
            // no room (under a slab, standing up): stay as it was
            if (!p.world.collidesWithAnyBlock(b.shrink(1e-4))) resize(p, w, h, b);
        }
        p.eyeHeight = p.getDefaultEyeHeight() * get(p);
        return true;
    }

    /** setSize moves a creature that grows; here the feet stay */
    private static void resize(EntityLivingBase e, float w, float h, AxisAlignedBB b) {
        e.width = w;
        e.height = h;
        e.setEntityBoundingBox(b);
    }

    private static void apply(EntityLivingBase e) {
        float s = get(e);
        if (e instanceof EntityPlayer) {
            if (!sizePlayer((EntityPlayer) e)) {
                // back to normal: updateSize takes over again
                ((EntityPlayer) e).eyeHeight = ((EntityPlayer) e).getDefaultEyeHeight();
            }
            return;
        }
        float w = e.width, h = e.height;
        // a size that is not ours is a new one of the creature itself (a child that grows up, a slime)
        if (w != e.getEntityData().getFloat(APPLIED_W) || h != e.getEntityData().getFloat(APPLIED_H) || !e.getEntityData().hasKey(WIDTH)) {
            e.getEntityData().setFloat(WIDTH, w);
            e.getEntityData().setFloat(HEIGHT, h);
        }
        float nw = e.getEntityData().getFloat(WIDTH) * s, nh = e.getEntityData().getFloat(HEIGHT) * s;
        if (nw != w || nh != h) {
            AxisAlignedBB b = e.getEntityBoundingBox();
            resize(e, nw, nh, new AxisAlignedBB(e.posX - nw / 2, b.minY, e.posZ - nw / 2, e.posX + nw / 2, b.minY + nh, e.posZ + nw / 2));
        }
        if (s == 1) {
            for (String k : new String[]{WIDTH, HEIGHT, APPLIED_W, APPLIED_H}) e.getEntityData().removeTag(k);
        } else {
            e.getEntityData().setFloat(APPLIED_W, nw);
            e.getEntityData().setFloat(APPLIED_H, nh);
        }
    }

    public static final class Events {
        @SubscribeEvent
        public void tick(LivingEvent.LivingUpdateEvent ev) {
            EntityLivingBase e = ev.getEntityLiving();
            if (!(e instanceof EntityPlayer) && e.getEntityData().hasKey(KEY)) apply(e);
        }
        @SubscribeEvent
        public void join(EntityJoinWorldEvent ev) {
            Entity e = ev.getEntity();
            if (ev.getWorld().isRemote || !(e instanceof EntityPlayerMP) || get(e) == 1) return;
            if (((EntityPlayerMP) e).connection != null) net.sendTo(new Packet(e.getEntityId(), get(e)), (EntityPlayerMP) e);
        }
        @SubscribeEvent
        public void seen(PlayerEvent.StartTracking ev) {
            Entity e = ev.getTarget();
            if (get(e) != 1 && ev.getEntityPlayer() instanceof EntityPlayerMP) net.sendTo(new Packet(e.getEntityId(), get(e)), (EntityPlayerMP) ev.getEntityPlayer());
        }
        @SubscribeEvent
        public void in(net.minecraftforge.fml.common.gameevent.PlayerEvent.PlayerLoggedInEvent ev) {
            if (get(ev.player) != 1 && ev.player instanceof EntityPlayerMP) net.sendTo(new Packet(ev.player.getEntityId(), get(ev.player)), (EntityPlayerMP) ev.player);
        }
    }

    public static final class Packet implements IMessage {
        int id;
        float scale;
        public Packet() {}
        Packet(int id, float scale) { this.id = id; this.scale = scale; }
        @Override public void fromBytes(ByteBuf b) { id = b.readInt(); scale = b.readFloat(); }
        @Override public void toBytes(ByteBuf b) { b.writeInt(id); b.writeFloat(scale); }
    }

    public static final class Handler implements IMessageHandler<Packet, IMessage> {
        @Override
        public IMessage onMessage(Packet m, MessageContext c) {
            EntityScaleClient.receive(m.id, m.scale);
            return null;
        }
    }
}
