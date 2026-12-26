package com.electrifiedded.archaiclib.haev.api.gui;

import com.electrifiedded.archaiclib.haev.api.gui.elements.SlotElement;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.ClickType;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.IContainerListener;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import net.minecraft.network.play.server.SPacketSetSlot;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.NonNullList;
import net.minecraft.util.math.BlockPos;

import java.util.Arrays;
import java.util.List;
import java.util.function.IntSupplier;

/**
 * Generic container built from an {@link IGuiHost}'s declared layout. Walks the elements, adds their
 * slots, derives shift-click routing from which slots the elements flagged as player slots, mirrors
 * synced values server&rarr;client and runs button actions on the server.
 *
 * <h3>Sync wire format</h3>
 * Every synced value is split into 16-bit words, one window property each (see {@link GuiSync}).
 * Property ids: first the legacy {@link ISyncedGuiHost} fields (2 words each — they are now full
 * 32-bit ints, the old short truncation is gone), then the builder's {@code sync*} slots in
 * declaration order. Only words that changed are sent.
 *
 * <p>ponytail: assumes player-inventory slots are contiguous and come last (they always do — the
 * builder appends them in {@code finish()}).
 */
public class ConstructedContainer extends Container {

    private final IGuiHost host;
    private final ISyncedGuiHost synced; // null if host isn't synced
    private final BlockPos pos;
    private final GuiBuilder layout;
    private final int firstPlayerSlot;

    // sync bookkeeping
    private final int legacyFields;
    private final int[] legacyValues;       // client: reassembled legacy ints
    private final List<GuiSync.Slot> slots;
    private final int[] wordSlot;           // word -> slot index (or -1 for legacy)
    private final int[] wordOffset;         // word -> word index inside its slot
    private final int[] scratch;
    private final int[] lastSent;

    // bulk slots
    private final boolean remote;
    private final IntSupplier[] bulkCounts; // slotNumber -> exact count (mirrored on the client), null for normal slots

    public ConstructedContainer(IGuiHost host, TileEntity tile, EntityPlayer player) {
        this(host, tile.getPos(), player);
    }

    /**
     * A container anchored at {@code pos} (reach-checked, 8 blocks), or — with {@code pos == null} — bound to
     * the player only (worn/held items, see {@link PlayerGuis}): then only {@link IGuiHost#isUsableBy} applies.
     */
    public ConstructedContainer(IGuiHost host, BlockPos pos, EntityPlayer player) {
        this.host = host;
        this.synced = host instanceof ISyncedGuiHost ? (ISyncedGuiHost) host : null;
        this.pos = pos;

        this.layout = new GuiBuilder(player.world.isRemote);
        host.buildGui(layout, player.inventory, player);

        int[] firstPlayer = {-1};
        SlotSink sink = (slot, playerSlot) -> {
            addSlotToContainer(slot);
            if (playerSlot && firstPlayer[0] < 0) firstPlayer[0] = slot.slotNumber;
        };
        for (GuiElement e : layout.elements()) {
            e.addSlots(sink);
        }
        this.firstPlayerSlot = firstPlayer[0] < 0 ? inventorySlots.size() : firstPlayer[0];

        // exact counts of bulk slots ride the property channel; the slot packet only carries the item kind
        this.remote = player.world.isRemote;
        this.bulkCounts = new IntSupplier[inventorySlots.size()];
        for (Slot s : inventorySlots) {
            if (s instanceof SlotElement.Compact) {
                bulkCounts[s.slotNumber] = layout.syncInt(() -> s.getStack().getCount());
            }
        }

        // word layout
        this.legacyFields = synced != null ? Math.max(0, synced.getSyncFieldCount()) : 0;
        this.legacyValues = new int[legacyFields];
        this.slots = layout.syncSlots();
        int words = legacyFields * 2;
        for (GuiSync.Slot s : slots) words += s.words();
        this.wordSlot = new int[words];
        this.wordOffset = new int[words];
        int w = 0;
        for (int i = 0; i < legacyFields * 2; i++, w++) {
            wordSlot[w] = -1;
            wordOffset[w] = i;
        }
        for (int si = 0; si < slots.size(); si++) {
            for (int k = 0; k < slots.get(si).words(); k++, w++) {
                wordSlot[w] = si;
                wordOffset[w] = k;
            }
        }
        this.scratch = new int[words];
        this.lastSent = new int[words];
        Arrays.fill(lastSent, 0); // the client mirror starts zeroed: zero words need no packet
    }

