package com.electrifiedded.archaiclib.haev.example.ree.client;

import com.electrifiedded.archaiclib.haev.api.ree.wire.WireMaterial;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireSpan;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireVoxel;
import com.electrifiedded.archaiclib.haev.client.shader.ShaderProgram;
import com.electrifiedded.archaiclib.haev.example.ree.net.ReeFxNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.EnumSkyBlock;
import net.minecraft.world.World;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.network.FMLNetworkEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Draws everything electrical that is not a block or a voxel, entirely with shaders ({@link ReeShaders}):
 * <ul>
 *   <li>spans as lit tubes whose metal incandesces with its temperature (black-body colour, molten
 *       shimmer, extra droop near the melting point); insulation chars and smokes;</li>
 *   <li>burning arcs as layered plasma ribbons interpolated between server solves, coloured and
 *       moved by regime ({@link #arcColours}): a milliamp high-voltage arc is a soft, slowly waving
 *       yellow-orange flame (steady on DC, shimmering at 100 Hz on mains AC), a radio-frequency
 *       arc a violet-magenta brush, a power arc a blinding blue-white column with an orange plume;</li>
 *   <li>sparks and spark trains (a multiplier or capacitor bank firing at the rate the circuit
 *       measured) as sharp, branched blue bolts, each a blinding flash scaled by its pulse energy,
 *       with blue-white hot spots on both electrodes;</li>
 *   <li>corona fuzz, smoke / soot / steam / flame plumes, molten droplets, flashes;</li>
 *   <li>the span spool's ghost line and target marker.</li>
 * </ul>
 * Runs at HIGH priority so the world post-processing (bloom) sees it.
 */
@SideOnly(Side.CLIENT)
public final class ReeFxRenderer {

    private static final double RANGE_SQ = 160 * 160;
    private static final float BARE_R = 0.005f, INSULATED_R = 0.0085f;
    private final Random rnd = new Random();
    private double cx, cy, cz;
    private float time;

    @SubscribeEvent
    public void onDisconnect(FMLNetworkEvent.ClientDisconnectionFromServerEvent e) {
        Minecraft.getMinecraft().addScheduledTask(ClientReeFx::clear);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onRender(RenderWorldLastEvent e) {
        Minecraft mc = Minecraft.getMinecraft();
        Entity view = mc.getRenderViewEntity();
        if (view == null || mc.world == null) return;
        ClientReeFx.tick(mc.world);
        ArcSounds.update(mc);
        float pt = e.getPartialTicks();
        cx = view.lastTickPosX + (view.posX - view.lastTickPosX) * pt;
        double feet = view.lastTickPosY + (view.posY - view.lastTickPosY) * pt;
        cy = feet + view.getEyeHeight();
        cz = view.lastTickPosZ + (view.posZ - view.lastTickPosZ) * pt;
        time = (float) (ClientReeFx.now() % 3600.0);
        double t = ClientReeFx.now();
        ReeShaders sh = ReeShaders.INSTANCE;
        sh.ensureLoaded();

        GlStateManager.pushMatrix();
        GlStateManager.translate(-cx, -feet, -cz);
        GlStateManager.disableTexture2D();
        GlStateManager.disableLighting();
        GlStateManager.disableCull();
        GlStateManager.enableDepth();
        GlStateManager.depthFunc(GL11.GL_LEQUAL);
        try {
            if (ClientReeFx.SPANS.size() > 0) drawSpans(mc.world, sh);
            if (sh.ready()) {
                // Emissive layers write alpha 0 (pure add): the fixed-function alpha test must be off.
                GlStateManager.disableAlpha();
                GlStateManager.enableBlend();
                GlStateManager.depthMask(false);
                // Smoke / soot / steam: premultiplied "over".
                GlStateManager.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
                drawSmoke(mc, sh, t);
                // Everything emissive adds.
                GlStateManager.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);
                drawFlames(mc, sh, t);
                drawGlows(mc, sh, t);
                drawArcs(sh, t);
                drawSparks(sh, t);
                SpanAimClient.render(this, mc, pt);
                ShaderProgram.unbind();
                GlStateManager.depthMask(true);
                GlStateManager.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
                GlStateManager.disableBlend();
            }
        } finally {
            ShaderProgram.unbind();
            GlStateManager.enableAlpha();
            GlStateManager.enableCull();
            GlStateManager.enableTexture2D();
            GlStateManager.popMatrix();
        }
    }

    // ------------------------------------------------------------------ spans

    /** Extra droop of a softening hot span, m. */
    static double droop(WireSpan s, double tempC) {
        double f = (tempC - 20) / (s.wireMaterial().meltingPointC() - 20);
        if (f < 0.55) return 0;
        double k = (f - 0.55) / 0.45;
        return s.lengthM() * 0.05 * k * k;
    }

    private void drawSpans(World world, ReeShaders sh) {
        boolean shader = sh.wire.valid();
        if (shader) ReeShaders.bind(sh.wire, time, 1.6f);
        Tessellator tes = Tessellator.getInstance();
        BufferBuilder bb = tes.getBuffer();
        bb.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_LMAP_COLOR);
        float sun = world.getSunBrightness(1f);
        for (WireSpan s : ClientReeFx.SPANS.all()) {
            double[] m = s.pointAt(0.5);
            if (sq(m[0] - cx) + sq(m[1] - cy) + sq(m[2] - cz) > RANGE_SQ) continue;
            double[] heat = ClientReeFx.SPAN_HEAT.get(s.id());
            double tc = heat == null ? 20 : heat[0];
            int base;
            if (s.bare()) {
                base = s.wireMaterial().color();
                // Oxide tarnish once it has been hot: copper darkens towards red-brown.
                if (tc > 250) base = mix(base, 0xFF3A1E14, (float) Math.min(0.6, (tc - 250) / 900));
            } else {
                base = 0xFF2B2E33;
                if (tc > 120) base = mix(base, 0xFF120C08, (float) Math.min(1, (tc - 120) / 200));
            }
            double sag = s.sagM() + droop(s, tc);
            double len = s.lengthM();
            int segs = Math.max(2, Math.min(64, (int) Math.ceil(len * 3) + (sag > 0 ? 6 : 0)));
            double r = s.bare() ? BARE_R : INSULATED_R;
            int heatX = s.bare() ? (int) Math.max(0, Math.min(5000, tc)) : (int) Math.min(5000, Math.max(0, tc - 400));
            int meltY = (int) Math.min(1500, 1000 * tc / s.wireMaterial().meltingPointC());
            double[] prev = s.pointAt(0, sag);
            double along = 0;
            for (int i = 1; i <= segs; i++) {
                double[] cur = s.pointAt(i / (double) segs, sag);
                BlockPos bp = new BlockPos(Math.floor(cur[0]), Math.floor(cur[1]), Math.floor(cur[2]));
                float light = Math.max(world.getLightFor(EnumSkyBlock.SKY, bp) * sun, world.getLightFor(EnumSkyBlock.BLOCK, bp)) / 15f;
                float shade = 0.22f + 0.78f * light;
                double sl = dist(prev, cur);
                tube(bb, prev, cur, r, base, shade, along, along + sl, heatX, meltY);
                along += sl;
                prev = cur;
            }
        }
        tes.draw();
        if (shader) ShaderProgram.unbind();
    }

    /** A 6-sided tube between two points; uv.x runs along (m), extra = (temperature, melt). */
    private static void tube(BufferBuilder bb, double[] a, double[] b, double r, int argb, float shade,
                             double u0, double u1, int heat, int melt) {
        double dx = b[0] - a[0], dy = b[1] - a[1], dz = b[2] - a[2];
        double l = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (l < 1e-6) return;
        dx /= l; dy /= l; dz /= l;
        double ux, uy, uz;
        if (Math.abs(dy) < 0.9) { ux = -dz; uy = 0; uz = dx; } else { ux = 1; uy = 0; uz = 0; }
        double ul = Math.sqrt(ux * ux + uy * uy + uz * uz);
        ux /= ul; uy /= ul; uz /= ul;
        double vx = dy * uz - dz * uy, vy = dz * ux - dx * uz, vz = dx * uy - dy * ux;
        int sides = 6;
        for (int k = 0; k < sides; k++) {
            double a0 = k * Math.PI * 2 / sides, a1 = (k + 1) * Math.PI * 2 / sides;
            double c0 = Math.cos(a0), s0 = Math.sin(a0), c1 = Math.cos(a1), s1 = Math.sin(a1);
            double nx0 = ux * c0 + vx * s0, ny0 = uy * c0 + vy * s0, nz0 = uz * c0 + vz * s0;
            double nx1 = ux * c1 + vx * s1, ny1 = uy * c1 + vy * s1, nz1 = uz * c1 + vz * s1;
            float lit = shade * (0.55f + 0.45f * (float) (0.5 * ((ny0 + ny1) * 0.5 + 1)));
            // a specular-ish glint on bare metal facing up
            int rr = Math.min(255, (int) (((argb >> 16) & 255) * lit)), gg = Math.min(255, (int) (((argb >> 8) & 255) * lit)),
                    bl = Math.min(255, (int) ((argb & 255) * lit));
            float v0 = k / (float) sides, v1 = (k + 1) / (float) sides;
            bb.pos(a[0] + nx0 * r, a[1] + ny0 * r, a[2] + nz0 * r).tex(u0, v0).lightmap(heat, melt).color(rr, gg, bl, 255).endVertex();
            bb.pos(b[0] + nx0 * r, b[1] + ny0 * r, b[2] + nz0 * r).tex(u1, v0).lightmap(heat, melt).color(rr, gg, bl, 255).endVertex();
            bb.pos(b[0] + nx1 * r, b[1] + ny1 * r, b[2] + nz1 * r).tex(u1, v1).lightmap(heat, melt).color(rr, gg, bl, 255).endVertex();
            bb.pos(a[0] + nx1 * r, a[1] + ny1 * r, a[2] + nz1 * r).tex(u0, v1).lightmap(heat, melt).color(rr, gg, bl, 255).endVertex();
        }
    }

    // ------------------------------------------------------------------ smoke, steam, flames

    private record PlumeDraw(double x, double y, double z, double height, double width, int rgb, float alpha,
                             int seed, float age) {}

    private void drawSmoke(Minecraft mc, ReeShaders sh, double t) {
        List<PlumeDraw> list = new ArrayList<>();
        World world = mc.world;
        float sun = world.getSunBrightness(1f);
        for (ClientReeFx.Plume p : ClientReeFx.PLUMES) {
            float age = p.age(t);
            float fade = (float) Math.min(1, Math.min(age * 8, (1 - age) * 2.5));
            switch (p.type) {
                case ReeFxNetwork.FX_SMOKE -> list.add(new PlumeDraw(p.x, p.y, p.z, 0.6 + 1.6 * p.intensity * (0.4 + age),
                        0.12 + 0.3 * p.intensity, lit(world, p.x, p.y, p.z, sun, 0x8A8A8A), 0.75f * fade, (int) (p.seed & 1023), age));
                case ReeFxNetwork.FX_SOOT -> list.add(new PlumeDraw(p.x, p.y, p.z, 0.8 + 1.5 * p.intensity * (0.4 + age),
                        0.15 + 0.25 * p.intensity, lit(world, p.x, p.y, p.z, sun, 0x262321), 0.9f * fade, (int) (p.seed & 1023), age));
                case ReeFxNetwork.FX_STEAM -> list.add(new PlumeDraw(p.x, p.y, p.z, 0.7 + 1.2 * p.intensity * (0.4 + age),
                        0.15 + 0.3 * p.intensity, lit(world, p.x, p.y, p.z, sun, 0xE8ECEF), 0.55f * fade, (int) (p.seed & 1023), age));
                case ReeFxNetwork.FX_FIZZ -> list.add(new PlumeDraw(p.x, p.y + 0.05, p.z, 0.25, 0.08,
                        lit(world, p.x, p.y, p.z, sun, 0xF2F6F8), 0.35f * fade, (int) (p.seed & 1023), age));
                default -> { }
            }
        }
        // Continuous smoke from hot insulation (spans and voxels) and red-hot iron cores.
        for (WireSpan s : ClientReeFx.SPANS.all()) {
            double[] h = ClientReeFx.SPAN_HEAT.get(s.id());
            if (h == null || h[0] < 140) continue;
            double rate = Math.min(1, (h[0] - 140) / 180);
            if (s.bare() && h[0] < 600) continue; // bare metal only smokes off its oxide/grease when very hot
            int n = Math.max(1, Math.min(6, (int) Math.ceil(s.lengthM() * 1.5)));
            for (int i = 0; i < n; i++) {
                double[] m = s.pointAt((i + 0.5) / n, s.sagM() + droop(s, h[0]));
                list.add(new PlumeDraw(m[0], m[1], m[2], 0.5 + 0.9 * rate, 0.08 + 0.12 * rate,
                        lit(world, m[0], m[1], m[2], sun, s.bare() ? 0x9A9A9A : 0x4A4642), (float) (0.25 + 0.55 * rate) * (s.bare() ? 0.18f : 1f),
                        (s.id() * 31 + i) & 1023, 0.3f));
            }
        }
        for (var en : ClientReeFx.WIRE_HEAT.entrySet()) {
            double tc = en.getValue()[0];
            if (tc < 140) continue;
            long key = en.getKey();
            WireVoxel v = voxel(key);
            if (v != null && v.isBare() && tc < 600) continue;
            double[] c = WireSpan.centre(key);
            if (sq(c[0] - cx) + sq(c[1] - cy) + sq(c[2] - cz) > RANGE_SQ) continue;
            if ((key * 2654435761L & 3) != 0) continue; // a plume every few cells is plenty
            double rate = Math.min(1, (tc - 140) / 180);
            list.add(new PlumeDraw(c[0], c[1], c[2], 0.5 + 0.8 * rate, 0.08 + 0.1 * rate,
                    lit(world, c[0], c[1], c[2], sun, 0x4A4642), (float) (0.2 + 0.5 * rate), (int) (key & 1023), 0.3f));
        }
        long tick = world.getTotalWorldTime();
        ClientCoreHeat.forEachHot(500, tick, (tc, key) -> {
            if ((key * 2654435761L & 7) != 0) return;
            double[] c = WireSpan.centre(key);
            double rate = Math.min(1, (tc - 500) / 800);
            list.add(new PlumeDraw(c[0], c[1] + 0.05, c[2], 0.6 + rate, 0.1 + 0.15 * rate,
                    lit(world, c[0], c[1], c[2], sun, 0x6A6662), (float) (0.15 + 0.35 * rate), (int) (key & 1023), 0.3f));
        });
        if (list.isEmpty()) return;
        // Back to front.
        list.sort((a, b) -> Double.compare(sq(b.x - cx) + sq(b.y - cy) + sq(b.z - cz), sq(a.x - cx) + sq(a.y - cy) + sq(a.z - cz)));
        ReeShaders.bind(sh.smoke, time, 1f);
        sh.smoke.set1f("mode", 0f);
        Tessellator tes = Tessellator.getInstance();
        BufferBuilder bb = tes.getBuffer();
        bb.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_LMAP_COLOR);
        for (PlumeDraw p : list) plume(bb, p.x, p.y, p.z, p.height, p.width, p.rgb, p.alpha, p.seed, p.age);
        tes.draw();
    }

    private void drawFlames(Minecraft mc, ReeShaders sh, double t) {
        List<double[]> flames = new ArrayList<>(); // x y z height width alpha seed age
        for (ClientReeFx.Plume p : ClientReeFx.PLUMES) {
            if (p.type != ReeFxNetwork.FX_FLAME) continue;
            float age = p.age(t);
            int n = Math.max(1, (int) (p.intensity * 3));
            for (int i = 0; i < n; i++) {
                double ox = ((p.seed >> (i * 5)) & 31) / 31.0 - 0.5, oz = ((p.seed >> (i * 5 + 20)) & 31) / 31.0 - 0.5;
                flames.add(new double[]{p.x + ox * p.intensity * 0.5, p.y, p.z + oz * p.intensity * 0.5,
                        0.35 + 0.25 * (1 - age), 0.1, Math.min(1, (1 - age) * 3), (p.seed + i * 97) & 1023, age});
            }
        }
        // Power arcs throw an orange flame plume of hot air and metal vapour above the channel.
        for (ClientReeFx.ArcView v : ClientReeFx.ARCS.values()) {
            if (v.kind != 1 || v.amps < 0.4) continue;
            float[] p = v.at(t);
            float heat = (float) Math.min(1, Math.log10(1 + v.amps) / 2.0);
            int n = p.length / 3;
            for (int i = 1; i < n - 1; i++) {
                flames.add(new double[]{p[i * 3], p[i * 3 + 1], p[i * 3 + 2], 0.12 + 0.2 * heat, 0.08 + 0.09 * heat,
                        0.09 * heat * v.alive(t), (v.id * 13 + i * 7) & 1023, 0.2});
            }
        }
        if (flames.isEmpty()) return;
        ReeShaders.bind(sh.smoke, time, 5f);
        sh.smoke.set1f("mode", 1f);
        Tessellator tes = Tessellator.getInstance();
        BufferBuilder bb = tes.getBuffer();
        bb.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_LMAP_COLOR);
        for (double[] f : flames) plume(bb, f[0], f[1], f[2], f[3], f[4], 0xFFFFFF, (float) f[5], (int) f[6], (float) f[7]);
        tes.draw();
    }

    /** Camera-facing vertical quad from (x,y,z) up {@code h}: uv.x across −1..1, uv.y 0..1 up. */
    private void plume(BufferBuilder bb, double x, double y, double z, double h, double w, int rgb, float alpha,
                       int seed, float age) {
        double vx = x - cx, vz = z - cz;
        double l = Math.sqrt(vx * vx + vz * vz);
        double rx = l < 1e-6 ? 1 : -vz / l, rz = l < 1e-6 ? 0 : vx / l;
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255, a = (int) (Math.max(0, Math.min(1, alpha)) * 255);
        int ag = (int) (Math.max(0, Math.min(1, age)) * 1000);
        bb.pos(x - rx * w, y, z - rz * w).tex(-1, 0).lightmap(seed, ag).color(r, g, b, a).endVertex();
        bb.pos(x + rx * w, y, z + rz * w).tex(1, 0).lightmap(seed, ag).color(r, g, b, a).endVertex();
        bb.pos(x + rx * w, y + h, z + rz * w).tex(1, 1).lightmap(seed, ag).color(r, g, b, a).endVertex();
        bb.pos(x - rx * w, y + h, z - rz * w).tex(-1, 1).lightmap(seed, ag).color(r, g, b, a).endVertex();
    }

    private static int lit(World world, double x, double y, double z, float sun, int rgb) {
        BlockPos bp = new BlockPos(Math.floor(x), Math.floor(y), Math.floor(z));
        float l = Math.max(world.getLightFor(EnumSkyBlock.SKY, bp) * sun, world.getLightFor(EnumSkyBlock.BLOCK, bp)) / 15f;
        float k = 0.25f + 0.75f * l;
        return ((int) (((rgb >> 16) & 255) * k) << 16) | ((int) (((rgb >> 8) & 255) * k) << 8) | (int) ((rgb & 255) * k);
    }

    // ------------------------------------------------------------------ glows

    private void drawGlows(Minecraft mc, ReeShaders sh, double t) {
        ReeShaders.bind(sh.glow, time, 6f);
        Tessellator tes = Tessellator.getInstance();
        BufferBuilder bb = tes.getBuffer();
        bb.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_LMAP_COLOR);
        // Halo around incandescent span metal.
        for (WireSpan s : ClientReeFx.SPANS.all()) {
            double[] h = ClientReeFx.SPAN_HEAT.get(s.id());
            if (h == null || !s.bare() || h[0] < 520) continue;
            float g = incandescence(h[0]);
            int col = heatRgb(h[0]);
            double sag = s.sagM() + droop(s, h[0]);
            int n = Math.max(4, Math.min(160, (int) Math.ceil(s.lengthM() * 40)));
            for (int i = 0; i <= n; i++) {
                double[] p = s.pointAt(i / (double) n, sag);
                sprite(bb, p[0], p[1], p[2], 0.035 + 0.03 * g, col, Math.min(0.12f, 0.015f * g), 0, 0);
            }
        }
        for (var en : ClientReeFx.WIRE_HEAT.entrySet()) {
            double tc = en.getValue()[0];
            if (tc < 520) continue;
            double[] c = WireSpan.centre(en.getKey());
            float g = incandescence(tc);
            sprite(bb, c[0], c[1], c[2], 0.07 + 0.05 * g, heatRgb(tc), Math.min(1f, 0.18f * g), 0, 0);
        }
        ClientCoreHeat.forEachHot(520, mc.world.getTotalWorldTime(), (tc, key) -> {
            double[] c = WireSpan.centre(key);
            float g = incandescence(tc);
            sprite(bb, c[0], c[1], c[2], 0.09 + 0.05 * g, heatRgb(tc), Math.min(1f, 0.1f * g), 0, 0);
        });
        // Molten droplets.
        for (ClientReeFx.Drop d : ClientReeFx.DROPS) {
            float g = incandescence(d.tempC);
            sprite(bb, d.x, d.y, d.z, d.landed ? 0.035 : 0.025, heatRgb(d.tempC), Math.min(1f, 0.5f * g), 0, 0);
        }
        // Flashes.
        for (ClientReeFx.Plume p : ClientReeFx.PLUMES) {
            if (p.type != ReeFxNetwork.FX_FLASH && p.type != ReeFxNetwork.FX_GLOW) continue;
            float a = 1 - p.age(t);
            sprite(bb, p.x, p.y, p.z, 0.3 + 0.4 * p.intensity, p.color == 0 ? 0xFFF0D0 : p.color, Math.min(1, a * a * 0.6f * p.intensity), 0, 0);
        }
        // Corona: violet fuzz on live bare conductors.
        int ci = 0;
        for (float[] c : ClientReeFx.CORONA) {
            if ((ci++ % 3) != 0) continue;
            float s = Math.min(3f, c[3]);
            float flick = 0.5f + 0.5f * rnd.nextFloat();
            sprite(bb, c[0], c[1], c[2], 0.02 + 0.015 * s, 0x9C7BFF, (0.012f + 0.012f * s) * flick, (int) ((c[0] * 97 + c[2] * 31) * 7) & 1023, 1000);
        }
        // Arc roots: the cathode / anode spots are the hottest, brightest points.
        for (ClientReeFx.ArcView v : ClientReeFx.ARCS.values()) {
            float[] p = v.at(t);
            float al = v.alive(t);
            int n = p.length / 3;
            if (v.kind == 3) {
                // Between pulses of a spark train the stressed electrode tips brush: faint blue-violet.
                float s = (float) Math.min(1, v.rateHz / 20.0);
                float flick = 0.6f + 0.4f * rnd.nextFloat();
                for (int end : new int[]{0, n - 1}) {
                    sprite(bb, p[end * 3], p[end * 3 + 1], p[end * 3 + 2], 0.02 + 0.02 * s, 0x6E7BFF,
                            (0.05f + 0.08f * s) * flick * al, (int) (v.seed + end) & 1023, 1000);
                }
                continue;
            }
            if (v.kind != 1) continue;
            float heat = regime(v.amps);
            int[] cols = arcColours(v);
            float size = 0.01f + 0.04f * heat;
            float a0 = (0.07f + 0.2f * heat) * al * flicker(v, t);
            sprite(bb, p[0], p[1], p[2], size, cols[2], a0, 0, 0);
            sprite(bb, p[(n - 1) * 3], p[(n - 1) * 3 + 1], p[(n - 1) * 3 + 2], size, cols[2], a0, 0, 0);
            // Ambient light thrown around by the channel: warm for an HV arc, blue-white glare for power.
            float[] m = {p[(n / 2) * 3], p[(n / 2) * 3 + 1], p[(n / 2) * 3 + 2]};
            sprite(bb, m[0], m[1], m[2], 0.35f + 0.8f * heat, cols[0], (0.02f + 0.04f * heat) * al * flicker(v, t), 0, 0);
        }
        tes.draw();
    }

    /** Camera-facing sprite: uv −1..1. */
    void sprite(BufferBuilder bb, double x, double y, double z, double size, int rgb, float alpha, int seed, int flag) {
        float rx = ActiveRenderInfo.getRotationX(), rz = ActiveRenderInfo.getRotationZ(), ryz = ActiveRenderInfo.getRotationYZ(),
                rxy = ActiveRenderInfo.getRotationXY(), rxz = ActiveRenderInfo.getRotationXZ();
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255, a = (int) (Math.max(0, Math.min(1, alpha)) * 255);
        if (a == 0) return;
        double s = size;
        bb.pos(x - rx * s - ryz * s, y - rxz * s, z - rz * s - rxy * s).tex(-1, -1).lightmap(seed, flag).color(r, g, b, a).endVertex();
        bb.pos(x - rx * s + ryz * s, y + rxz * s, z - rz * s + rxy * s).tex(-1, 1).lightmap(seed, flag).color(r, g, b, a).endVertex();
        bb.pos(x + rx * s + ryz * s, y + rxz * s, z + rz * s + rxy * s).tex(1, 1).lightmap(seed, flag).color(r, g, b, a).endVertex();
        bb.pos(x + rx * s - ryz * s, y - rxz * s, z + rz * s - rxy * s).tex(1, -1).lightmap(seed, flag).color(r, g, b, a).endVertex();
    }

    // ------------------------------------------------------------------ arcs

    /** 0 for a milliamp high-voltage arc … 1 for an ampere-class power arc. */
    static float regime(float amps) {
        return (float) Math.max(0, Math.min(1, Math.log10(Math.max(1e-3, amps) / 0.02) / Math.log10(60)));
    }

    /** 1 below 1 kHz, rising to 1 at 20 kHz+: a radio-frequency (Tesla, flyback) discharge. */
    static float radioFrequency(float hz) {
        return (float) Math.max(0, Math.min(1, Math.log10(Math.max(1, hz) / 1000.0) / Math.log10(20)));
    }

    /**
     * Colours {halo, glow, core} of a burning arc. A milliamp HV column is cool enough that the
     * glowing air and metal vapour around it dominate: soft yellow-orange. Radio-frequency current
     * keeps the channel non-thermal: a violet-magenta brush. Amperes make a thermal plasma well over
     * 10 000 K: a blue-white glare with a white core.
     */
    static int[] arcColours(ClientReeFx.ArcView v) {
        float heat = regime(v.amps);
        float rf = radioFrequency(v.driveHz);
        int halo = mixRgb(0xFF7410, 0xB03CFF, rf), glow = mixRgb(0xFFB838, 0xE27CFF, rf), core = mixRgb(0xFFF2C8, 0xFFE2FF, rf);
        float k = heat * heat * (3 - 2 * heat);
        return new int[]{mixRgb(halo, 0x5E7EFF, k), mixRgb(glow, 0xC8DAFF, k), mixRgb(core, 0xFFFFFF, k)};
    }

    /**
     * Brightness flicker by drive: a DC arc burns steadily, a mains arc dims at every current zero
     * (100/120 Hz — strobing against the frame rate), an RF arc shimmers.
     */
    float flicker(ClientReeFx.ArcView v, double t) {
        if (Math.abs(v.polarity) > 0.7) return 0.96f + 0.04f * (float) noise(v.seed, 0, t * 3);
        if (v.driveHz > 1000) return 0.85f + 0.15f * rnd.nextFloat();
        return 0.84f + 0.16f * (float) noise(v.seed, 0, t * 24);
    }

    private void drawArcs(ReeShaders sh, double t) {
        if (ClientReeFx.ARCS.isEmpty()) return;
        List<double[][]> paths = new ArrayList<>();
        List<ClientReeFx.ArcView> views = new ArrayList<>();
        for (ClientReeFx.ArcView v : ClientReeFx.ARCS.values()) {
            float[] p = v.at(t);
            if (p.length < 6) continue;
            if (sq(p[0] - cx) + sq(p[1] - cy) + sq(p[2] - cz) > RANGE_SQ) continue;
            if (v.kind == 3) continue; // spark trains are drawn pulse by pulse as sparks
            paths.add(v.kind == 2 ? contactPath(p) : refine(p, v.seed, t, v.amps));
            views.add(v);
        }
        Tessellator tes = Tessellator.getInstance();
        BufferBuilder bb = tes.getBuffer();
        // Three layers: wide halo, glow, hot core — each a Gaussian ribbon.
        float[][] layer = {{0.026f, 0.35f, 3.5f}, {0.0085f, 1.6f, 4f}, {0.0032f, 14f, 6f}};
        for (int L = 0; L < 3; L++) {
            ReeShaders.bind(sh.arc, time, layer[L][1]);
            sh.arc.set1f("sharpness", layer[L][2]);
            bb.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_LMAP_COLOR);
            for (int i = 0; i < views.size(); i++) {
                ClientReeFx.ArcView v = views.get(i);
                float heat = regime(v.amps);
                float al = v.alive(t);
                float flick = flicker(v, t);
                float thick = (float) (0.7 + 0.8 * Math.min(1, Math.sqrt(v.amps) / 6));
                int[] cols = arcColours(v);
                int col = cols[L];
                if (v.kind == 2) { // contact: a white-hot weld spot, no channel
                    col = L == 0 ? 0xFF9A40 : 0xFFF2D0;
                }
                // A low-current HV column is a wide, soft glow (the hot air around a thin channel).
                double soft = L == 0 ? 1.6 - 0.6 * heat : L == 1 ? 1.35 - 0.35 * heat : 1;
                double w = layer[L][0] * thick * soft * (1 + 0.4 * heat);
                // Never wider than the channel is long: a millimetre spark is a point, not a disc.
                w = Math.min(w, 0.6 * pathLength(paths.get(i)) + 0.002);
                ribbon(bb, paths.get(i), w, col, al * flick, (int) (v.seed & 1023));
            }
            tes.draw();
        }
    }

    /** Smooth the solved polyline (Catmull-Rom ×4) and add fine, time-coherent writhing. */
    private double[][] refine(float[] p, long seed, double t, float amps) {
        int n = p.length / 3;
        int sub = 4;
        double[][] out = new double[(n - 1) * sub + 1][];
        double len = 0;
        for (int i = 1; i < n; i++) len += Math.sqrt(sq(p[i * 3] - p[i * 3 - 3]) + sq(p[i * 3 + 1] - p[i * 3 - 2]) + sq(p[i * 3 + 2] - p[i * 3 - 1]));
        // The large bends are the simulated ones; this is only the fine shiver of the column.
        double amp = Math.min(0.12 * len, 0.0015 + 0.009 * Math.sqrt(len) + 0.008 * Math.min(1, amps));
        // A milliamp HV arc waves slowly like a flame; a power arc writhes fast.
        double speed = 2.2 + 7 * regime(amps);
        int k = 0;
        for (int i = 0; i < n - 1; i++) {
            int i0 = Math.max(0, i - 1), i2 = Math.min(n - 1, i + 1), i3 = Math.min(n - 1, i + 2);
            for (int s = 0; s < sub; s++) {
                double u = s / (double) sub;
                double[] q = new double[3];
                for (int c = 0; c < 3; c++) {
                    double a0 = p[i0 * 3 + c], a1 = p[i * 3 + c], a2 = p[i2 * 3 + c], a3 = p[i3 * 3 + c];
                    q[c] = 0.5 * ((2 * a1) + (-a0 + a2) * u + (2 * a0 - 5 * a1 + 4 * a2 - a3) * u * u + (-a0 + 3 * a1 - 3 * a2 + a3) * u * u * u);
                }
                out[k++] = q;
            }
        }
        out[k] = new double[]{p[(n - 1) * 3], p[(n - 1) * 3 + 1], p[(n - 1) * 3 + 2]};
        int m = out.length;
        for (int i = 1; i < m - 1; i++) {
            double taper = Math.sin(Math.PI * i / (m - 1));
            double ph = i * len * 16 / m;
            out[i][0] += (noise(seed, ph, t * speed) - 0.5) * 2 * amp * taper;
            out[i][1] += (noise(seed + 17, ph, t * speed) - 0.5) * 2 * amp * taper;
            out[i][2] += (noise(seed + 41, ph, t * speed) - 0.5) * 2 * amp * taper;
        }
        return out;
    }

    private static double pathLength(double[][] p) {
        double l = 0;
        for (int i = 1; i < p.length; i++) l += dist(p[i - 1], p[i]);
        return l;
    }

    private static double[][] contactPath(float[] p) {
        int n = p.length / 3;
        double[] a = {p[0], p[1], p[2]}, b = {p[(n - 1) * 3], p[(n - 1) * 3 + 1], p[(n - 1) * 3 + 2]};
        double[] m = {(a[0] + b[0]) / 2, (a[1] + b[1]) / 2, (a[2] + b[2]) / 2};
        return new double[][]{{m[0] - 0.01, m[1], m[2]}, m, {m[0] + 0.01, m[1], m[2]}};
    }

    /** Smooth 2D value noise in (row, time). */
    private static double noise(long seed, double x, double y) {
        long xi = (long) Math.floor(x), yi = (long) Math.floor(y);
        double fx = x - xi, fy = y - yi;
        fx = fx * fx * (3 - 2 * fx);
        fy = fy * fy * (3 - 2 * fy);
        double a = hash(seed, xi, yi), b = hash(seed, xi + 1, yi), c = hash(seed, xi, yi + 1), d = hash(seed, xi + 1, yi + 1);
        return (a + (b - a) * fx) + ((c + (d - c) * fx) - (a + (b - a) * fx)) * fy;
    }

    private static double hash(long seed, long x, long y) {
        long h = seed * 0x9E3779B97F4A7C15L + x * 0xC2B2AE3D27D4EB4FL + y * 0x165667B19E3779F9L;
        h ^= h >>> 29; h *= 0xBF58476D1CE4E5B9L; h ^= h >>> 32;
        return (h & 0xFFFFFF) / (double) 0x1000000;
    }

    // ------------------------------------------------------------------ sparks

    private void drawSparks(ReeShaders sh, double t) {
        if (ClientReeFx.SPARKS.isEmpty()) return;
        record Bolt(double[][] pts, double w, int col, float a, int seed) {}
        List<Bolt> core = new ArrayList<>(), glow = new ArrayList<>(), halo = new ArrayList<>();
        Tessellator tes = Tessellator.getInstance();
        BufferBuilder bb = tes.getBuffer();
        List<double[]> flashes = new ArrayList<>(), spots = new ArrayList<>();
        for (ClientReeFx.SparkView s : ClientReeFx.SPARKS) {
            double age = t - s.born();
            float[] p = s.pts();
            int n = p.length / 3;
            double[] a = {p[0], p[1], p[2]}, b = {p[(n - 1) * 3], p[(n - 1) * 3 + 1], p[(n - 1) * 3 + 2]};
            double len = Math.sqrt(sq(a[0] - b[0]) + sq(a[1] - b[1]) + sq(a[2] - b[2]));
            // Brightness and thickness follow the energy dumped: a 10 mJ snap is a thin blue thread,
            // a joule-class capacitor dump a thick white-cored bolt, tens of joules blinding.
            double lgE = Math.log10(1 + s.energyJ() * 30);
            double strength = Math.min(1.5, 0.5 + Math.log10(1 + s.volts() / 1000.0) * 0.12 + lgE * 0.3);
            int glowCol = mixRgb(0x5C86FF, 0xAFC8FF, (float) Math.min(1, lgE / 2.5));
            int haloCol = mixRgb(0x3F4CFF, 0x7C86FF, (float) Math.min(1, lgE / 2.5));
            for (int f = 0; f < s.flashes(); f++) {
                double t0 = f == 0 ? 0 : 0.05 + f * 0.06 + ((s.seed() >> (f * 4)) & 15) * 0.004;
                double da = (age - t0) / s.persist();
                if (da < 0 || da > 0.16) continue;
                // A capacitor dump: blinding for a few frames, then the channel afterglow dies.
                float br = (float) ((da < 0.045 ? 1.0 : Math.exp(-(da - 0.045) / 0.035)) * (f == 0 ? 1 : 0.75));
                rnd.setSeed(s.seed() + f * 1013L);
                double[][] bolt = bolt(a, b, len, rnd);
                int seed = (int) (s.seed() & 1023);
                // A spark channel is under a millimetre; what the eye sees is a ~1 cm glow around it.
                core.add(new Bolt(bolt, 0.0022 * strength, 0xF2F6FF, br, seed));
                glow.add(new Bolt(bolt, 0.008 * strength, glowCol, br * 0.9f, seed));
                halo.add(new Bolt(bolt, 0.028 * strength, haloCol, br * 0.35f, seed));
                // Streamer branches that die off into the air.
                int branches = 1 + rnd.nextInt(2 + (int) (len * 4));
                for (int k = 0; k < branches; k++) {
                    int from = 1 + rnd.nextInt(Math.max(1, bolt.length - 2));
                    double bl = len * (0.12 + rnd.nextDouble() * 0.3);
                    double[] dir = {rnd.nextGaussian(), rnd.nextGaussian() * 0.6 + 0.2, rnd.nextGaussian()};
                    double dl = Math.sqrt(sq(dir[0]) + sq(dir[1]) + sq(dir[2]));
                    double[] end = {bolt[from][0] + dir[0] / dl * bl, bolt[from][1] + dir[1] / dl * bl, bolt[from][2] + dir[2] / dl * bl};
                    double[][] br2 = bolt(bolt[from], end, bl, rnd);
                    core.add(new Bolt(br2, 0.0014 * strength, 0xE8EEFF, br * 0.5f, seed));
                    glow.add(new Bolt(br2, 0.006 * strength, glowCol, br * 0.45f, seed));
                }
                double[] m = bolt[bolt.length / 2];
                flashes.add(new double[]{m[0], m[1], m[2], 0.1 + len * 0.25 + 0.12 * lgE, br * strength});
                // Cathode and anode spots: tiny, blinding blue-white points on the contacts.
                spots.add(new double[]{a[0], a[1], a[2], 0.012 + 0.02 * lgE, br * strength});
                spots.add(new double[]{b[0], b[1], b[2], 0.012 + 0.02 * lgE, br * strength});
            }
        }
        float[][] layer = {{0.7f, 2f}, {3.5f, 4f}, {30f, 7f}};
        List<List<Bolt>> lists = List.of(halo, glow, core);
        for (int L = 0; L < 3; L++) {
            ReeShaders.bind(sh.arc, time, layer[L][0]);
            sh.arc.set1f("sharpness", layer[L][1]);
            bb.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_LMAP_COLOR);
            for (Bolt bo : lists.get(L)) ribbon(bb, bo.pts, bo.w, bo.col, bo.a, bo.seed);
            tes.draw();
        }
        // The flash lights the air around the spark.
        ReeShaders.bind(sh.glow, time, 3f);
        bb.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_LMAP_COLOR);
        // Many pulses overlap within one bolt's lifetime: each adds only a little to the air glow.
        float share = (float) Math.min(1, 6.0 / Math.max(1, flashes.size()));
        for (double[] f : flashes) sprite(bb, f[0], f[1], f[2], f[3], 0x7F98FF, (float) Math.min(1, 0.012 * f[4] * share), 0, 0);
        for (double[] f : spots) {
            sprite(bb, f[0], f[1], f[2], f[3], 0xE6EEFF, (float) Math.min(1, 0.35 * f[4]), 0, 0);
            sprite(bb, f[0], f[1], f[2], f[3] * 2.5, 0x4E6CFF, (float) Math.min(1, 0.06 * f[4] * share), 0, 0);
        }
        tes.draw();
    }

    /** Fractal (midpoint-displacement) lightning path from a to b. */
    private static double[][] bolt(double[] a, double[] b, double len, Random rnd) {
        int n = 32;
        double[][] p = new double[n + 1][];
        double[] ox = new double[n + 1], oy = new double[n + 1], oz = new double[n + 1];
        displace(ox, oy, oz, 0, n, len * 0.22 + 0.01, rnd);
        for (int i = 0; i <= n; i++) {
            double t = i / (double) n;
            p[i] = new double[]{a[0] + (b[0] - a[0]) * t + ox[i], a[1] + (b[1] - a[1]) * t + oy[i], a[2] + (b[2] - a[2]) * t + oz[i]};
        }
        return p;
    }

    private static void displace(double[] ox, double[] oy, double[] oz, int a, int b, double amp, Random rnd) {
        if (b - a < 2) return;
        int m = (a + b) / 2;
        ox[m] = (ox[a] + ox[b]) / 2 + (rnd.nextDouble() - 0.5) * amp;
        oy[m] = (oy[a] + oy[b]) / 2 + (rnd.nextDouble() - 0.5) * amp;
        oz[m] = (oz[a] + oz[b]) / 2 + (rnd.nextDouble() - 0.5) * amp;
        for (int i = a + 1; i < m; i++) { double t = (i - a) / (double) (m - a); ox[i] = ox[a] + (ox[m] - ox[a]) * t; oy[i] = oy[a] + (oy[m] - oy[a]) * t; oz[i] = oz[a] + (oz[m] - oz[a]) * t; }
        for (int i = m + 1; i < b; i++) { double t = (i - m) / (double) (b - m); ox[i] = ox[m] + (ox[b] - ox[m]) * t; oy[i] = oy[m] + (oy[b] - oy[m]) * t; oz[i] = oz[m] + (oz[b] - oz[m]) * t; }
        displace(ox, oy, oz, a, m, amp * 0.52, rnd);
        displace(ox, oy, oz, m, b, amp * 0.52, rnd);
    }

    /**
     * Camera-facing ribbon through points; uv.x = distance along (m), uv.y 0..1 across. Neighbouring
     * quads share their edge vertices (side vector averaged at each joint), so the additive layers
     * never double up into beads at the joints.
     */
    void ribbon(BufferBuilder bb, double[][] pts, double w, int rgb, float alpha, int seed) {
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255, a = (int) (Math.max(0, Math.min(1, alpha)) * 255);
        int n = pts.length;
        if (a == 0 || n < 2) return;
        double[][] side = new double[n][];
        double[] u = new double[n];
        for (int i = 0; i < n; i++) {
            double[] p0 = pts[Math.max(0, i - 1)], p1 = pts[Math.min(n - 1, i + 1)];
            double dx = p1[0] - p0[0], dy = p1[1] - p0[1], dz = p1[2] - p0[2];
            double vx = pts[i][0] - cx, vy = pts[i][1] - cy, vz = pts[i][2] - cz;
            double sx = dy * vz - dz * vy, sy = dz * vx - dx * vz, sz = dx * vy - dy * vx;
            double sl = Math.sqrt(sx * sx + sy * sy + sz * sz);
            side[i] = sl < 1e-12 ? (i > 0 ? side[i - 1] : new double[]{w, 0, 0}) : new double[]{sx / sl * w, sy / sl * w, sz / sl * w};
            if (i > 0) u[i] = u[i - 1] + dist(pts[i - 1], pts[i]);
        }
        for (int i = 1; i < n; i++) {
            double[] p0 = pts[i - 1], p1 = pts[i], s0 = side[i - 1], s1 = side[i];
            bb.pos(p0[0] - s0[0], p0[1] - s0[1], p0[2] - s0[2]).tex(u[i - 1], 0).lightmap(seed, 0).color(r, g, b, a).endVertex();
            bb.pos(p0[0] + s0[0], p0[1] + s0[1], p0[2] + s0[2]).tex(u[i - 1], 1).lightmap(seed, 0).color(r, g, b, a).endVertex();
            bb.pos(p1[0] + s1[0], p1[1] + s1[1], p1[2] + s1[2]).tex(u[i], 1).lightmap(seed, 0).color(r, g, b, a).endVertex();
            bb.pos(p1[0] - s1[0], p1[1] - s1[1], p1[2] - s1[2]).tex(u[i], 0).lightmap(seed, 0).color(r, g, b, a).endVertex();
        }
    }

    // ------------------------------------------------------------------ helpers

    private static WireVoxel voxel(long key) {
        BlockPos bp = WireSpan.blockOf(key);
        int c = (int) (key & 0xFFF);
        return ClientWireStore.STORE.voxelAt(bp.toLong(), c & 0xF, (c >> 4) & 0xF, (c >> 8) & 0xF);
    }

    /** Visible incandescence of hot metal (0 below the Draper point). */
    static float incandescence(double c) {
        double x = Math.max(0, (c + 273 - 770) / 900);
        return (float) (x * x * x * 5 + x * 0.4);
    }

    /** sRGB-ish colour of hot metal. */
    static int heatRgb(double c) {
        double t = Math.max(0, Math.min(1, (c - 480) / 1500));
        int r = 255, g = (int) (40 + 200 * Math.pow(t, 1.1)), b = (int) (230 * Math.max(0, (t - 0.55) / 0.45));
        return (r << 16) | (Math.min(255, g) << 8) | Math.min(255, b);
    }

    static int mix(int a, int b, float t) {
        int r = (int) (((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
        int g = (int) (((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
        int bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    static int mixRgb(int a, int b, float t) { return mix(a, b, t) & 0xFFFFFF; }

    double camX() { return cx; }
    double camY() { return cy; }
    double camZ() { return cz; }

    private static double dist(double[] a, double[] b) { return Math.sqrt(sq(a[0] - b[0]) + sq(a[1] - b[1]) + sq(a[2] - b[2])); }

    private static double sq(double v) { return v * v; }
}
