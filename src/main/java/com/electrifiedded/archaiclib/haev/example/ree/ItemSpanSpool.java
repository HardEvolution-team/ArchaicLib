package com.electrifiedded.archaiclib.haev.example.ree;

import com.electrifiedded.archaiclib.haev.Tags;
import com.electrifiedded.archaiclib.haev.api.ree.wire.ReeWireManager;
import com.electrifiedded.archaiclib.haev.api.ree.wire.SpanRouter;
import com.electrifiedded.archaiclib.haev.api.ree.wire.SpanStore;
import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireMaterial;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireSpan;
import com.electrifiedded.archaiclib.haev.example.ree.net.ReeFxNetwork.SpoolActionMessage;
import net.minecraft.client.util.ITooltipFlag;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ActionResult;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumHand;
import net.minecraft.util.NonNullList;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.util.text.translation.I18n;
import net.minecraft.world.World;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import javax.annotation.Nullable;
import java.util.List;
import java.util.function.Consumer;

/**
 * Span spool: strings wire through 3D space, point to point, at any angle. The client aims (see
 * {@code SpanAimClient}): an existing span node, a point on an existing span (it is cut there — a
 * fork), a voxel wire / device socket, a block face, or a point in mid-air at an adjustable distance
 * (sneak + mouse wheel). Every right-click strings a span from the last point to the aimed one and
 * continues from there; a ghost line previews the next span.
 *
 * <ul>
 *   <li>Sneak + right-click on a target: start a new run from there (branch from any node/span).</li>
 *   <li>Sneak + right-click on nothing: end the run; with no run, toggle sagging line / rigid rod.</li>
 *   <li>Left-click a span: remove it.</li>
 * </ul>
 *
 * <p>Meta = material index × 2 + bare: copper, aluminium, nichrome, steel, tungsten, tin; insulated
 * or bare.
 */
public class ItemSpanSpool extends Item {

    public static final double REACH = 10.0;
    public static final double MAX_SPAN_M = 32.0;

    /** Client hook (installed by the client proxy): aim and send an action. */
    public static Consumer<EntityPlayer> clientUse = p -> {};

    public ItemSpanSpool() {
        setRegistryName(Tags.MOD_ID, "span_spool");
        setTranslationKey(Tags.MOD_ID + ".span_spool");
        setHasSubtypes(true);
        setMaxStackSize(1);
    }

    public static WireMaterial material(ItemStack s) { return WireMaterial.byIndex(s.getMetadata() >> 1); }

    public static boolean bare(ItemStack s) { return (s.getMetadata() & 1) != 0; }

    public static boolean rigid(ItemStack s) {
        NBTTagCompound t = s.getSubCompound("Span");
        return t != null && t.getBoolean("rigid");
    }

    /** The run's current start: {x, y, z} or null. */
    @Nullable
    public static double[] from(ItemStack s) {
        NBTTagCompound t = s.getSubCompound("Span");
        if (t == null || !t.hasKey("fromKey")) return null;
        return new double[]{t.getDouble("fx"), t.getDouble("fy"), t.getDouble("fz")};
    }

    /** Sag of a new span of chord {@code len}: a real line sags ~2.5 %, a short jumper or a rod not at all. */
    public static double sagFor(ItemStack s, double len) {
        return rigid(s) || len <= 1.5 ? 0 : 0.025 * len;
    }

    @Override
    public void getSubItems(CreativeTabs tab, NonNullList<ItemStack> items) {
        if (!isInCreativeTab(tab)) return;
        for (int m = 0; m < WireMaterial.ALL.length * 2; m++) items.add(new ItemStack(this, 1, m));
    }

    @Override
    public String getItemStackDisplayName(ItemStack s) {
        return I18n.translateToLocalFormatted("item." + Tags.MOD_ID + ".span_spool.name",
                I18n.translateToLocal(Tags.MOD_ID + ".material." + material(s).id()),
                I18n.translateToLocal(Tags.MOD_ID + (bare(s) ? ".wire.bare" : ".wire.insulated")));
    }

