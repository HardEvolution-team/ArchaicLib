/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.client;

import com.electrifiedded.archaiclib.modern.logistics.LyingItemRules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.block.model.ItemCameraTransforms.TransformType;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.MathHelper;

import java.util.Random;

/** Item stacks lying on a block (depot, belt), a few of them on top of each other. For tile renderers. */
public final class LyingItems {
    private LyingItems() {}

    /**
     * The matrix stands at the place of the item.
     * @param viewX,viewZ this place as seen from the camera
     */
    public static void draw(ItemStack s, int angle, Random r, double viewX, double viewZ) {
        Minecraft mc = Minecraft.getMinecraft();
        RenderItem ri = mc.getRenderItem();
        int more = MathHelper.log2(s.getCount()) / 2;
        boolean block = ri.getItemModelWithOverrides(s, mc.world, null).isGui3d(), upright = LyingItemRules.isUpright(s);
        GlStateManager.pushMatrix();
        GlStateManager.enableRescaleNormal();
        if (upright) {
            GlStateManager.rotate((float) Math.toDegrees(MathHelper.atan2(viewX, viewZ)) + 180, 0, 1, 0);
            GlStateManager.translate(0, 3 / 32f, -1 / 16f);
        } else GlStateManager.rotate(angle, 0, 1, 0);
        for (int i = 0; i <= more; i++) {
            GlStateManager.pushMatrix();
            if (block) GlStateManager.translate(r.nextFloat() * .0625f * i, 0, r.nextFloat() * .0625f * i);
            GlStateManager.scale(.5f, .5f, .5f);
            if (!block && !upright) {
                GlStateManager.translate(0, -3 / 16f, 0);
                GlStateManager.rotate(90, 1, 0, 0);
            }
            ri.renderItem(s, TransformType.FIXED);
            GlStateManager.popMatrix();
            if (upright) { GlStateManager.translate(0, 0, -1 / 16f); continue; }
            if (!block) GlStateManager.rotate(10, 0, 1, 0);
            GlStateManager.translate(0, block ? 1 / 64f : 1 / 16f, 0);
        }
        GlStateManager.disableRescaleNormal();
        GlStateManager.popMatrix();
    }
}
