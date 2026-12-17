package com.electrifiedded.archaiclib.modern.net;

import com.electrifiedded.archaiclib.modern.data.PlayerVars;
import com.electrifiedded.archaiclib.v1710.api.network.AbstractPacket;
import com.electrifiedded.archaiclib.v1710.api.network.ArchaicChannel;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import net.minecraftforge.fml.relauncher.Side;

/**
 * Server -&gt; client packets of the modern backport helpers: player variable sync ({@link PlayerVars}) and
 * 1.20 ServerLevel.sendParticles for mod particle types and modern vanilla ids ({@link #particles}).
 */
public final class ModernNet {
    private static ArchaicChannel channel;

    private ModernNet() {}

    public static synchronized void init() {
        if (channel == null) channel = new ArchaicChannel("archaiclib_mod", VarsPacket.class, ParticlesPacket.class);
    }

    public static void sendVars(EntityPlayerMP p, NBTTagCompound all) {
        init();
        VarsPacket pk = new VarsPacket();
        pk.tag = all;
        channel.sendToPlayer(pk, p);
    }

    /**
     * 1.20 ServerLevel.sendParticles(type, x, y, z, count, dx, dy, dz, speed) to the players within 64 blocks.
     * count &gt; 0: offsets gaussian * d, velocity gaussian * speed; count 0: one particle with velocity d * speed.
     * id = a {@code ModernParticles} type ("ns:id") or a 1.20 vanilla id ("minecraft:large_smoke", "campfire_cosy_smoke" ...).
     */
    public static void particles(World w, String id, double x, double y, double z, int count, double dx, double dy, double dz, double speed) {
        if (!(w instanceof WorldServer)) return;
        init();
        ParticlesPacket pk = new ParticlesPacket();
        pk.id = id.indexOf(':') < 0 ? "minecraft:" + id : id;
        pk.x = x; pk.y = y; pk.z = z; pk.count = count; pk.dx = (float) dx; pk.dy = (float) dy; pk.dz = (float) dz; pk.speed = (float) speed;
        for (EntityPlayer p : w.playerEntities)
            if (p instanceof EntityPlayerMP && p.getDistanceSq(x, y, z) < 64 * 64) channel.sendToPlayer(pk, (EntityPlayerMP) p);
    }

    public static final class VarsPacket extends AbstractPacket {
        NBTTagCompound tag;

        @Override public void writeTo(ByteBuf b, Side s) { ByteBufUtils.writeTag(b, tag); }
        @Override public void readFrom(ByteBuf b, Side s) { tag = ByteBufUtils.readTag(b); }
        @Override public void execute(Side s, EntityPlayer p) { if (s == Side.CLIENT && tag != null) PlayerVars.receive(tag); }
    }

    public static final class ParticlesPacket extends AbstractPacket {
        String id;
        double x, y, z;
        int count;
        float dx, dy, dz, speed;

        @Override public void writeTo(ByteBuf b, Side s) {
            ByteBufUtils.writeUTF8String(b, id);
            b.writeDouble(x); b.writeDouble(y); b.writeDouble(z);
            b.writeInt(count); b.writeFloat(dx); b.writeFloat(dy); b.writeFloat(dz); b.writeFloat(speed);
        }

        @Override public void readFrom(ByteBuf b, Side s) {
            id = ByteBufUtils.readUTF8String(b);
            x = b.readDouble(); y = b.readDouble(); z = b.readDouble();
            count = b.readInt(); dx = b.readFloat(); dy = b.readFloat(); dz = b.readFloat(); speed = b.readFloat();
        }

        @Override public void execute(Side s, EntityPlayer p) {
            if (s == Side.CLIENT && p != null) ModernNetClient.particles(p.world, id, x, y, z, count, dx, dy, dz, speed);
        }
    }
}