    @SideOnly(Side.CLIENT)
    @Override
    public void addInformation(ItemStack s, @Nullable World w, List<String> tip, ITooltipFlag f) {
        WireMaterial m = material(s);
        tip.add(String.format("ρ = %.3g Ω·m, α = %.4f 1/K, melts %.0f °C", m.resistivityOhmM(),
                m.tempCoefficient(), m.meltingPointC()));
        tip.add(I18n.translateToLocal(Tags.MOD_ID + ".span_spool.tip"));
        tip.add(I18n.translateToLocal(Tags.MOD_ID + ".span_spool.tip2"));
        tip.add(I18n.translateToLocal(Tags.MOD_ID + (rigid(s) ? ".span_spool.rigid" : ".span_spool.sagging")));
    }

    @Override
    public boolean onEntitySwing(EntityLivingBase entity, ItemStack stack) {
        return false;
    }

    @Override
    public ActionResult<ItemStack> onItemRightClick(World world, EntityPlayer player, EnumHand hand) {
        ItemStack stack = player.getHeldItem(hand);
        if (world.isRemote && hand == EnumHand.MAIN_HAND) clientUse.accept(player);
        return new ActionResult<>(EnumActionResult.SUCCESS, stack);
    }

    // ------------------------------------------------------------------ server

    /** Apply a client-aimed spool action (server thread). */
    public static void handleAction(EntityPlayerMP player, SpoolActionMessage m) {
        ItemStack stack = player.getHeldItemMainhand();
        if (!(stack.getItem() instanceof ItemSpanSpool)) return;
        World world = player.world;
        Vec3d eye = player.getPositionEyes(1);
        if (eye.squareDistanceTo(m.x, m.y, m.z) > (REACH + 2) * (REACH + 2)) return;
        ReeWireManager mgr = ReeWireManager.INSTANCE;
        SpanStore spans = mgr.spans(world);
        NBTTagCompound tag = stack.getOrCreateSubCompound("Span");

        switch (m.action) {
            case SpoolActionMessage.REMOVE -> {
                if (m.span >= 0 && mgr.removeSpan(world, m.span)) status(player, "message." + Tags.MOD_ID + ".span_removed");
                return;
            }
            case SpoolActionMessage.FINISH -> {
                if (tag.hasKey("fromKey")) {
                    clearFrom(tag);
                    status(player, "message." + Tags.MOD_ID + ".span_cleared");
                } else {
                    tag.setBoolean("rigid", !tag.getBoolean("rigid"));
                    status(player, "message." + Tags.MOD_ID + (tag.getBoolean("rigid") ? ".span_rigid" : ".span_sagging"));
                }
                return;
            }
            default -> { }
        }

        // Resolve the aimed anchor to a node key + exact position.
        long key;
        double[] pos;
        if (m.node != Long.MIN_VALUE && spans.nodePos(m.node) != null) {
            key = m.node;
            pos = spans.nodePos(m.node);
        } else if (m.node != Long.MIN_VALUE && !WireSpan.isFree(m.node) && mgr.hasConductor(world, m.node)) {
            key = m.node;
            pos = WireSpan.centre(m.node);
        } else if (m.span >= 0 && spans.get(m.span) != null) {
            key = mgr.splitSpan(world, m.span, m.t);
            pos = spans.nodePos(key);
            if (pos == null) return;
        } else {
            key = Long.MIN_VALUE; // a new free node, allocated when a span uses it
            pos = new double[]{m.x, m.y, m.z};
        }

        if (m.action == SpoolActionMessage.BRANCH || !tag.hasKey("fromKey")) {
            if (key == Long.MIN_VALUE) key = spans.newFreeKey();
            setFrom(tag, key, pos);
            status(player, "message." + Tags.MOD_ID + ".span_start");
            return;
        }
        long from = tag.getLong("fromKey");
        double[] a = {tag.getDouble("fx"), tag.getDouble("fy"), tag.getDouble("fz")};
        if (from == key) return;
        double len = Math.sqrt(sq(a[0] - pos[0]) + sq(a[1] - pos[1]) + sq(a[2] - pos[2]));
        if (len < 0.02) return;
        if (len > MAX_SPAN_M) {
            status(player, "message." + Tags.MOD_ID + ".span_too_long");
            return;
        }
        // Lay it the way a pulled cable lies: straight, or wrapped tight around what is in the way.
        List<double[]> route = SpanRouter.route(a, pos, solid(world, a, pos));
        if (route == null) route = List.of(a, pos);
        double total = SpanRouter.length(route);
        if (total > MAX_SPAN_M) {
            status(player, "message." + Tags.MOD_ID + ".span_too_long");
            return;
        }
        if (key == Long.MIN_VALUE) key = spans.newFreeKey();
        double ohms = 0, laid = 0;
        long prev = from;
        for (int i = 1; i < route.size(); i++) {
            double[] p = route.get(i - 1), q = route.get(i);
            long next = i == route.size() - 1 ? key : spans.newFreeKey();
            double seg = Math.sqrt(sq(p[0] - q[0]) + sq(p[1] - q[1]) + sq(p[2] - q[2]));
            // A wrapped cable is taut; a free span sags only if the sag clears everything below it.
            double sag = route.size() == 2 ? sagFor(stack, seg) : 0;
            if (sag > 0 && !sagClear(world, p, q, sag)) sag = 0;
            WireSpan sp = mgr.addSpan(world, prev, p, next, q, material(stack).index(), bare(stack), sag);
            if (sp == null) {
                status(player, "message." + Tags.MOD_ID + ".span_failed");
                return;
            }
            ohms += sp.resistance(20);
            laid += sp.lengthM();
            prev = next;
        }
        setFrom(tag, key, pos);
        player.sendStatusMessage(new TextComponentTranslation("message." + Tags.MOD_ID + ".span_laid",
                String.format("%.2f", laid), String.format("%.4g", ohms)), true);
    }

