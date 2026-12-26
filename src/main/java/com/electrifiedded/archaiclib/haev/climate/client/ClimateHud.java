package com.electrifiedded.archaiclib.haev.climate.client;

import com.electrifiedded.archaiclib.haev.api.climate.BodyModel;
import com.electrifiedded.archaiclib.haev.api.climate.ClimateConfig;
import com.electrifiedded.archaiclib.haev.climate.ClimateItems;
import com.electrifiedded.archaiclib.haev.climate.ClimateNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.resources.I18n;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.util.Locale;

/** Felt temperature in words; exact numbers only with a thermometer. Plus F3 lines in debug mode. */
@SideOnly(Side.CLIENT)
public final class ClimateHud {

    private static final String[] SENSE = {"freezing", "cold", "cool", "comfortable", "warm", "hot", "sweltering"};
    private static final int[] COLOR = {0x7FB8FF, 0x9FCBFF, 0xC8E0FF, 0xFFFFFF, 0xFFE0A0, 0xFFB060, 0xFF6040};

    @SubscribeEvent
    public void onOverlay(RenderGameOverlayEvent.Post e) {
        if (e.getType() != RenderGameOverlayEvent.ElementType.HOTBAR) return;
        if (!ClimateConfig.modules.hud) return;
        ClimateNetwork.BodyMessage b = ClimateClient.body;
        Minecraft mc = Minecraft.getMinecraft();
        if (b == null || mc.player == null || mc.gameSettings.showDebugInfo) return;
        FontRenderer fr = mc.fontRenderer;
        ScaledResolution res = e.getResolution();
        int idx = Math.max(0, Math.min(6, b.sensation + 3));
        StringBuilder sb = new StringBuilder(I18n.format("archaiclib.climate.sense." + SENSE[idx]));
        if (b.wet > 0.25f) sb.append(", ").append(I18n.format(b.wet > 0.7f ? "archaiclib.climate.soaked" : "archaiclib.climate.wet"));
        BodyModel.Stage stage = BodyModel.Stage.values()[Math.max(0, Math.min(BodyModel.Stage.values().length - 1, b.stage))];
        if (stage != BodyModel.Stage.NORMAL) sb.append(" — ").append(I18n.format("archaiclib.climate.stage." + stage.name().toLowerCase(Locale.ROOT)));
        if (!ClimateConfig.hud.numbersNeedThermometer || ClimateItems.hasThermometer(mc.player)) {
            sb.append(String.format(Locale.ROOT, "  %.1f°C (%.1f) | %.1f°C", b.air, b.felt, b.core));
        }
        String s = sb.toString();
        int w = fr.getStringWidth(s), x, y;
        switch (ClimateConfig.hud.anchor) {
            case 1 -> { x = 4; y = 4; }
            case 2 -> { x = res.getScaledWidth() - w - 4; y = 4; }
            default -> { x = res.getScaledWidth() / 2 - 91; y = res.getScaledHeight() - 59; }
        }
        fr.drawStringWithShadow(s, x + ClimateConfig.hud.offsetX, y + ClimateConfig.hud.offsetY, COLOR[idx]);
    }

    @SubscribeEvent
    public void onDebugText(RenderGameOverlayEvent.Text e) {
        if (!ClimateConfig.modules.debug || !Minecraft.getMinecraft().gameSettings.showDebugInfo) return;
        ClimateNetwork.BodyMessage b = ClimateClient.body;
        if (b == null) return;
        e.getLeft().add(String.format(Locale.ROOT, "[Climate] air %.2f felt %.2f room %s", b.air, b.felt, b.inRoom));
        e.getLeft().add(String.format(Locale.ROOT, "[Climate] core %.2f skin %.2f wet %.2f sens %d stage %d",
                b.core, b.skin, b.wet, b.sensation, b.stage));
    }
}
