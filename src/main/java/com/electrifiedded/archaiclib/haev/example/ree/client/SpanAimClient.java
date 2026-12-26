package com.electrifiedded.archaiclib.haev.example.ree.client;

import com.electrifiedded.archaiclib.haev.Tags;
import com.electrifiedded.archaiclib.haev.api.ree.network.CircuitAssembler;
import com.electrifiedded.archaiclib.haev.api.ree.wire.IWireHost;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireSpan;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireVoxel;
import com.electrifiedded.archaiclib.haev.example.ree.ItemSpanSpool;
import com.electrifiedded.archaiclib.haev.example.ree.net.ReeFxNetwork;
import com.electrifiedded.archaiclib.haev.example.ree.net.ReeFxNetwork.SpoolActionMessage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.World;
import net.minecraftforge.client.event.MouseEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.GL11;

/**
 * Client half of the span spool: what the player is aiming at in 3D, the mouse-wheel aim distance,
 * the ghost preview of the next span, and the actions sent to the server.
 *
 * <p>Aim priority along the view ray: an existing span node (within 6 cm) → a point on an existing
 * span (within 4 cm, it will be cut there: a fork) → a voxel wire / device socket → a block face →
 * a point in mid-air at the adjustable distance. Holding Ctrl snaps free points to the 1/16 grid.
 */
@SideOnly(Side.CLIENT)
public final class SpanAimClient {

    public enum Kind { NODE, SPLIT, CELL, FACE, AIR }

    public record Aim(Kind kind, double[] pos, long node, int span, float t) {}

    private static double distance = 2.5;
    private static long lastLeft;

    public static boolean holding(EntityPlayer p) {
        return p != null && p.getHeldItemMainhand().getItem() instanceof ItemSpanSpool;
    }

    /** Resolve what the player aims at. */
    public static Aim aim(EntityPlayer player, float pt) {
        World world = player.world;
        Vec3d eye = player.getPositionEyes(pt);
        Vec3d look = player.getLook(pt);
        double reach = ItemSpanSpool.REACH;
        RayTraceResult rt = world.rayTraceBlocks(eye, eye.add(look.scale(reach)), false, true, false);
        double blockD = rt != null && rt.typeOfHit == RayTraceResult.Type.BLOCK ? eye.distanceTo(rt.hitVec) : reach;

        // 1. span nodes
        Aim best = null;
        double bestS = Double.MAX_VALUE;
        for (WireSpan s : ClientReeFx.SPANS.all()) {
            for (int e = 0; e < 2; e++) {
                long key = e == 0 ? s.keyA() : s.keyB();
                double[] p = s.end(key);
                double px = p[0] - eye.x, py = p[1] - eye.y, pz = p[2] - eye.z;
                double along = px * look.x + py * look.y + pz * look.z;
                if (along < 0 || along > blockD + 0.1) continue;
                double qx = px - look.x * along, qy = py - look.y * along, qz = pz - look.z * along;
                if (qx * qx + qy * qy + qz * qz > 0.06 * 0.06) continue;
                if (along < bestS) { bestS = along; best = new Aim(Kind.NODE, p, key, -1, 0); }
            }
        }
        if (best != null) return best;
        // 2. a point on a span
        for (WireSpan s : ClientReeFx.SPANS.all()) {
            double[] r = s.nearestToRay(eye.x, eye.y, eye.z, look.x, look.y, look.z);
            if (r[1] > 0.04 || r[2] > blockD + 0.1 || r[2] > reach) continue;
            if (r[2] < bestS) { bestS = r[2]; best = new Aim(Kind.SPLIT, s.pointAt(r[0]), Long.MIN_VALUE, s.id(), (float) r[0]); }
        }
        if (best != null) return best;
        // 3. a conductor voxel (store wire or device socket)
        double limit = Math.min(blockD + 0.05, reach);
        for (double s = 0; s <= limit; s += 1 / 64.0) {
            double x = eye.x + look.x * s, y = eye.y + look.y * s, z = eye.z + look.z * s;
            int gx = MathHelper.floor(x * 16), gy = MathHelper.floor(y * 16), gz = MathHelper.floor(z * 16);
            BlockPos bp = new BlockPos(gx >> 4, gy >> 4, gz >> 4);
            int lx = gx & 15, ly = gy & 15, lz = gz & 15;
            if (conductorAt(world, bp, lx, ly, lz)) {
                long key = CircuitAssembler.cellKey(bp.toLong(), lx, ly, lz);
                return new Aim(Kind.CELL, WireSpan.centre(key), key, -1, 0);
            }
        }
        boolean snap = Keyboard.isKeyDown(Keyboard.KEY_LCONTROL);
        // 4. a block face (the point sits a hair outside it)
        if (rt != null && rt.typeOfHit == RayTraceResult.Type.BLOCK && blockD <= reach) {
            Vec3d n = new Vec3d(rt.sideHit.getDirectionVec());
            Vec3d p = rt.hitVec.add(n.scale(0.012));
            double[] q = {p.x, p.y, p.z};
            if (snap) q = snapped(q, n);
            return new Aim(Kind.FACE, q, Long.MIN_VALUE, -1, 0);
        }
        // 5. mid-air
        Vec3d p = eye.add(look.scale(distance));
        double[] q = {p.x, p.y, p.z};
        if (snap) q = snapped(q, null);
        return new Aim(Kind.AIR, q, Long.MIN_VALUE, -1, 0);
    }

