package com.electrifiedded.archaiclib.modern.machine;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.concurrent.Future;
import io.netty.util.concurrent.GenericFutureListener;
import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.inventory.EntityEquipmentSlot;
import net.minecraft.item.ItemFood;
import net.minecraft.item.ItemStack;
import net.minecraft.network.EnumPacketDirection;
import net.minecraft.network.NetHandlerPlayServer;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.Packet;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ActionResult;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.EntityJoinWorldEvent;
import net.minecraftforge.event.entity.living.LivingExperienceDropEvent;
import net.minecraftforge.event.entity.living.LivingSetAttackTargetEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.world.BlockEvent;
import net.minecraftforge.fluids.FluidActionResult;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidUtil;
import net.minecraftforge.fluids.capability.IFluidHandlerItem;
import net.minecraftforge.fml.common.eventhandler.Event;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * A machine that uses items as a player would: right click or left click on the block or the being in front of it.
 * One for each world; what a machine holds is kept in its {@link Grip}. Server only.
 */
public final class FakeHand extends FakePlayer {
    /** The state of one machine. */
    public static final class Grip {
        public ItemStack held = ItemStack.EMPTY;
        /** what came in besides the held stack */
        public final List<ItemStack> extra = new ArrayList<>();
        /** eaten or drunk just now, for the crumbs */
        public ItemStack used = ItemStack.EMPTY;
        /** the block that is being broken, 0..1 */
        public BlockPos breaking;
        public float broken;
        /** a number of its own for the cracks */
        final int id = --lastId;
        private static int lastId = -1000;
        public void add(ItemStack s) {
            if (s.isEmpty()) return;
            for (ItemStack o : extra) {
                if (!net.minecraftforge.items.ItemHandlerHelper.canItemStacksStack(o, s)) continue;
                int n = Math.min(s.getCount(), o.getMaxStackSize() - o.getCount());
                o.grow(n);
                s.shrink(n);
                if (s.isEmpty()) return;
            }
            extra.add(s);
        }
        /** no longer at it */
        public void letGo(WorldServer w) { if (breaking != null) w.sendBlockBreakProgress(id, breaking, -1); breaking = null; broken = 0; }
    }

    private static final Map<WorldServer, WeakReference<FakeHand>> ALL = new WeakHashMap<>();
    private static final GameProfile PROFILE = new GameProfile(UUID.fromString("9e2faded-cafe-4ec2-c314-dad129ae971d"), "Deployer");
    /** items that would only do harm or nothing in the hand of a machine */
    private static boolean useless(ItemStack s) { return s.getItem() == Items.ENDER_PEARL; }

    public static FakeHand of(WorldServer w) {
        WeakReference<FakeHand> r = ALL.get(w);
        FakeHand h = r == null ? null : r.get();
        if (h == null) {
            if (ALL.isEmpty()) MinecraftForge.EVENT_BUS.register(Events.class);
            ALL.put(w, new WeakReference<>(h = new FakeHand(w)));
            // lives as long as its world
            w.addEventListener(h.keeper());
        }
        return h;
    }
    private net.minecraft.world.IWorldEventListener keeper() {
        return new net.minecraft.pathfinding.PathWorldListener() { @SuppressWarnings("unused") private final FakeHand hand = FakeHand.this; };
    }

    /** items that appear while it works go to the machine */
    private Grip grip;
    private AxisAlignedBB catching;

    private FakeHand(WorldServer w) {
        super(w, PROFILE);
        NetworkManager n = new NetworkManager(EnumPacketDirection.SERVERBOUND) {
            @Override public void sendPacket(Packet<?> p) {}
            @SafeVarargs @Override public final void sendPacket(Packet<?> p, GenericFutureListener<? extends Future<? super Void>> l, GenericFutureListener<? extends Future<? super Void>>... m) {}
        };
        // other mods ask for the channel of a player
        new EmbeddedChannel(n);
        connection = new NetHandlerPlayServer(w.getMinecraftServer(), n, this);
    }
    @Override public float getEyeHeight() { return 0; }
    @Override public Vec3d getPositionVector() { return new Vec3d(posX, posY, posZ); }
    @Override public boolean canEat(boolean always) { return false; }
    /** at full strength */
    @Override public float getCooledAttackStrength(float f) { return 1; }

