package com.electrifiedded.archaiclib.modern.entity;

import net.minecraft.network.PacketBuffer;
import net.minecraft.network.datasync.DataParameter;
import net.minecraft.network.datasync.DataSerializer;
import net.minecraft.network.datasync.DataSerializers;
import net.minecraft.util.math.Vec3d;

/**
 * Extra data-manager serializers for modern backports. 1.12 has no Vec3 serializer; {@code ROTATIONS} looks like one
 * but wraps every component with {@code % 360}, so world positions sent through it land in the wrong place.
 */
public final class ModernSerializers {
    private ModernSerializers() {}

    /** three doubles, exact (world positions, velocities, anchors) */
    public static final DataSerializer<Vec3d> VEC3D = new DataSerializer<Vec3d>() {
        @Override public void write(PacketBuffer buf, Vec3d v) { buf.writeDouble(v.x); buf.writeDouble(v.y); buf.writeDouble(v.z); }
        @Override public Vec3d read(PacketBuffer buf) { return new Vec3d(buf.readDouble(), buf.readDouble(), buf.readDouble()); }
        @Override public DataParameter<Vec3d> createKey(int id) { return new DataParameter<>(id, this); }
        @Override public Vec3d copyValue(Vec3d v) { return v; }
    };

    static { DataSerializers.registerSerializer(VEC3D); }

    /** call once (e.g. preInit) so the serializer id is the same on client and server */
    public static void init() {}
}
