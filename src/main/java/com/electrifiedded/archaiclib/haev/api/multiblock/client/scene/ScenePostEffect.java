package com.electrifiedded.archaiclib.haev.api.multiblock.client.scene;

import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * A screen-space effect drawn over a multiblock preview scene (JEI) right after its blocks — for
 * structures whose in-world look depends on a shader (e.g. a black hole). Called while the scene's
 * own projection / model-view matrices and viewport are still bound, so an effect can read them
 * back with {@code glGetFloat(GL_PROJECTION_MATRIX / GL_MODELVIEW_MATRIX)} and
 * {@code glGetInteger(GL_VIEWPORT)} and restore every GL state it touches.
 */
@SideOnly(Side.CLIENT)
public interface ScenePostEffect {

    /** Draw the effect for the frame just rendered by {@code renderer} (eye = {@code renderer.getEyePos()}). */
    void apply(WorldSceneRenderer renderer);

    /**
     * Layer the preview starts on ({@code -1} = all). Effects hidden inside a solid shell can start
     * on a cut through the middle so the effect is visible straight away.
     */
    default int initialLayer(int structureHeight) {
        return -1;
    }
}
