package com.electrifiedded.archaiclib.haev.example.ree;

import com.electrifiedded.archaiclib.haev.Tags;
import com.electrifiedded.archaiclib.haev.api.ree.network.CircuitAssembler;
import com.electrifiedded.archaiclib.haev.api.ree.network.ReeNetworkManager;
import com.electrifiedded.archaiclib.haev.api.ree.wire.ReeWireManager;
import com.electrifiedded.archaiclib.haev.api.ree.wire.WireSpan;
import net.minecraft.client.util.ITooltipFlag;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ActionResult;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.util.text.translation.I18n;
import net.minecraft.world.World;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;

/**
 * One meter for everything: hold it and look. On a wire it shows voltage, current, power and
 * frequency; anywhere else the magnetic field at that spot. Right-click puts the black probe on the
 * wire (voltage is then between the two), sneaking takes it back to earth.
 */
public class ItemReeMeter extends Item {
    private static final double REACH = 6;
    private static final long NO_WIRE = Long.MIN_VALUE + 1;

    public ItemReeMeter() {
        setRegistryName(Tags.MOD_ID, "ree_meter");
        setTranslationKey(Tags.MOD_ID + ".ree_meter");
        setMaxStackSize(1);
    }

    private record Target(long key, int span, Vec3d at) {}

    /** The conductor in the line of sight: a wire pixel, a machine socket or a free wire. */
    @Nullable
    private static Target aim(World world, EntityPlayer player) {
        Vec3d eye = player.getPositionEyes(1), look = player.getLook(1);
        Target best = null;
        double depth = REACH;
        RayTraceResult wall = world.rayTraceBlocks(eye, eye.add(look.scale(REACH)), false, true, false);
        if (wall != null) depth = wall.hitVec.distanceTo(eye) + 0.15;
        WireTargeting.Hit hit = WireTargeting.pick(world, player, REACH);
        if (hit != null && hit.hitVec().distanceTo(eye) < depth) {
            depth = hit.hitVec().distanceTo(eye);
            // Iron is no conductor of the network: there the field at its surface is wanted.
            best = new Target(hit.voxel().isIron() ? NO_WIRE : CircuitAssembler.cellKey(hit.pos().toLong(), hit.x(), hit.y(), hit.z()), -1, hit.hitVec());
        }
        double near = 0.05;
        for (WireSpan s : ReeWireManager.INSTANCE.spans(world).all()) {
            double[] a = s.pointAt(0);
            if (eye.squareDistanceTo(a[0], a[1], a[2]) > (REACH + s.lengthM()) * (REACH + s.lengthM())) continue;
            int n = Math.max(2, Math.min(200, (int) (s.lengthM() * 24)));
            for (int i = 0; i <= n; i++) {
                double[] p = s.pointAt(i / (double) n);
                Vec3d q = new Vec3d(p[0], p[1], p[2]);
                double t = q.subtract(eye).dotProduct(look);
                if (t < 0 || t > depth) continue;
                double off = q.distanceTo(eye.add(look.scale(t)));
                if (off >= near) continue;
                near = off;
                best = new Target(i * 2 <= n ? s.keyA() : s.keyB(), s.id(), q);
            }
        }
        return best;
    }

    @Override
    public void onUpdate(ItemStack stack, World world, Entity holder, int slot, boolean selected) {
        if (world.isRemote || !selected || !(holder instanceof EntityPlayer player) || world.getTotalWorldTime() % 5 != 0) return;
        Target t = aim(world, player);
        if (t != null && t.key != NO_WIRE) {
            long ref = reference(stack);
            ReeNetworkManager.Reading r = ReeNetworkManager.INSTANCE.read(world, t.key, ref, t.span);
            if (r != null) {
                boolean ac = Math.abs(r.voltsMean()) < 0.5 * r.voltsRms();
                player.sendStatusMessage(new TextComponentTranslation(
                        ref == CircuitAssembler.EARTH ? "archaiclib.ree_meter.earth" : r.joined() ? "archaiclib.ree_meter.probe" : "archaiclib.ree_meter.apart",
                        si(r.voltsRms(), "V") + (ac ? "~" : "="), si(r.voltsPeak(), "V"), si(r.ampsRms(), "A"), si(r.ampsPeak(), "A"),
                        si(r.frequencyHz(), "Hz"), si(r.sourceWatts(), "W")), true);
                return;
            }
        }
        Vec3d at = t != null ? t.at : point(world, player);
        double[] b = ReeNetworkManager.INSTANCE.fieldAt(world, at.x, at.y, at.z);
        player.sendStatusMessage(new TextComponentTranslation("archaiclib.ree_meter.field", si(length(b), "T"), arrow(b)), true);
    }

