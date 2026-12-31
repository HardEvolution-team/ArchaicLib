package com.electrifiedded.archaiclib.modern.net;

import com.electrifiedded.archaiclib.v1710.api.network.*;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.math.Vec3d;
import net.minecraftforge.fml.common.network.NetworkRegistry;
import net.minecraftforge.fml.relauncher.Side;

/** One server-authored visual event: segment, particle burst or tracked object update. */
public abstract class VisualPacket extends AbstractPacket {
    public int owner,id,kind;
    public Vec3d start,end;
    public void broadcast(ArchaicChannel net,EntityPlayer source,int id,int kind,Vec3d start,Vec3d end) {
        broadcast(net,(net.minecraft.entity.Entity)source,id,kind,start,end);
    }
    public void broadcast(ArchaicChannel net,net.minecraft.entity.Entity source,int id,int kind,Vec3d start,Vec3d end) {
        owner=source.getEntityId();this.id=id;this.kind=kind;this.start=start;this.end=end;
        net.sendToAllAround(this,new NetworkRegistry.TargetPoint(source.dimension,start.x,start.y,start.z,128));
    }
    @Override public void writeTo(ByteBuf b,Side s) {
        b.writeInt(owner).writeInt(id).writeByte(kind).writeDouble(start.x).writeDouble(start.y).writeDouble(start.z);
        b.writeFloat((float)(end.x-start.x)).writeFloat((float)(end.y-start.y)).writeFloat((float)(end.z-start.z));
    }
    @Override public void readFrom(ByteBuf b,Side s) {
        owner=b.readInt();id=b.readInt();kind=b.readUnsignedByte();start=new Vec3d(b.readDouble(),b.readDouble(),b.readDouble());
        end=start.add(b.readFloat(),b.readFloat(),b.readFloat());
    }
    @Override public final void execute(Side s,EntityPlayer p) {if(s==Side.CLIENT && p!=null) display();}
    protected abstract void display();
}
