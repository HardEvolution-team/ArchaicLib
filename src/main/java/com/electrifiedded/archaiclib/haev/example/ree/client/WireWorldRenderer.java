package com.electrifiedded.archaiclib.haev.example.ree.client;

import com.electrifiedded.archaiclib.haev.api.ree.network.CircuitAssembler;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireStore;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireVoxel;
import it.unimi.dsi.fastutil.longs.LongIterator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.lwjgl.opengl.GL11;

/**
 * Draws the free-wire store into the world (cached per block, see {@link #onRenderWorldLast}) — the render half of "wire is not a block".
 *
 * <p>Three visual rules make laid wire read as physical strands instead of floating beads:
 * <ul>
 *   <li><b>Bridges.</b> Every exposed contact face grows a thin connector bar through the shared
 *       cell face, closing the air gap between neighbouring strand voxels. Contacts ARE the
 *       connectivity model ({@code CircuitAssembler} adjacency needs reciprocal masks), so the
 *       geometry shows exactly what conducts — including staircase detours around obstacles.</li>
 *   <li><b>Flush winding straps.</b> A copper voxel hugging an iron core voxel extends flush to the
 *       shared face, so a hand-wound coil reads as a strap pressed onto the rod rather than hovering
 *       one gap away.</li>
 *   <li><b>Open ends stay visible</b>: contact faces with no neighbour behind them get no bridge —
 *       you can see where a strand was cut or burned off.</li>
 * </ul>
 */
@SideOnly(Side.CLIENT)
public final class WireWorldRenderer {

    private static final double PX = 1.0 / 16.0;
    /** A copper strand is deliberately thinner than its logical voxel cell. The logical 16³ grid
     * controls connectivity; the air gap makes tightly packed neighbouring traces readable. */
    private static final double WIRE = PX * 0.52;
    private static final double WIRE_INSET = (PX - WIRE) * 0.5;

    /** Cached geometry of one block's wire: a display list and the edit signature it was built at. */
    private static final class Cached {
        int list = -1;
        long signature;
        boolean hasIron;
        long builtTick;
    }

    private final it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<Cached> cache =
            new it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<>();
    private Object cacheWorld;
    private int frame;

    /**
     * Each block's wire is tessellated once into a display list and re-drawn from it; a block is
     * rebuilt only when it or a face neighbour is edited (bridges and coil straps look across the
     * block face), when part pins change, or — for iron cores, whose glow follows their temperature —
     * every half second. Blocks outside the view frustum or the render distance are skipped.
     */
    @SubscribeEvent
    public void onRenderWorldLast(RenderWorldLastEvent event) {
        WireStore store = ClientWireStore.STORE;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.world != cacheWorld) {
            releaseAll();
            cacheWorld = mc.world;
        }
        if (store.isEmpty()) {
            if (!cache.isEmpty()) releaseAll();
            return;
        }
        net.minecraft.entity.Entity view = mc.getRenderViewEntity();
        if (view == null || mc.world == null) return;

        float t = event.getPartialTicks();
        double px = view.lastTickPosX + (view.posX - view.lastTickPosX) * t;
        double py = view.lastTickPosY + (view.posY - view.lastTickPosY) * t;
        double pz = view.lastTickPosZ + (view.posZ - view.lastTickPosZ) * t;
        net.minecraft.client.renderer.culling.Frustum frustum = new net.minecraft.client.renderer.culling.Frustum();
        frustum.setPosition(px, py, pz);
        double maxD = (mc.gameSettings.renderDistanceChunks + 1) * 16.0;
        long tick = mc.world.getTotalWorldTime();

        GlStateManager.disableTexture2D();
        GlStateManager.disableLighting();

        LongIterator it = store.positions().iterator();
        while (it.hasNext()) {
            long key = it.nextLong();
            BlockPos bp = BlockPos.fromLong(key);
            double dx = bp.getX() + 0.5 - px, dy = bp.getY() + 0.5 - py, dz = bp.getZ() + 0.5 - pz;
            if (dx * dx + dy * dy + dz * dz > maxD * maxD) continue;
            if (!frustum.isBoundingBoxInFrustum(new net.minecraft.util.math.AxisAlignedBB(bp))) continue;
            Cached c = cache.get(key);
            long sig = signature(key, bp);
            if (c == null) {
                c = new Cached();
                cache.put(key, c);
            }
            if (c.list < 0 || c.signature != sig || (c.hasIron && tick - c.builtTick >= 10)) {
                if (c.list < 0) c.list = net.minecraft.client.renderer.GLAllocation.generateDisplayLists(1);
                c.signature = sig;
                c.builtTick = tick;
                c.hasIron = build(store, key, bp, mc, c.list);
            }
            GlStateManager.pushMatrix();
            GlStateManager.translate(bp.getX() - px, bp.getY() - py, bp.getZ() - pz);
            GlStateManager.callList(c.list);
            GlStateManager.popMatrix();
        }

