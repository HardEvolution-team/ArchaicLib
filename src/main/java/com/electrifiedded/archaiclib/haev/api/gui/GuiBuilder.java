package com.electrifiedded.archaiclib.haev.api.gui;

import com.electrifiedded.archaiclib.haev.api.gui.elements.ArmorSlotsElement;
import com.electrifiedded.archaiclib.haev.api.gui.elements.BarElement;
import com.electrifiedded.archaiclib.haev.api.gui.elements.ButtonElement;
import com.electrifiedded.archaiclib.haev.api.gui.elements.FluidTankElement;
import com.electrifiedded.archaiclib.haev.api.gui.elements.HotbarElement;
import com.electrifiedded.archaiclib.haev.api.gui.elements.ImageElement;
import com.electrifiedded.archaiclib.haev.api.gui.elements.IntFieldElement;
import com.electrifiedded.archaiclib.haev.api.gui.elements.InventoryElement;
import com.electrifiedded.archaiclib.haev.api.gui.elements.InventorySlotElement;
import com.electrifiedded.archaiclib.haev.api.gui.elements.ItemIconElement;
import com.electrifiedded.archaiclib.haev.api.gui.elements.LabelElement;
import com.electrifiedded.archaiclib.haev.api.gui.elements.LampElement;
import com.electrifiedded.archaiclib.haev.api.gui.elements.PanelElement;
import com.electrifiedded.archaiclib.haev.api.gui.elements.RecipeAreaElement;
import com.electrifiedded.archaiclib.haev.api.gui.elements.SlotElement;
import com.electrifiedded.archaiclib.haev.api.gui.elements.TextElement;
import com.electrifiedded.archaiclib.haev.api.gui.elements.TooltipElement;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fluids.FluidTank;
import net.minecraftforge.items.IItemHandler;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.IntUnaryOperator;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Fluent constructor for a GUI. A tile ({@link IGuiHost}) declares its whole interface here — slots,
 * bars, tanks, buttons, text, player inventory — and the framework builds both the container and the
 * screen from it. No separate Gui/Container classes, no manual background art: the window auto-sizes
 * to the elements and the player inventory drops in at the bottom in vanilla style.
 *
 * <h3>Server values on the client</h3>
 * {@code buildGui} runs on both sides. Wrap anything that only the server knows in a {@code sync*}
 * call and use the returned supplier in elements:
 * <pre>{@code
 * DoubleSupplier fill = b.syncDouble(() -> energy / capacity);   // live on server, mirrored on client
 * b.energyBar(150, 18, 10, 52, b.syncDouble(() -> energy), b.syncDouble(() -> capacity), "EU");
 * b.button(8, 60, 50, 14, "Reset", () -> energy = 0);           // runs on the server, no ids needed
 * }</pre>
 * Syncing is exact (ints, longs, doubles, strings, item stacks, tanks) and only changed data is sent.
 *
 * <p>Coordinates are pixels relative to the GUI's top-left; slots use 18px cells. Typical machine
 * layout starts at {@code y = 18} (leaving room for the title at y=6).
 */
public final class GuiBuilder {

    /** First enchant-packet id used for builder actions (legacy {@code onButton} ids stay below). */
    public static final int ACTION_BASE = 64;
    /** The enchant packet carries a signed byte, so ids 64..127 are available for actions. */
    public static final int MAX_ACTIONS = 63;
    /** Enchant-packet id that opens an int-field transfer (see {@code ConstructedContainer}). */
    public static final int FIELD_HEADER = 127;

    /** Own transparent flame/arrow art (flame bg 0,0 / fg 16,0; arrow bg 0,16 / fg 26,16). */
    private static final ResourceLocation PROGRESS = new ResourceLocation("archaiclib", "textures/gui/base/progress.png");

