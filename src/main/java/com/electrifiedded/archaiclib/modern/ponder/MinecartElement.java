/*
 * Derived from Ponder (https://github.com/Creators-of-Create/Ponder), licence MIT, Copyright (c) 2022 The Create Team.
 * Rewritten for 1.12.2. The full notice: META-INF/licenses/ponder-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.ponder;

import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.entity.item.EntityMinecart;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

public final class MinecartElement extends PonderElement.InScene {
    public interface MinecartConstructor { EntityMinecart create(World w, double x, double y, double z); }
    private final Vec3d location;
    private final float first;
    private final Lerped turn;
    private final MinecartConstructor maker;
    private EntityMinecart entity;

    public MinecartElement(Vec3d at, float angle, MinecartConstructor c) { location = at.add(0, 1 / 16., 0); first = angle; turn = new Lerped(angle); maker = c; }
    private void make(PonderScene s) { if (entity == null) entity = maker.create(s.world.client, 0, 0, 0); }
    @Override protected void reset(PonderScene s) { entity = null; turn.start(first); }
    @Override
    protected void tick(PonderScene s) {
        make(s);
        entity.ticksExisted++;
        entity.onGround = true;
        entity.lastTickPosX = entity.prevPosX = entity.posX; entity.lastTickPosY = entity.prevPosY = entity.posY; entity.lastTickPosZ = entity.prevPosZ = entity.posZ;
    }
    public void setPositionOffset(Vec3d v, boolean now) {
        if (entity == null) return;
        entity.setPosition(v.x, v.y, v.z);
        if (now) { entity.prevPosX = v.x; entity.prevPosY = v.y; entity.prevPosZ = v.z; }
    }
    public void setRotation(float a, boolean now) { if (now) turn.start(a); else turn.set(a); }
    public Vec3d getPositionOffset() { return entity == null ? Vec3d.ZERO : entity.getPositionVector(); }
    public Vec3d getRotation() { return new Vec3d(0, turn.get(), 0); }
    @Override
    protected void draw(PonderScene s, int step, float partial) {
        if (step != LAST) return;
        make(s);
        GlStateManager.translate(location.x, location.y, location.z);
        ParrotElement.place(entity, partial);
        GlStateManager.rotate(turn.get(partial), 0, 1, 0);
        // a cart draws itself at its place on the rails, which it does not have here
        double x = entity.posX, y = entity.posY, z = entity.posZ, a = entity.lastTickPosX, b = entity.lastTickPosY, c = entity.lastTickPosZ;
        entity.posX = entity.lastTickPosX = 0; entity.posY = entity.lastTickPosY = -100; entity.posZ = entity.lastTickPosZ = 0;
        ParrotElement.show(entity, partial);
        entity.posX = x; entity.posY = y; entity.posZ = z; entity.lastTickPosX = a; entity.lastTickPosY = b; entity.lastTickPosZ = c;
    }
}
