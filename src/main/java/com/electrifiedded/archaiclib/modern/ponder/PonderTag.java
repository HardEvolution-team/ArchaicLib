/*
 * Derived from Ponder (https://github.com/Creators-of-Create/Ponder), licence MIT, Copyright (c) 2022 The Create Team.
 * Rewritten for 1.12.2. The full notice: META-INF/licenses/ponder-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.ponder;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.I18n;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;

import javax.annotation.Nullable;
import java.util.*;

/** A group of things that belong together. */
public final class PonderTag {
    /** marks all groups of its subject instead of one */
    public static final ResourceLocation ALL = new ResourceLocation("archaiclib", "_all");
    public final ResourceLocation id;
    @Nullable final ResourceLocation texture;
    final ItemStack icon, main;
    final Set<ResourceLocation> subjects = new LinkedHashSet<>();
    PonderTag(ResourceLocation id, @Nullable ResourceLocation texture, ItemStack icon, ItemStack main) { this.id = id; this.texture = texture; this.icon = icon; this.main = main; }
    public String title() { return I18n.format(id.getNamespace() + ".ponder.tag." + id.getPath()); }
    public String description() { return I18n.format(id.getNamespace() + ".ponder.tag." + id.getPath() + ".description"); }
    void draw(double x, double y) {
        if (texture == null) { PonderDraw.item(icon, x - 2, y - 2, 1.25f); return; }
        GlStateManager.pushMatrix();
        GlStateManager.translate(x, y, 0);
        GlStateManager.color(1, 1, 1, 1);
        GlStateManager.enableBlend();
        Minecraft.getMinecraft().getTextureManager().bindTexture(texture);
        Gui.drawModalRectWithCustomSizedTexture(0, 0, 0, 0, 16, 16, 16, 16);
        GlStateManager.popMatrix();
    }
}