    private final boolean remote;
    private final List<GuiElement> elements = new ArrayList<>();
    private final List<GuiSync.Slot> syncs = new ArrayList<>();
    private final List<Runnable> actions = new ArrayList<>();
    private final List<java.util.function.IntConsumer> fieldSetters = new ArrayList<>();
    private final List<IntUnaryOperator> fieldClamps = new ArrayList<>();
    private String title = "";
    private boolean centerTitle;
    private Supplier<GuiTheme> theme = () -> GuiTheme.VANILLA;
    private InventoryPlayer autoInv;   // deferred bottom placement, null if none/explicit

    // Custom fixed background (overrides auto nine-patch when set).
    private ResourceLocation bgTexture;
    private int bgW, bgH;

    // Finalized layout (computed once in finish()).
    private boolean finished;
    private int xSize, ySize;
    private int playerInvLabelY = -1;

    /** Server-side builder (sync suppliers read live values). */
    public GuiBuilder() {
        this(false);
    }

    /** @param remote true on the client: sync suppliers then read mirrored values. */
    public GuiBuilder(boolean remote) {
        this.remote = remote;
    }

    /** True when this builder belongs to the client screen. */
    public boolean isRemote() {
        return remote;
    }

    // =====================================================================
    // Window
    // =====================================================================

    public GuiBuilder title(String title) {
        this.title = title == null ? "" : title;
        return this;
    }

    /** Centre the title horizontally instead of the vanilla left-aligned position. */
    public GuiBuilder centerTitle() {
        this.centerTitle = true;
        return this;
    }

    /** Colour scheme of the window (panel/slot tint, text and bar colours). */
    public GuiBuilder theme(GuiTheme theme) {
        GuiTheme t = theme == null ? GuiTheme.VANILLA : theme;
        this.theme = () -> t;
        return this;
    }

    /** A live theme (e.g. switched by a button; wrap server state in {@link #syncInt}). */
    public GuiBuilder theme(Supplier<GuiTheme> theme) {
        this.theme = theme == null ? () -> GuiTheme.VANILLA : theme;
        return this;
    }

    /** Use a fixed custom background texture ({@code w}x{@code h}) instead of the auto nine-patch. */
    public GuiBuilder background(ResourceLocation texture, int w, int h) {
        this.bgTexture = texture;
        this.bgW = w;
        this.bgH = h;
        return this;
    }

    // =====================================================================
    // Sync (server value -> client mirror)
    // =====================================================================

    private <T extends GuiSync.Slot> T register(T slot) {
        syncs.add(slot);
        return slot;
    }

    /** Mirror an int. Server: returns {@code server}; client: returns the synced copy. */
    public IntSupplier syncInt(IntSupplier server) {
        GuiSync.IntSlot s = register(new GuiSync.IntSlot(server));
        return remote ? s : server;
    }

    public LongSupplier syncLong(LongSupplier server) {
        GuiSync.LongSlot s = register(new GuiSync.LongSlot(server));
        return remote ? s : server;
    }

    /** Mirror a double exactly (IEEE bits). Perfect for energy, fractions, temperatures. */
    public DoubleSupplier syncDouble(DoubleSupplier server) {
        GuiSync.DoubleSlot s = register(new GuiSync.DoubleSlot(server));
        return remote ? s : server;
    }

    public BooleanSupplier syncBool(BooleanSupplier server) {
        GuiSync.BoolSlot s = register(new GuiSync.BoolSlot(server));
        return remote ? s : server;
    }

    /** Mirror a string (up to 96 chars). */
    public Supplier<String> syncString(Supplier<String> server) {
        return syncString(server, 96);
    }

    public Supplier<String> syncString(Supplier<String> server, int maxLen) {
        GuiSync.StringSlot s = register(new GuiSync.StringSlot(server, maxLen));
        return remote ? s : server;
    }

    /** Mirror an item stack (item, meta, count — no NBT). */
    public Supplier<ItemStack> syncStack(Supplier<ItemStack> server) {
        GuiSync.StackSlot s = register(new GuiSync.StackSlot(server));
        return remote ? s : server;
    }