        GlStateManager.enableLighting();
        GlStateManager.enableTexture2D();

        // Drop cached blocks whose wire is gone.
        if (++frame % 120 == 0) {
            var ci = cache.long2ObjectEntrySet().iterator();
            while (ci.hasNext()) {
                var e = ci.next();
                if (!store.hasAny(e.getLongKey())) {
                    if (e.getValue().list >= 0) net.minecraft.client.renderer.GLAllocation.deleteDisplayLists(e.getValue().list);
                    ci.remove();
                }
            }
        }
    }

    private void releaseAll() {
        for (Cached c : cache.values()) {
            if (c.list >= 0) net.minecraft.client.renderer.GLAllocation.deleteDisplayLists(c.list);
        }
        cache.clear();
    }

    /** Edit signature of a block and its six face neighbours (+ the part-pin set). */
    private static long signature(long key, BlockPos bp) {
        long h = ClientWireStore.version(key) * 0x9E3779B97F4A7C15L + com.electrifiedded.archaiclib.haev.example.ree.part.client.ClientPartStore.pinEpoch;
        for (EnumFacing f : EnumFacing.VALUES) {
            h = h * 31 + ClientWireStore.version(bp.offset(f).toLong());
        }
        return h;
    }

    /** Tessellate one block's wire into display list {@code list}; returns whether it holds iron. */
    private static boolean build(WireStore store, long key, BlockPos bp, Minecraft mc, int list) {
        Tessellator tess = Tessellator.getInstance();
        BufferBuilder buf = tess.getBuffer();
        boolean iron = false;
        GlStateManager.glNewList(list, GL11.GL_COMPILE);
        buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
        buf.setTranslation(-bp.getX(), -bp.getY(), -bp.getZ());
        for (WireVoxel v : store.at(key)) {
            iron |= v.isIron();
            emitVoxel(buf, store, key, bp, v, mc);
        }
        buf.setTranslation(0, 0, 0);
        tess.draw();
        GlStateManager.glEndList();
        return iron;
    }

    private static void emitVoxel(BufferBuilder buf, WireStore store, long key, BlockPos bp, WireVoxel v, Minecraft mc) {
                int argb = v.color();
                // Part pins are plain conductor voxels electrically; draw them as tinned leads.
                if (!v.isIron() && com.electrifiedded.archaiclib.haev.example.ree.part.client.ClientPartStore.isPin(
                        CircuitAssembler.cellKey(key, v.x(), v.y(), v.z()))) {
                    argb = 0xFFB9BDC2;
                }
                int r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, b = argb & 0xFF;
                if (v.isIron()) {
                    // Red-hot tint from the server-pushed core temperature: gray → dark red →
                    // orange → near-white as the core climbs toward its melting point.
                    double tempC = ClientCoreHeat.temperatureAt(
                            CircuitAssembler.cellKey(key, v.x(), v.y(), v.z()),
                            mc.world == null ? 0 : mc.world.getTotalWorldTime());
                    if (tempC > 150) {
                        double k = Math.min(1.0, (tempC - 150) / (1538.0 - 150));
                        int[] hot = heatColor(k);
                        r = hot[0]; g = hot[1]; b = hot[2];
                    }
                    addBox(buf, bp.getX() + v.x() * PX, bp.getY() + v.y() * PX,
                            bp.getZ() + v.z() * PX, PX, PX, PX, r, g, b);
                    return;
                }
                double bx = bp.getX() + v.x() * PX;
                double by = bp.getY() + v.y() * PX;
                double bz = bp.getZ() + v.z() * PX;

                // Winding strap mode: a copper voxel TOUCHING the core (any of the 26 surrounding
                // cells) draws full-size, welded to it — no visible air gap anywhere on the coil.
                boolean touchingIron = false;
                for (int dx = -1; dx <= 1 && !touchingIron; dx++)
                    for (int dy = -1; dy <= 1 && !touchingIron; dy++)
                        for (int dz = -1; dz <= 1 && !touchingIron; dz++) {
                            if ((dx | dy | dz) == 0) continue;
                            WireVoxel n = voxelAtGlobal(store,
                                    bp.getX() * 16 + v.x() + dx,
                                    bp.getY() * 16 + v.y() + dy,
                                    bp.getZ() * 16 + v.z() + dz);
                            if (n != null && n.isIron()) touchingIron = true;
                        }

                // Per-face geometry: default inset everywhere, flush toward iron neighbours.
                double in = touchingIron ? 0.0 : WIRE_INSET;
                double minX = bx + in, maxX = bx + PX - in;
                double minY = by + in, maxY = by + PX - in;
                double minZ = bz + in, maxZ = bz + PX - in;
                for (EnumFacing face : EnumFacing.VALUES) {
                    int[] n = neighbourCell(bp, v, face);
                    WireVoxel other = voxelAtGlobal(store, n[0], n[1], n[2]);
                    boolean ironBehind = other != null && other.isIron();
                    switch (face) {
                        case WEST -> { if (ironBehind) minX = bx; }
                        case EAST -> { if (ironBehind) maxX = bx + PX; }
                        case DOWN -> { if (ironBehind) minY = by; }
                        case UP -> { if (ironBehind) maxY = by + PX; }
                        case NORTH -> { if (ironBehind) minZ = bz; }
                        case SOUTH -> { if (ironBehind) maxZ = bz + PX; }
                    }
                    // Bridge only across REAL conductive joins: this voxel must expose the face AND
                    // the neighbour must be a conductor exposing the OPPOSITE face. Visual edges ==
                    // electrical edges — one-sided contacts (open ends) stay visibly open, and
                    // legacy all-face voxels can't draw phantom bridges into insulated strands.
                    if (!v.connects(face)) continue;
                    if (other == null || other.isIron()) continue;
                    if (!other.connects(face.getOpposite())) continue;
                    addBridge(buf, bx, by, bz, face, r, g, b);
                }
                addBox(buf, minX, minY, minZ,
                        maxX - minX, maxY - minY, maxZ - minZ, r, g, b);
    }

    /** Black-body-ish ramp: dull dark red → orange → bright yellow-white as {@code k} goes 0→1. */
    private static int[] heatColor(double k) {
        int r = (int) (60 + 195 * Math.min(1, k * 2.2));
        int g = (int) (10 + 150 * Math.max(0, k - 0.25) / 0.75);
        int b = (int) (10 + 120 * Math.max(0, k - 0.75) / 0.25);
        return new int[]{Math.min(255, r), Math.min(255, g), Math.min(255, b)};
    }

    /**
     * Connector bar through the shared face between this cell and its conducting neighbour. Spans
     * EXACTLY the air gap between the two beads (plus a hair of overlap into each) — never pokes
     * out the far side of the joint. The face coordinate is PER-FACE: the west bridge sits on the
     * cell's west edge, the east bridge on its east edge (getting this wrong drew every joint one
     * pixel forward — the "spiral" render bug).
     */
    private static void addBridge(BufferBuilder buf, double bx, double by, double bz,
                                  EnumFacing face, int r, int g, int b) {
        double w = WIRE * 0.96;
        double half = w / 2;
        double span = WIRE_INSET + PX * 0.01; // air gap + a hair of overlap into each bead
        // Per-face shared-boundary coordinate along the bridge axis.
        double fx, fy, fz;
        switch (face) {
            case EAST -> { fx = bx + PX; fy = by + PX / 2; fz = bz + PX / 2; }
            case WEST -> { fx = bx;      fy = by + PX / 2; fz = bz + PX / 2; }
            case UP ->   { fx = bx + PX / 2; fy = by + PX; fz = bz + PX / 2; }
            case DOWN -> { fx = bx + PX / 2; fy = by;      fz = bz + PX / 2; }
            case SOUTH ->{ fx = bx + PX / 2; fy = by + PX / 2; fz = bz + PX; }
            default ->   { fx = bx + PX / 2; fy = by + PX / 2; fz = bz; }
        }
        double x0 = fx - (face.getAxis() == EnumFacing.Axis.X ? span : half);
        double y0 = fy - (face.getAxis() == EnumFacing.Axis.Y ? span : half);
        double z0 = fz - (face.getAxis() == EnumFacing.Axis.Z ? span : half);
        double sx = face.getAxis() == EnumFacing.Axis.X ? span * 2 : w;
        double sy = face.getAxis() == EnumFacing.Axis.Y ? span * 2 : w;
        double sz = face.getAxis() == EnumFacing.Axis.Z ? span * 2 : w;
        addBox(buf, x0, y0, z0, sx, sy, sz, r, g, b);
    }

    /** Global pixel cell across {@code face} from a voxel (handles block-boundary wrapping). */
    private static int[] neighbourCell(BlockPos bp, WireVoxel v, EnumFacing face) {
        int gx = bp.getX() * 16 + v.x() + face.getXOffset();
        int gy = bp.getY() * 16 + v.y() + face.getYOffset();
        int gz = bp.getZ() * 16 + v.z() + face.getZOffset();
        return new int[]{gx, gy, gz};
    }

    private static WireVoxel voxelAtGlobal(WireStore store, int gx, int gy, int gz) {
        long bp = new BlockPos(Math.floorDiv(gx, 16), Math.floorDiv(gy, 16), Math.floorDiv(gz, 16)).toLong();
        return store.voxelAt(bp, Math.floorMod(gx, 16), Math.floorMod(gy, 16), Math.floorMod(gz, 16));
    }

    /** Append the 6 faces of an axis-aligned box (origin + extents) in the given color. */
    private static void addBox(BufferBuilder buf, double x, double y, double z,
                               double sx, double sy, double sz, int r, int g, int b) {
        double x1 = x + sx, y1 = y + sy, z1 = z + sz;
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
