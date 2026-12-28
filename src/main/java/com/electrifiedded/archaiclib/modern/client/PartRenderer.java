/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.client;

import com.electrifiedded.archaiclib.modern.kinetics.client.*;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer;
import net.minecraft.tileentity.TileEntity;

/** For tiles with parts that move or change their colour: {@link #parts} draws in the block's own coordinates (0..1). */
public abstract class PartRenderer<T extends TileEntity> extends TileEntitySpecialRenderer<T> implements BatchedTiles {
    @Override
    public final void render(T t, double x, double y, double z, float partial, int destroyStage, float alpha) {
        IBlockState s = t.getWorld().getBlockState(t.getPos());
        if (s.getBlock() != t.getBlockType()) return;
        if (batched() && RotorBatch.active()) {
            Pose.begin(x, y, z);
            try { parts(t, s, partial); } finally { Pose.end(); }
            if (!quietExtras()) RotorBatch.realState();
            extras(t, s, x, y, z, partial);
            return;
        }
        Minecraft.getMinecraft().getTextureManager().bindTexture(TextureMap.LOCATION_BLOCKS_TEXTURE);
        RenderHelper.enableStandardItemLighting();
        GlStateManager.pushMatrix();
        GlStateManager.translate(x, y, z);
        GlStateManager.color(1, 1, 1, 1);
        parts(t, s, partial);
        GlStateManager.popMatrix();
        GlStateManager.color(1, 1, 1, 1);
        extras(t, s, x, y, z, partial);
    }

    /** true if {@link #parts} draws through {@link Pose} only, see {@link KineticRenderer} */
    protected boolean batched() { return false; }
    /** the same for {@link #extras}; right for those that have none */
    protected boolean quietExtras() { return true; }
    @Override public final boolean drawsInBatch() { return batched(); }

    protected abstract void parts(T t, IBlockState s, float partial);
    /** the matrix is not moved to the tile */
    protected void extras(T t, IBlockState s, double x, double y, double z, float partial) {}

    protected static void draw(PartialModel m, IBlockState s) { RotorMesh.draw(m.model(), s); }
    /** 0 = first, 1 = second */
    protected static int mix(int a, int b, float f) {
        int r = 0;
        for (int i = 0; i < 24; i += 8) r |= Math.round((a >> i & 255) + ((b >> i & 255) - (a >> i & 255)) * f) << i;
        return r;
    }
    protected static void color(int rgb) { Pose.color((rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, 1); }
    /** around the middle of the block */
    protected static void turn(float yaw, float pitch) {
        Pose.translate(.5f, .5f, .5f);
        if (yaw != 0) Pose.rotate(yaw, 0, 1, 0);
        if (pitch != 0) Pose.rotate(pitch, 1, 0, 0);
        Pose.translate(-.5f, -.5f, -.5f);
    }
}