    /** Mirror a fluid tank (fluid, amount, capacity); the client gets its own read-only tank copy. */
    public Supplier<FluidTank> syncTank(Supplier<FluidTank> server) {
        GuiSync.TankSlot s = register(new GuiSync.TankSlot(server));
        return remote ? s : server;
    }

    // =====================================================================
    // Actions (client click -> server code)
    // =====================================================================

    /**
     * A numeric text box. {@code serverValue} is the live server value (auto-synced and mirrored in the
     * box while it is not being edited); {@code serverSetter} receives committed values, already clamped
     * to {@code [min,max]}, on the server.
     */
    public GuiBuilder intField(int x, int y, int w, int h, int min, int max,
                               IntSupplier serverValue, IntConsumer serverSetter) {
        IntSupplier shown = syncInt(serverValue);
        IntFieldElement el = new IntFieldElement(fieldSetters.size(), x, y, w, h, min, max, shown);
        elements.add(el);
        fieldSetters.add(serverSetter);
        fieldClamps.add(v -> el.clamp(v));
        return this;
    }

    /**
     * A horizontal slider over {@code [min,max]}. {@code serverValue} is the live server value (auto-synced);
     * {@code serverSetter} receives the released value, clamped, on the server. {@code label} renders the
     * caption from the value (null = the bare number).
     */
    public GuiBuilder slider(int x, int y, int w, int h, int min, int max,
                             IntSupplier serverValue, IntConsumer serverSetter, java.util.function.IntFunction<String> label) {
        IntSupplier shown = syncInt(serverValue);
        com.electrifiedded.archaiclib.haev.api.gui.elements.SliderElement el =
                new com.electrifiedded.archaiclib.haev.api.gui.elements.SliderElement(fieldSetters.size(), x, y, w, h, min, max, shown, label);
        elements.add(el);
        fieldSetters.add(serverSetter);
        fieldClamps.add(v -> el.clamp(v));
        return this;
    }

    /**
     * A client-side key-binding button for action {@code bindId} (see
     * {@link com.electrifiedded.archaiclib.haev.api.gui.elements.KeyBindElement}). React to presses with
     * {@code GuiKeyBinds.addHandler(prefix, handler)} on the client.
     */
    public GuiBuilder keyBind(int x, int y, int w, int h, String bindId) {
        elements.add(new com.electrifiedded.archaiclib.haev.api.gui.elements.KeyBindElement(bindId, x, y, w, h));
        return this;
    }

    /** Register server-side code for a button; returns the enchant-packet id to send. */
    public int action(Runnable serverAction) {
        if (actions.size() >= MAX_ACTIONS) throw new IllegalStateException("too many GUI actions (max " + MAX_ACTIONS + ")");
        actions.add(serverAction == null ? () -> {} : serverAction);
        return ACTION_BASE + actions.size() - 1;
    }

    // =====================================================================
    // Slots
    // =====================================================================

    /** A single slot: draws the slot texture and adds the container slot. */
    public GuiBuilder slot(IItemHandler handler, int index, int x, int y) {
        elements.add(new SlotElement(handler, index, x, y));
        return this;
    }

    /** A single slot with an item filter and/or per-slot stack limit ({@code <=0} = default). */
    public GuiBuilder slot(IItemHandler handler, int index, int x, int y, Predicate<ItemStack> filter, int stackLimit) {
        elements.add(new SlotElement(handler, index, x, y, filter, stackLimit));
        return this;
    }

    /** A slot that shows {@code hint} faded while empty (e.g. coal in a fuel slot). */
    public GuiBuilder hintedSlot(IItemHandler handler, int index, int x, int y, ItemStack hint, Predicate<ItemStack> filter) {
        elements.add(new SlotElement(handler, index, x, y, filter, -1).hint(hint));
        return this;
    }

