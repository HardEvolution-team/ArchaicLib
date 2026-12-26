package com.electrifiedded.archaiclib.haev.example.ree.client;

import com.electrifiedded.archaiclib.haev.client.shader.ShaderProgram;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.IReloadableResourceManager;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.client.resources.IResourceManagerReloadListener;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * GLSL programs of the electrical effects. Independent of the world pipeline: they work with or
 * without it — with the HDR pipeline active they write bloomable HDR, otherwise they tone-map
 * themselves ({@code hdr} uniform).
 */
@SideOnly(Side.CLIENT)
public final class ReeShaders implements IResourceManagerReloadListener {

    public static final ReeShaders INSTANCE = new ReeShaders();

    public final ShaderProgram arc = new ShaderProgram("ree_arc", "ree/fx", "ree/arc", "");
    public final ShaderProgram glow = new ShaderProgram("ree_glow", "ree/fx", "ree/glow", "");
    public final ShaderProgram smoke = new ShaderProgram("ree_smoke", "ree/fx", "ree/smoke", "");
    public final ShaderProgram wire = new ShaderProgram("ree_wire", "ree/fx", "ree/wire", "");
    private boolean registered, loaded;

    private ReeShaders() {}

    public static void init() {
        if (INSTANCE.registered) return;
        INSTANCE.registered = true;
        ((IReloadableResourceManager) Minecraft.getMinecraft().getResourceManager()).registerReloadListener(INSTANCE);
    }

    @Override
    public void onResourceManagerReload(IResourceManager manager) {
        loaded = true;
        arc.load();
        glow.load();
        smoke.load();
        wire.load();
    }

    /** Compile on first use if the resource reload happened before we were listening. */
    public void ensureLoaded() {
        if (!loaded) onResourceManagerReload(null);
    }

    public boolean ready() { return arc.valid() && glow.valid() && smoke.valid() && wire.valid(); }

    /** Bind a program with the shared uniforms. */
    public static void bind(ShaderProgram p, float time, float gain) {
        p.bind();
        p.set1f("time", time);
        p.set1f("gain", gain);
        p.set1f("hdr", 0f);
    }
}
