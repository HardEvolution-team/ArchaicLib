package com.electrifiedded.archaiclib.modern.map.client;

import com.electrifiedded.archaiclib.modern.map.MapMarks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.world.storage.*;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.util.*;

/** Draws the marks of {@link MapMarks}. */
public final class MapMarksClient {
    private MapMarksClient() {}
    private static final String KEY = "archaic-mark-";
    public static void install() { MinecraftForge.EVENT_BUS.register(MapMarksClient.class); }

    /** every message about a map takes its marks away, so they are put on it before each picture */
    @SubscribeEvent
    public static void frame(TickEvent.RenderTickEvent e) {
        Minecraft mc = Minecraft.getMinecraft();
        if (e.phase != TickEvent.Phase.START || mc.world == null) return;
        for (MapData m : SEEN) m.mapDecorations.keySet().removeIf(k -> k.startsWith(KEY));
        SEEN.clear();
        for (Map.Entry<Integer, List<MapMarks.Mark>> k : MapMarks.SHOWN.entrySet()) {
            MapData m = (MapData) mc.world.loadData(MapData.class, "map_" + k.getKey());
            if (m == null) continue;
            SEEN.add(m);
            int n = 0;
            for (MapMarks.Mark x : k.getValue()) {
                byte[] at = MapMarks.place(m, x.target);
                MapMarks.Kind q = MapMarks.kind(x.kind());
                if (at != null && q != null) m.mapDecorations.put(KEY + n++, new Drawn(q, at[0], at[1], x.name));
            }
        }
    }
    private static final List<MapData> SEEN = new ArrayList<>();
    @SubscribeEvent public static void left(net.minecraftforge.fml.common.network.FMLNetworkEvent.ClientDisconnectionFromServerEvent e) { Minecraft.getMinecraft().addScheduledTask(MapMarks.SHOWN::clear); }

    private static final class Drawn extends MapDecoration {
        private final MapMarks.Kind kind;
        private final String name;
        Drawn(MapMarks.Kind k, byte x, byte y, String name) { super(Type.TARGET_POINT, x, y, (byte) 8); kind = k; this.name = name; }
        @Override
        public boolean render(int index) {
            Minecraft mc = Minecraft.getMinecraft();
            GlStateManager.pushMatrix();
            GlStateManager.translate(getX() / 2f + 64, getY() / 2f + 64, -.02f - index * .001f);
            GlStateManager.color(1, 1, 1, 1);
            mc.getTextureManager().bindTexture(kind.picture);
            BufferBuilder b = Tessellator.getInstance().getBuffer();
            b.begin(7, DefaultVertexFormats.POSITION_TEX);
            b.pos(-4, 4, 0).tex(0, 1).endVertex();
            b.pos(4, 4, 0).tex(1, 1).endVertex();
            b.pos(4, -4, 0).tex(1, 0).endVertex();
            b.pos(-4, -4, 0).tex(0, 0).endVertex();
            Tessellator.getInstance().draw();
            int w = mc.fontRenderer.getStringWidth(name);
            if (w > 0) {
                float s = Math.min(25f / w, 2 / 3f);
                GlStateManager.translate(-w * s / 2, 4, -.005f);
                GlStateManager.scale(s, s, 1);
                GlStateManager.disableTexture2D();
                GlStateManager.enableBlend();
                GlStateManager.tryBlendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA, GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);
                b.begin(7, DefaultVertexFormats.POSITION_COLOR);
                b.pos(-1, 8, 0).color(0, 0, 0, 128).endVertex();
                b.pos(w, 8, 0).color(0, 0, 0, 128).endVertex();
                b.pos(w, -1, 0).color(0, 0, 0, 128).endVertex();
                b.pos(-1, -1, 0).color(0, 0, 0, 128).endVertex();
                Tessellator.getInstance().draw();
                GlStateManager.enableTexture2D();
                GlStateManager.translate(0, 0, -.005f);
                mc.fontRenderer.drawString(name, 0, 0, 0xFFFFFFFF);
                GlStateManager.disableBlend();
            }
            GlStateManager.color(1, 1, 1, 1);
            GlStateManager.popMatrix();
            return true;
        }
    }
}