    /**
     * A phantom filter slot: click with an item to set it (a one-item copy is stored), click with an empty
     * hand to clear. Pair it with a hint to show what the slot is for.
     */
    public GuiBuilder filterSlot(IItemHandler handler, int index, int x, int y, ItemStack hint) {
        elements.add(new SlotElement(handler, index, x, y, s -> false, 1).hint(hint).ghost(true));
        return this;
    }

    /** A large 26x26 result slot (take-only), vanilla furnace style. */
    public GuiBuilder outputSlot(IItemHandler handler, int index, int x, int y) {
        elements.add(new SlotElement(handler, index, x, y, s -> false, -1).big(true));
        return this;
    }

    /** A rectangular grid of slots, indices running {@code startIndex..startIndex+cols*rows-1}. */
    public GuiBuilder slotGrid(IItemHandler handler, int startIndex, int cols, int rows, int x, int y) {
        for (int row = 0; row < rows; row++) {
            for (int col = 0; col < cols; col++) {
                elements.add(new SlotElement(handler, startIndex + col + row * cols, x + col * 18, y + row * 18));
            }
        }
        return this;
    }

    /** A grid of slots sharing a filter (e.g. take-only output grids: {@code s -> false}). */
    public GuiBuilder slotGrid(IItemHandler handler, int startIndex, int cols, int rows, int x, int y,
                               Predicate<ItemStack> filter) {
        for (int row = 0; row < rows; row++) {
            for (int col = 0; col < cols; col++) {
                elements.add(new SlotElement(handler, startIndex + col + row * cols, x + col * 18, y + row * 18, filter, -1));
            }
        }
        return this;
    }

    /** A single {@link IInventory}-backed slot (for tiles that implement IInventory directly). */
    public GuiBuilder invSlot(IInventory inv, int index, int x, int y, IntUnaryOperator stackLimit) {
        elements.add(new InventorySlotElement(inv, index, x, y, stackLimit));
        return this;
    }

    /** A grid of {@link IInventory}-backed slots. {@code order} maps (col,row) -> inventory index. */
    public GuiBuilder invGrid(IInventory inv, int cols, int rows, int x, int y,
                              java.util.function.IntBinaryOperator order, IntUnaryOperator stackLimit) {
        for (int row = 0; row < rows; row++) {
            for (int col = 0; col < cols; col++) {
                int idx = order.applyAsInt(col, row);
                elements.add(new InventorySlotElement(inv, idx, x + col * 18, y + row * 18, stackLimit));
            }
        }
        return this;
    }

    /** A bulk-storage slot of a vanilla inventory: unlimited stacks + compact count overlay. */
    public GuiBuilder bulkSlot(IInventory inv, int index, int x, int y) {
        return bulkSlot(inv, index, x, y, null);
    }

    /**
     * A bulk-storage slot with a capacity of {@code limit(index)} items (null = unlimited). Counts travel
     * as exact ints, clicks take at most one vanilla stack — see {@link ConstructedContainer}.
     */
    public GuiBuilder bulkSlot(IInventory inv, int index, int x, int y, java.util.function.IntUnaryOperator limit) {
        elements.add(new InventorySlotElement(inv, index, x, y, limit).bulk(true));
        return this;
    }

    /**
     * A scrollable grid of {@code count} inventory slots ({@code start..start+count-1}), {@code cols} wide
     * with {@code rows} rows visible and a scroll bar on the right (+14px). {@code bulk} = bulk-storage
     * slots with capacity {@code limit(index)} (see {@link #bulkSlot}); otherwise normal slots whose
     * limit is {@code limit} (null = the inventory's). For storages bigger than a screen.
     */
    public GuiBuilder scrollGrid(IInventory inv, int start, int count, int cols, int rows, int x, int y,
                                 IntUnaryOperator limit, boolean bulk) {
        elements.add(new com.electrifiedded.archaiclib.haev.api.gui.elements.ScrollGridElement(inv, start, count, cols, rows, x, y, limit, bulk));
        return this;
    }

