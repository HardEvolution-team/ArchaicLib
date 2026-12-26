package com.electrifiedded.archaiclib.haev.example.ree;

import com.electrifiedded.archaiclib.haev.Tags;
import com.electrifiedded.archaiclib.haev.api.ree.arc.AirField;
import com.electrifiedded.archaiclib.haev.api.ree.arc.ArcPhysics;
import com.electrifiedded.archaiclib.haev.api.ree.network.WireThermal;
import com.electrifiedded.archaiclib.haev.ree.AirWorldEffects;
import net.minecraft.client.util.ITooltipFlag;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ActionResult;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.util.text.translation.I18n;
import net.minecraft.world.World;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Air analyser: reads the {@link AirField} where you point (or at your head if you point at nothing
 * within 4 m) — ozone, ionisation, excess temperature, and what that does to the breakdown field of
 * that air compared with ordinary air.
 */
public class ItemAirAnalyzer extends Item {

    public ItemAirAnalyzer() {
        setRegistryName(Tags.MOD_ID, "air_analyzer");
        setTranslationKey(Tags.MOD_ID + ".air_analyzer");
        setMaxStackSize(1);
    }

    @Override
    public ActionResult<ItemStack> onItemRightClick(World world, EntityPlayer player, EnumHand hand) {
        ItemStack stack = player.getHeldItem(hand);
        if (world.isRemote) return new ActionResult<>(EnumActionResult.SUCCESS, stack);
        Vec3d eye = player.getPositionEyes(1);
        Vec3d look = player.getLook(1);
        Vec3d end = eye.add(look.scale(4));
        RayTraceResult hit = world.rayTraceBlocks(eye, end, false, true, false);
        // Sample the air just in front of what was hit (not inside the block).
        Vec3d at = hit != null && hit.hitVec != null ? hit.hitVec.subtract(look.scale(0.1)) : eye.add(look.scale(0.6));
        AirField f = AirWorldEffects.INSTANCE.field(world);
        AirField.Cell c = f.at(at.x, at.y, at.z);
        double heat = c == null ? 0 : c.heatK, ions = c == null ? 0 : c.ions, ozone = c == null ? 0 : c.ozonePpm;
        double amb = WireThermal.ambientAt(world, new BlockPos(at).toLong());
        double factor = AirField.breakdownFactor(heat, ions, amb);
        // Field needed for a 1 cm rod gap here, kV/cm.
        double kvPerCm = factor * ArcPhysics.rodGapBreakdown(0.01, ArcPhysics.ELECTRODE_RADIUS,
                ArcPhysics.pressureAt(at.y - 63), amb, 11) / 1000.0;
        TextFormatting oz = ozone >= 5 ? TextFormatting.RED : ozone >= 1 ? TextFormatting.GOLD
                : ozone >= 0.1 ? TextFormatting.YELLOW : TextFormatting.GREEN;
        player.sendStatusMessage(new TextComponentTranslation("archaiclib.air_analyzer.readout",
                oz + String.format("%.2f", ozone) + TextFormatting.RESET,
                String.format("%.1f", amb + heat),
                String.format("%.2g", ions * AirField.ION_UNIT),
                String.format("%.0f%%", factor * 100),
                String.format("%.1f", kvPerCm)), false);
        return new ActionResult<>(EnumActionResult.SUCCESS, stack);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void addInformation(ItemStack stack, @Nullable World world, List<String> tooltip, ITooltipFlag flag) {
        tooltip.add(I18n.translateToLocal("archaiclib.air_analyzer.tip"));
    }
}
