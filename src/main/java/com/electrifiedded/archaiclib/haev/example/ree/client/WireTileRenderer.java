package com.electrifiedded.archaiclib.haev.example.ree.client;

import com.electrifiedded.archaiclib.haev.api.ree.wire.IWireHost;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireVoxel;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.tileentity.TileEntity;
import org.lwjgl.opengl.GL11;

/**
 * The mod's wire/socket TESR: draws every {@link WireVoxel} an {@link IWireHost} tile holds.
 *
 * <ul>
 *   <li><b>Neutral conductors</b> (the pixels players lay) render as a flat black 1-pixel cube — the
 *       thin wire.</li>
 *   <li><b>Polarized terminals</b> (the {@code +}/{@code −} machine sockets) render as a raised pad
 *       in the rail colour (red {@code +} / near-black {@code −}) with a white marker carved on every
 *       face — a full cross for {@code +}, a single bar for {@code −} — so the socket reads as a
 *       plug-in point from any angle. This is how "render the socket yourself, plus/minus" is done
 *       without any block model: the machine block carries no wire geometry, the TESR draws it.</li>
 * </ul>
 *
 * <p>Rendered with a plain position/color buffer (no texture bind) so pixels are crisp flat-shaded
 * cubes. Lighting is disabled for constant, readable colors regardless of the block's light level.
 */
public class WireTileRenderer extends TileEntitySpecialRenderer<TileEntity> {

    private static final double PX = 1.0 / 16.0;
    /** Copper is visually a thin insulated strand inside its logical voxel cell. */
    private static final double WIRE = PX * 0.52;
    private static final double WIRE_INSET = (PX - WIRE) * 0.5;
    /** How far a socket pad stands proud of the wire grid, and how far its marker floats off a face. */
    private static final double SOCKET_RAISE = PX * 0.35;
    private static final double MARKER_EPS = 1.0e-3;
    /** Marker bar half-thickness as a fraction of a pixel. */
    private static final double BAR = 0.18;

    @Override
    public void render(TileEntity te, double x, double y, double z,
                       float partialTicks, int destroyStage, float alpha) {
        if (!(te instanceof IWireHost host)) return;
        if (host.wireVoxels().isEmpty()) return;

        GlStateManager.pushMatrix();
        GlStateManager.translate(x, y, z);
        GlStateManager.disableTexture2D();
        GlStateManager.disableLighting();

        Tessellator tess = Tessellator.getInstance();
        BufferBuilder buf = tess.getBuffer();
        buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);

        for (WireVoxel v : host.wireVoxels()) {
            if (v.isNeutral()) {
                // Logical cells are 1px, but the copper itself is an insulated thin strand. This
                // leaves a readable gap between densely packed neighbouring runs.
                int argb = v.color();
                addCube(buf, v.x() * PX + WIRE_INSET, v.y() * PX + WIRE_INSET,
                        v.z() * PX + WIRE_INSET, WIRE,
                        (argb >> 16) & 0xFF, (argb >> 8) & 0xFF, argb & 0xFF);
            } else if (v.isIron()) {
                int argb = v.color();
                addCube(buf, v.x() * PX, v.y() * PX, v.z() * PX, PX,
                        (argb >> 16) & 0xFF, (argb >> 8) & 0xFF, argb & 0xFF);
            } else {
                addSocket(buf, v);
            }
        }

        // A lit lamp draws a glowing bulb whose brightness tracks its emitted light level.
        if (te instanceof com.electrifiedded.archaiclib.haev.example.ree.TileReeLamp lamp && lamp.lightLevel() > 0) {
            int lvl = lamp.lightLevel();
            int glow = 90 + (int) (lvl / 15.0 * 165); // 90..255 warm-white
            double s = PX * 4, o = 0.5 - s / 2;
            addCube(buf, o, o, o, s, glow, (int) (glow * 0.85), 60);
        }

        tess.draw();