    /** The player's armor row (helmet..boots) for charging worn electric armor; 4 cells wide. */
    public GuiBuilder armorSlots(InventoryPlayer inv, int x, int y) {
        elements.add(new ArmorSlotsElement(inv, x, y));
        return this;
    }

    /** Like {@link #invSlot(IInventory, int, int, int)} with a faded hint item while empty. */
    public GuiBuilder hintedInvSlot(IInventory inv, int index, int x, int y, ItemStack hint) {
        elements.add(new InventorySlotElement(inv, index, x, y, null).hint(hint));
        return this;
    }

    /** A slot of a vanilla inventory that honours its {@code isItemValidForSlot} (charge/discharge slots...). */
    public GuiBuilder invSlot(IInventory inv, int index, int x, int y) {
        elements.add(new InventorySlotElement(inv, index, x, y, null));
        return this;
    }

    /** Drop the player inventory + hotbar in automatically, centred at the bottom, vanilla style. */
    public GuiBuilder playerInventory(InventoryPlayer inv) {
        this.autoInv = inv;
        return this;
    }

    /** Place the player inventory + hotbar at an explicit position (main rows at y, hotbar at y+58). */
    public GuiBuilder playerInventory(InventoryPlayer inv, int x, int y) {
        elements.add(new InventoryElement(inv, x, y));
        elements.add(new HotbarElement(inv, x, y + 58));
        return this;
    }

    // =====================================================================
    // Bars & progress
    // =====================================================================

    /** A procedurally-drawn progress/energy bar (0..1, read live). */
    public GuiBuilder bar(int x, int y, int w, int h, int color, BarElement.Direction dir, DoubleSupplier progress) {
        elements.add(new BarElement(x, y, w, h, color, dir, progress));
        return this;
    }

    /** A bar with an explicit look ({@link BarElement.Style#STRIPED} for "working" bars). */
    public GuiBuilder bar(int x, int y, int w, int h, int color, BarElement.Direction dir, DoubleSupplier progress,
                          BarElement.Style style) {
        elements.add(new BarElement(x, y, w, h, color, dir, progress).style(style));
        return this;
    }

    /** A textured bar: bg frame at (bgU,bgV) + fill frame at (fgU,fgV), both {@code w}x{@code h}. */
    public GuiBuilder barTex(int x, int y, int w, int h, BarElement.Direction dir, DoubleSupplier progress,
                             ResourceLocation texture, int bgU, int bgV, int fgU, int fgV, int texW, int texH) {
        elements.add(BarElement.skinned(x, y, w, h, dir, progress, texture, bgU, bgV, fgU, fgV, texW, texH));
        return this;
    }

    /** Progress arrow (24x17, transparent art that works on any theme), filling left to right. */
    public GuiBuilder arrow(int x, int y, DoubleSupplier progress) {
        return barTex(x, y, 24, 17, BarElement.Direction.RIGHT, progress, PROGRESS, 0, 16, 26, 16, 64, 40);
    }

    /** Flame (14x14, transparent art), burning down as {@code burn} goes 1 -> 0. */
    public GuiBuilder flame(int x, int y, DoubleSupplier burn) {
        return barTex(x, y, 14, 14, BarElement.Direction.UP, burn, PROGRESS, 0, 0, 16, 0, 64, 40);
    }

    /** A striped, animated progress bar in the theme accent colour ({@code color < 0}) or {@code color}. */
    public GuiBuilder progressBar(int x, int y, int w, int h, int color, DoubleSupplier progress) {
        BarElement.Direction dir = h > w ? BarElement.Direction.UP : BarElement.Direction.RIGHT;
        int c = color < 0 ? theme.get().accent : color;
        return bar(x, y, w, h, c, dir, progress, BarElement.Style.STRIPED);
    }

