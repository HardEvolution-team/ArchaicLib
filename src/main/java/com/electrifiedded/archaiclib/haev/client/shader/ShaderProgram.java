package com.electrifiedded.archaiclib.haev.client.shader;

import com.electrifiedded.archaiclib.haev.HaevModule;
import com.electrifiedded.archaiclib.haev.Tags;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;

import java.io.InputStream;
import java.nio.FloatBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * A GLSL program loaded from {@code assets/archaiclib/shaders/<vsh>.vsh} and {@code <fsh>.fsh}.
 * Compile/link errors are logged once and leave the program {@link #valid() invalid} — every effect
 * using it then simply switches itself off instead of breaking rendering. Sources may
 * {@code #include "file.glsl"} other files relative to the shader folder (each file at most once).
 * Uniform locations are cached.
 */
@SideOnly(Side.CLIENT)
public final class ShaderProgram {

    /** Development: {@code -Darchaiclib.shaderDir=<src/.../shaders>} reads sources from disk, F3+T recompiles them. */
    private static final String DEV = System.getProperty("archaiclib.shaderDir");

    private static final FloatBuffer MATRIX = BufferUtils.createFloatBuffer(16);

    private final String name, vsh, fsh, defines;
    private int program;
    private boolean valid;
    private final Map<String, Integer> uniforms = new HashMap<>();

    public ShaderProgram(String name) { this(name, name, name, ""); }

    public ShaderProgram(String name, String defines) { this(name, name, name, defines); }

    public ShaderProgram(String name, String vsh, String fsh, String defines) {
        this.name = name;
        this.vsh = vsh;
        this.fsh = fsh;
        this.defines = defines;
    }

    public String name() { return name; }

    public boolean valid() { return valid; }

    /** (Re)compile from resources. */
    public void load() {
        delete();
        try {
            String vs = read(vsh + ".vsh", new HashSet<>()), fs = read(fsh + ".fsh", new HashSet<>());
            int v = compile(GL20.GL_VERTEX_SHADER, inject(vs), vsh + ".vsh");
            int f = compile(GL20.GL_FRAGMENT_SHADER, inject(fs), fsh + ".fsh");
            if (v == 0 || f == 0) {
                if (v != 0) GL20.glDeleteShader(v);
                if (f != 0) GL20.glDeleteShader(f);
                return;
            }
            int p = GL20.glCreateProgram();
            GL20.glAttachShader(p, v);
            GL20.glAttachShader(p, f);
            GL20.glLinkProgram(p);
            GL20.glDeleteShader(v);
            GL20.glDeleteShader(f);
            if (GL20.glGetProgrami(p, GL20.GL_LINK_STATUS) == GL11.GL_FALSE) {
                HaevModule.LOGGER.error("[Shaders] link {} failed: {}", name, GL20.glGetProgramInfoLog(p, 4096));
                GL20.glDeleteProgram(p);
                return;
            }
            program = p;
            valid = true;
        } catch (Exception e) {
            HaevModule.LOGGER.error("[Shaders] load {} failed", name, e);
        }
    }

    /** Inserts {@link #defines} after the {@code #version} line; a leading {@code #version} in them replaces it. */
    private String inject(String src) {
        if (defines.isEmpty()) return src;
        String defs = defines;
        int nl = src.startsWith("#version") ? src.indexOf('\n') + 1 : 0;
        String version = src.substring(0, nl);
        if (defs.startsWith("#version")) {
            int end = defs.indexOf('\n');
            version = (end < 0 ? defs : defs.substring(0, end)) + "\n";
            defs = end < 0 ? "" : defs.substring(end + 1);
        }
        return version + defs + "\n" + src.substring(nl);
    }

    private static String read(String file, Set<String> included) throws Exception {
        ResourceLocation rl = new ResourceLocation(Tags.MOD_ID, "shaders/" + file);
        try (InputStream in = DEV == null ? Minecraft.getMinecraft().getResourceManager().getResource(rl).getInputStream()
                : java.nio.file.Files.newInputStream(java.nio.file.Paths.get(DEV, file))) {
            String s = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            StringBuilder out = new StringBuilder();
            for (String line : s.split("\n", -1)) {
                String t = line.trim();
                if (t.startsWith("#include")) {
                    String inc = t.substring(t.indexOf('"') + 1, t.lastIndexOf('"'));
                    if (included.add(inc)) out.append(read(inc, included)).append('\n');
                } else out.append(line).append('\n');
            }
            return out.toString();
        }
    }

    private static int compile(int type, String src, String label) {
        int s = GL20.glCreateShader(type);
        GL20.glShaderSource(s, src);
        GL20.glCompileShader(s);
        if (GL20.glGetShaderi(s, GL20.GL_COMPILE_STATUS) == GL11.GL_FALSE) {
            HaevModule.LOGGER.error("[Shaders] compile {} failed: {}", label, GL20.glGetShaderInfoLog(s, 8192));
            GL20.glDeleteShader(s);
            return 0;
        }
        return s;
    }

    // Through OpenGlHelper so render mods that shadow GL state (e.g. Exterminatus) see our program.
    public void bind() { if (valid) OpenGlHelper.glUseProgram(program); }

    public static void unbind() { OpenGlHelper.glUseProgram(0); }

    public int uniform(String n) {
        return uniforms.computeIfAbsent(n, k -> GL20.glGetUniformLocation(program, k));
    }

    public void set1i(String n, int v) { int l = uniform(n); if (l >= 0) GL20.glUniform1i(l, v); }
    public void set3i(String n, int a, int b, int c) { int l = uniform(n); if (l >= 0) GL20.glUniform3i(l, a, b, c); }
    public void set1f(String n, float v) { int l = uniform(n); if (l >= 0) GL20.glUniform1f(l, v); }
    public void set2f(String n, float a, float b) { int l = uniform(n); if (l >= 0) GL20.glUniform2f(l, a, b); }
    public void set3f(String n, float a, float b, float c) { int l = uniform(n); if (l >= 0) GL20.glUniform3f(l, a, b, c); }
    public void set3f(String n, float[] v) { set3f(n, v[0], v[1], v[2]); }
    public void set4f(String n, float a, float b, float c, float d) { int l = uniform(n); if (l >= 0) GL20.glUniform4f(l, a, b, c, d); }

    public void setMatrix4(String n, float[] m) {
        int l = uniform(n);
        if (l < 0) return;
        MATRIX.clear();
        MATRIX.put(m, 0, 16).flip();
        GL20.glUniformMatrix4(l, false, MATRIX);
    }

    /** Upper-left 3x3 of a column-major 4x4. */
    public void setMatrix3(String n, float[] m) {
        int l = uniform(n);
        if (l < 0) return;
        MATRIX.clear();
        MATRIX.put(m[0]).put(m[1]).put(m[2]).put(m[4]).put(m[5]).put(m[6]).put(m[8]).put(m[9]).put(m[10]).flip();
        GL20.glUniformMatrix3(l, false, MATRIX);
    }

    public void delete() {
        if (program != 0) GL20.glDeleteProgram(program);
        program = 0;
        valid = false;
        uniforms.clear();
    }
}
