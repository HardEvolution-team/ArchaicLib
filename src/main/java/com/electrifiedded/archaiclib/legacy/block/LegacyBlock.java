package com.electrifiedded.archaiclib.legacy.block;

import com.electrifiedded.archaiclib.v1710.api.block.IArchaicRenderBlock;
import com.electrifiedded.archaiclib.v1710.api.client.IIcon;
import com.electrifiedded.archaiclib.v1710.api.client.IIconRegister;
import net.minecraft.block.Block;
import net.minecraft.block.SoundType;
import net.minecraft.block.material.MapColor;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.NonNullList;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.Explosion;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;
import net.minecraftforge.common.EnumPlantType;
import net.minecraftforge.common.IPlantable;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * A 1.12 block with the 1.7.10 method shapes, so ported block code keeps its bodies and {@code @Override}s.
 * <p>Every 1.7 hook below is an <b>overload</b> of the 1.12 method (different parameter list), bridged from the 1.12
 * one: {@code updateTick(world, x, y, z, rand)}, {@code onBlockActivated(world, x, y, z, player, side, hx, hy, hz)},
 * {@code getItemDropped(meta, rand, fortune)}, {@code damageDropped(meta)}, {@code breakBlock(world, x, y, z, block, meta)},
 * {@code getCollisionBoundingBoxFromPool(world, x, y, z)}, {@code setBlockBoundsBasedOnState(world, x, y, z)},
 * {@code getSubBlocks(item, tab, list)} and friends. Metadata is kept raw (0..15, see {@link LegacyMetaBlock}).
 * <p>Rendering goes through {@link IArchaicRenderBlock}: 1.7 {@code registerBlockIcons}/{@code getIcon(side, meta)},
 * {@link #setBlockTextureName}, {@code blockIcon}, {@link #getRenderType()} (0 cube, 1 cross, 6 crops, -1 TESR),
 * {@link #getRenderBlockPass()}, {@link #setBlockBounds} and the colour hooks ({@code colorMultiplier},
 * {@code getRenderColor}).
 * <p>{@code ITileEntityProvider} subclasses get their tile from {@code createNewTileEntity(world, meta)} like 1.7
 * {@code BlockContainer}.
 */
public class LegacyBlock extends LegacyMetaBlock implements IArchaicRenderBlock {

    /** 1.7 {@code Block.textureName} / {@code blockIcon}. */
    protected String textureName;
    @SideOnly(Side.CLIENT)
    protected IIcon blockIcon;

    /** 1.7 {@code minX..maxZ} block bounds (set by {@link #setBlockBounds}). */
    protected double minX = 0, minY = 0, minZ = 0, maxX = 1, maxY = 1, maxZ = 1;

    /** 1.7 {@code Block.opaque} / {@code canBlockGrass} fields (ported constructors assign them). */
    protected boolean opaque = true;
    protected boolean canBlockGrass;

    private final boolean legacyTint;

    public LegacyBlock(Material material) {
        super(material);
        this.legacyTint = overrides("colorMultiplier", IBlockAccess.class, int.class, int.class, int.class)
                || overrides("getRenderColor", int.class) || overrides("getBlockColor");
        init();
    }

    public LegacyBlock(Material material, MapColor color) {
        super(material, color);
        this.legacyTint = overrides("colorMultiplier", IBlockAccess.class, int.class, int.class, int.class)
                || overrides("getRenderColor", int.class) || overrides("getBlockColor");
        init();
    }

    private void init() {
        // like 1.7 Block(Material): opacity from isOpaqueCube() at construction, canBlockGrass from the material
        boolean full = isOpaqueCube();
        this.fullBlock = full;
        this.lightOpacity = full ? 255 : 0;
        this.canBlockGrass = material.isOpaque();
    }

    private boolean overrides(String name, Class<?>... params) {
        for (Class<?> c = getClass(); c != LegacyBlock.class && c != null; c = c.getSuperclass()) {
            try {
                c.getDeclaredMethod(name, params);
                return true;
            } catch (NoSuchMethodException ignored) {
            }
        }
        return false;
    }

    // ---- 1.7 builder methods (made public like in 1.7) ----------------------------------------------------------

    public LegacyBlock setBlockTextureName(String name) {
        this.textureName = name;
        return this;
    }

    public String getTextureName() {
        return textureName == null ? "MISSING_ICON_BLOCK_" + getTranslationKey() : textureName;
    }

    /** 1.7 {@code setStepSound}. */
    public LegacyBlock setStepSound(SoundType sound) {
        super.setSoundType(sound);
        return this;
    }

    @Override
    public Block setSoundType(SoundType sound) {
        return super.setSoundType(sound);
    }

    @Override
    public Block setBlockUnbreakable() {
        return super.setBlockUnbreakable();
    }

    public LegacyBlock setBlockBounds(float x0, float y0, float z0, float x1, float y1, float z1) {
        this.minX = x0;
        this.minY = y0;
        this.minZ = z0;
        this.maxX = x1;
        this.maxY = y1;
        this.maxZ = z1;
        return this;
    }

    /** 1.7 {@code setBlockBoundsForItemRender}. */
    public void setBlockBoundsForItemRender() {
    }

    // ---- 1.7 hooks (override these in ported code) --------------------------------------------------------------

    public boolean isOpaqueCube() {
        return opaque;
    }

    public boolean renderAsNormalBlock() {
        return true;
    }

    /** 0 standard cube, 1 cross (plants), 6 crops, 8 ladder, -1 nothing (TESR). */
    public int getRenderType() {
        return 0;
    }

    public int getRenderBlockPass() {
        return 0;
    }

    public Item getItemDropped(int meta, Random rand, int fortune) {
        return Item.getItemFromBlock(this);
    }

    public int damageDropped(int meta) {
        return 0;
    }

    public ArrayList<ItemStack> getDrops(World world, int x, int y, int z, int meta, int fortune) {
        ArrayList<ItemStack> ret = new ArrayList<>();
        Random rand = world != null ? world.rand : RANDOM;
        int count = quantityDropped(meta, fortune, rand);
        for (int i = 0; i < count; i++) {
            Item item = getItemDropped(meta, rand, fortune);
            if (item != null && item != net.minecraft.init.Items.AIR) ret.add(new ItemStack(item, 1, damageDropped(meta)));
        }
        return ret;
    }

    public int quantityDropped(int meta, int fortune, Random rand) {
        return quantityDroppedWithBonus(fortune, rand);
    }

    public int getExpDrop(IBlockAccess world, int meta, int fortune) {
        return 0;
    }

    public void updateTick(World world, int x, int y, int z, Random rand) {
    }

    @SideOnly(Side.CLIENT)
    public void randomDisplayTick(World world, int x, int y, int z, Random rand) {
    }

    public void onBlockAdded(World world, int x, int y, int z) {
    }

    public void breakBlock(World world, int x, int y, int z, Block block, int meta) {
    }

    public void onNeighborBlockChange(World world, int x, int y, int z, Block neighbor) {
    }

    public boolean onBlockActivated(World world, int x, int y, int z, EntityPlayer player, int side, float hx, float hy, float hz) {
        return false;
    }

    public void onBlockPlacedBy(World world, int x, int y, int z, EntityLivingBase placer, ItemStack stack) {
    }

    public void onEntityCollidedWithBlock(World world, int x, int y, int z, Entity entity) {
    }

    public void onEntityWalking(World world, int x, int y, int z, Entity entity) {
    }

    public void onFallenUpon(World world, int x, int y, int z, Entity entity, float distance) {
        entity.fall(distance, 1.0F);
    }

    public void onBlockDestroyedByExplosion(World world, int x, int y, int z, Explosion explosion) {
    }

    public boolean onBlockEventReceived(World world, int x, int y, int z, int id, int param) {
        return false;
    }

    public boolean canPlaceBlockAt(World world, int x, int y, int z) {
        return world.getBlockState(new BlockPos(x, y, z)).getBlock().isReplaceable(world, new BlockPos(x, y, z));
    }

    /** 1.7 {@code canBlockStay}; when it returns false after a neighbour change the block drops (1.7 bush logic is up to the subclass). */
    public boolean canBlockStay(World world, int x, int y, int z) {
        return true;
    }

    public boolean canReplace(World world, int x, int y, int z, int side, ItemStack stack) {
        return canPlaceBlockOnSide(world, x, y, z, side);
    }

    public boolean canPlaceBlockOnSide(World world, int x, int y, int z, int side) {
        return canPlaceBlockAt(world, x, y, z);
    }

    /** null = no collision (1.7 plants, gas). Default: the 1.7 bounds. */
    @Nullable
    public AxisAlignedBB getCollisionBoundingBoxFromPool(World world, int x, int y, int z) {
        return new AxisAlignedBB(x + minX, y + minY, z + minZ, x + maxX, y + maxY, z + maxZ);
    }

    public void setBlockBoundsBasedOnState(IBlockAccess world, int x, int y, int z) {
    }

    public boolean canCollideCheck(int meta, boolean hitIfLiquid) {
        return true;
    }

    public int getLightValue(IBlockAccess world, int x, int y, int z) {
        return getLightValue(world.getBlockState(new BlockPos(x, y, z)));
    }

    public boolean isFireSource(World world, int x, int y, int z, EnumFacing side) {
        return false;
    }

    public boolean canCreatureSpawn(net.minecraft.entity.EnumCreatureType type, IBlockAccess world, int x, int y, int z) {
        return isSideSolid(world.getBlockState(new BlockPos(x, y, z)), world, new BlockPos(x, y, z), EnumFacing.UP);
    }

    public boolean canSustainPlant(IBlockAccess world, int x, int y, int z, EnumFacing direction, IPlantable plant) {
        BlockPos pos = new BlockPos(x, y, z);
        return super.canSustainPlant(world.getBlockState(pos), world, pos, direction, plant);
    }

    public boolean isLadder(IBlockAccess world, int x, int y, int z, EntityLivingBase entity) {
        return false;
    }

    public boolean canHarvestBlock(EntityPlayer player, int meta) {
        return player.canHarvestBlock(getStateFromMeta(meta));
    }

    public int isProvidingWeakPower(IBlockAccess world, int x, int y, int z, int side) {
        return 0;
    }

    public boolean canBeReplacedByLeaves(IBlockAccess world, int x, int y, int z) {
        return !isOpaqueCube();
    }

    public boolean isLeaves(IBlockAccess world, int x, int y, int z) {
        return false;
    }

    public boolean isWood(IBlockAccess world, int x, int y, int z) {
        return false;
    }

    public void dropBlockAsItemWithChance(World world, int x, int y, int z, int meta, float chance, int fortune) {
        if (world.isRemote) return;
        for (ItemStack s : getDrops(world, x, y, z, meta, fortune)) {
            if (world.rand.nextFloat() <= chance) spawnAsEntity(world, new BlockPos(x, y, z), s);
        }
    }

    public void dropBlockAsItem(World world, int x, int y, int z, int meta, int fortune) {
        dropBlockAsItemWithChance(world, x, y, z, meta, 1.0F, fortune);
    }

    /** 1.7 {@code dropBlockAsItem(world, x, y, z, stack)}. */
    protected void dropBlockAsItem(World world, int x, int y, int z, ItemStack stack) {
        spawnAsEntity(world, new BlockPos(x, y, z), stack);
    }

    /** 1.7 pick-block item ({@code getItem(world, x, y, z)}); the stack meta is {@link #getDamageValue}. */
    public Item getItem(World world, int x, int y, int z) {
        return Item.getItemFromBlock(this);
    }

    public int getDamageValue(World world, int x, int y, int z) {
        return damageDropped(meta(world, new BlockPos(x, y, z)));
    }

    @Override
    public ItemStack getItem(World world, BlockPos pos, IBlockState state) {
        Item item = getItem(world, pos.getX(), pos.getY(), pos.getZ());
        return item == null || item == net.minecraft.init.Items.AIR ? ItemStack.EMPTY : new ItemStack(item, 1, getDamageValue(world, pos.getX(), pos.getY(), pos.getZ()));
    }

    public void getSubBlocks(Item item, CreativeTabs tab, List<ItemStack> list) {
        list.add(new ItemStack(item, 1, 0));
    }

    // ---- 1.7 rendering ------------------------------------------------------------------------------------------

    @Override
    @SideOnly(Side.CLIENT)
    public void registerBlockIcons(IIconRegister reg) {
        this.blockIcon = reg.registerIcon(getTextureName());
    }

    @Override
    @SideOnly(Side.CLIENT)
    public IIcon getIcon(int side, int meta) {
        return blockIcon;
    }

    @SideOnly(Side.CLIENT)
    public int getBlockColor() {
        return 0xFFFFFF;
    }

    @SideOnly(Side.CLIENT)
    public int getRenderColor(int meta) {
        return getBlockColor();
    }

    @SideOnly(Side.CLIENT)
    public int colorMultiplier(IBlockAccess world, int x, int y, int z) {
        return getRenderColor(LegacyMetaBlock.meta(world, new BlockPos(x, y, z)));
    }

    @Override
    public boolean hasArchaicTint() {
        return legacyTint;
    }

    @Override
    public int colorMultiplier(IBlockAccess world, BlockPos pos) {
        return colorMultiplier(world, pos.getX(), pos.getY(), pos.getZ());
    }

    @Override
    public int getArchaicRenderType(int key) {
        int t = getRenderType();
        return t == 1 || t == 6 || t == 8 ? t : RENDER_STANDARD;
    }

    @Override
    public AxisAlignedBB getArchaicRenderBounds(int key) {
        return new AxisAlignedBB(minX, minY, minZ, maxX, maxY, maxZ);
    }

    /** 1.7 {@code shouldSideBeRendered(world, x, y, z, side)}: x,y,z is the NEIGHBOUR position (1.7 semantics). */
    @SideOnly(Side.CLIENT)
    public boolean shouldSideBeRendered(IBlockAccess world, int x, int y, int z, int side) {
        BlockPos n = new BlockPos(x, y, z);
        return !world.getBlockState(n).doesSideBlockRendering(world, n, EnumFacing.byIndex(side).getOpposite());
    }

    /**
     * 1.7 world-aware icon (connected textures, position-random variants). When a subclass overrides it, the baked
     * model honours it: {@link #getExtendedState} asks it for all 6 sides and interns the (meta, icons) combination as
     * a render key above 15, so every distinct combination is baked once.
     */
    @SideOnly(Side.CLIENT)
    public IIcon getIcon(IBlockAccess world, int x, int y, int z, int side) {
        return getIcon(side, LegacyMetaBlock.meta(world, new BlockPos(x, y, z)));
    }

    @Override
    protected boolean hasWorldRenderKey() {
        return overrides("getIcon", IBlockAccess.class, int.class, int.class, int.class, int.class);
    }

    private record WorldIcons(int meta, IIcon[] icons) {}
    private final java.util.Map<String, Integer> worldKeyIds = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.List<WorldIcons> worldKeys = new java.util.concurrent.CopyOnWriteArrayList<>();

    @Override
    public IBlockState getExtendedState(IBlockState state, IBlockAccess world, BlockPos pos) {
        if (!(state instanceof net.minecraftforge.common.property.IExtendedBlockState ext) || !hasWorldRenderKey()) return state;
        return ext.withProperty(RENDER_KEY, worldKey(world, pos, LegacyMetaBlock.meta(state)));
    }

    @SideOnly(Side.CLIENT)
    private int worldKey(IBlockAccess world, BlockPos pos, int meta) {
        IIcon[] icons = new IIcon[6];
        StringBuilder sb = new StringBuilder().append(meta);
        boolean differs = false;
        for (int side = 0; side < 6; side++) {
            IIcon ic;
            try {
                ic = getIcon(world, pos.getX(), pos.getY(), pos.getZ(), side);
            } catch (RuntimeException e) {
                ic = null;
            }
            IIcon plain = getIcon(side, meta);
            icons[side] = ic;
            if (ic != plain) differs = true;
            sb.append('|').append(ic == null ? "" : ic.getIconName());
        }
        if (!differs) return meta;
        return worldKeyIds.computeIfAbsent(sb.toString(), k -> {
            synchronized (worldKeys) {
                worldKeys.add(new WorldIcons(meta, icons));
                return 15 + worldKeys.size();
            }
        });
    }

    @Override
    public int getArchaicRenderKey(IBlockState state) {
        if (state instanceof net.minecraftforge.common.property.IExtendedBlockState ext) {
            Integer k = ext.getValue(RENDER_KEY);
            if (k != null) return k;
        }
        return LegacyMetaBlock.meta(state);
    }

    @Override
    public int getArchaicBaseKey(int key) {
        return key < 16 ? key : worldKeys.get(key - 16).meta();
    }

    @Override
    @SideOnly(Side.CLIENT)
    public IIcon getArchaicIcon(int side, int key) {
        return key < 16 ? getIcon(side, key) : worldKeys.get(key - 16).icons()[side];
    }

    // ---- 1.12 bridges -------------------------------------------------------------------------------------------

    @Override
    @SuppressWarnings("deprecation")
    public boolean isOpaqueCube(IBlockState state) {
        return isOpaqueCube();
    }

    @Override
    @SuppressWarnings("deprecation")
    public boolean isFullCube(IBlockState state) {
        return renderAsNormalBlock();
    }

    @Override
    @SuppressWarnings("deprecation")
    public net.minecraft.block.state.BlockFaceShape getBlockFaceShape(IBlockAccess world, IBlockState state, BlockPos pos, EnumFacing face) {
        return isOpaqueCube() ? net.minecraft.block.state.BlockFaceShape.SOLID : net.minecraft.block.state.BlockFaceShape.UNDEFINED;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public net.minecraft.util.BlockRenderLayer getRenderLayer() {
        if (getRenderBlockPass() == 1) return net.minecraft.util.BlockRenderLayer.TRANSLUCENT;
        return isOpaqueCube() ? net.minecraft.util.BlockRenderLayer.SOLID : net.minecraft.util.BlockRenderLayer.CUTOUT;
    }

    @Override
    @SideOnly(Side.CLIENT)
    @SuppressWarnings("deprecation")
    public boolean shouldSideBeRendered(IBlockState state, IBlockAccess world, BlockPos pos, EnumFacing side) {
        if (overrides("shouldSideBeRendered", IBlockAccess.class, int.class, int.class, int.class, int.class)) {
            BlockPos n = pos.offset(side);
            return shouldSideBeRendered(world, n.getX(), n.getY(), n.getZ(), side.getIndex());
        }
        return super.shouldSideBeRendered(state, world, pos, side);
    }

    @Override
    @SuppressWarnings("deprecation")
    public net.minecraft.util.EnumBlockRenderType getRenderType(IBlockState state) {
        return getRenderType() == -1 ? net.minecraft.util.EnumBlockRenderType.ENTITYBLOCK_ANIMATED : net.minecraft.util.EnumBlockRenderType.MODEL;
    }

    @Override
    public Item getItemDropped(IBlockState state, Random rand, int fortune) {
        return getItemDropped(meta(state), rand, fortune);
    }

    @Override
    public int damageDropped(IBlockState state) {
        return damageDropped(meta(state));
    }

    @Override
    public void getDrops(NonNullList<ItemStack> drops, IBlockAccess world, BlockPos pos, IBlockState state, int fortune) {
        drops.addAll(getDrops(world instanceof World ? (World) world : null, pos.getX(), pos.getY(), pos.getZ(), meta(state), fortune));
    }

    @Override
    public int getExpDrop(IBlockState state, IBlockAccess world, BlockPos pos, int fortune) {
        return getExpDrop(world, meta(state), fortune);
    }

    @Override
    public void updateTick(World world, BlockPos pos, IBlockState state, Random rand) {
        updateTick(world, pos.getX(), pos.getY(), pos.getZ(), rand);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void randomDisplayTick(IBlockState state, World world, BlockPos pos, Random rand) {
        randomDisplayTick(world, pos.getX(), pos.getY(), pos.getZ(), rand);
    }

    @Override
    public void onBlockAdded(World world, BlockPos pos, IBlockState state) {
        onBlockAdded(world, pos.getX(), pos.getY(), pos.getZ());
    }

    @Override
    public void breakBlock(World world, BlockPos pos, IBlockState state) {
        breakBlock(world, pos.getX(), pos.getY(), pos.getZ(), state.getBlock(), meta(state));
        super.breakBlock(world, pos, state);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void neighborChanged(IBlockState state, World world, BlockPos pos, Block neighbor, BlockPos from) {
        onNeighborBlockChange(world, pos.getX(), pos.getY(), pos.getZ(), neighbor);
    }

    @Override
    public boolean onBlockActivated(World world, BlockPos pos, IBlockState state, EntityPlayer player, EnumHand hand, EnumFacing facing, float hx, float hy, float hz) {
        if (hand != EnumHand.MAIN_HAND) return false;
        return onBlockActivated(world, pos.getX(), pos.getY(), pos.getZ(), player, facing.getIndex(), hx, hy, hz);
    }

    @Override
    public void onBlockPlacedBy(World world, BlockPos pos, IBlockState state, EntityLivingBase placer, ItemStack stack) {
        onBlockPlacedBy(world, pos.getX(), pos.getY(), pos.getZ(), placer, stack);
    }

    @Override
    public void onEntityCollision(World world, BlockPos pos, IBlockState state, Entity entity) {
        onEntityCollidedWithBlock(world, pos.getX(), pos.getY(), pos.getZ(), entity);
    }

    @Override
    public void onEntityWalk(World world, BlockPos pos, Entity entity) {
        onEntityWalking(world, pos.getX(), pos.getY(), pos.getZ(), entity);
    }

    @Override
    public void onFallenUpon(World world, BlockPos pos, Entity entity, float distance) {
        onFallenUpon(world, pos.getX(), pos.getY(), pos.getZ(), entity, distance);
    }

    @Override
    public void onExplosionDestroy(World world, BlockPos pos, Explosion explosion) {
        onBlockDestroyedByExplosion(world, pos.getX(), pos.getY(), pos.getZ(), explosion);
    }

    @Override
    @SuppressWarnings("deprecation")
    public boolean eventReceived(IBlockState state, World world, BlockPos pos, int id, int param) {
        return onBlockEventReceived(world, pos.getX(), pos.getY(), pos.getZ(), id, param);
    }

    @Override
    public boolean canPlaceBlockAt(World world, BlockPos pos) {
        return canPlaceBlockAt(world, pos.getX(), pos.getY(), pos.getZ());
    }

    @Override
    public boolean canPlaceBlockOnSide(World world, BlockPos pos, EnumFacing side) {
        return canPlaceBlockOnSide(world, pos.getX(), pos.getY(), pos.getZ(), side.getIndex());
    }

    @Override
    @SuppressWarnings("deprecation")
    public AxisAlignedBB getBoundingBox(IBlockState state, IBlockAccess source, BlockPos pos) {
        setBlockBoundsBasedOnState(source, pos.getX(), pos.getY(), pos.getZ());
        return new AxisAlignedBB(minX, minY, minZ, maxX, maxY, maxZ);
    }

    @Nullable
    @Override
    @SuppressWarnings("deprecation")
    public AxisAlignedBB getCollisionBoundingBox(IBlockState state, IBlockAccess world, BlockPos pos) {
        if (!(world instanceof World)) return super.getCollisionBoundingBox(state, world, pos);
        setBlockBoundsBasedOnState(world, pos.getX(), pos.getY(), pos.getZ());
        AxisAlignedBB bb = getCollisionBoundingBoxFromPool((World) world, pos.getX(), pos.getY(), pos.getZ());
        return bb == null ? NULL_AABB : bb.offset(-pos.getX(), -pos.getY(), -pos.getZ());
    }

    @Override
    public boolean canCollideCheck(IBlockState state, boolean hitIfLiquid) {
        return canCollideCheck(meta(state), hitIfLiquid);
    }

    @Override
    public int getLightValue(IBlockState state, IBlockAccess world, BlockPos pos) {
        if (overrides("getLightValue", IBlockAccess.class, int.class, int.class, int.class))
            return getLightValue(world, pos.getX(), pos.getY(), pos.getZ());
        return super.getLightValue(state, world, pos);
    }

    @Override
    public boolean isFireSource(World world, BlockPos pos, EnumFacing side) {
        return isFireSource(world, pos.getX(), pos.getY(), pos.getZ(), side) || super.isFireSource(world, pos, side);
    }

    @Override
    public boolean canCreatureSpawn(IBlockState state, IBlockAccess world, BlockPos pos, EntityLiving.SpawnPlacementType type) {
        return canCreatureSpawn(type == EntityLiving.SpawnPlacementType.IN_WATER ? net.minecraft.entity.EnumCreatureType.WATER_CREATURE : net.minecraft.entity.EnumCreatureType.MONSTER, world, pos.getX(), pos.getY(), pos.getZ());
    }

    @Override
    public boolean canSustainPlant(IBlockState state, IBlockAccess world, BlockPos pos, EnumFacing direction, IPlantable plant) {
        if (overrides("canSustainPlant", IBlockAccess.class, int.class, int.class, int.class, EnumFacing.class, IPlantable.class))
            return canSustainPlant(world, pos.getX(), pos.getY(), pos.getZ(), direction, plant);
        return super.canSustainPlant(state, world, pos, direction, plant);
    }

    @Override
    public boolean isLadder(IBlockState state, IBlockAccess world, BlockPos pos, EntityLivingBase entity) {
        return isLadder(world, pos.getX(), pos.getY(), pos.getZ(), entity);
    }

    @Override
    public boolean canHarvestBlock(IBlockAccess world, BlockPos pos, EntityPlayer player) {
        if (overrides("canHarvestBlock", EntityPlayer.class, int.class)) return canHarvestBlock(player, meta(world, pos));
        return super.canHarvestBlock(world, pos, player);
    }

    @Override
    @SuppressWarnings("deprecation")
    public int getWeakPower(IBlockState state, IBlockAccess world, BlockPos pos, EnumFacing side) {
        return isProvidingWeakPower(world, pos.getX(), pos.getY(), pos.getZ(), side.getIndex());
    }

    @Override
    public boolean canBeReplacedByLeaves(IBlockState state, IBlockAccess world, BlockPos pos) {
        return canBeReplacedByLeaves(world, pos.getX(), pos.getY(), pos.getZ());
    }

    @Override
    public boolean isLeaves(IBlockState state, IBlockAccess world, BlockPos pos) {
        return isLeaves(world, pos.getX(), pos.getY(), pos.getZ());
    }

    @Override
    public boolean isWood(IBlockAccess world, BlockPos pos) {
        return isWood(world, pos.getX(), pos.getY(), pos.getZ());
    }

    @Override
    public void getSubBlocks(CreativeTabs tab, NonNullList<ItemStack> items) {
        if (tab == CreativeTabs.SEARCH || tab == getCreativeTab()) getSubBlocks(Item.getItemFromBlock(this), tab, items);
    }

    @Override
    public boolean hasTileEntity(IBlockState state) {
        return this instanceof net.minecraft.block.ITileEntityProvider;
    }

    @Nullable
    @Override
    public net.minecraft.tileentity.TileEntity createTileEntity(World world, IBlockState state) {
        return this instanceof net.minecraft.block.ITileEntityProvider p ? p.createNewTileEntity(world, meta(state)) : null;
    }

    // ---- 1.7 IGrowable (SRG names), bridged when a subclass declares "implements IGrowable" -------------------------

    /** 1.7 {@code IGrowable.func_149851_a} = canGrow. */
    public boolean func_149851_a(World world, int x, int y, int z, boolean isClient) {
        return false;
    }

    /** 1.7 {@code IGrowable.func_149852_a} = canUseBonemeal. */
    public boolean func_149852_a(World world, Random rand, int x, int y, int z) {
        return false;
    }

    /** 1.7 {@code IGrowable.func_149853_b} = grow. */
    public void func_149853_b(World world, Random rand, int x, int y, int z) {
    }

    public boolean canGrow(World world, BlockPos pos, IBlockState state, boolean isClient) {
        return func_149851_a(world, pos.getX(), pos.getY(), pos.getZ(), isClient);
    }

    public boolean canUseBonemeal(World world, Random rand, BlockPos pos, IBlockState state) {
        return func_149852_a(world, rand, pos.getX(), pos.getY(), pos.getZ());
    }

    public void grow(World world, Random rand, BlockPos pos, IBlockState state) {
        func_149853_b(world, rand, pos.getX(), pos.getY(), pos.getZ());
    }

    /** Plant type for {@link IPlantable} subclasses (1.7 {@code getPlantType(world, x, y, z)}). */
    public EnumPlantType getPlantType(IBlockAccess world, int x, int y, int z) {
        return EnumPlantType.Plains;
    }

    public EnumPlantType getPlantType(IBlockAccess world, BlockPos pos) {
        return getPlantType(world, pos.getX(), pos.getY(), pos.getZ());
    }

    public IBlockState getPlant(IBlockAccess world, BlockPos pos) {
        IBlockState s = world.getBlockState(pos);
        return s.getBlock() == this ? s : getDefaultState();
    }
}