    /**
     * Energy/storage gauge with a {@code "12.3k / 40.0k EU (30%)"} tooltip. Vertical when taller than
     * wide. Pass synced suppliers ({@link #syncDouble}) for server-side storage.
     */
    public GuiBuilder energyBar(int x, int y, int w, int h, DoubleSupplier stored, DoubleSupplier capacity, String unit) {
        BarElement.Direction dir = h > w ? BarElement.Direction.UP : BarElement.Direction.RIGHT;
        bar(x, y, w, h, 0xFFE8C020, dir, () -> {
            double c = capacity.getAsDouble();
            return c <= 0 ? 0 : stored.getAsDouble() / c;
        });
        return withTooltip(() -> Collections.singletonList(GuiFormat.stored(stored.getAsDouble(), capacity.getAsDouble(), unit)));
    }

    // =====================================================================
    // Fluids
    // =====================================================================

    /** Tank body style: the two ready-made looks (matches the quarry's coolant/output tanks). */
    public enum TankStyle { WHITE, BLACK }

    /** A standard fluid-storage tank (WHITE quarry art, 19x54). Fixed size; place by top-left. */
    public GuiBuilder tank(int x, int y, String label, Supplier<FluidTank> tank) {
        return tank(x, y, TankStyle.WHITE, label, tank);
    }

    /** A standard fluid-storage tank in the given style (WHITE 19x54 / BLACK 20x55). */
    public GuiBuilder tank(int x, int y, TankStyle style, String label, Supplier<FluidTank> tank) {
        elements.add(style == TankStyle.BLACK
                ? FluidTankElement.black(x, y, label, tank)
                : FluidTankElement.white(x, y, label, tank));
        return this;
    }

    /** A procedurally-drawn tank of arbitrary size (gauge marks + glass gloss, no art). */
    public GuiBuilder tankProc(int x, int y, int w, int h, String label, Supplier<FluidTank> tank) {
        elements.add(new FluidTankElement(x, y, w, h, label, tank));
        return this;
    }

    /** A fully-custom textured fluid tank. See {@link FluidTankElement#skinned}. */
    public GuiBuilder tankTex(int x, int y, int w, int h, String label, Supplier<FluidTank> tank,
                              ResourceLocation texture, int bgU, int bgV,
                              int fluidDX, int fluidDY, int fluidW, int fluidH,
                              int overlayU, int overlayV, int overlayDX, int overlayDY, int overlayW, int overlayH,
                              int texW, int texH) {
        elements.add(FluidTankElement.skinned(x, y, w, h, label, tank, texture, bgU, bgV,
                fluidDX, fluidDY, fluidW, fluidH, overlayU, overlayV, overlayDX, overlayDY, overlayW, overlayH, texW, texH));
        return this;
    }

    // =====================================================================
    // Buttons
    // =====================================================================

    /** A textured 2-state button; click routes to {@code ISyncedGuiHost.onButton(id)}. */
    public GuiBuilder button(int id, int x, int y, int w, int h,
                             ResourceLocation texture, int texW, int texH, BooleanSupplier state) {
        elements.add(new ButtonElement(id, x, y, w, h, texture, texW, texH, state));
        return this;
    }

    /** A captioned procedural button; click routes to {@code ISyncedGuiHost.onButton(id)}. */
    public GuiBuilder button(int id, int x, int y, int w, int h, String label) {
        elements.add(new ButtonElement(id, x, y, w, h, label));
        return this;
    }

    /** A captioned button running {@code serverAction} on the server when clicked. */
    public GuiBuilder button(int x, int y, int w, int h, String label, Runnable serverAction) {
        elements.add(new ButtonElement(action(serverAction), x, y, w, h, label));
        return this;
    }

    /** An icon button (item icon, optional caption) running {@code serverAction} on the server. */
    public GuiBuilder iconButton(int x, int y, int w, int h, ItemStack icon, String label, Runnable serverAction) {
        ItemStack ic = icon == null ? ItemStack.EMPTY : icon.copy();
        elements.add(new ButtonElement(action(serverAction), x, y, w, h, label).icon(() -> ic));
        return this;
    }