    // ---- taking up and laying down ----
    private void take(Grip g, Vec3d at, EnumFacing to) {
        grip = g;
        inventory.clear();
        inventory.currentItem = 0;
        setHeldItem(EnumHand.MAIN_HAND, g.held);
        setPosition(at.x, at.y, at.z);
        prevPosX = lastTickPosX = posX; prevPosY = lastTickPosY = posY; prevPosZ = lastTickPosZ = posZ;
        rotationPitch = prevRotationPitch = to == EnumFacing.UP ? -90 : to == EnumFacing.DOWN ? 90 : 0;
        rotationYaw = prevRotationYaw = rotationYawHead = to.getHorizontalAngle();
        onGround = true;
        getFoodStats().setFoodLevel(20);
        setHealth(getMaxHealth());
        extinguish();
        clearActivePotions();
    }
    private void leave() {
        if (openContainer != inventoryContainer) closeContainer();
        if (isRiding()) dismountRidingEntity();
        resetActiveHand();
        grip.held = getHeldItemMainhand();
        inventory.setInventorySlotContents(0, ItemStack.EMPTY);
        for (int i = 0; i < inventory.getSizeInventory(); i++) grip.add(inventory.removeStackFromSlot(i));
        grip = null;
        catching = null;
    }

    /**
     * @param from   where the hand starts, just outside the target
     * @param target the block it reaches
     */
    public void use(Grip g, Vec3d from, BlockPos target, EnumFacing to) { act(g, from, target, to, false); }
    public void punch(Grip g, Vec3d from, BlockPos target, EnumFacing to) { act(g, from, target, to, true); }
    private void act(Grip g, Vec3d from, BlockPos target, EnumFacing to, boolean punch) {
        if (!world.isBlockLoaded(target) || world.isOutsideBuildHeight(target)) return;
        take(g, from, to);
        ItemStack tool = g.held.copy();
        try {
            getAttributeMap().applyAttributeModifiers(tool.getAttributeModifiers(EntityEquipmentSlot.MAINHAND));
            if (!onEntity(target, punch)) {
                if (punch) hit(target, to.getOpposite()); else click(from, target, to);
            }
        } finally {
            getAttributeMap().removeAttributeModifiers(tool.getAttributeModifiers(EntityEquipmentSlot.MAINHAND));
            leave();
        }
    }

    // ---- beings ----
    private boolean onEntity(BlockPos target, boolean punch) {
        List<Entity> l = world.getEntitiesWithinAABB(Entity.class, new AxisAlignedBB(target), e -> e != null && e.isEntityAlive() && !(e instanceof EntityPlayer && ((EntityPlayer) e).isSpectator()));
        if (l.isEmpty()) return false;
        Entity e = l.get(world.rand.nextInt(l.size()));
        catching = e.getEntityBoundingBox().grow(1.5);
        if (punch) {
            // items and orbs are no targets; hitting them would throw players out
            if (!e.canBeAttackedWithItem()) return false;
            attackTargetEntityWithCurrentItem(e);
            return true;
        }
        EnumHand h = EnumHand.MAIN_HAND;
        ItemStack s = getHeldItem(h);
        EnumActionResult r = ForgeHooks.onInteractEntity(this, e, h);
        if (r != null) return r == EnumActionResult.SUCCESS;
        boolean done = e.processInitialInteract(this, h) || !s.isEmpty() && e instanceof EntityLivingBase && s.interactWithEntity(this, (EntityLivingBase) e, h);
        if (e instanceof net.minecraft.entity.IMerchant && ((net.minecraft.entity.IMerchant) e).getCustomer() == this) ((net.minecraft.entity.IMerchant) e).setCustomer(null);
        if (!done && e instanceof EntityPlayer && s.getItem() instanceof ItemFood && ((EntityPlayer) e).canEat(false)) {
            grip.used = s.copy();
            setHeldItem(h, s.onItemUseFinish(world, (EntityPlayer) e));
            done = true;
        }
        catching = null;
        return done;
    }

