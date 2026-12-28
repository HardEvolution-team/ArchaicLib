package com.electrifiedded.archaiclib.modern.weapon;

import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fml.common.network.NetworkRegistry;
import net.minecraftforge.fml.common.network.simpleimpl.*;
import net.minecraftforge.fml.relauncher.Side;

/** What the hand does with an ItemGun. Call init() in preInit. */
public final class GunNet {
    private static SimpleNetworkWrapper net;
    public static void init() {
        if(net!=null)return;
        net=NetworkRegistry.INSTANCE.newSimpleChannel("archaic_gun");
        net.registerMessage(Act.class,Act.class,0,Side.SERVER);
    }
    public static void send(boolean reload) {net.sendToServer(new Act(reload));}

    public static final class Act implements IMessage,IMessageHandler<Act,IMessage> {
        private boolean reload;
        public Act() {}
        Act(boolean r) {reload=r;}
        @Override public void fromBytes(ByteBuf b) {reload=b.readBoolean();}
        @Override public void toBytes(ByteBuf b) {b.writeBoolean(reload);}
        @Override public IMessage onMessage(Act m,MessageContext c) {
            EntityPlayerMP p=c.getServerHandler().player;
            p.getServerWorld().addScheduledTask(()->{
                ItemStack s=p.getHeldItemMainhand();
                if(!p.isEntityAlive() || p.isSpectator() || !(s.getItem() instanceof ItemGun g))return;
                if(m.reload)g.reload(p,s); else g.fire(p,s);
            });
            return null;
        }
    }
}