    /** An ON/OFF switch: shows a lamp for {@code state} (server value, auto-synced), click runs {@code serverToggle}. */
    public GuiBuilder toggle(int x, int y, int w, int h, String label, BooleanSupplier state, Runnable serverToggle) {
        BooleanSupplier s = syncBool(state);
        elements.add(new ButtonElement(action(serverToggle), x, y, w, h, label).toggle(s));
        return this;
    }

    /**
     * A button cycling through {@code options}: left click = next, right click = previous. {@code get}
     * reads the server index (auto-synced), {@code set} writes it on the server.
     */
    public GuiBuilder cycle(int x, int y, int w, int h, String[] options, IntSupplier get, IntConsumer set) {
        int n = Math.max(1, options.length);
        IntSupplier idx = syncInt(get);
        int fwd = action(() -> set.accept(Math.floorMod(get.getAsInt() + 1, n)));
        int back = action(() -> set.accept(Math.floorMod(get.getAsInt() - 1, n)));
        elements.add(new ButtonElement(fwd, x, y, w, h, "").altId(back)
                .label(() -> options.length == 0 ? "" : options[Math.floorMod(idx.getAsInt(), n)]));
        return this;
    }

    // =====================================================================
    // Text, decoration, info
    // =====================================================================

    /** A dynamic text label (live value, drawn each frame). */
    public GuiBuilder label(int x, int y, int color, Supplier<String> text) {
        elements.add(new LabelElement(x, y, color, text));
        return this;
    }

    /** Text in the theme colour. */
    public GuiBuilder text(int x, int y, Supplier<String> text) {
        elements.add(new TextElement(x, y, 0, TextElement.Align.LEFT, null, text));
        return this;
    }

    /** Text aligned inside a {@code w}-wide box, with a live colour ({@code <0} = theme colour). */
    public GuiBuilder text(int x, int y, int w, TextElement.Align align, IntSupplier color, Supplier<String> text) {
        elements.add(new TextElement(x, y, w, align, color, text));
        return this;
    }

    /** Text centred in a {@code w}-wide box, theme colour. */
    public GuiBuilder centeredText(int x, int y, int w, Supplier<String> text) {
        elements.add(new TextElement(x, y, w, TextElement.Align.CENTER, null, text));
        return this;
    }

    /** Text whose content is computed on the server (auto-synced string). */
    public GuiBuilder syncedText(int x, int y, Supplier<String> serverText) {
        return text(x, y, syncString(serverText));
    }

    /** A sunken box for grouping controls (vanilla inset look). */
    public GuiBuilder panel(int x, int y, int w, int h) {
        return panel(x, y, w, h, PanelElement.Style.SUNKEN);
    }

    public GuiBuilder panel(int x, int y, int w, int h, PanelElement.Style style) {
        elements.add(new PanelElement(x, y, w, h, style));
        return this;
    }

    /** A read-only item display (16x16) with tooltip and JEI lookup. */
    public GuiBuilder item(int x, int y, Supplier<ItemStack> stack) {
        elements.add(new ItemIconElement(x, y, stack, false));
        return this;
    }

    /** A read-only framed "ghost slot" (18x18), e.g. the current recipe's output. */
    public GuiBuilder ghostSlot(int x, int y, Supplier<ItemStack> stack) {
        elements.add(new ItemIconElement(x, y, stack, true));
        return this;
    }

    /** A status lamp: {@code color} returns RGB when lit, 0 when off. */
    public GuiBuilder lamp(int x, int y, IntSupplier color) {
        elements.add(new LampElement(x, y, 7, color));
        return this;
    }

    /** A texture region (optionally tinted). */
    public GuiBuilder image(int x, int y, int w, int h, ResourceLocation texture, int u, int v, int texW, int texH) {
        elements.add(new ImageElement(x, y, w, h, texture, u, v, texW, texH, null));
        return this;
    }