    // ---- left click ----
    private void hit(BlockPos p, EnumFacing side) {
        WorldServer w = getServerWorld();
        IBlockState s = w.getBlockState(p);
        if (!w.isBlockModifiable(this, p) || s.getMaterial() == Material.AIR || s.getMaterial().isLiquid()) { grip.letGo(w); return; }
        PlayerInteractEvent.LeftClickBlock e = ForgeHooks.onLeftClickBlock(this, p, side, new Vec3d(p).add(.5, .5, .5));
        if (e.isCanceled()) return;
        if (w.extinguishFire(this, p, side)) return;
        if (e.getUseBlock() != Event.Result.DENY) s.getBlock().onBlockClicked(w, p, this);
        if (getHeldItemMainhand().isEmpty()) return;
        if (!p.equals(grip.breaking)) grip.letGo(w);
        float was = grip.broken, now = was + s.getPlayerRelativeBlockHardness(this, w, p) * 16;
        w.playSound(null, p, s.getBlock().getSoundType(s, w, p, this).getHitSound(), SoundCategory.NEUTRAL, .25f, 1);
        if (now >= 1) { grip.letGo(w); harvest(w, p, s); return; }
        if (now <= 0) { grip.letGo(w); return; }
        grip.breaking = p.toImmutable();
        grip.broken = now;
        if ((int) (was * 10) != (int) (now * 10)) w.sendBlockBreakProgress(grip.id, p, (int) (now * 10));
    }
    private void harvest(WorldServer w, BlockPos p, IBlockState s) {
        ItemStack tool = getHeldItemMainhand();
        if (ForgeHooks.onBlockBreakEvent(w, interactionManager.getGameType(), this, p) < 0) return;
        if (!tool.isEmpty() && tool.getItem().onBlockStartBreak(tool, p, this)) return;
        w.playEvent(null, 2001, p, Block.getStateId(s));
        TileEntity t = w.getTileEntity(p);
        boolean can = s.getBlock().canHarvestBlock(w, p, this);
        ItemStack with = tool.copy();
        tool.onBlockDestroyed(w, s, p, this);
        if (!s.getBlock().removedByPlayer(s, w, p, this, can)) return;
        s.getBlock().onPlayerDestroy(w, p, s);
        // the contents of chests were thrown out before and stay in the world
        if (can) { catching = new AxisAlignedBB(p).grow(.5); s.getBlock().harvestBlock(w, this, p, s, t, with); }
        catching = null;
    }

