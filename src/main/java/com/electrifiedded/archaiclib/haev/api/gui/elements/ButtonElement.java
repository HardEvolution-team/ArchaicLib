package com.electrifiedded.archaiclib.haev.api.gui.elements;

import com.electrifiedded.archaiclib.haev.api.gui.GuiElement;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * A clickable button. On click the screen sends the vanilla enchant-packet with {@code id}; the
 * container runs the matching builder action ({@code GuiBuilder.button(..., Runnable)}) or, for
 * legacy ids, routes to {@code ISyncedGuiHost.onButton(id, player)} on the server.
 *
 * <p>Looks: a 2-state texture (off at u=0, on at u=w, atlas {@code 2w x h}) when {@code texture} is
 * set; otherwise a procedural bevelled button with an optional caption and/or item icon. Procedural
 * buttons highlight on hover, sink while pressed and grey out when {@link #enabled} is false.
 * {@link Look#TOGGLE} adds an ON/OFF indicator lamp driven by {@code state}.
 */
public final class ButtonElement implements GuiElement {

    public enum Look { PLAIN, TOGGLE }

    private final int id;
    private final int x, y, w, h;
    private final ResourceLocation texture; // nullable
    private final int texW, texH;
    private BooleanSupplier state;           // nullable -> stateless button
    private final String label;             // nullable -> no caption
    private BooleanSupplier enabled;         // nullable -> always enabled
    private Supplier<ItemStack> icon;        // nullable -> no icon
    private Supplier<String> dynamicLabel;   // nullable -> static label
    private int altId = -1;                  // right-click id, -1 = none
    private Look look = Look.PLAIN;
    private BooleanSupplier highlight;       // nullable -> never highlighted

    public ButtonElement(int id, int x, int y, int w, int h,
                         ResourceLocation texture, int texW, int texH, BooleanSupplier state) {
        this(id, x, y, w, h, texture, texW, texH, state, null);
    }

    /** A procedural button with a text caption (no texture). */
    public ButtonElement(int id, int x, int y, int w, int h, String label) {
        this(id, x, y, w, h, null, 0, 0, null, label);
    }

    public ButtonElement(int id, int x, int y, int w, int h,
                         ResourceLocation texture, int texW, int texH, BooleanSupplier state, String label) {
        this.label = label;
        this.id = id;
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
        this.texture = texture;
        this.texW = texW;
        this.texH = texH;
        this.state = state;
    }

    // --- fluent configuration (inside buildGui) ---

    public ButtonElement enabled(BooleanSupplier enabled) { this.enabled = enabled; return this; }
    public ButtonElement icon(Supplier<ItemStack> icon) { this.icon = icon; return this; }
    public ButtonElement label(Supplier<String> label) { this.dynamicLabel = label; return this; }
    public ButtonElement altId(int altId) { this.altId = altId; return this; }
    public ButtonElement toggle(BooleanSupplier state) { this.state = state; this.look = Look.TOGGLE; return this; }
    /** Draw the button as "selected" (sunk body + accent frame) while {@code highlight} is true, e.g. a list choice. */
    public ButtonElement highlight(BooleanSupplier highlight) { this.highlight = highlight; return this; }

    @Override public Kind kind() { return Kind.BUTTON; }
    @Override public int x() { return x; }
    @Override public int y() { return y; }
    @Override public int width() { return w; }
    @Override public int height() { return h; }

    public int id() { return id; }
    public int altId() { return altId; }
    public ResourceLocation texture() { return texture; }
    public int texW() { return texW; }
    public int texH() { return texH; }
    public boolean on() { return state != null && state.getAsBoolean(); }
    public boolean isEnabled() { return enabled == null || enabled.getAsBoolean(); }
    public boolean isHighlighted() { return highlight != null && highlight.getAsBoolean(); }
    public Look look() { return look; }

    public String label() {
        if (dynamicLabel != null) {
            String s = dynamicLabel.get();
            return s == null ? "" : s;
        }
        return label;
    }

    public ItemStack icon() {
        if (icon == null) return ItemStack.EMPTY;
        ItemStack s = icon.get();
        return s == null ? ItemStack.EMPTY : s;
    }
}
