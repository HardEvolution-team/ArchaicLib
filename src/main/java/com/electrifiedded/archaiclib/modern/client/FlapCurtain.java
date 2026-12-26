/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.client;

import com.electrifiedded.archaiclib.modern.kinetics.client.*;
import com.electrifiedded.archaiclib.modern.logistics.Flap;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.MathHelper;

/** Draws a {@link Flap}: four strips side by side, each from the same model (the one at the east end, facing north). For tile renderers. */
public final class FlapCurtain {
    private FlapCurtain() {}
    private static final int STRIPS = 4;
    private static final double FIRST = .075 / 16, STEP = -3.05 / 16;

    /** before {@link #draw}: the matrix goes to the corner of the block */
    public static void begin(double x, double y, double z) {
        Minecraft.getMinecraft().getTextureManager().bindTexture(TextureMap.LOCATION_BLOCKS_TEXTURE);
        RenderHelper.enableStandardItemLighting();
        GlStateManager.pushMatrix();
        GlStateManager.translate(x, y, z);
        GlStateManager.color(1, 1, 1, 1);
    }

    public static void end() { GlStateManager.popMatrix(); }

    /**
     * @param pivotY,pivotZ axis that the strips hang on, 0..1
     * @param out           further out by this much
     */
    public static void draw(PartialModel strip, IBlockState s, EnumFacing side, double pivotY, double pivotZ, double out, float swing) {
        GlStateManager.pushMatrix();
        GlStateManager.translate(.5, .5, .5);
        GlStateManager.rotate(180 - side.getHorizontalAngle(), 0, 1, 0);
        GlStateManager.translate(FIRST - .5, -.5, -out - .5);
        for (int i = 0; i < STRIPS; i++) {
            GlStateManager.pushMatrix();
            GlStateManager.translate(0, pivotY, pivotZ);
            GlStateManager.rotate(angle(swing, i), 1, 0, 0);
            GlStateManager.translate(0, -pivotY, -pivotZ);
            RotorMesh.draw(strip.model(), s);
            GlStateManager.popMatrix();
            GlStateManager.translate(STEP, 0, 0);
        }
        GlStateManager.popMatrix();
    }

    private static float angle(float swing, int strip) {
        float a = MathHelper.sin((float) ((1 - Math.abs(swing)) * Math.PI * (strip == 3 ? 1.5f : strip + 1))) * 30 * swing;
        return swing < 0 ? a / 2 : a;
    }
}
