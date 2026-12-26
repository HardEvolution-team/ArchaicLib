package com.electrifiedded.archaiclib.haev.api.gui.elements;

import com.electrifiedded.archaiclib.haev.api.gui.GuiElement;
import net.minecraft.util.ResourceLocation;

import java.util.function.IntSupplier;

/** A static (optionally tinted) texture region drawn at ({@code x},{@code y}). */
public final class ImageElement implements GuiElement {

    private final int x, y, w, h;
    private final ResourceLocation texture;
    private final int u, v, texW, texH;
    private final IntSupplier tint; // nullable -> white

    public ImageElement(int x, int y, int w, int h, ResourceLocation texture, int u, int v, int texW, int texH,
                        IntSupplier tint) {
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
        this.texture = texture;
        this.u = u;
        this.v = v;
        this.texW = texW;
        this.texH = texH;
        this.tint = tint;
    }

    @Override public Kind kind() { return Kind.DECOR; }
    @Override public int x() { return x; }
    @Override public int y() { return y; }
    @Override public int width() { return w; }
    @Override public int height() { return h; }

    public ResourceLocation texture() { return texture; }
    public int u() { return u; }
    public int v() { return v; }
    public int texW() { return texW; }
    public int texH() { return texH; }
    public int tint() { return tint == null ? 0xFFFFFF : tint.getAsInt() & 0xFFFFFF; }
}
