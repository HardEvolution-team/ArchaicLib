package com.electrifiedded.archaiclib.haev.example.ree.part.client;

import com.electrifiedded.archaiclib.haev.api.ree.part.PartDefinition;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartGeometry;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartRegistry;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartShapeView;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartThermal;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartVisual;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumFacing;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/** The client's view of one placed part (from {@code PartInstance#writeClientNbt}). */
@SideOnly(Side.CLIENT)
public final class ClientPart implements PartVisual, PartShapeView {

    final int id;
    final PartDefinition def;
    final int ogx, ogy, ogz;
    final EnumFacing right, outward;
    final double[] params;
    boolean toggled, burned;
    double temperatureC = PartThermal.AMBIENT_C;
    double glow;
    final double[] glowCh = new double[GLOW_CHANNELS];

    private ClientPart(int id, PartDefinition def, int ogx, int ogy, int ogz, EnumFacing right,
                       EnumFacing outward, double[] params) {
        this.id = id;
        this.def = def;
        this.ogx = ogx;
        this.ogy = ogy;
        this.ogz = ogz;
        this.right = right;
        this.outward = outward;
        this.params = params;
    }

    static ClientPart fromNbt(NBTTagCompound t) {
        PartDefinition def = PartRegistry.get(t.getString("def"));
        int[] o = t.getIntArray("o");
        if (def == null || o.length != 3) return null;
        EnumFacing r = EnumFacing.byIndex(t.getByte("r"));
        EnumFacing u = EnumFacing.byIndex(t.getByte("u"));
        if (!PartGeometry.valid(r, u)) return null;
        NBTTagCompound p = t.getCompoundTag("Params");
        double[] params = new double[def.params().size()];
        for (int i = 0; i < params.length; i++) {
            params[i] = p.hasKey("p" + i) ? p.getDouble("p" + i) : def.params().get(i).defaultValue();
        }
        ClientPart c = new ClientPart(t.getInteger("id"), def, o[0], o[1], o[2], r, u, params);
        c.toggled = t.getBoolean("tog");
        c.burned = t.getBoolean("burn");
        c.temperatureC = t.getFloat("temp");
        c.glow = t.getFloat("glow");
        int[] ch = t.getIntArray("glowCh");
        for (int i = 0; i < Math.min(ch.length, GLOW_CHANNELS); i++) c.glowCh[i] = Float.intBitsToFloat(ch[i]);
        if (ch.length == 0) c.glowCh[0] = c.glow;
        return c;
    }

    @Override public int id() { return id; }
    @Override public PartDefinition def() { return def; }
    @Override public int originX() { return ogx; }
    @Override public int originY() { return ogy; }
    @Override public int originZ() { return ogz; }
    @Override public EnumFacing right() { return right; }
    @Override public EnumFacing outward() { return outward; }

    @Override public double param(int index) { return index >= 0 && index < params.length ? params[index] : 0; }
    @Override public boolean toggled() { return toggled; }
    @Override public boolean burned() { return burned; }
    @Override public double temperatureC() { return temperatureC; }
    @Override public double glow() { return glow; }
    @Override public double glow(int ch) { return ch >= 0 && ch < GLOW_CHANNELS ? glowCh[ch] : 0; }
}
