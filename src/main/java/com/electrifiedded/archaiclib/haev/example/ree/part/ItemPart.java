package com.electrifiedded.archaiclib.haev.example.ree.part;

import com.electrifiedded.archaiclib.haev.Tags;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartDefinition;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartGeometry;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartInstance;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartParam;
import com.electrifiedded.archaiclib.haev.api.ree.part.ReePartManager;
import net.minecraft.client.util.ITooltipFlag;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.world.World;

import javax.annotation.Nullable;
import java.util.List;

/**
 * The item form of a part. Right-click any surface to mount the part flat on it at the exact pixel
 * you aimed at; it runs left→right across your view (sneak to turn it 90°). The item remembers tuned
 * values: break a 4.7 kΩ resistor and you get a 4.7 kΩ resistor back.
 */
public class ItemPart extends Item {

    private static final double PX = 1.0 / 16.0;
    private final PartDefinition def;

    public ItemPart(PartDefinition def) {
        this.def = def;
        setRegistryName(Tags.MOD_ID, "part_" + def.id());
        setTranslationKey(Tags.MOD_ID + ".part_" + def.id());
        setMaxStackSize(64);
    }

    /** For subclasses whose definition comes from the stack (JSON schematic modules). */
    protected ItemPart(String registryName) {
        this.def = null;
        setRegistryName(Tags.MOD_ID, registryName);
        setTranslationKey(Tags.MOD_ID + "." + registryName);
        setMaxStackSize(64);
    }

    public PartDefinition definition() { return def; }

    /** The part this stack places (null if unknown, e.g. a schematic that was removed). */
    public PartDefinition definition(ItemStack stack) { return def; }

    /** A stack of this part's item carrying {@code part}'s parameter values. */
    public static ItemStack stackOf(PartInstance part) {
        ItemStack stack;
        if (part.def() instanceof com.electrifiedded.archaiclib.haev.api.ree.schematic.SchematicPart sp) {
            stack = ItemSchematicPart.stackFor(sp);
            if (stack.isEmpty()) return stack;
        } else {
            ItemPart item = ReePartItems.itemFor(part.def());
            if (item == null) return ItemStack.EMPTY;
            stack = new ItemStack(item);
        }
        NBTTagCompound tag = new NBTTagCompound();
        double[] params = part.params();
        for (int i = 0; i < params.length; i++) tag.setDouble("p" + i, params[i]);
        stack.setTagInfo("PartParams", tag);
        return stack;
    }

    private double[] paramsOf(PartDefinition def, ItemStack stack) {
        List<PartParam> ps = def.params();
        double[] out = new double[ps.size()];
        NBTTagCompound tag = stack.getSubCompound("PartParams");
        for (int i = 0; i < out.length; i++) {
            out[i] = tag != null && tag.hasKey("p" + i) ? tag.getDouble("p" + i) : ps.get(i).defaultValue();
        }
        return out;
    }

    @Override
    public EnumActionResult onItemUse(EntityPlayer player, World world, BlockPos pos, EnumHand hand,
                                      EnumFacing facing, float hx, float hy, float hz) {
        if (world.isRemote) return EnumActionResult.SUCCESS;
        ItemStack stack = player.getHeldItem(hand);
        PartDefinition def = definition(stack);
        if (def == null) {
            status(player, "Unknown schematic \u2014 was its file removed? (/ree schematics list)");
            return EnumActionResult.FAIL;
        }

        // The air-side pixel touching the clicked surface, from the exact hit point (works on slabs,
        // stairs, any partial surface — not just the block grid).
        double wx = pos.getX() + hx + facing.getXOffset() * 0.01;
        double wy = pos.getY() + hy + facing.getYOffset() * 0.01;
        double wz = pos.getZ() + hz + facing.getZOffset() * 0.01;
        int gx = (int) Math.floor(wx / PX), gy = (int) Math.floor(wy / PX), gz = (int) Math.floor(wz / PX);

        EnumFacing right = PartGeometry.placementRight(facing, player.getHorizontalFacing(), player.isSneaking());
        ReePartManager.Placement r = ReePartManager.INSTANCE.place(world, def, gx, gy, gz, right, facing,
                paramsOf(def, stack));
        switch (r.result()) {
            case OK -> {
                if (!player.capabilities.isCreativeMode) stack.shrink(1);
                return EnumActionResult.SUCCESS;
            }
            case OCCUPIED -> status(player, "No room: something is in the way");
            case SOLID -> status(player, "No room: the part would sink into a block");
            default -> status(player, "Can't place here");
        }
        return EnumActionResult.FAIL;
    }

    private static void status(EntityPlayer p, String s) {
        p.sendStatusMessage(new TextComponentString(TextFormatting.GRAY + s), true);
    }

    @Override
    @net.minecraftforge.fml.relauncher.SideOnly(net.minecraftforge.fml.relauncher.Side.CLIENT)
    public void addInformation(ItemStack stack, @Nullable World world, List<String> tooltip, ITooltipFlag flag) {
        PartDefinition def = definition(stack);
        if (def == null) {
            tooltip.add(TextFormatting.RED + "Unknown schematic");
            return;
        }
        if (def instanceof com.electrifiedded.archaiclib.haev.api.ree.schematic.SchematicPart sp) {
            for (String line : sp.description()) tooltip.add(TextFormatting.GRAY + line);
            tooltip.add(TextFormatting.DARK_AQUA + "JSON schematic: " + sp.components().size() + " components, "
                    + sp.pins().size() + " pins");
        }
        double[] params = paramsOf(def, stack);
        for (int i = 0; i < params.length; i++) {
            PartParam p = def.params().get(i);
            tooltip.add(TextFormatting.GRAY + p.label() + ": " + TextFormatting.WHITE + p.format(params[i]));
        }
        tooltip.add(TextFormatting.DARK_GRAY + "Right-click a surface to mount (sneak: rotate)");
        tooltip.add(TextFormatting.DARK_GRAY + "Use on the part: settings • Punch: pick up");
    }
}
