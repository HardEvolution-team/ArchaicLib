/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.build;

import net.minecraft.block.properties.*;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.*;
import net.minecraft.util.math.BlockPos;

import java.util.*;

/** What a block becomes behind one, two or four upright mirrors that cross at a place. */
public enum Mirrors {
    PLANE("plane", "plane", "alongZ", "alongX"), CROSS("cross_plane", "doublePlane", "orthogonal", "diagonal"), TRIPLE("triple_plane", "triplePlane", "horizontal");

    /** of the model; of the name */
    public final String id, key;
    /** names of its positions */
    public final String[] ways;
    Mirrors(String id, String key, String... ways) { this.id = id; this.key = key; this.ways = ways; }
    /** degrees its model is turned by */
    public float turned(int way) { return way != 1 ? 0 : this == PLANE ? 90 : 45; }

    /** a place and what is there */
    private static final class Put {
        final BlockPos pos;
        final IBlockState state;
        Put(BlockPos p, IBlockState s) { pos = p; state = s; }
        private int dx(BlockPos o) { return pos.getX() - o.getX(); }
        private int dz(BlockPos o) { return pos.getZ() - o.getZ(); }
        Put x(BlockPos o) { return new Put(new BlockPos(o.getX() - dx(o), pos.getY(), pos.getZ()), state.withMirror(Mirror.FRONT_BACK)); }
        Put z(BlockPos o) { return new Put(new BlockPos(pos.getX(), pos.getY(), o.getZ() - dz(o)), state.withMirror(Mirror.LEFT_RIGHT)); }
        Put d1(BlockPos o) { return new Put(new BlockPos(o.getX() - dz(o), pos.getY(), o.getZ() - dx(o)), state.withRotation(Rotation.COUNTERCLOCKWISE_90).withMirror(Mirror.FRONT_BACK)); }
        Put d2(BlockPos o) { return new Put(new BlockPos(o.getX() + dz(o), pos.getY(), o.getZ() + dx(o)), state.withRotation(Rotation.COUNTERCLOCKWISE_90).withMirror(Mirror.LEFT_RIGHT)); }
    }

    /** without the block itself */
    public Map<BlockPos, IBlockState> apply(BlockPos centre, int way, BlockPos pos, IBlockState s) {
        Put p = new Put(pos, s), x = p.x(centre), z = p.z(centre), xz = z.x(centre);
        List<Put> l;
        if (this == PLANE) l = Collections.singletonList(way == 1 ? x : z);
        else if (this == TRIPLE) l = Arrays.asList(x, z, xz, p.d1(centre), x.d1(centre), z.d1(centre), xz.d1(centre));
        else l = way == 1 ? Arrays.asList(p.d1(centre), p.d2(centre), p.d2(centre).d1(centre)) : Arrays.asList(x, z, xz);
        Map<BlockPos, IBlockState> r = new LinkedHashMap<>();
        for (Put q : l) if (!q.pos.equals(pos)) r.putIfAbsent(q.pos, q.state);
        return r;
    }
}