    private static double[] snapped(double[] q, Vec3d keepAxis) {
        double[] o = new double[3];
        for (int i = 0; i < 3; i++) o[i] = (Math.floor(q[i] * 16) + 0.5) / 16.0;
        if (keepAxis != null) {
            if (keepAxis.x != 0) o[0] = q[0];
            if (keepAxis.y != 0) o[1] = q[1];
            if (keepAxis.z != 0) o[2] = q[2];
        }
        return o;
    }

    private static boolean conductorAt(World world, BlockPos bp, int x, int y, int z) {
        WireVoxel v = ClientWireStore.STORE.voxelAt(bp.toLong(), x, y, z);
        if (v != null && !v.isIron()) return true;
        TileEntity te = world.getTileEntity(bp);
        if (te instanceof IWireHost h) {
            for (WireVoxel w : h.wireVoxels()) if (!w.isIron() && w.x() == x && w.y() == y && w.z() == z) return true;
        }
        return false;
    }

    /** Right-click with the spool (client): aim and send. */
    public static void use(EntityPlayer player) {
        Aim a = aim(player, 1f);
        SpoolActionMessage m = new SpoolActionMessage();
        if (player.isSneaking()) m.action = a.kind == Kind.AIR ? SpoolActionMessage.FINISH : SpoolActionMessage.BRANCH;
        else m.action = SpoolActionMessage.PLACE;
        fill(m, a);
        ReeFxNetwork.CHANNEL.sendToServer(m);
    }

    private static void fill(SpoolActionMessage m, Aim a) {
        m.x = a.pos()[0];
        m.y = a.pos()[1];
        m.z = a.pos()[2];
        m.node = a.node();
        m.span = a.span();
        m.t = a.t();
    }

    @SubscribeEvent
    public void onMouse(MouseEvent e) {
        Minecraft mc = Minecraft.getMinecraft();
        if (e.getDwheel() == 0 || !holding(mc.player) || !mc.player.isSneaking()) return;
        distance = Math.max(0.5, Math.min(ItemSpanSpool.REACH, distance + Math.signum(e.getDwheel()) * 0.25));
        mc.player.sendStatusMessage(new TextComponentTranslation("message." + Tags.MOD_ID + ".span_distance",
                String.format("%.2f", distance)), true);
        e.setCanceled(true);
    }

    @SubscribeEvent
    public void onLeftBlock(PlayerInteractEvent.LeftClickBlock e) {
        if (e.getWorld().isRemote && holding(e.getEntityPlayer()) && tryRemove(e.getEntityPlayer())) e.setCanceled(true);
    }

    @SubscribeEvent
    public void onLeftEmpty(PlayerInteractEvent.LeftClickEmpty e) {
        if (holding(e.getEntityPlayer())) tryRemove(e.getEntityPlayer());
    }

    private static boolean tryRemove(EntityPlayer p) {
        Aim a = aim(p, 1f);
        int span = a.span();
        if (a.kind() == Kind.NODE) {
            for (WireSpan s : ClientReeFx.SPANS.at(a.node())) { span = s.id(); break; }
        }
        if (span < 0) return false;
        long now = System.currentTimeMillis();
        if (now - lastLeft < 250) return true;
        lastLeft = now;
        SpoolActionMessage m = new SpoolActionMessage();
        m.action = SpoolActionMessage.REMOVE;
        fill(m, a);
        m.span = span;
        ReeFxNetwork.CHANNEL.sendToServer(m);
        return true;
    }