    /** The layout this container was built from (the client screen renders the same instance). */
    public GuiBuilder layout() {
        return layout;
    }

    public IGuiHost host() {
        return host;
    }

    /**
     * Exact item count of a bulk ({@link SlotElement.Compact}) slot. On the client the slot itself only
     * holds a 1-item placeholder, so this is the number to show. Normal slots return their stack count.
     */
    public int bulkCount(Slot slot) {
        int n = slot.slotNumber;
        if (n >= 0 && n < bulkCounts.length && bulkCounts[n] != null) {
            return slot.getHasStack() ? Math.max(1, bulkCounts[n].getAsInt()) : 0;
        }
        return slot.getStack().getCount();
    }

    @Override
    public boolean canInteractWith(EntityPlayer player) {
        return host.isUsableBy(player) && (pos == null || player.getDistanceSq(pos) <= 64.0);
    }

    // ------------------------------------------------------------------
    // Sync
    // ------------------------------------------------------------------

    @Override
    public void addListener(IContainerListener listener) {
        Arrays.fill(lastSent, 0); // a new viewer starts from a zeroed mirror
        super.addListener(listener);
    }

    /** Full-inventory sends (open, resync) carry 1-item placeholders for bulk slots; counts follow as words. */
    @Override
    public NonNullList<ItemStack> getInventory() {
        NonNullList<ItemStack> list = NonNullList.create();
        for (Slot s : inventorySlots) list.add(s instanceof SlotElement.Compact ? placeholder(s.getStack()) : s.getStack());
        Arrays.fill(lastSent, -1); // the receiver's mirror is now unknown: re-send every word next tick
        return list;
    }

    private static ItemStack placeholder(ItemStack stack) {
        if (stack.isEmpty()) return ItemStack.EMPTY;
        ItemStack p = stack.copy();
        p.setCount(1);
        return p;
    }

    private static boolean sameKind(ItemStack a, ItemStack b) {
        if (a.isEmpty() || b.isEmpty()) return a.isEmpty() == b.isEmpty();
        return ItemStack.areItemsEqual(a, b) && ItemStack.areItemStackTagsEqual(a, b);
    }

    @Override
    public void detectAndSendChanges() {
        // vanilla loop, except bulk slots: the slot packet writes the count as a byte, so they send only
        // the item kind (as a 1-item placeholder) and only when the kind changes; the count is a sync word
        for (int i = 0; i < inventorySlots.size(); i++) {
            Slot slot = inventorySlots.get(i);
            ItemStack cur = slot.getStack();
            ItemStack prev = inventoryItemStacks.get(i);
            if (slot instanceof SlotElement.Compact) {
                if (sameKind(prev, cur)) continue;
                ItemStack p = placeholder(cur);
                inventoryItemStacks.set(i, p);
                for (IContainerListener l : listeners) {
                    // direct packet: sendSlotContents is muted while a click is being confirmed
                    if (l instanceof EntityPlayerMP) ((EntityPlayerMP) l).connection.sendPacket(new SPacketSetSlot(windowId, i, p));
                    else l.sendSlotContents(this, i, p);
                }
            } else if (!ItemStack.areItemStacksEqual(prev, cur)) {
                boolean clientStackChanged = !ItemStack.areItemStacksEqualUsingNBTShareTag(prev, cur);
                prev = cur.isEmpty() ? ItemStack.EMPTY : cur.copy();
                inventoryItemStacks.set(i, prev);
                if (clientStackChanged) {
                    for (IContainerListener l : listeners) l.sendSlotContents(this, i, prev);
                }
            }
        }
        if (scratch.length == 0) return;

        int w = 0;
        for (int f = 0; f < legacyFields; f++) {
            int v = synced.getSyncField(f);
            scratch[w++] = v & 0xFFFF;
            scratch[w++] = (v >>> 16) & 0xFFFF;
        }
        for (GuiSync.Slot s : slots) {
            s.capture(scratch, w);
            w += s.words();
        }
        for (int i = 0; i < scratch.length; i++) {
            if (scratch[i] != lastSent[i]) {
                for (IContainerListener l : listeners) l.sendWindowProperty(this, i, scratch[i]);
                lastSent[i] = scratch[i];
            }
        }
    }

