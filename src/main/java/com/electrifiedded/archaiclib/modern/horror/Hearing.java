package com.electrifiedded.archaiclib.modern.horror;

import net.minecraft.block.BlockChest;
import net.minecraft.block.BlockDoor;
import net.minecraft.block.BlockFenceGate;
import net.minecraft.block.BlockTrapDoor;
import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.world.BlockEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;

/**
 * Noises players make, for monsters that hunt by ear: mining and placing blocks, fighting, doors/chests,
 * sprinting and jumping. Sneaking halves every noise. Kept per dimension (last 48). Call {@link #enable()} once.
 * A noise of loudness L is heard up to {@code L * range} blocks away.
 */
public final class Hearing {
    public static final class Noise {
        public final BlockPos pos;
        public final long time;
        public final float loud;
        public final EntityPlayer who;
        public final String kind;

        Noise(BlockPos pos, long time, float loud, EntityPlayer who, String kind) {
            this.pos = pos; this.time = time; this.loud = loud; this.who = who; this.kind = kind;
        }
    }

    private static final Map<Integer, ArrayDeque<Noise>> NOISES = new HashMap<>();
    private static boolean hooked;

    private Hearing() {}

    public static void enable() {
        if (!hooked) { hooked = true; MinecraftForge.EVENT_BUS.register(new Hook()); }
    }

    public static void make(EntityPlayer p, BlockPos at, float loud, String kind) {
        if (p == null || p.world.isRemote || p.isSpectator() || p.capabilities.isCreativeMode) return;
        if (p.isSneaking()) loud *= 0.5f;
        ArrayDeque<Noise> q = NOISES.computeIfAbsent(p.world.provider.getDimension(), d -> new ArrayDeque<>());
        q.addLast(new Noise(at, p.world.getTotalWorldTime(), loud, p, kind));
        while (q.size() > 48) q.removeFirst();
    }

    /** the loudest-for-the-distance recent noise a listener at {@code at} hears with base range {@code range} */
    public static Noise heard(World w, Vec3d at, double range, int maxAge) {
        ArrayDeque<Noise> q = NOISES.get(w.provider.getDimension());
        if (q == null) return null;
        long now = w.getTotalWorldTime();
        Noise best = null;
        double bestScore = 0;
        for (Noise n : q) {
            if (now - n.time > maxAge) continue;
            double r = n.loud * range, d = Math.sqrt(n.pos.distanceSqToCenter(at.x, at.y, at.z));
            if (d > r) continue;
            double score = (1 - d / r) * (1 - (now - n.time) / (double) (maxAge + 1));
            if (score > bestScore) { bestScore = score; best = n; }
        }
        return best;
    }

    /** how loud this player has been over the last {@code ticks} (sum of loudness) */
    public static float loudness(EntityPlayer p, int ticks) {
        ArrayDeque<Noise> q = NOISES.get(p.world.provider.getDimension());
        if (q == null) return 0;
        long now = p.world.getTotalWorldTime();
        float s = 0;
        for (Noise n : q) if (n.who == p && now - n.time <= ticks) s += n.loud;
        return s;
    }

    public static final class Hook {
        @SubscribeEvent
        public void broke(BlockEvent.BreakEvent e) { make(e.getPlayer(), e.getPos(), 1.0f, "break"); }

        @SubscribeEvent
        public void placed(BlockEvent.PlaceEvent e) { make(e.getPlayer(), e.getPos(), 0.6f, "place"); }

        @SubscribeEvent
        public void attacked(AttackEntityEvent e) { make(e.getEntityPlayer(), new BlockPos(e.getEntityPlayer()), 1.0f, "fight"); }

        @SubscribeEvent
        public void used(PlayerInteractEvent.RightClickBlock e) {
            if (e.getWorld().isRemote) return;
            Block b = e.getWorld().getBlockState(e.getPos()).getBlock();
            if (b instanceof BlockDoor || b instanceof BlockTrapDoor || b instanceof BlockFenceGate || b instanceof BlockChest)
                make(e.getEntityPlayer(), e.getPos(), 0.8f, "door");
        }

        @SubscribeEvent
        public void moved(TickEvent.PlayerTickEvent e) {
            EntityPlayer p = e.player;
            if (e.phase != TickEvent.Phase.END || p.world.isRemote || p.ticksExisted % 10 != 0) return;
            if (p.isSprinting()) make(p, new BlockPos(p), 0.55f, "sprint");
            else if (!p.onGround && p.motionY > 0.2) make(p, new BlockPos(p), 0.35f, "jump");
        }
    }
}
