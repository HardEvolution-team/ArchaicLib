package com.electrifiedded.archaiclib.haev.api.multiblock.client.scene;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.world.World;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import org.lwjgl.opengl.GL11;

/**
 * Real-time (immediate) variant of {@link WorldSceneRenderer}: translates GUI-space rectangles
 * into window pixels and scissors the draw to that rect. Ported from GregTech's
 * {@code ImmediateWorldSceneRenderer}. Good enough for JEI preview; no FBO needed.
 */
@SideOnly(Side.CLIENT)
public class ImmediateWorldSceneRenderer extends WorldSceneRenderer {

    public ImmediateWorldSceneRenderer(World world) {
        super(world);
    }

    @Override
    protected Rect getViewport(int x, int y, int width, int height) {
        Minecraft mc = Minecraft.getMinecraft();
        ScaledResolution resolution = new ScaledResolution(mc);
        int windowWidth = (int) (width / (resolution.getScaledWidth() * 1.0) * mc.displayWidth);
        int windowHeight = (int) (height / (resolution.getScaledHeight() * 1.0) * mc.displayHeight);
        int windowX = (int) (x / (resolution.getScaledWidth() * 1.0) * mc.displayWidth);
        int windowY = mc.displayHeight
                - (int) (y / (resolution.getScaledHeight() * 1.0) * mc.displayHeight) - windowHeight;
        return super.getViewport(windowX, windowY, windowWidth, windowHeight);
    }

    @Override
    protected void clearView(int x, int y, int width, int height) {
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        GL11.glScissor(x, y, width, height);
        super.clearView(x, y, width, height);
        GL11.glDisable(GL11.GL_SCISSOR_TEST);
    }
}