    @Override
    public void updateProgressBar(int id, int value) {
        if (id < 0 || id >= wordSlot.length) return;
        int v = value & 0xFFFF; // the packet sign-extends the short
        int si = wordSlot[id];
        if (si < 0) {
            int field = id >> 1;
            int cur = legacyValues[field];
            legacyValues[field] = (id & 1) == 0 ? (cur & 0xFFFF0000) | v : (cur & 0x0000FFFF) | (v << 16);
            if (synced != null) synced.setSyncField(field, legacyValues[field]);
        } else {
            slots.get(si).receive(wordOffset[id], v);
        }
    }

    // ------------------------------------------------------------------
    // Buttons
    // ------------------------------------------------------------------

    // int-field transfer: FIELD_HEADER, fieldIndex, 4 value bytes (big-endian), all as enchant packets
    private int fieldStage;      // 0 idle, 1 expect index, 2..5 value bytes
    private int fieldIndex;
    private int fieldValue;

    @Override
    public boolean enchantItem(EntityPlayer player, int id) {
        int raw = id & 0xFF;
        if (fieldStage > 0) {
            if (fieldStage == 1) {
                fieldIndex = raw;
                fieldValue = 0;
            } else {
                fieldValue = (fieldValue << 8) | raw;
            }
            if (++fieldStage > 5) {
                fieldStage = 0;
                List<java.util.function.IntConsumer> setters = layout.fieldSetters();
                if (fieldIndex < setters.size()) {
                    setters.get(fieldIndex).accept(layout.fieldClamp(fieldIndex, fieldValue));
                }
            }
            return true;
        }
        if (raw == GuiBuilder.FIELD_HEADER) {
            fieldStage = 1;
            return true;
        }
        int action = id - GuiBuilder.ACTION_BASE;
        List<Runnable> actions = layout.actions();
        if (action >= 0 && action < actions.size()) {
            actions.get(action).run();
            return true;
        }
        if (synced != null) {
            synced.onButton(id, player);
            return true;
        }
        return false;
    }

    // ------------------------------------------------------------------
    // Bulk slot clicks
    //
    // Bulk slots are server-authoritative: the client holds 1-item placeholders, so it can't predict
    // a click. It sends the click untouched and the server answers with a full resync. Every way of
    // taking items moves at most one vanilla stack (or what fits in the inventory) — never the
    // whole slot into the cursor.
    //
    //   LMB / RMB, empty cursor    take a stack / half a stack
    //   LMB / RMB, holding items   put all / one in (same item, up to the slot capacity)
    //   Shift+LMB / Shift+RMB      one stack / everything that fits into the inventory
    //   hotbar key                 one stack to that hotbar slot (or its stack into the slot)
    //   Q / Ctrl+Q                 drop one item / one stack
    // ------------------------------------------------------------------

    @Override
    public ItemStack slotClick(int slotId, int button, ClickType type, EntityPlayer player) {
        if (slotId >= 0 && slotId < inventorySlots.size() && inventorySlots.get(slotId) instanceof SlotElement.Ghost) {
            ghostClick(inventorySlots.get(slotId), type, player);
            return ItemStack.EMPTY;
        }
        boolean bulk = slotId >= 0 && slotId < inventorySlots.size() && inventorySlots.get(slotId) instanceof SlotElement.Compact;
        boolean handled = bulk && type != ClickType.CLONE && type != ClickType.QUICK_CRAFT;
        if (remote) return handled ? ItemStack.EMPTY : super.slotClick(slotId, button, type, player);

        long before = bulkFingerprint();
        ItemStack result = ItemStack.EMPTY;
        if (handled) {
            if (type != ClickType.PICKUP_ALL) bulkClick(inventorySlots.get(slotId), button, type, player);
            else result = super.slotClick(slotId, button, type, player);
        } else {
            result = super.slotClick(slotId, button, type, player);
        }
        // the client didn't (or couldn't correctly) predict this: push the truth, cursor included
        if ((handled || bulkFingerprint() != before) && player instanceof EntityPlayerMP) {
            ((EntityPlayerMP) player).sendContainerToPlayer(this);
        }
        return result;
    }