    /** Ghost of the next span and the target marker (called inside the additive pass). */
    static void render(ReeFxRenderer r, Minecraft mc, float pt) {
        EntityPlayer p = mc.player;
        if (!holding(p) || mc.gameSettings.hideGUI) return;
        ItemStack stack = p.getHeldItemMainhand();
        Aim a = aim(p, pt);
        ReeShaders sh = ReeShaders.INSTANCE;
        int col = switch (a.kind()) {
            case NODE -> 0x50FF70;
            case SPLIT -> 0xFFD040;
            case CELL -> 0x50E0FF;
            case FACE -> 0xFFFFFF;
            case AIR -> 0x9FB8FF;
        };
        Tessellator tes = Tessellator.getInstance();
        BufferBuilder bb = tes.getBuffer();
        double[] from = ItemSpanSpool.from(stack);
        if (from != null) {
            // The same taut route the server will lay (wrapped around blocks), recomputed only when
            // the aim moves.
            java.util.List<double[]> route = previewRoute(p.world, from, a.pos());
            double len = com.electrifiedded.archaiclib.haev.api.ree.wire.SpanRouter.length(route);
            java.util.List<double[]> pts = new java.util.ArrayList<>();
            for (int s = 1; s < route.size(); s++) {
                double[] u = route.get(s - 1), w = route.get(s);
                double seg = Math.sqrt(sq(u[0] - w[0]) + sq(u[1] - w[1]) + sq(u[2] - w[2]));
                double sag = route.size() == 2 && previewSagOk ? ItemSpanSpool.sagFor(stack, seg) : 0;
                int n = route.size() == 2 ? 24 : Math.max(2, (int) Math.ceil(seg * 8));
                for (int i = s == 1 ? 0 : 1; i <= n; i++) {
                    double t = i / (double) n;
                    pts.add(new double[]{u[0] + (w[0] - u[0]) * t, u[1] + (w[1] - u[1]) * t - 4 * sag * t * (1 - t),
                            u[2] + (w[2] - u[2]) * t});
                }
            }
            boolean tooLong = len > ItemSpanSpool.MAX_SPAN_M;
            ReeShaders.bind(sh.arc, (float) (ClientReeFx.now() % 3600), 1.2f);
            sh.arc.set1f("sharpness", 5f);
            bb.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_LMAP_COLOR);
            r.ribbon(bb, pts.toArray(new double[0][]), tooLong ? 0.02 : 0.012,
                    tooLong ? 0xFF4040 : previewRouted ? 0x80FFC0 : 0x80C0FF, 0.5f, 7);
            tes.draw();
        }
        ReeShaders.bind(sh.glow, (float) (ClientReeFx.now() % 3600), 2.5f);
        bb.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_LMAP_COLOR);
        r.sprite(bb, a.pos()[0], a.pos()[1], a.pos()[2], a.kind() == Kind.AIR ? 0.05 : 0.04, col, 0.6f, 0, 0);
        tes.draw();
    }

    private static double[] previewFrom, previewTo;
    private static java.util.List<double[]> previewPath = java.util.List.of();
    private static boolean previewRouted, previewSagOk = true;
    private static long previewAt;

    /** Cached client-side route for the ghost (re-routed when an end moves > 1/32 block, max 10/s). */
    private static java.util.List<double[]> previewRoute(World world, double[] from, double[] to) {
        long now = System.currentTimeMillis();
        boolean moved = previewFrom == null || dist(previewFrom, from) > 1 / 32.0 || dist(previewTo, to) > 1 / 32.0;
        if (moved && now - previewAt > 100) {
            previewAt = now;
            previewFrom = from.clone();
            previewTo = to.clone();
            java.util.List<double[]> r = dist(from, to) <= ItemSpanSpool.MAX_SPAN_M
                    ? com.electrifiedded.archaiclib.haev.api.ree.wire.SpanRouter.route(from, to, ItemSpanSpool.solid(world, from, to)) : null;
            previewRouted = r != null && r.size() > 2;
            previewPath = r != null ? r : java.util.List.of(from.clone(), to.clone());
            previewSagOk = previewPath.size() != 2 || ItemSpanSpool.sagClear(world, from, to,
                    ItemSpanSpool.sagFor(Minecraft.getMinecraft().player.getHeldItemMainhand(), dist(from, to)));
        } else if (moved) {
            // Between re-routes keep the ends glued to the live aim.
            java.util.List<double[]> r = new java.util.ArrayList<>(previewPath);
            r.set(0, from.clone());
            r.set(r.size() - 1, to.clone());
            return r;
        }
        return previewPath;
    }

    private static double dist(double[] a, double[] b) { return Math.sqrt(sq(a[0] - b[0]) + sq(a[1] - b[1]) + sq(a[2] - b[2])); }

    private static double sq(double v) { return v * v; }
}
