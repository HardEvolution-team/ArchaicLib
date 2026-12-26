package com.electrifiedded.archaiclib.haev.example.machine;

import com.electrifiedded.archaiclib.haev.api.multiblock.IPredicate;
import com.electrifiedded.archaiclib.haev.api.multiblock.Pattern;
import com.electrifiedded.archaiclib.haev.api.multiblock.PatternBuilder;
import com.electrifiedded.archaiclib.haev.api.multiblock.PortRole;
import com.electrifiedded.archaiclib.haev.api.multiblock.impl.Predicates;
import com.electrifiedded.archaiclib.haev.part.HatchBlocks;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumFacing;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Concrete {@link RecipeMultiblockController} — a small "test assembler" that forms as a hollow
 * 3×3×3 iron shell (like the demo) with three wall cells that accept the item/energy hatches (or
 * fall back to iron, so hatches are optional but recognised as ports). Auto-orients over all four
 * horizontals and flips its {@code FORMED} blockstate on form.
 *
 * <p>Ships a few vanilla demo recipes so JEI has something to show and the machine actually runs.
 */
public class TileTestAssembler extends RecipeMultiblockController implements com.electrifiedded.archaiclib.haev.api.gui.IGuiHost {

    /**
     * Recipe map, built once at class-load so it lands in {@link MultiblockRecipeMap#REGISTRY}
     * before JEI queries it. Recipes are hardcoded demos — swap for a data-driven loader only
     * if the mod grows real content for this machine.
     */
    public static final MultiblockRecipeMap RECIPES = new MultiblockRecipeMap("test_assembler")
            .add(new MultiblockRecipe(
                    Collections.singletonList(new ItemStack(Items.IRON_INGOT, 9)),
                    Collections.singletonList(new ItemStack(Blocks.IRON_BLOCK, 1)),
                    32, 100))
            .add(new MultiblockRecipe(
                    Collections.singletonList(new ItemStack(Items.GOLD_INGOT, 9)),
                    Collections.singletonList(new ItemStack(Blocks.GOLD_BLOCK, 1)),
                    32, 100))
            .add(new MultiblockRecipe(
                    Arrays.asList(new ItemStack(Items.IRON_INGOT, 4), new ItemStack(Items.REDSTONE, 1)),
                    Collections.singletonList(new ItemStack(Blocks.HOPPER, 1)),
                    64, 200));

    @Override
    public MultiblockRecipeMap getRecipeMap() {
        return RECIPES;
    }

    // ------------------------------------------------------------------
    // Structure
    // ------------------------------------------------------------------

    @Override
    protected List<Pattern> buildPatterns() {
        return Collections.singletonList(buildPattern());
    }

    /** aisles[z][row]; z0 front (controller + item hatches), z2 back (energy hatch). */
    static final String[][] AISLES = {
            { "XXX", "ICO", "XXX" },  // z0 front
            { "XXX", "X X", "XXX" },  // z1 middle (hollow)
            { "XXX", "XEX", "XXX" },  // z2 back
    };
    static final char CONTROLLER = 'C';

    static Pattern buildPattern() {
        Block iron = Blocks.IRON_BLOCK;
        Block controller = BlockTestAssembler.INSTANCE != null ? BlockTestAssembler.INSTANCE : iron;
        // Port cells accept the matching hatch OR plain iron, so the shell still forms without
        // hatches; the PortRole tag lets the controller bucket a hatch when one is present.
        IPredicate itemIn  = hatchOrIron(HatchBlocks.itemHatch, iron);
        IPredicate itemOut = hatchOrIron(HatchBlocks.itemHatch, iron);
        IPredicate energyIn = hatchOrIron(HatchBlocks.energyInputHatch, iron);

        PatternBuilder b = new PatternBuilder();
        for (String[] aisle : AISLES) b.aisle(aisle);
        return b
                .where('X', Predicates.block(iron))
                .where(' ', Predicates.air())
                .where('C', Predicates.block(controller))
                .where('I', itemIn, PortRole.ITEM_INPUT)
                .where('O', itemOut, PortRole.ITEM_OUTPUT)
                .where('E', energyIn, PortRole.ENERGY_INPUT)
                .controller('C')
                .build();
    }

    /** Blockstate for a symbol, used to build the 3D preview / auto-builder world. */
    public static com.electrifiedded.archaiclib.haev.api.multiblock.BlockInfo blockInfo(char symbol) {
        switch (symbol) {
            case 'X': return new com.electrifiedded.archaiclib.haev.api.multiblock.BlockInfo(Blocks.IRON_BLOCK);
            case 'C':
                return new com.electrifiedded.archaiclib.haev.api.multiblock.BlockInfo(BlockTestAssembler.INSTANCE != null
                        ? BlockTestAssembler.INSTANCE.getDefaultState() : Blocks.IRON_BLOCK.getDefaultState());
            // Item hatches sit on the front face (canonical NORTH) — their overlay faces forward.
            case 'I':
            case 'O': return hatchInfo(HatchBlocks.itemHatch, EnumFacing.NORTH);
            // Energy hatch sits on the back face (canonical SOUTH) — front points out the back.
            case 'E': return hatchInfo(HatchBlocks.energyInputHatch, EnumFacing.SOUTH);
            default:  return com.electrifiedded.archaiclib.haev.api.multiblock.BlockInfo.EMPTY; // air
        }
    }

