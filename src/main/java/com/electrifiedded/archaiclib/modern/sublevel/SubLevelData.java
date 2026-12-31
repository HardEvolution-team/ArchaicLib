package com.electrifiedded.archaiclib.modern.sublevel;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.WorldServer;
import net.minecraft.world.storage.WorldSavedData;

import java.util.ArrayList;
import java.util.List;

/**
 * Which sub-levels a world has. The blocks are in the chunks of the plots; kept here are their places (to know what to
 * load) and the motion. {@link #remember} writes into a list that is ready before the world is saved.
 */
public final class SubLevelData extends WorldSavedData {
    private static final String NAME = "archaiclib_sublevels";
    private NBTTagList saved = new NBTTagList();
    private SubLevels live;

    public SubLevelData(String name) { super(name); }

    static boolean has(WorldServer world) { return world.getPerWorldStorage().getOrLoadData(SubLevelData.class, NAME) != null; }

    static SubLevelData of(WorldServer world) {
        SubLevelData d = (SubLevelData) world.getPerWorldStorage().getOrLoadData(SubLevelData.class, NAME);
        if (d == null) world.getPerWorldStorage().setData(NAME, d = new SubLevelData(NAME));
        return d;
    }

    void remember(SubLevels levels) { live = levels; }

    void restore(SubLevels levels) {
        for (int i = 0; i < saved.tagCount(); i++) {
            NBTTagCompound t = saved.getCompoundTagAt(i);
            SubLevel s = new SubLevel(t.getUniqueId("id"), t.getInteger("plot"), levels.nextBody());
            s.cx = t.getDouble("cx"); s.cy = t.getDouble("cy"); s.cz = t.getDouble("cz");
            s.x = t.getDouble("x"); s.y = t.getDouble("y"); s.z = t.getDouble("z");
            s.qx = t.getDouble("qx"); s.qy = t.getDouble("qy"); s.qz = t.getDouble("qz"); s.qw = t.getDouble("qw");
            s.vx = t.getDouble("vx"); s.vy = t.getDouble("vy"); s.vz = t.getDouble("vz");
            s.wx = t.getDouble("wx"); s.wy = t.getDouble("wy"); s.wz = t.getDouble("wz");
            int[] at = t.getIntArray("blocks");
            List<BlockPos> blocks = new ArrayList<>(at.length / 3);
            for (int n = 0; n + 2 < at.length; n += 3) blocks.add(new BlockPos(at[n], at[n + 1], at[n + 2]));
            levels.restored(s, blocks);
        }
    }

    @Override
    public void readFromNBT(NBTTagCompound nbt) { saved = nbt.getTagList("sublevels", 10); }

    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound nbt) {
        if (live != null) {
            NBTTagList list = new NBTTagList();
            for (SubLevel s : live.all()) {
                NBTTagCompound t = new NBTTagCompound();
                t.setUniqueId("id", s.id);
                t.setInteger("plot", s.plot);
                t.setDouble("cx", s.cx); t.setDouble("cy", s.cy); t.setDouble("cz", s.cz);
                t.setDouble("x", s.x); t.setDouble("y", s.y); t.setDouble("z", s.z);
                t.setDouble("qx", s.qx); t.setDouble("qy", s.qy); t.setDouble("qz", s.qz); t.setDouble("qw", s.qw);
                t.setDouble("vx", s.vx); t.setDouble("vy", s.vy); t.setDouble("vz", s.vz);
                t.setDouble("wx", s.wx); t.setDouble("wy", s.wy); t.setDouble("wz", s.wz);
                int[] at = new int[s.blocks.size() * 3];
                int n = 0;
                for (BlockPos p : s.blocks.keySet()) { at[n++] = p.getX(); at[n++] = p.getY(); at[n++] = p.getZ(); }
                t.setIntArray("blocks", at);
                list.appendTag(t);
            }
            saved = list;
        }
        nbt.setTag("sublevels", saved);
        return nbt;
    }
}
