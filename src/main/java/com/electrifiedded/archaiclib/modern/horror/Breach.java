package com.electrifiedded.archaiclib.modern.horror;

import com.electrifiedded.archaiclib.modern.world.ModernWorld;
import net.minecraft.block.Block;
import net.minecraft.block.BlockDoor;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTUtil;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.storage.WorldSavedData;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.util.Iterator;
import java.util.function.Predicate;

/**
 * Stalker mobs getting into houses: wooden doors next to the mob are bashed open, glass around it shatters and grows
 * back later (MCreator's "regen block" that remembers the broken block in its block entity, here a saved list of
 * pending restores per world, so no placeholder block is needed).
 */
public final class Breach {
    private static boolean hooked;

    private Breach() {}

    /** any 1.12 glass block / pane (MCreator tag glass_blocks / glass_panes) */
    public static boolean glass(IBlockState s) {
        Block b = s.getBlock();
        return s.getMaterial() == Material.GLASS && b != Blocks.GLOWSTONE && b != Blocks.SEA_LANTERN && b != Blocks.BEACON && b != Blocks.REDSTONE_LAMP && b != Blocks.LIT_REDSTONE_LAMP;
    }

    /**
     * the first closed wooden door on an adjacent side (+x, -x, +z, -z at the mob's feet) is opened with the zombie
     * door sounds; returns true when one was opened
     */
    public static boolean bashDoor(World w, BlockPos feet) {
        for (EnumFacing f : new EnumFacing[]{EnumFacing.EAST, EnumFacing.WEST, EnumFacing.SOUTH, EnumFacing.NORTH}) {
            BlockPos p = feet.offset(f);
            IBlockState s = w.getBlockState(p);
            if (!(s.getBlock() instanceof BlockDoor) || s.getMaterial() == Material.IRON) continue;
            BlockDoor door = (BlockDoor) s.getBlock();
            if (BlockDoor.isOpen(w, p)) return false;
            ModernWorld.sound(w, feet.getX(), feet.getY(), feet.getZ(), "entity.zombie.attack_door_wood", SoundCategory.HOSTILE, 1, 1);
            ModernWorld.sound(w, feet.getX(), feet.getY(), feet.getZ(), "entity.zombie.break_door_wood", SoundCategory.HOSTILE, 1, 1);
            door.toggleDoor(w, p, true);
            return true;
        }
        return false;
    }

    /**
     * shatter matching blocks in the box [-r..r] x [y0..y1] x [-r..r] around {@code at} (break particles + sound),
     * each restored after {@code regenTicks} unless something else took its place
     */
    public static int shatter(World w, BlockPos at, int r, int y0, int y1, Predicate<IBlockState> which, int regenTicks) {
        if (w.isRemote) return 0;
        int n = 0;
        for (int dx = -r; dx <= r; dx++) for (int dy = y0; dy <= y1; dy++) for (int dz = -r; dz <= r; dz++) {
            BlockPos p = at.add(dx, dy, dz);
            IBlockState s = w.getBlockState(p);
            if (!which.test(s)) continue;
            w.playEvent(2001, p, Block.getStateId(s));
            w.setBlockState(p, Blocks.AIR.getDefaultState(), 3);
            if (regenTicks > 0) restoreLater(w, p, s, regenTicks);
            n++;
        }
        return n;
    }

    /** put {@code state} back at {@code pos} after {@code ticks} if the spot is still air (saved with the world) */
    public static void restoreLater(World w, BlockPos pos, IBlockState state, int ticks) {
        if (!(w instanceof WorldServer)) return;
        hook();
        Pending d = Pending.get(w);
        NBTTagCompound t = new NBTTagCompound();
        t.setLong("p", pos.toLong());
        t.setTag("s", NBTUtil.writeBlockState(new NBTTagCompound(), state));
        t.setLong("at", w.getTotalWorldTime() + ticks);
        d.list.appendTag(t);
        d.markDirty();
    }

    private static synchronized void hook() {
        if (hooked) return;
        hooked = true;
        MinecraftForge.EVENT_BUS.register(new Breach.Hook());
    }

    public static final class Hook {
        @SubscribeEvent
        public void tick(TickEvent.WorldTickEvent e) {
            if (e.phase != TickEvent.Phase.END || e.world.isRemote || e.world.getTotalWorldTime() % 10 != 0) return;
            Pending d = Pending.get(e.world);
            if (d.list.isEmpty()) return;
            long now = e.world.getTotalWorldTime();
            boolean changed = false;
            for (Iterator<net.minecraft.nbt.NBTBase> it = d.list.iterator(); it.hasNext(); ) {
                NBTTagCompound t = (NBTTagCompound) it.next();
                if (t.getLong("at") > now) continue;
                BlockPos p = BlockPos.fromLong(t.getLong("p"));
                if (!e.world.isBlockLoaded(p)) continue;
                if (e.world.isAirBlock(p)) e.world.setBlockState(p, NBTUtil.readBlockState(t.getCompoundTag("s")), 3);
                it.remove();
                changed = true;
            }
            if (changed) d.markDirty();
        }
    }

    public static final class Pending extends WorldSavedData {
        static final String NAME = "archaiclib_breach";
        NBTTagList list = new NBTTagList();

        public Pending(String name) { super(name); }

        static Pending get(World w) {
            Pending d = (Pending) w.getPerWorldStorage().getOrLoadData(Pending.class, NAME);
            if (d == null) { d = new Pending(NAME); w.getPerWorldStorage().setData(NAME, d); }
            return d;
        }

        @Override public void readFromNBT(NBTTagCompound nbt) { list = nbt.getTagList("l", 10); }
        @Override public NBTTagCompound writeToNBT(NBTTagCompound nbt) { nbt.setTag("l", list); return nbt; }
    }
}