    /** Phantom slot: a plain click copies the cursor item into it (or clears it with an empty cursor). */
    private void ghostClick(Slot slot, ClickType type, EntityPlayer player) {
        if (type != ClickType.PICKUP && type != ClickType.QUICK_MOVE && type != ClickType.CLONE) return;
        ItemStack held = player.inventory.getItemStack();
        if (type == ClickType.PICKUP && !held.isEmpty()) {
            ItemStack copy = held.copy();
            copy.setCount(1);
            slot.putStack(copy);
        } else {
            slot.putStack(ItemStack.EMPTY);
        }
    }

    @Override
    public boolean canDragIntoSlot(Slot slot) {
        return !(slot instanceof SlotElement.Compact) && !(slot instanceof SlotElement.Ghost) && super.canDragIntoSlot(slot);
    }

    private long bulkFingerprint() {
        long h = 1;
        for (int i = 0; i < bulkCounts.length; i++) {
            if (bulkCounts[i] == null) continue;
            ItemStack s = inventorySlots.get(i).getStack();
            h = h * 31 + s.getCount();
            h = h * 31 + System.identityHashCode(s.getItem());
        }
        return h;
    }

    private void bulkClick(Slot slot, int button, ClickType type, EntityPlayer player) {
        InventoryPlayer inv = player.inventory;
        ItemStack stored = slot.getStack();
        boolean canTake = !stored.isEmpty() && slot.canTakeStack(player);
        switch (type) {
            case PICKUP: {
                ItemStack cursor = inv.getItemStack();
                if (cursor.isEmpty()) {
                    if (!canTake) return;
                    int stack = Math.min(stored.getCount(), stored.getMaxStackSize());
                    inv.setItemStack(take(slot, button == 0 ? stack : (stack + 1) / 2, player));
                } else {
                    insert(slot, cursor, button == 0 ? cursor.getCount() : 1);
                }
                return;
            }
            case QUICK_MOVE: {
                if (!canTake) return;
                int want = Math.min(stored.getCount(), button == 0 ? stored.getMaxStackSize() : Integer.MAX_VALUE);
                ItemStack moving = stored.copy();
                moving.setCount(want);
                merge(moving, firstPlayerSlot, inventorySlots.size(), true, false);
                int moved = want - moving.getCount();
                if (moved > 0) take(slot, moved, player);
                return;
            }
            case SWAP: {
                if (button < 0 || button > 8) return;
                ItemStack hot = inv.getStackInSlot(button);
                if (hot.isEmpty()) {
                    if (canTake) inv.setInventorySlotContents(button, take(slot, Math.min(stored.getCount(), stored.getMaxStackSize()), player));
                } else {
                    insert(slot, hot, hot.getCount());
                    if (hot.isEmpty()) inv.setInventorySlotContents(button, ItemStack.EMPTY);
                }
                return;
            }
            case THROW: {
                if (!canTake || !inv.getItemStack().isEmpty()) return;
                int n = button == 0 ? 1 : Math.min(stored.getCount(), stored.getMaxStackSize());
                player.dropItem(take(slot, n, player), true);
                return;
            }
            default:
        }
    }

    /** Remove {@code n} items from a slot without going through {@code decrStackSize} (which may cap). */
    private static ItemStack take(Slot slot, int n, EntityPlayer player) {
        ItemStack stored = slot.getStack();
        n = Math.min(n, stored.getCount());
        if (n <= 0) return ItemStack.EMPTY;
        ItemStack taken = stored.copy();
        taken.setCount(n);
        ItemStack rest = stored.copy();
        rest.shrink(n);
        slot.putStack(rest.isEmpty() ? ItemStack.EMPTY : rest);
        return slot.onTake(player, taken);
    }

