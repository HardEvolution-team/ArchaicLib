package com.electrifiedded.archaiclib.modern.potion;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.event.EntityViewRenderEvent;
import net.minecraftforge.event.RegistryEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import net.minecraft.client.renderer.GlStateManager;

/**
 * Status effects added after 1.12 that ported mods apply. Registered by ArchaicLib itself:
 * archaiclib:darkness (1.19 Darkness: black pulsing fog around the player).
 */
public final class ModernEffects {
    public static final Potion DARKNESS = new PotionModern(true, 0x292721, "darkness");

    private ModernEffects() {}

    public static final class PotionModern extends Potion {
        PotionModern(boolean bad, int color, String name) {
            super(bad, color);
            setRegistryName("archaiclib", name);
            setPotionName("effect.archaiclib." + name);
        }

        @Override public boolean hasStatusIcon() { return false; }

        @SideOnly(Side.CLIENT)
        @Override
        public void renderInventoryEffect(int x, int y, PotionEffect effect, Minecraft mc) { icon(x + 6, y + 7); }

        @SideOnly(Side.CLIENT)
        @Override
        public void renderHUDEffect(int x, int y, PotionEffect effect, Minecraft mc, float alpha) { icon(x + 3, y + 3); }

        @SideOnly(Side.CLIENT)
        private void icon(int x, int y) {
            // drawn, not a texture: dark orb with a faint rim (no 1.19 asset in 1.12)
            Gui.drawRect(x + 4, y + 1, x + 14, y + 17, 0xFF1A1A22);
            Gui.drawRect(x + 1, y + 4, x + 17, y + 14, 0xFF1A1A22);
            Gui.drawRect(x + 2, y + 2, x + 16, y + 16, 0xFF1A1A22);
            Gui.drawRect(x + 5, y + 5, x + 13, y + 13, 0xFF000000);
            Gui.drawRect(x + 7, y + 7, x + 9, y + 9, 0xFF3C3C50);
            GlStateManager.color(1, 1, 1, 1);
        }
    }

    @SubscribeEvent
    public static void register(RegistryEvent.Register<Potion> e) {
        e.getRegistry().register(DARKNESS);
    }

    /** client: Darkness fog */
    @SideOnly(Side.CLIENT)
    public static final class Client {
        /** 1.19 MobEffectInstance blend factor: fades in/out over a second (the pulse lives in the lightmap, not the fog) */
        private static float blend(EntityPlayer p, float partial) {
            if (p == null) return 0;
            PotionEffect pe = p.getActivePotionEffect(DARKNESS);
            if (pe == null) return 0;
            return Math.max(0, Math.min(1f, (pe.getDuration() - partial) / 20f));
        }

        /** 1.19 LightTexture.calculateDarknessScale: 0.45 * max(0, cos((age - partial) * PI * 0.025)) * blend */
        private static float pulse(EntityPlayer p, float partial) {
            float b = blend(p, partial);
            if (b <= 0) return 0;
            return b * 0.45f * Math.max(0f, (float) Math.cos((p.ticksExisted - partial) * Math.PI * 0.025));
        }

        @SubscribeEvent
        public void fogColor(EntityViewRenderEvent.FogColors e) {
            EntityPlayer p = Minecraft.getMinecraft().player;
            float b = blend(p, (float) e.getRenderPartialTicks());
            if (b <= 0) return;
            // the fog fades to black with the effect, pulsing a little darker
            float k = 1 - Math.min(1f, b * 0.6f + pulse(p, (float) e.getRenderPartialTicks()));
            e.setRed(e.getRed() * k); e.setGreen(e.getGreen() * k); e.setBlue(e.getBlue() * k);
        }

        /** 1.19 FogRenderer.DarknessFogFunction: end = lerp(blend, renderDistance, 15), start = end * 0.75 */
        @SubscribeEvent
        public void fog(EntityViewRenderEvent.RenderFogEvent e) {
            float b = blend(Minecraft.getMinecraft().player, (float) e.getRenderPartialTicks());
            if (b <= 0) return;
            float far = e.getFarPlaneDistance();
            float end = far + (15f - far) * b;
            GlStateManager.setFog(GlStateManager.FogMode.LINEAR);
            GlStateManager.setFogStart(e.getFogMode() == -1 ? 0 : end * 0.75f);
            GlStateManager.setFogEnd(end);
        }
    }
}
