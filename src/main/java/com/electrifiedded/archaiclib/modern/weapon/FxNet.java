package com.electrifiedded.archaiclib.modern.weapon;

import io.netty.buffer.ByteBuf;
import java.util.*;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.minecraftforge.fml.common.network.NetworkRegistry;
import net.minecraftforge.fml.common.network.simpleimpl.*;
import net.minecraftforge.fml.relauncher.*;

/**
 * Tells clients near by to show an effect: a number of the mod, a place, a direction and a few values. One message per
 * event; what it looks like is up to the client. Create one per mod in preInit, on both sides.
 */
public final class FxNet {
    /** Runs on the client thread, in the world of the event. */
    public interface Show {void show(int id,Vec3d at,Vec3d dir,float[] values);}
    private static final Map<String,Show> SHOWS=new HashMap<>();
    private static SimpleNetworkWrapper channel;
    private final String mod;
    public FxNet(String mod) {
        this.mod=mod;
        if(channel!=null)return;
        channel=NetworkRegistry.INSTANCE.newSimpleChannel("archaic_fx");
        channel.registerMessage(Handler.class,Message.class,0,Side.CLIENT);
    }
    public void client(Show show) {SHOWS.put(mod,show);}
    public void send(World w,Vec3d at,Vec3d dir,double range,int id,float... values) {
        if(w.isRemote)return;
        Message m=new Message();
        m.mod=mod;m.dimension=w.provider.getDimension();m.id=id;m.at=at;m.dir=dir;m.values=values;
        channel.sendToAllAround(m,new NetworkRegistry.TargetPoint(m.dimension,at.x,at.y,at.z,range));
    }
    /** Adds to the motion of an entity; for a player on its own client, which knows the motion best. */
    public static void push(net.minecraft.entity.Entity e,Vec3d by) {
        if(e.world.isRemote)return;
        if(e instanceof net.minecraft.entity.player.EntityPlayerMP p && channel!=null) {
            Message m=new Message();
            m.mod="";m.dimension=e.dimension;m.id=0;m.at=Vec3d.ZERO;m.dir=by;m.values=new float[0];
            channel.sendTo(m,p);
        } else {e.addVelocity(by.x,by.y,by.z);e.velocityChanged=true;}
    }
    public static final class Message implements IMessage {
        private String mod;private int dimension,id;private Vec3d at,dir;private float[] values;
        @Override public void toBytes(ByteBuf b) {
            net.minecraftforge.fml.common.network.ByteBufUtils.writeUTF8String(b,mod);
            b.writeInt(dimension).writeByte(id).writeDouble(at.x).writeDouble(at.y).writeDouble(at.z);
            b.writeFloat((float)dir.x).writeFloat((float)dir.y).writeFloat((float)dir.z).writeByte(values.length);
            for(float v:values)b.writeFloat(v);
        }
        @Override public void fromBytes(ByteBuf b) {
            mod=net.minecraftforge.fml.common.network.ByteBufUtils.readUTF8String(b);
            dimension=b.readInt();id=b.readByte();at=new Vec3d(b.readDouble(),b.readDouble(),b.readDouble());
            dir=new Vec3d(b.readFloat(),b.readFloat(),b.readFloat());
            values=new float[b.readUnsignedByte()];
            for(int i=0;i<values.length;i++)values[i]=b.readFloat();
        }
    }
    public static final class Handler implements IMessageHandler<Message,IMessage> {
        @Override public IMessage onMessage(Message m,MessageContext c) {ClientSide.run(m);return null;}
    }
    @SideOnly(Side.CLIENT) private static final class ClientSide {
        static void run(Message m) {
            net.minecraft.client.Minecraft mc=net.minecraft.client.Minecraft.getMinecraft();
            mc.addScheduledTask(()->{
                if(m.mod.isEmpty()) {if(mc.player!=null)mc.player.addVelocity(m.dir.x,m.dir.y,m.dir.z);return;}
                Show s=SHOWS.get(m.mod);
                if(s!=null && mc.world!=null && mc.world.provider.getDimension()==m.dimension)s.show(m.id,m.at,m.dir,m.values);
            });
        }
    }
}
