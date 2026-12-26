package com.electrifiedded.archaiclib.haev.api.explosion;

import io.netty.buffer.ByteBuf;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.IMessageHandler;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/** Wire representation of a charge. No renderer class is linked from the common network code. */
public final class ExplosionFxMessage implements IMessage {
    public double x, y, z;
    public float yieldTons, radius;
    public long seed;
    public ExplosionFxMessage() {}
    public ExplosionFxMessage(double x, double y, double z, float yieldTons, float radius, long seed) {
        this.x = x; this.y = y; this.z = z; this.yieldTons = yieldTons; this.radius = radius; this.seed = seed;
    }
    @Override public void fromBytes(ByteBuf b) {
        x = b.readDouble(); y = b.readDouble(); z = b.readDouble();
        yieldTons = b.readFloat(); radius = b.readFloat(); seed = b.readLong();
    }
    @Override public void toBytes(ByteBuf b) {
        b.writeDouble(x); b.writeDouble(y); b.writeDouble(z);
        b.writeFloat(yieldTons); b.writeFloat(radius); b.writeLong(seed);
    }
    public static final class Handler implements IMessageHandler<ExplosionFxMessage, IMessage> {
        @Override @SideOnly(Side.CLIENT)
        public IMessage onMessage(ExplosionFxMessage m, MessageContext context) {
            net.minecraft.client.Minecraft.getMinecraft().addScheduledTask(() -> {
                ExplosionFxNetwork.FxHook hook = ExplosionFxNetwork.clientHook;
                if (hook != null) hook.spawn(m.x, m.y, m.z, m.yieldTons, m.radius, m.seed);
            });
            return null;
        }
    }
}
