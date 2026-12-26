/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.entity;

import net.minecraft.entity.Entity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.Vec3d;
import net.minecraftforge.fml.relauncher.ReflectionHelper;

import java.lang.reflect.Field;

/** Lets an entity that went through no portal be used to look for the other end of one. */
public final class PortalProbe {
    private PortalProbe() {}
    private static final Field VEC = ReflectionHelper.findField(Entity.class, "lastPortalVec", "field_181017_ao"), SIDE = ReflectionHelper.findField(Entity.class, "teleportDirection", "field_181018_ap");
    public static void set(Entity e, Vec3d v, EnumFacing side) {
        try { VEC.set(e, v); SIDE.set(e, side); }
        catch (IllegalAccessException x) { throw new IllegalStateException(x); }
    }
}
