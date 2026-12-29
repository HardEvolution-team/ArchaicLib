package com.electrifiedded.archaiclib.modern.wave;

import java.util.*;
import java.util.function.Function;
import net.minecraft.entity.*;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.math.*;
import net.minecraft.util.text.*;
import net.minecraft.world.*;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

/**
 * Server side waves: a queue of monsters that come at a player from around, a few alive at a time,
 * with a boss bar counting the rest. Not saved: a wave ends with the server.
 */
public final class Waves {
    private static final Map<UUID,Wave> RUNNING=new HashMap<>();
    private static boolean registered;

    private static final class Wave {
        final Deque<Function<World,EntityLiving>> queue;
        final List<EntityLiving> alive=new ArrayList<>();
        final int total,cap;
        final String title;
        final Runnable won;
        final BossInfoServer bar;
        final int dimension;
        int wait;

        Wave(EntityPlayerMP p,String title,List<Function<World,EntityLiving>> spawns,int cap,Runnable won) {
            queue=new ArrayDeque<>(spawns);total=spawns.size();this.cap=cap;this.title=title;this.won=won;
            dimension=p.dimension;
            bar=new BossInfoServer(new TextComponentString(title),BossInfo.Color.RED,BossInfo.Overlay.PROGRESS);
            bar.addPlayer(p);
        }
    }

    /** Starts a wave for this player, ending the one already running. */
    public static void start(EntityPlayerMP p,String title,List<Function<World,EntityLiving>> spawns,int cap,Runnable won) {
        if(!registered) {MinecraftForge.EVENT_BUS.register(Waves.class);registered=true;}
        stop(p,false);
        RUNNING.put(p.getUniqueID(),new Wave(p,title,spawns,cap,won));
    }

    /** @param remove take the living ones of the wave away too */
    public static boolean stop(EntityPlayerMP p,boolean remove) {
        Wave w=RUNNING.remove(p.getUniqueID());
        if(w==null)return false;
        w.bar.setVisible(false);
        for(EntityPlayerMP viewer:new ArrayList<>(w.bar.getPlayers()))w.bar.removePlayer(viewer);
        if(remove)for(EntityLiving e:w.alive)e.setDead();
        return true;
    }

    /** Monsters still to kill, -1 without a wave. */
    public static int left(EntityPlayerMP p) {
        Wave w=RUNNING.get(p.getUniqueID());
        return w==null?-1:w.queue.size()+w.alive.size();
    }

    @SubscribeEvent public static void tick(TickEvent.PlayerTickEvent e) {
        if(e.phase!=TickEvent.Phase.END || !(e.player instanceof EntityPlayerMP))return;
        EntityPlayerMP p=(EntityPlayerMP)e.player;
        Wave w=RUNNING.get(p.getUniqueID());
        if(w==null)return;
        if(p.dimension!=w.dimension || p.world.getDifficulty()==EnumDifficulty.PEACEFUL) {stop(p,true);return;}
        // a respawned player is a new object
        if(!w.bar.getPlayers().contains(p)) {
            for(EntityPlayerMP old:new ArrayList<>(w.bar.getPlayers()))w.bar.removePlayer(old);
            w.bar.addPlayer(p);
        }
        w.alive.removeIf(m->!m.isEntityAlive() || m.world!=p.world);
        if(w.wait>0)w.wait--;
        else if(!w.queue.isEmpty() && w.alive.size()<w.cap && p.isEntityAlive())spawn(p,w);
        if(p.ticksExisted%40==0)for(EntityLiving m:w.alive)
            if(m.getAttackTarget()==null && !p.capabilities.disableDamage)m.setAttackTarget(p);
        int left=w.queue.size()+w.alive.size();
        w.bar.setPercent((float)left/Math.max(1,w.total));
        w.bar.setName(new TextComponentString(w.title+" - "+left));
        if(left==0) {stop(p,false);if(w.won!=null)w.won.run();}
    }

    /** One monster on the ground 16 to 32 blocks away, at about the height of the player. */
    private static void spawn(EntityPlayerMP p,Wave w) {
        World world=p.world;
        EntityLiving m=w.queue.peek().apply(world);
        for(int attempt=0;attempt<12;attempt++) {
            double angle=world.rand.nextDouble()*Math.PI*2,far=16+world.rand.nextDouble()*16;
            BlockPos at=new BlockPos(p.posX+Math.cos(angle)*far,p.posY,p.posZ+Math.sin(angle)*far);
            if(!world.isBlockLoaded(at))continue;
            for(int dy=8;dy>=-12;dy--) {
                BlockPos pos=at.up(dy);
                if(!world.getBlockState(pos.down()).getMaterial().blocksMovement())continue;
                m.setLocationAndAngles(pos.getX()+0.5,pos.getY(),pos.getZ()+0.5,world.rand.nextFloat()*360,0);
                if(!world.getCollisionBoxes(m,m.getEntityBoundingBox()).isEmpty())continue;
                w.queue.poll();
                m.onInitialSpawn(world.getDifficultyForLocation(pos),null);
                m.enablePersistence();
                world.spawnEntity(m);
                if(!p.capabilities.disableDamage)m.setAttackTarget(p);
                w.alive.add(m);
                w.wait=4;
                return;
            }
        }
        w.wait=20;
    }
}