        GlStateManager.enableLighting();
        GlStateManager.enableTexture2D();
        GlStateManager.popMatrix();
    }

    /**
     * A polarized terminal: a rail-coloured pad raised {@link #SOCKET_RAISE} proud of the pixel cell,
     * with a white {@code +} (both bars) or {@code −} (one bar) floated just off every face so it is
     * legible from any viewing angle.
     */
    private static void addSocket(BufferBuilder buf, WireVoxel v) {
        int argb = v.color();
        int r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, b = argb & 0xFF;

        double x0 = v.x() * PX - SOCKET_RAISE, y0 = v.y() * PX - SOCKET_RAISE, z0 = v.z() * PX - SOCKET_RAISE;
        double size = PX + 2 * SOCKET_RAISE;
        addCube(buf, x0, y0, z0, size, r, g, b);

        boolean plus = v.kind() == WireVoxel.Kind.POSITIVE;
        addFaceMarker(buf, x0, y0, z0, size, plus);
    }

    /** White marker bars floated just outside each of the socket cube's 6 faces. */
    private static void addFaceMarker(BufferBuilder buf, double x0, double y0, double z0,
                                      double s, boolean plus) {
        double c0 = 0.5 - BAR, c1 = 0.5 + BAR; // centred bar band, as a fraction of the face
        double x1 = x0 + s, y1 = y0 + s, z1 = z0 + s;
        double e = MARKER_EPS;
        int w = 245; // near-white marker

        // For each face, draw a horizontal bar (always) and a vertical bar (only for '+').
        // -Y / +Y faces (bars laid out in x/z)
        quad(buf, x0, y0 - e, z0 + s * c0, x1, y0 - e, z0 + s * c1, w); // horizontal
        quad(buf, x0, y1 + e, z0 + s * c0, x1, y1 + e, z0 + s * c1, w);
        if (plus) {
            quad(buf, x0 + s * c0, y0 - e, z0, x0 + s * c1, y0 - e, z1, w); // vertical
            quad(buf, x0 + s * c0, y1 + e, z0, x0 + s * c1, y1 + e, z1, w);
        }
        // -Z / +Z faces (bars in x/y)
        quadZ(buf, x0, y0 + s * c0, z0 - e, x1, y0 + s * c1, z0 - e, w);
        quadZ(buf, x0, y0 + s * c0, z1 + e, x1, y0 + s * c1, z1 + e, w);
        if (plus) {
            quadZ(buf, x0 + s * c0, y0, z0 - e, x0 + s * c1, y1, z0 - e, w);
            quadZ(buf, x0 + s * c0, y0, z1 + e, x0 + s * c1, y1, z1 + e, w);
        }
        // -X / +X faces (bars in z/y)
        quadX(buf, x0 - e, y0 + s * c0, z0, x0 - e, y0 + s * c1, z1, w);
        quadX(buf, x1 + e, y0 + s * c0, z0, x1 + e, y0 + s * c1, z1, w);
        if (plus) {
            quadX(buf, x0 - e, y0, z0 + s * c0, x0 - e, y1, z0 + s * c1, w);
            quadX(buf, x1 + e, y0, z0 + s * c0, x1 + e, y1, z0 + s * c1, w);
        }
    }

    // Axis-aligned marker quads. Each spans a rectangle in the plane of a face; grey level `w`.
    /** A quad in a Y-constant plane (spans x and z). */
    private static void quad(BufferBuilder buf, double ax, double ay, double az,
                             double bx, double by, double bz, int w) {
        buf.pos(ax, ay, az).color(w, w, w, 255).endVertex();
        buf.pos(bx, ay, az).color(w, w, w, 255).endVertex();
        buf.pos(bx, by, bz).color(w, w, w, 255).endVertex();
        buf.pos(ax, by, bz).color(w, w, w, 255).endVertex();
    }

    /** A quad in a Z-constant plane (spans x and y). */
    private static void quadZ(BufferBuilder buf, double ax, double ay, double az,
                              double bx, double by, double bz, int w) {
        buf.pos(ax, ay, az).color(w, w, w, 255).endVertex();
        buf.pos(bx, ay, az).color(w, w, w, 255).endVertex();
        buf.pos(bx, by, bz).color(w, w, w, 255).endVertex();
        buf.pos(ax, by, bz).color(w, w, w, 255).endVertex();
    }

    /** A quad in an X-constant plane (spans z and y). */
    private static void quadX(BufferBuilder buf, double ax, double ay, double az,
                              double bx, double by, double bz, int w) {
        buf.pos(ax, ay, az).color(w, w, w, 255).endVertex();
        buf.pos(ax, ay, bz).color(w, w, w, 255).endVertex();
        buf.pos(bx, by, bz).color(w, w, w, 255).endVertex();
        buf.pos(bx, by, az).color(w, w, w, 255).endVertex();
    }

    /** Append the 6 faces of an axis-aligned cube of edge {@code s} at (x,y,z) in the given color. */
    private static void addCube(BufferBuilder buf, double x, double y, double z, double s,
                                int r, int g, int b) {
        double x1 = x + s, y1 = y + s, z1 = z + s;
        int a = 255;
        // -Y
        buf.pos(x, y, z).color(r, g, b, a).endVertex();
        buf.pos(x1, y, z).color(r, g, b, a).endVertex();
        buf.pos(x1, y, z1).color(r, g, b, a).endVertex();
        buf.pos(x, y, z1).color(r, g, b, a).endVertex();
        // +Y
        buf.pos(x, y1, z1).color(r, g, b, a).endVertex();
        buf.pos(x1, y1, z1).color(r, g, b, a).endVertex();
        buf.pos(x1, y1, z).color(r, g, b, a).endVertex();
        buf.pos(x, y1, z).color(r, g, b, a).endVertex();
        // -Z
        buf.pos(x, y, z).color(r, g, b, a).endVertex();
        buf.pos(x, y1, z).color(r, g, b, a).endVertex();
        buf.pos(x1, y1, z).color(r, g, b, a).endVertex();
        buf.pos(x1, y, z).color(r, g, b, a).endVertex();
        // +Z
        buf.pos(x, y, z1).color(r, g, b, a).endVertex();
        buf.pos(x1, y, z1).color(r, g, b, a).endVertex();
        buf.pos(x1, y1, z1).color(r, g, b, a).endVertex();
        buf.pos(x, y1, z1).color(r, g, b, a).endVertex();
        // -X
        buf.pos(x, y, z).color(r, g, b, a).endVertex();
        buf.pos(x, y, z1).color(r, g, b, a).endVertex();
        buf.pos(x, y1, z1).color(r, g, b, a).endVertex();
        buf.pos(x, y1, z).color(r, g, b, a).endVertex();
        // +X
        buf.pos(x1, y, z).color(r, g, b, a).endVertex();
        buf.pos(x1, y1, z).color(r, g, b, a).endVertex();
        buf.pos(x1, y1, z1).color(r, g, b, a).endVertex();
        buf.pos(x1, y, z1).color(r, g, b, a).endVertex();
    }
}
