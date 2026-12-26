package com.electrifiedded.archaiclib.modern.block;

import net.minecraft.block.BlockPane;
import net.minecraft.util.BlockRenderLayer;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/** 1.20 IronBarsBlock / pane (north/east/south/west as in 1.12). */
public class ModernPane extends BlockPane {
    private final BlockRenderLayer layer;
    public ModernPane(ModernSpec s, boolean drops) {
        super(s.material, drops);
        layer = s.layer == BlockRenderLayer.SOLID ? BlockRenderLayer.CUTOUT_MIPPED : s.layer;
        setSoundType(s.sound); setHardness(s.hardness); setResistance(s.resistance * 5f / 3f);
        if (s.light > 0) setLightLevel(s.light / 15f);
        s.applyPublic(this);
    }
    @SideOnly(Side.CLIENT) @Override public BlockRenderLayer getRenderLayer() { return layer; }

    private boolean looksAround;
    /** the model gets a {@link PlacedState} */
    public ModernPane looksAround() { looksAround = true; return this; }
    @Override public net.minecraft.block.state.IBlockState getExtendedState(net.minecraft.block.state.IBlockState s, net.minecraft.world.IBlockAccess w, net.minecraft.util.math.BlockPos pos) { return looksAround ? new PlacedState(s, w, pos) : s; }

    // ---- procedures (ModernBehavior) ----
    protected final ModernBehavior behavior = new ModernBehavior();
    /** wire MCreator procedures: {@code block.behavior().onTick(...).onUse(...)} */
    public ModernBehavior behavior() { return behavior; }
    @Override public void onBlockAdded(net.minecraft.world.World w, net.minecraft.util.math.BlockPos pos, net.minecraft.block.state.IBlockState s) { super.onBlockAdded(w, pos, s); behavior.added(this, w, pos, s); }
    @Override public void updateTick(net.minecraft.world.World w, net.minecraft.util.math.BlockPos pos, net.minecraft.block.state.IBlockState s, java.util.Random r) { super.updateTick(w, pos, s, r); if (w.getBlockState(pos) == s) behavior.tick(this, w, pos, s, r); }
    @Override public void onEntityCollision(net.minecraft.world.World w, net.minecraft.util.math.BlockPos pos, net.minecraft.block.state.IBlockState s, net.minecraft.entity.Entity e) { super.onEntityCollision(w, pos, s, e); if (behavior.collide != null) behavior.collide.run(w, pos, s, e); }
    @Override public void neighborChanged(net.minecraft.block.state.IBlockState s, net.minecraft.world.World w, net.minecraft.util.math.BlockPos pos, net.minecraft.block.Block b, net.minecraft.util.math.BlockPos from) { super.neighborChanged(s, w, pos, b, from); if (behavior.neighbor != null && !w.isRemote && w.getBlockState(pos).getBlock() == this) behavior.neighbor.run(w, pos, w.getBlockState(pos)); }
    @Override public boolean onBlockActivated(net.minecraft.world.World w, net.minecraft.util.math.BlockPos pos, net.minecraft.block.state.IBlockState s, net.minecraft.entity.player.EntityPlayer p, net.minecraft.util.EnumHand hand, net.minecraft.util.EnumFacing f, float hx, float hy, float hz) { return behavior.use != null && behavior.use.run(w, pos, s, p, hand, f); }
    @Override public boolean removedByPlayer(net.minecraft.block.state.IBlockState s, net.minecraft.world.World w, net.minecraft.util.math.BlockPos pos, net.minecraft.entity.player.EntityPlayer p, boolean harvest) { boolean r = super.removedByPlayer(s, w, pos, p, harvest); if (r && behavior.broken != null && !w.isRemote) behavior.broken.run(w, pos, s, p); return r; }
    @net.minecraftforge.fml.relauncher.SideOnly(net.minecraftforge.fml.relauncher.Side.CLIENT) @Override public void randomDisplayTick(net.minecraft.block.state.IBlockState s, net.minecraft.world.World w, net.minecraft.util.math.BlockPos pos, java.util.Random r) { super.randomDisplayTick(s, w, pos, r); if (behavior.display != null) behavior.display.run(w, pos, s, r); }
    @Override public boolean canProvidePower(net.minecraft.block.state.IBlockState s) { return behavior.power != null || super.canProvidePower(s); }
    @Override public int getWeakPower(net.minecraft.block.state.IBlockState s, net.minecraft.world.IBlockAccess w, net.minecraft.util.math.BlockPos pos, net.minecraft.util.EnumFacing side) { return behavior.power != null ? behavior.power.get(s) : super.getWeakPower(s, w, pos, side); }
}