    private static com.electrifiedded.archaiclib.haev.api.multiblock.BlockInfo hatchInfo(Block hatch, EnumFacing canonicalFacing) {
        if (hatch == null) return new com.electrifiedded.archaiclib.haev.api.multiblock.BlockInfo(Blocks.IRON_BLOCK);
        return new com.electrifiedded.archaiclib.haev.api.multiblock.BlockInfo(hatch.getDefaultState()
                .withProperty(com.electrifiedded.archaiclib.haev.part.BlockMultiblockHatch.FACING, canonicalFacing));
    }

    @Override
    public com.electrifiedded.archaiclib.haev.api.multiblock.MultiblockShapeInfo getShapeInfo() {
        return com.electrifiedded.archaiclib.haev.api.multiblock.MultiblockShapeInfo.fromAisles(
                java.util.Arrays.asList(AISLES), TileTestAssembler::blockInfo, CONTROLLER);
    }

    private static IPredicate hatchOrIron(Block hatch, Block iron) {
        return hatch != null
                ? Predicates.or(Predicates.block(hatch), Predicates.block(iron))
                : Predicates.block(iron);
    }

    /** Representative item stack for a pattern symbol, for the JEI structure/catalyst display. */
    public static ItemStack example(char symbol) {
        switch (symbol) {
            case 'X': return new ItemStack(Blocks.IRON_BLOCK);
            case 'C': return BlockTestAssembler.INSTANCE != null
                    ? new ItemStack(BlockTestAssembler.INSTANCE) : new ItemStack(Blocks.IRON_BLOCK);
            case 'I':
            case 'O': return HatchBlocks.itemHatch != null
                    ? new ItemStack(HatchBlocks.itemHatch) : new ItemStack(Blocks.IRON_BLOCK);
            case 'E': return HatchBlocks.energyInputHatch != null
                    ? new ItemStack(HatchBlocks.energyInputHatch) : new ItemStack(Blocks.IRON_BLOCK);
            default:  return ItemStack.EMPTY;
        }
    }

    // ------------------------------------------------------------------
    // Auto-orient + formed blockstate
    // ------------------------------------------------------------------

    @Override
    protected EnumFacing[] candidateFacings() {
        return new EnumFacing[]{ EnumFacing.NORTH, EnumFacing.EAST, EnumFacing.SOUTH, EnumFacing.WEST };
    }

    @Override
    protected void onStructureFormed() {
        setFormedState(true);
    }

    @Override
    protected void onStructureBroken() {
        setFormedState(false);
    }

    private void setFormedState(boolean formed) {
        if (world == null || world.isRemote) return;
        IBlockState state = world.getBlockState(pos);
        if (state.getBlock() instanceof BlockTestAssembler) {
            world.setBlockState(pos, state.withProperty(BlockTestAssembler.FORMED, formed), 3);
        }
    }

    // ------------------------------------------------------------------
    // GUI (constructor API): status lamp, progress arrow, buffered EU
    // ------------------------------------------------------------------

    @Override
    public void buildGui(com.electrifiedded.archaiclib.haev.api.gui.GuiBuilder b, net.minecraft.entity.player.InventoryPlayer playerInv,
                         net.minecraft.entity.player.EntityPlayer player) {
        java.util.function.BooleanSupplier formed = b.syncBool(this::isFormed);
        java.util.function.IntSupplier progress = b.syncInt(this::getProgress);
        java.util.function.IntSupplier duration = b.syncInt(this::getCurrentDuration);
        java.util.function.DoubleSupplier energy = b.syncDouble(this::getTotalInputEnergy);
        java.util.function.DoubleSupplier fraction = () -> duration.getAsInt() > 0
                ? Math.min(1.0, progress.getAsInt() / (double) duration.getAsInt()) : 0;

        b.theme(com.electrifiedded.archaiclib.haev.api.gui.GuiTheme.DARK).title("tile.archaiclib.test_assembler.name").centerTitle();

        b.lamp(8, 20, () -> !formed.getAsBoolean() ? 0xD03535 : duration.getAsInt() > 0 ? 0x35D04A : 0xE8C020);
        b.text(19, 20, () -> !formed.getAsBoolean() ? "Not formed"
                : duration.getAsInt() > 0 ? "Running" : "Idle");
        b.text(8, 20, 160, com.electrifiedded.archaiclib.haev.api.gui.elements.TextElement.Align.RIGHT, () -> -1,
                () -> duration.getAsInt() > 0 ? com.electrifiedded.archaiclib.haev.api.gui.GuiFormat.percent(fraction.getAsDouble()) : "");

        b.panel(8, 34, 160, 34);
        b.arrow(76, 42, fraction);
        b.progressBar(14, 62, 148, 4, -1, fraction);

        b.panel(7, 74, 162, 16, com.electrifiedded.archaiclib.haev.api.gui.elements.PanelElement.Style.DARK);
        b.energyBar(8, 75, 160, 14, energy, () -> 100_000, "EU");

        b.playerInventory(playerInv);
    }

    @Override
    public boolean isUsableBy(net.minecraft.entity.player.EntityPlayer player) {
        return player.getDistanceSq(pos) <= 64.0;
    }
}
