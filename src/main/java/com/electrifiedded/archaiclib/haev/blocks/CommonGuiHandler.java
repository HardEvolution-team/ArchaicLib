package com.electrifiedded.archaiclib.haev.blocks;

import com.electrifiedded.archaiclib.haev.api.gui.IGuiHost;
import com.electrifiedded.archaiclib.haev.api.gui.ConstructedContainer;
import com.electrifiedded.archaiclib.haev.api.gui.client.ConstructedGuiScreen;
import com.electrifiedded.archaiclib.haev.example.machine.TileTestAssembler;
import com.electrifiedded.archaiclib.haev.example.machine.gui.ContainerTestAssembler;
import com.electrifiedded.archaiclib.haev.example.machine.gui.GuiTestAssembler;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.fml.common.network.IGuiHandler;

/**
 * Single GUI dispatcher for the whole framework. A tile that implements {@link IGuiHost} (the
 * item/fluid/energy hatches, the GUI debug block) gets its container+screen built automatically
 * from its declared layout; the Test Assembler controller has a bespoke synced container/screen
 * (it is not an {@code IGuiHost}). Open either with
 * {@code player.openGui(HaevModule.host(), 0, world, x, y, z)}.
 */
public class CommonGuiHandler implements IGuiHandler {

    /** The GUI container only needs a position (reach check); parts have no tile, so fake one. */
    private static TileEntity positionHolder(com.electrifiedded.archaiclib.haev.api.ree.part.PartShapeView part) {
        TileEntity te = new TileEntity() {};
        te.setPos(new BlockPos(Math.floorDiv(part.originX(), 16), Math.floorDiv(part.originY(), 16),
                Math.floorDiv(part.originZ(), 16)));
        return te;
    }

    @Override
    public Object getServerGuiElement(int ID, EntityPlayer player, World world, int x, int y, int z) {
        // Player-bound GUIs (worn/held items): x = factory index, y = argument
        if (ID == com.electrifiedded.archaiclib.haev.api.gui.PlayerGuis.GUI_ID) {
            IGuiHost host = com.electrifiedded.archaiclib.haev.api.gui.PlayerGuis.create(x, player, y);
            return host == null ? null : new ConstructedContainer(host, (BlockPos) null, player);
        }
        // Pixel part GUI — parts are world data, not tiles: x carries the part id.
        if (ID == com.electrifiedded.archaiclib.haev.example.ree.part.PartInteraction.GUI_ID) {
            var part = com.electrifiedded.archaiclib.haev.api.ree.part.ReePartManager.INSTANCE.get(world, x);
            if (part == null) return null;
            return new ConstructedContainer(
                    com.electrifiedded.archaiclib.haev.example.ree.part.PartGuiHost.server(world, part),
                    positionHolder(part), player);
        }
        BlockPos gpos = new BlockPos(x, y, z);
        // never force-load a chunk from a (possibly forged) open-GUI request
        if (!world.isBlockLoaded(gpos)) return null;
        TileEntity te = world.getTileEntity(gpos);
        if (te instanceof IGuiHost) {
            return new ConstructedContainer((IGuiHost) te, te, player);
        }
        if (te instanceof TileTestAssembler) {
            return new ContainerTestAssembler(player.inventory, (TileTestAssembler) te);
        }
        return null;
    }

    @Override
    public Object getClientGuiElement(int ID, EntityPlayer player, World world, int x, int y, int z) {
        if (ID == com.electrifiedded.archaiclib.haev.api.gui.PlayerGuis.GUI_ID) {
            IGuiHost host = com.electrifiedded.archaiclib.haev.api.gui.PlayerGuis.create(x, player, y);
            return host == null ? null : new ConstructedGuiScreen(host, (BlockPos) null, player);
        }
        if (ID == com.electrifiedded.archaiclib.haev.example.ree.part.PartInteraction.GUI_ID) {
            var part = com.electrifiedded.archaiclib.haev.example.ree.part.client.ClientPartStore.get(x);
            if (part == null) return null;
            return new ConstructedGuiScreen(
                    com.electrifiedded.archaiclib.haev.example.ree.part.PartGuiHost.client(part.def(), x, part),
                    positionHolder(part), player);
        }
        TileEntity te = world.getTileEntity(new BlockPos(x, y, z));
        if (te instanceof IGuiHost) {
            return new ConstructedGuiScreen((IGuiHost) te, te, player);
        }
        if (te instanceof TileTestAssembler) {
            return new GuiTestAssembler(player.inventory, (TileTestAssembler) te);
        }
        return null;
    }
}