    @Override
    public ActionResult<ItemStack> onItemRightClick(World world, EntityPlayer player, EnumHand hand) {
        ItemStack stack = player.getHeldItem(hand);
        if (world.isRemote) return new ActionResult<>(EnumActionResult.SUCCESS, stack);
        Target t = player.isSneaking() ? null : aim(world, player);
        if (t == null || t.key == NO_WIRE) {
            if (stack.hasTagCompound()) stack.getTagCompound().removeTag("Probe");
            player.sendStatusMessage(new TextComponentTranslation("archaiclib.ree_meter.probe_earth"), false);
            return new ActionResult<>(EnumActionResult.SUCCESS, stack);
        }
        if (!stack.hasTagCompound()) stack.setTagCompound(new NBTTagCompound());
        stack.getTagCompound().setLong("Probe", t.key);
        ReeNetworkManager.Reading r = ReeNetworkManager.INSTANCE.read(world, t.key, CircuitAssembler.EARTH, t.span);
        player.sendStatusMessage(r == null ? new TextComponentTranslation("archaiclib.ree_meter.dead")
                : new TextComponentTranslation("archaiclib.ree_meter.network", r.devices(), r.nodes(), si(r.sourceWatts(), "W"),
                String.format(Locale.ROOT, "%.2f", r.solveMillis())), false);
        return new ActionResult<>(EnumActionResult.SUCCESS, stack);
    }

    private static long reference(ItemStack s) {
        return s.hasTagCompound() && s.getTagCompound().hasKey("Probe") ? s.getTagCompound().getLong("Probe") : CircuitAssembler.EARTH;
    }

    private static Vec3d point(World world, EntityPlayer p) {
        Vec3d eye = p.getPositionEyes(1), look = p.getLook(1);
        RayTraceResult hit = world.rayTraceBlocks(eye, eye.add(look.scale(REACH)), false, true, false);
        return hit != null ? hit.hitVec.subtract(look.scale(0.03)) : eye.add(look.scale(1));
    }

    private static double length(double[] b) { return Math.sqrt(b[0] * b[0] + b[1] * b[1] + b[2] * b[2]); }

    /** Which way the field points, by its largest part. */
    private static String arrow(double[] b) {
        if (length(b) < 1e-9) return "-";
        int a = Math.abs(b[1]) >= Math.abs(b[0]) && Math.abs(b[1]) >= Math.abs(b[2]) ? 1 : Math.abs(b[0]) >= Math.abs(b[2]) ? 0 : 2;
        return (b[a] > 0 ? "+" : "-") + "xyz".charAt(a);
    }

    /** Three digits and a prefix: 12.3 mA, 4.56 kV. */
    static String si(double v, String unit) {
        double a = Math.abs(v);
        if (a < 1e-9) return "0 " + unit;
        String[] p = {"n", "µ", "m", "", "k", "M", "G"};
        int e = Math.max(-3, Math.min(3, (int) Math.floor(Math.log10(a) / 3 + 1e-9)));
        double x = v / Math.pow(1000, e);
        return String.format(Locale.ROOT, Math.abs(x) >= 100 ? "%.0f %s%s" : Math.abs(x) >= 10 ? "%.1f %s%s" : "%.2f %s%s", x, p[e + 3], unit);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void addInformation(ItemStack stack, @Nullable World world, List<String> tooltip, ITooltipFlag flag) {
        tooltip.add(I18n.translateToLocal("archaiclib.ree_meter.tip"));
        tooltip.add(I18n.translateToLocal("archaiclib.ree_meter.tip2"));
    }
}
