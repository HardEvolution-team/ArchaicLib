package com.electrifiedded.archaiclib.modern.client;

import com.electrifiedded.archaiclib.modern.entity.ModernVillagers;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.TextureUtil;
import net.minecraft.client.resources.IResource;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;

/**
 * Client half of {@link ModernVillagers}: a 1.12 villager skin = 1.12 base skin with the 1.14+ profession overlay
 * drawn over it (same UV layout; the 1.14 "hat" region is simply unused by the 1.12 model). Rebuilt on resource
 * reload. Call {@link #registerAll()} in client init (after the texture manager exists).
 */
@SideOnly(Side.CLIENT)
public final class ModernVillagerSkins {
    private ModernVillagerSkins() {}

    public static final ResourceLocation VILLAGER = new ResourceLocation("textures/entity/villager/villager.png");
    public static final ResourceLocation ZOMBIE_VILLAGER = new ResourceLocation("textures/entity/zombie_villager/zombie_villager.png");

    public static void registerAll() {
        for (ModernVillagers.Builder b : ModernVillagers.ALL) {
            Minecraft.getMinecraft().getTextureManager().loadTexture(ModernVillagers.skin(b.modid, b.name, false),
                    new Layered(VILLAGER, ModernVillagers.overlay(b.modid, b.name, false)));
            Minecraft.getMinecraft().getTextureManager().loadTexture(ModernVillagers.skin(b.modid, b.name, true),
                    new Layered(ZOMBIE_VILLAGER, ModernVillagers.overlay(b.modid, b.name, true)));
        }
    }

    /** base image with overlay images alpha-composited on top (overlays scaled to the base size). */
    public static final class Layered extends AbstractTexture {
        private final ResourceLocation base;
        private final ResourceLocation[] overlays;

        public Layered(ResourceLocation base, ResourceLocation... overlays) { this.base = base; this.overlays = overlays; }

        @Override
        public void loadTexture(IResourceManager rm) throws IOException {
            deleteGlTexture();
            BufferedImage img = read(rm, base);
            int w = img.getWidth(), h = img.getHeight();
            BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            out.getGraphics().drawImage(img, 0, 0, null);
            for (ResourceLocation o : overlays) {
                BufferedImage ov;
                try {
                    ov = read(rm, o);
                } catch (IOException e) {
                    continue; // original missing: plain base skin
                }
                java.awt.Graphics2D g = out.createGraphics();
                g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
                // overlays are drawn at the base's texel scale; a 64x64 overlay on a 64x64 base maps 1:1
                g.drawImage(ov, 0, 0, w, w * ov.getHeight() / ov.getWidth(), null);
                g.dispose();
            }
            TextureUtil.uploadTextureImageAllocate(getGlTextureId(), out, false, false);
        }

        private static BufferedImage read(IResourceManager rm, ResourceLocation rl) throws IOException {
            try (IResource r = rm.getResource(rl); InputStream in = r.getInputStream()) {
                return ImageIO.read(in);
            }
        }
    }
}
