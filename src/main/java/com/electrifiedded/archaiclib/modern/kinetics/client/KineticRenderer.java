/*
 * Rotation network rules are derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.kinetics.client;

import com.electrifiedded.archaiclib.modern.kinetics.*;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumFacing.Axis;
import net.minecraft.util.math.BlockPos;

/**
 * Draws the turning parts of a tile. By default the whole block model turns ({@link BlockKinetic#turning()}); subclasses
 * override {@link #parts} and call {@link #turn} for each part.
 */
public class KineticRenderer<T extends TileKinetic> extends TileEntitySpecialRenderer<T> {
    public KineticRenderer() { KineticClock.install(); }

    @Override
    public final void render(T t, double x, double y, double z, float partial, int destroyStage, float alpha) {
        IBlockState s = t.rotorState();
        if (!(s.getBlock() instanceof IRotor)) return;
        bindTexture(TextureMap.LOCATION_BLOCKS_TEXTURE);
        rendererDispatcher.renderEngine.getTexture(TextureMap.LOCATION_BLOCKS_TEXTURE).setBlurMipmap(false, false);
        float f = Math.abs(t.stressFlash);
        // red after overstress, green after recovery
        if (t.stressFlash > 0) GlStateManager.color(1, 1 - f, 1 - f, 1);
        else GlStateManager.color(1 - f, 1, 1 - f * .5f, 1);
        GlStateManager.pushMatrix();
        GlStateManager.translate(x, y, z);
        parts(t, s, partial);
        GlStateManager.popMatrix();
        GlStateManager.color(1, 1, 1, 1);
        rendererDispatcher.renderEngine.getTexture(TextureMap.LOCATION_BLOCKS_TEXTURE).restoreLastBlurMipmap();
        extras(t, s, x, y, z, partial);
    }

    protected void parts(T t, IBlockState s, float partial) {
        Axis a = ((IRotor) s.getBlock()).rotorAxis(s);
        turn(stateModel(s), s, a, angle(t, s, a, 1, partial), null, false);
    }

    /** items and other things that do not turn; the matrix is not moved to the tile */
    protected void extras(T t, IBlockState s, double x, double y, double z, float partial) {}

    protected static IBakedModel stateModel(IBlockState s) { return Minecraft.getMinecraft().getBlockRendererDispatcher().getModelForState(s); }

    /** degrees; {@code factor} = speed of this end against the tile */
    protected static double angle(TileKinetic t, IBlockState s, Axis a, float factor, float partial) {
        return KineticClock.time(partial) * TileKinetic.degreesPerTick(t.speed()) * factor % 360 + offset(s, a, t.getPos());
    }

    /** neighbouring cogwheels stand half a tooth apart */
    public static float offset(IBlockState s, Axis a, BlockPos p) {
        return shifted(a, p) ? 22.5f : IRotor.cogOf(s) == IRotor.Cog.LARGE ? 11.25f : 0;
    }

    public static boolean shifted(Axis a, BlockPos p) { return ((p.getX() + p.getY() + p.getZ() - IRotor.along(a, p)) & 1) == 0; }

    /**
     * @param face     null = the model is already oriented; else the model is made for south (or, with {@code upright},
     *                 for up) and is turned to this side first
     */
    protected static void turn(IBakedModel m, IBlockState s, Axis a, double degrees, EnumFacing face, boolean upright) {
        GlStateManager.pushMatrix();
        GlStateManager.translate(.5f, .5f, .5f);
        GlStateManager.rotate((float) degrees, a == Axis.X ? 1 : 0, a == Axis.Y ? 1 : 0, a == Axis.Z ? 1 : 0);
        if (face != null) {
            float yaw = face == EnumFacing.NORTH ? 180 : face == EnumFacing.EAST ? 90 : face == EnumFacing.WEST ? -90 : 0;
            float pitch = (face == EnumFacing.UP ? -90 : face == EnumFacing.DOWN ? 90 : 0) + (upright ? 90 : 0);
            if (yaw != 0) GlStateManager.rotate(yaw, 0, 1, 0);
            if (pitch != 0) GlStateManager.rotate(pitch, 1, 0, 0);
        }
        GlStateManager.translate(-.5f, -.5f, -.5f);
        RotorMesh.draw(m, s);
        GlStateManager.popMatrix();
    }
}