    // ---- right click ----
    private void click(Vec3d from, BlockPos p, EnumFacing to) {
        WorldServer w = getServerWorld();
        EnumHand h = EnumHand.MAIN_HAND;
        ItemStack s = getHeldItem(h);
        IBlockState b = w.getBlockState(p);
        RayTraceResult r = b.getMaterial() == Material.AIR ? null : b.collisionRayTrace(w, p, from, from.add(new Vec3d(to.getDirectionVec()).scale(1 - 1 / 32d)));
        Vec3d at = r == null ? from.add(new Vec3d(to.getDirectionVec()).scale(.5)) : r.hitVec;
        EnumFacing side = r == null || r.sideHit == null ? to.getOpposite() : r.sideHit;
        float x = (float) (at.x - p.getX()), y = (float) (at.y - p.getY()), z = (float) (at.z - p.getZ());
        if (bucket(w, p, s, h, side)) return;
        if (s.getItem() == Items.FLINT_AND_STEEL) {
            // sets fire to the block it touches, or to the ground of the free space
            if (w.isAirBlock(p) && Blocks.FIRE.canPlaceBlockAt(w, p)) { s.getItem().onItemUse(this, w, p.offset(to), h, to.getOpposite(), .5f, .5f, .5f); return; }
        }
        catching = new AxisAlignedBB(p);
        EnumActionResult q = interactionManager.processRightClickBlock(this, w, s, h, p, side, x, y, z);
        catching = null;
        s = getHeldItem(h);
        if (q == EnumActionResult.SUCCESS || s.isEmpty() || useless(s)) return;
        EnumActionResult c = ForgeHooks.onItemRightClick(this, h);
        if (c != null) return;
        ActionResult<ItemStack> n = s.useItemRightClick(w, this, h);
        setHeldItem(h, n.getResult());
        // held down until it is done
        if (!isHandActive()) return;
        ItemStack a = getActiveItemStack();
        if (a.getItem() instanceof ItemFood || a.getItem() == Items.POTIONITEM) return;
        setHeldItem(h, a.onItemUseFinish(w, this));
    }
    /** a bucket would look through the free space to the next wall */
    private boolean bucket(WorldServer w, BlockPos p, ItemStack s, EnumHand h, EnumFacing side) {
        IFluidHandlerItem f = s.isEmpty() || s.getItem() == Items.POTIONITEM ? null : FluidUtil.getFluidHandler(net.minecraftforge.items.ItemHandlerHelper.copyStackWithSize(s, 1));
        if (f == null) return false;
        IBlockState b = w.getBlockState(p);
        FluidStack in = f.drain(1000, false);
        FluidActionResult r;
        if (in == null || in.amount < 1000) {
            if (!(b.getMaterial().isLiquid() || b.getBlock() instanceof net.minecraftforge.fluids.IFluidBlock)) return false;
            r = FluidUtil.tryPickUpFluid(s, this, w, p, side);
        } else {
            if (!b.getBlock().isReplaceable(w, p) || !in.getFluid().canBePlacedInWorld()) return false;
            if (b.getBlock() == in.getFluid().getBlock() && b.getBlock().getMetaFromState(b) == 0) return true;
            r = FluidUtil.tryPlaceFluid(this, w, p, s, in);
        }
        if (r.isSuccess()) {
            s.shrink(1);
            if (s.isEmpty()) setHeldItem(h, r.getResult()); else grip.add(r.getResult().copy());
        }
        return true;
    }

    public static final class Events {
        @SubscribeEvent(priority = EventPriority.LOW)
        public static void appears(EntityJoinWorldEvent e) {
            if (!(e.getEntity() instanceof EntityItem) || !(e.getWorld() instanceof WorldServer)) return;
            WeakReference<FakeHand> r = ALL.get(e.getWorld());
            FakeHand h = r == null ? null : r.get();
            if (h == null || h.grip == null || h.catching == null || !h.catching.contains(e.getEntity().getPositionVector())) return;
            h.grip.add(((EntityItem) e.getEntity()).getItem().copy());
            e.setCanceled(true);
        }
        @SubscribeEvent
        public static void experience(LivingExperienceDropEvent e) { if (e.getAttackingPlayer() instanceof FakeHand) e.setCanceled(true); }
        @SubscribeEvent
        public static void experience(BlockEvent.BreakEvent e) { if (e.getPlayer() instanceof FakeHand) e.setExpToDrop(0); }
        /** there is nobody to hit back */
        @SubscribeEvent
        public static void angry(LivingSetAttackTargetEvent e) {
            if (!(e.getTarget() instanceof FakeHand) || !(e.getEntityLiving() instanceof EntityLiving)) return;
            ((EntityLiving) e.getEntityLiving()).setAttackTarget(null);
            e.getEntityLiving().setRevengeTarget(null);
        }
    }
}