    /**
     * What a wire cannot pass through: block collision shapes. The blocks holding the two ends (a
     * device socket sits inside its machine) do not count, so a wire can leave them.
     */
    public static SpanRouter.Solid solid(World world, double[] a, double[] b) {
        BlockPos ba = new BlockPos(Math.floor(a[0]), Math.floor(a[1]), Math.floor(a[2]));
        BlockPos bb = new BlockPos(Math.floor(b[0]), Math.floor(b[1]), Math.floor(b[2]));
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        return (x, y, z) -> {
            mp.setPos(Math.floor(x), Math.floor(y), Math.floor(z));
            if (mp.getY() < 0 || mp.getY() >= world.getHeight() || mp.equals(ba) || mp.equals(bb)) return false;
            if (!world.isBlockLoaded(mp)) return true;
            IBlockState st = world.getBlockState(mp);
            if (st.getMaterial() == Material.AIR) return false;
            AxisAlignedBB box = st.getCollisionBoundingBox(world, mp);
            if (box == null || box == Block.NULL_AABB) return false;
            double lx = x - mp.getX(), ly = y - mp.getY(), lz = z - mp.getZ();
            return lx >= box.minX && lx <= box.maxX && ly >= box.minY && ly <= box.maxY && lz >= box.minZ && lz <= box.maxZ;
        };
    }

    /** Whether a sagging span between p and q clears everything (the catenary dips below the chord). */
    public static boolean sagClear(World world, double[] p, double[] q, double sag) {
        SpanRouter.Solid s = solid(world, p, q);
        for (int i = 1; i < 32; i++) {
            double t = i / 32.0;
            if (s.at(p[0] + (q[0] - p[0]) * t, p[1] + (q[1] - p[1]) * t - 4 * sag * t * (1 - t),
                    p[2] + (q[2] - p[2]) * t)) return false;
        }
        return true;
    }

    private static void setFrom(NBTTagCompound tag, long key, double[] p) {
        tag.setLong("fromKey", key);
        tag.setDouble("fx", p[0]);
        tag.setDouble("fy", p[1]);
        tag.setDouble("fz", p[2]);
    }

    private static void clearFrom(NBTTagCompound tag) {
        tag.removeTag("fromKey");
        tag.removeTag("fx");
        tag.removeTag("fy");
        tag.removeTag("fz");
    }

    private static double sq(double v) { return v * v; }

    private static void status(EntityPlayer p, String key) {
        p.sendStatusMessage(new TextComponentTranslation(key), true);
    }
}
