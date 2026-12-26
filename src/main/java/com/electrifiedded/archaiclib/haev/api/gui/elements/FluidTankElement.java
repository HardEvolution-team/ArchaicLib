package com.electrifiedded.archaiclib.haev.api.gui.elements;

import com.electrifiedded.archaiclib.haev.api.gui.GuiElement;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fluids.FluidTank;

import java.util.function.Supplier;

/**
 * A fluid tank with a hover tooltip. Two render modes:
 * <ul>
 *   <li><b>procedural</b> (default): dark background + fluid fill + gray border;</li>
 *   <li><b>textured</b>: a tank-body frame, the fluid masked to an inner window, then an overlay
 *       (glass) frame on top — the old quarry {@code fluid_tanks.png} look. Use {@link #skinned}.</li>
 * </ul>
 * The tank is read live via {@code supplier} so a field-synced client tile renders correctly.
 */
public final class FluidTankElement implements GuiElement {

    private final int x, y, w, h;
    private final Supplier<FluidTank> tank;
    private final String label;

    // Optional texture skin (null => procedural). UVs are into a texW x texH texture.
    private final ResourceLocation texture;
    private final int bgU, bgV;                          // tank-body frame src (drawn at element size)
    private final int fluidDX, fluidDY, fluidW, fluidH;  // inner fluid window, relative to element
    private final int overlayU, overlayV;                // overlay src (< 0 => none)
    private final int overlayDX, overlayDY, overlayW, overlayH; // overlay dest offset + size
    private final int texW, texH;

    public FluidTankElement(int x, int y, int w, int h, String label, Supplier<FluidTank> tank) {
        this(x, y, w, h, label, tank, null, 0, 0, 0, 0, w, h, -1, -1, 0, 0, 0, 0, 0, 0);
    }

    private FluidTankElement(int x, int y, int w, int h, String label, Supplier<FluidTank> tank,
                             ResourceLocation texture, int bgU, int bgV,
                             int fluidDX, int fluidDY, int fluidW, int fluidH,
                             int overlayU, int overlayV, int overlayDX, int overlayDY, int overlayW, int overlayH,
                             int texW, int texH) {
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
        this.label = label;
        this.tank = tank;
        this.texture = texture;
        this.bgU = bgU;
        this.bgV = bgV;
        this.fluidDX = fluidDX;
        this.fluidDY = fluidDY;
        this.fluidW = fluidW;
        this.fluidH = fluidH;
        this.overlayU = overlayU;
        this.overlayV = overlayV;
        this.overlayDX = overlayDX;
        this.overlayDY = overlayDY;
        this.overlayW = overlayW;
        this.overlayH = overlayH;
        this.texW = texW;
        this.texH = texH;
    }

    /**
     * A textured tank. Draw order: body frame {@code (bgU,bgV)} at element size; fluid into the inner
     * window {@code (fluidDX,fluidDY,fluidW,fluidH)} (relative to element top-left); then the overlay
     * {@code (overlayU,overlayV)} of size {@code (overlayW,overlayH)} at {@code (overlayDX,overlayDY)}
     * relative to the element ({@code overlayU < 0} skips it).
     */
    public static FluidTankElement skinned(int x, int y, int w, int h, String label, Supplier<FluidTank> tank,
                                           ResourceLocation texture, int bgU, int bgV,
                                           int fluidDX, int fluidDY, int fluidW, int fluidH,
                                           int overlayU, int overlayV, int overlayDX, int overlayDY, int overlayW, int overlayH,
                                           int texW, int texH) {
        return new FluidTankElement(x, y, w, h, label, tank, texture, bgU, bgV,
                fluidDX, fluidDY, fluidW, fluidH, overlayU, overlayV, overlayDX, overlayDY, overlayW, overlayH, texW, texH);
    }

    // The shared quarry-style tank art (white body @U=3 / black body @U=40, glass overlay @U=22).
    private static final ResourceLocation TANK_ART =
            new ResourceLocation("archaiclib", "textures/gui/gui_parts/fluid_tanks.png");

    /** Default WHITE tank (19x54) — the quarry coolant look. Standard fluid-storage element. */
    public static FluidTankElement white(int x, int y, String label, Supplier<FluidTank> tank) {
        return skinned(x, y, 19, 54, label, tank, TANK_ART, 3, 4, 4, 4, 12, 47, 22, 4, 2, 0, 18, 54, 63, 63);
    }

    /** Default BLACK tank (20x55) — the quarry output look. */
    public static FluidTankElement black(int x, int y, String label, Supplier<FluidTank> tank) {
        return skinned(x, y, 20, 55, label, tank, TANK_ART, 40, 4, 4, 4, 12, 47, 22, 4, 2, 0, 18, 54, 63, 63);
    }

    @Override public Kind kind() { return Kind.TANK; }
    @Override public int x() { return x; }
    @Override public int y() { return y; }
    @Override public int width() { return w; }
    @Override public int height() { return h; }

    public FluidTank tank() { return tank.get(); }
    public String label() { return label; }

    public boolean textured() { return texture != null; }
    public ResourceLocation texture() { return texture; }
    public int bgU() { return bgU; }
    public int bgV() { return bgV; }
    public int fluidDX() { return fluidDX; }
    public int fluidDY() { return fluidDY; }
    public int fluidW() { return fluidW; }
    public int fluidH() { return fluidH; }
    public boolean hasOverlay() { return overlayU >= 0; }
    public int overlayU() { return overlayU; }
    public int overlayV() { return overlayV; }
    public int overlayDX() { return overlayDX; }
    public int overlayDY() { return overlayDY; }
    public int overlayW() { return overlayW; }
    public int overlayH() { return overlayH; }
    public int texW() { return texW; }
    public int texH() { return texH; }
}