    /** Click hotspot opening JEI on the given recipe categories ("Show Recipes" on hover). */
    public GuiBuilder recipeArea(int x, int y, int w, int h, String... jeiCategoryUids) {
        elements.add(new RecipeAreaElement(x, y, w, h, jeiCategoryUids));
        return this;
    }

    /** An invisible hover region that shows {@code lines} as a tooltip. */
    public GuiBuilder tooltip(int x, int y, int w, int h, Supplier<List<String>> lines) {
        elements.add(new TooltipElement(x, y, w, h, lines));
        return this;
    }

    /** Attach a tooltip to the element added last (same bounds). */
    public GuiBuilder withTooltip(Supplier<List<String>> lines) {
        GuiElement e = last();
        if (e != null) elements.add(new TooltipElement(e.x(), e.y(), e.width(), e.height(), lines));
        return this;
    }

    /** Attach static tooltip lines to the element added last. */
    public GuiBuilder withTooltip(String... lines) {
        List<String> l = Collections.unmodifiableList(new ArrayList<>(Arrays.asList(lines)));
        return withTooltip(() -> l);
    }

    /** Add any custom element. */
    public GuiBuilder add(GuiElement element) {
        elements.add(element);
        return this;
    }

    /** The element added last (to tweak it, e.g. {@code ((BarElement) b.last()).style(STRIPED)}). */
    public GuiElement last() {
        for (int i = elements.size() - 1; i >= 0; i--) {
            GuiElement e = elements.get(i);
            if (!(e instanceof TooltipElement)) return e;
        }
        return null;
    }

    // =====================================================================
    // Finalized accessors (used by the container/screen)
    // =====================================================================

    public List<GuiElement> elements() { finish(); return elements; }
    public List<GuiSync.Slot> syncSlots() { return Collections.unmodifiableList(syncs); }
    public List<Runnable> actions() { return Collections.unmodifiableList(actions); }
    public List<java.util.function.IntConsumer> fieldSetters() { return Collections.unmodifiableList(fieldSetters); }
    /** Clamp a value sent to field {@code index} (int field or slider); identity if unknown. */
    public int fieldClamp(int index, int value) {
        return index >= 0 && index < fieldClamps.size() ? fieldClamps.get(index).applyAsInt(value) : value;
    }
    public IntFieldElement fieldElement(int index) {
        for (GuiElement e : elements) if (e instanceof IntFieldElement && ((IntFieldElement) e).index() == index) return (IntFieldElement) e;
        return null;
    }
    public String title() { return title; }
    public boolean titleCentered() { return centerTitle; }
    public GuiTheme theme() {
        GuiTheme t = theme.get();
        return t == null ? GuiTheme.VANILLA : t;
    }
    public int xSize() { finish(); return xSize; }
    public int ySize() { finish(); return ySize; }
    public int playerInvLabelY() { finish(); return playerInvLabelY; }
    public ResourceLocation bgTexture() { return bgTexture; }
    public int bgW() { return bgW; }
    public int bgH() { return bgH; }

    private void finish() {
        if (finished) return;
        finished = true;

        int right = 0, bottom = 0;
        for (GuiElement e : elements) {
            right = Math.max(right, e.x() + e.width());
            bottom = Math.max(bottom, e.y() + e.height());
        }

        if (bgTexture != null) {
            // Fixed-art GUI: the texture dictates the window size; host places everything explicitly.
            xSize = bgW;
            ySize = bgH;
            return;
        }

        if (autoInv != null) {
            // Window at least vanilla-wide; centre the 162px-wide inventory.
            xSize = Math.max(176, right + 7);
            int invX = (xSize - 162) / 2;
            int labelY = bottom + 3;
            int invY = labelY + 11;
            elements.add(new InventoryElement(autoInv, invX, invY));
            elements.add(new HotbarElement(autoInv, invX, invY + 58));
            playerInvLabelY = labelY;
            bottom = invY + 58 + 18;
        } else {
            xSize = Math.max(176, right + 7);
        }

        ySize = Math.max(bottom + 7, 40); // never degenerate
    }
}