    /** Move up to {@code amount} of {@code src} into a bulk slot, shrinking {@code src}. */
    private static void insert(Slot slot, ItemStack src, int amount) {
        if (src.isEmpty() || amount <= 0 || !slot.isItemValid(src)) return;
        ItemStack stored = slot.getStack();
        if (!stored.isEmpty() && !sameKind(stored, src)) return;
        long room = (long) slot.getItemStackLimit(src) - stored.getCount();
        int n = (int) Math.min(Math.min(amount, src.getCount()), room);
        if (n <= 0) return;
        ItemStack next = (stored.isEmpty() ? src : stored).copy();
        next.setCount(stored.getCount() + n);
        slot.putStack(next);
        src.shrink(n);
    }

    /**
     * {@code mergeItemStack} that understands bulk slots: they fill to their own capacity (not the
     * item's max stack size), normal slots to {@code min(slot limit, max stack size)} — vanilla's merge
     * uses the bare slot limit for empty slots, which would put 64 ender pearls into one. Existing stacks
     * are topped up first, then empty slots. Shrinks {@code src}; returns true if anything moved.
     */
    private boolean merge(ItemStack src, int from, int to, boolean reverse, boolean intoBulk) {
        boolean moved = false;
        for (int pass = 0; pass < 2 && !src.isEmpty(); pass++) {
            for (int k = 0; k < to - from && !src.isEmpty(); k++) {
                Slot t = inventorySlots.get(reverse ? to - 1 - k : from + k);
                boolean bulk = t instanceof SlotElement.Compact;
                if (bulk && !intoBulk) continue;
                ItemStack cur = t.getStack();
                if (pass == 0 ? cur.isEmpty() || !sameKind(cur, src) : !cur.isEmpty()) continue;
                if (!t.isItemValid(src)) continue;
                long cap = bulk ? t.getItemStackLimit(src) : Math.min(t.getItemStackLimit(src), src.getMaxStackSize());
                int n = (int) Math.min(src.getCount(), cap - cur.getCount());
                if (n <= 0) continue;
                ItemStack next = (cur.isEmpty() ? src : cur).copy();
                next.setCount(cur.getCount() + n);
                t.putStack(next);
                src.shrink(n);
                moved = true;
            }
        }
        return moved;
    }

    private boolean bulkAccepts(ItemStack stack) {
        for (int i = 0; i < firstPlayerSlot; i++) {
            Slot t = inventorySlots.get(i);
            if (t instanceof SlotElement.Compact && t.isItemValid(stack) && (!t.getHasStack() || sameKind(t.getStack(), stack))) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------
    // Shift-click
    // ------------------------------------------------------------------

    @Override
    public ItemStack transferStackInSlot(EntityPlayer player, int index) {
        ItemStack result = ItemStack.EMPTY;
        Slot slot = inventorySlots.get(index);
        if (slot == null || !slot.getHasStack()) return result;

        ItemStack stack = slot.getStack();
        result = stack.copy();

        int size = inventorySlots.size();
        boolean clickedMachine = index < firstPlayerSlot;
        if (clickedMachine) {
            // machine -> player (hotbar last, like vanilla)
            if (!mergeItemStack(stack, firstPlayerSlot, size, true)) return ItemStack.EMPTY;
        } else {
            // player -> machine (slot filters decide where it may go). The client skips bulk slots: it only
            // has placeholders there, the server does the real merge and resyncs (see slotClick).
            if (!merge(stack, 0, firstPlayerSlot, false, !remote)) {
                // the server would put it into a bulk slot; don't mispredict a hotbar shuffle meanwhile
                if (remote && bulkAccepts(stack)) return ItemStack.EMPTY;
                // fall back: shuffle between main inventory and hotbar, vanilla style
                int hotbarStart = size - 9;
                if (index < hotbarStart) {
                    if (!mergeItemStack(stack, hotbarStart, size, false)) return ItemStack.EMPTY;
                } else if (!mergeItemStack(stack, firstPlayerSlot, hotbarStart, false)) {
                    return ItemStack.EMPTY;
                }
            }
        }

        if (stack.isEmpty()) slot.putStack(ItemStack.EMPTY);
        else slot.onSlotChanged();

        if (stack.getCount() == result.getCount()) return ItemStack.EMPTY;
        slot.onTake(player, stack);
        return result;
    }
}
