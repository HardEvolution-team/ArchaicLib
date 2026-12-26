package com.electrifiedded.archaiclib.haev.api.ree.part;

import com.electrifiedded.archaiclib.haev.api.ree.network.CircuitAssembler;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * One placed part: which definition, where (origin cell in GLOBAL pixel coordinates — a part may lie
 * across block seams), how it is turned, its parameter values, persistent physical state, and the
 * last solved readouts. Server-authoritative; clients get a {@link #writeClientNbt} view.
 */
public final class PartInstance implements PartVisual, PartShapeView {

    private final int id;
    private final PartDefinition def;
    private final int ogx, ogy, ogz;
    private final EnumFacing right, outward;
    private final double[] params;
    private final double[] state;

    private boolean toggled = true;
    private boolean burned;
    /** Set by a definition during {@code onSolved} for a non-thermal death (overvoltage, polarity). */
    private boolean failRequested;
    private double temperatureC = PartThermal.AMBIENT_C;

    // Readouts of the last solve (not persisted).
    private double volts, amps, watts, glow;
    public static final int MAX_EXTRAS = 6;
    private final double[] extras = new double[MAX_EXTRAS];
    /** Number of internal sub-components that have failed (schematic modules). */
    private int faults;
    private boolean powered;

    // Per-solve component indices written by stamp (not persisted).
    private final int[] comps = new int[8];

    public PartInstance(int id, PartDefinition def, int ogx, int ogy, int ogz,
                        EnumFacing right, EnumFacing outward, double[] params) {
        this.id = id;
        this.def = def;
        this.ogx = ogx;
        this.ogy = ogy;
        this.ogz = ogz;
        this.right = right;
        this.outward = outward;
        List<PartParam> defs = def.params();
        this.params = new double[defs.size()];
        for (int i = 0; i < defs.size(); i++) {
            double v = params != null && i < params.length ? params[i] : defs.get(i).defaultValue();
            this.params[i] = defs.get(i).sanitize(v);
        }
        this.state = new double[def.stateSize()];
        Arrays.fill(comps, -1);
    }

    @Override public int id() { return id; }
    @Override public PartDefinition def() { return def; }
    @Override public int originX() { return ogx; }
    @Override public int originY() { return ogy; }
    @Override public int originZ() { return ogz; }
    @Override public EnumFacing right() { return right; }
    @Override public EnumFacing outward() { return outward; }

    // ---- geometry ----

    /** Global pixel coordinates of local cell {@code local}. */
    @Override
    public int[] globalCell(int[] local) {
        int[] o = PartGeometry.cellOffset(right, outward, local);
        return new int[]{ogx + o[0], ogy + o[1], ogz + o[2]};
    }

    public static BlockPos blockOf(int[] g) {
        return new BlockPos(Math.floorDiv(g[0], 16), Math.floorDiv(g[1], 16), Math.floorDiv(g[2], 16));
    }

    public static long cellKey(int[] g) {
        return CircuitAssembler.cellKey(blockOf(g).toLong(),
                Math.floorMod(g[0], 16), Math.floorMod(g[1], 16), Math.floorMod(g[2], 16));
    }

    public List<int[]> pinCells() {
        List<int[]> out = new ArrayList<>();
        for (PartDefinition.Pin p : def.pins()) out.add(globalCell(p.cell()));
        return out;
    }

    public List<int[]> bodyCellsGlobal() {
        List<int[]> out = new ArrayList<>();
        for (int[] c : def.bodyCells()) out.add(globalCell(c));
        return out;
    }

    /** Centre of the part's body in world coordinates (for effects, distance checks). */
    public double[] worldCentre() {
        double sx = 0, sy = 0, sz = 0;
        List<int[]> cells = def.allCells();
        for (int[] c : cells) {
            int[] g = globalCell(c);
            sx += g[0] + 0.5; sy += g[1] + 0.5; sz += g[2] + 0.5;
        }
        int n = Math.max(1, cells.size());
        return new double[]{sx / n / 16.0, sy / n / 16.0, sz / n / 16.0};
    }

    // ---- params / state ----

    @Override public double param(int index) { return index >= 0 && index < params.length ? params[index] : 0; }
    public void setParam(int index, double v) {
        if (index >= 0 && index < params.length) params[index] = def.params().get(index).sanitize(v);
    }
    public double[] params() { return params.clone(); }

    public double state(int i) { return i >= 0 && i < state.length ? state[i] : 0; }
    public void setState(int i, double v) { if (i >= 0 && i < state.length && Double.isFinite(v)) state[i] = v; }

    @Override public boolean toggled() { return toggled; }
    public void setToggled(boolean t) { toggled = t; }
    @Override public boolean burned() { return burned; }
    public void setBurned(boolean b) { burned = b; }

    /** Destroy this part at the end of the current solve (overvoltage, reverse polarity…). */
    public void requestFailure() { failRequested = true; }

    /** Consume a pending failure request. */
    public boolean takeFailureRequest() {
        boolean r = failRequested;
        failRequested = false;
        return r;
    }
    @Override public double temperatureC() { return temperatureC; }
    public void setTemperatureC(double t) { if (Double.isFinite(t)) temperatureC = t; }
    @Override public double glow() { return glow; }
    public void setGlow(double g) {
        glow = Double.isFinite(g) ? Math.max(0, g) : 0;
        java.util.Arrays.fill(glowCh, 0);
        glowCh[0] = glow;
    }

    private final double[] glowCh = new double[GLOW_CHANNELS];

    @Override public double glow(int ch) { return ch >= 0 && ch < GLOW_CHANNELS ? glowCh[ch] : 0; }

    /** Set per-channel brightness; {@link #glow()} becomes the brightest channel. */
    public void setGlowChannels(double[] ch) {
        double max = 0;
        for (int i = 0; i < GLOW_CHANNELS; i++) {
            double v = i < ch.length && Double.isFinite(ch[i]) ? Math.max(0, ch[i]) : 0;
            glowCh[i] = v;
            max = Math.max(max, v);
        }
        glow = max;
    }

    // ---- readouts ----

    /** RMS voltage across the part, RMS current through it, and average power it dissipates. */
    public void setReadout(double volts, double amps, double watts) {
        this.volts = volts;
        this.amps = amps;
        this.watts = watts;
        this.powered = Math.abs(amps) > 1e-9 || Math.abs(volts) > 1e-6;
    }

    public int faults() { return faults; }
    public void setFaults(int n) { faults = Math.max(0, n); }

    public void setExtra(int i, double v) { if (i >= 0 && i < extras.length) extras[i] = v; }
    public double extra(int i) { return i >= 0 && i < extras.length ? extras[i] : 0; }
    public double volts() { return volts; }
    public double amps() { return amps; }
    public double watts() { return watts; }
    public boolean powered() { return powered; }

    /** Clear readouts (part not in any energized grid). */
    public void clearReadout() {
        volts = amps = watts = 0;
        powered = false;
        setGlow(0);
    }

    // ---- per-solve component bookkeeping ----

    public void setComp(int slot, int componentIndex) { comps[slot] = componentIndex; }
    public int comp(int slot) { return comps[slot]; }
    public void clearComps() { Arrays.fill(comps, -1); }

    // ---- NBT ----

    public NBTTagCompound writeToNBT() {
        NBTTagCompound t = writeClientNbt();
        NBTTagCompound s = new NBTTagCompound();
        for (int i = 0; i < state.length; i++) s.setDouble("s" + i, state[i]);
        t.setTag("State", s);
        return t;
    }

    /** The client-visible view: identity, geometry, params, visual state. */
    public NBTTagCompound writeClientNbt() {
        NBTTagCompound t = new NBTTagCompound();
        t.setInteger("id", id);
        t.setString("def", def.id());
        t.setIntArray("o", new int[]{ogx, ogy, ogz});
        t.setByte("r", (byte) right.getIndex());
        t.setByte("u", (byte) outward.getIndex());
        NBTTagCompound p = new NBTTagCompound();
        for (int i = 0; i < params.length; i++) p.setDouble("p" + i, params[i]);
        t.setTag("Params", p);
        t.setBoolean("tog", toggled);
        t.setBoolean("burn", burned);
        t.setFloat("temp", (float) temperatureC);
        t.setFloat("glow", (float) glow);
        int[] ch = new int[GLOW_CHANNELS];
        for (int i = 0; i < GLOW_CHANNELS; i++) ch[i] = Float.floatToIntBits((float) glowCh[i]);
        t.setIntArray("glowCh", ch);
        return t;
    }

    /** Rebuild from {@link #writeToNBT}; null if the definition is unknown or geometry invalid. */
    public static PartInstance readFromNBT(NBTTagCompound t) {
        PartDefinition def = PartRegistry.get(t.getString("def"));
        if (def == null) return null;
        int[] o = t.getIntArray("o");
        if (o.length != 3) return null;
        EnumFacing r = EnumFacing.byIndex(t.getByte("r"));
        EnumFacing u = EnumFacing.byIndex(t.getByte("u"));
        if (!PartGeometry.valid(r, u)) return null;
        NBTTagCompound p = t.getCompoundTag("Params");
        double[] params = new double[def.params().size()];
        for (int i = 0; i < params.length; i++) {
            params[i] = p.hasKey("p" + i) ? p.getDouble("p" + i) : def.params().get(i).defaultValue();
        }
        PartInstance inst = new PartInstance(t.getInteger("id"), def, o[0], o[1], o[2], r, u, params);
        inst.toggled = !t.hasKey("tog") || t.getBoolean("tog");
        inst.burned = t.getBoolean("burn");
        inst.temperatureC = t.hasKey("temp") ? t.getFloat("temp") : PartThermal.AMBIENT_C;
        NBTTagCompound s = t.getCompoundTag("State");
        for (int i = 0; i < inst.state.length; i++) if (s.hasKey("s" + i)) inst.state[i] = s.getDouble("s" + i);
        return inst;
    }
}
