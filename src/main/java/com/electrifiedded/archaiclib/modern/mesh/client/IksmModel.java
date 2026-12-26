package com.electrifiedded.archaiclib.modern.mesh.client;

import com.electrifiedded.archaiclib.modern.mesh.IksmMesh;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.renderer.vertex.VertexFormat;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * An {@link IksmMesh} from a resource pack that can be drawn: {@code mesh.skin(pose.world)}, {@link #upload()},
 * then {@link #draw} / {@link #drawGlow} as often as needed. The shared vertices are sent once per pose and indexed,
 * in the plain entity vertex format, so lighting, fog and entity shaders treat it like any model.
 */
@SideOnly(Side.CLIENT)
public final class IksmModel {
    private static final VertexFormat FORMAT = DefaultVertexFormats.POSITION_TEX_COLOR_NORMAL;
    private static final Map<ResourceLocation, IksmModel> CACHE = new HashMap<>();
    private static final Set<Integer> FILTERED = new HashSet<>();

    public final IksmMesh mesh;
    private final ByteBuffer vertices;
    private final IntBuffer all;
    private final Map<ResourceLocation, IntBuffer> glow = new HashMap<>();
    private int color;

    /** cached; throws when the file is missing or broken */
    public static IksmModel get(ResourceLocation id) {
        return CACHE.computeIfAbsent(id, k -> {
            try (InputStream in = Minecraft.getMinecraft().getResourceManager().getResource(k).getInputStream()) {
                return new IksmModel(IksmMesh.read(in));
            } catch (Exception e) {
                throw new IllegalStateException("cannot load mesh " + k, e);
            }
        });
    }

    private IksmModel(IksmMesh mesh) {
        this.mesh = mesh;
        int size = FORMAT.getSize();
        vertices = ByteBuffer.allocateDirect(mesh.vertices() * size).order(ByteOrder.nativeOrder());
        for (int v = 0; v < mesh.vertices(); v++) {
            vertices.putFloat(v * size + 12, mesh.uv[v * 2]);
            vertices.putFloat(v * size + 16, mesh.uv[v * 2 + 1]);
        }
        all = ints(mesh.indices, mesh.indices.length);
        tint(1, 1, 1);
    }

    private static IntBuffer ints(int[] a, int n) {
        IntBuffer b = ByteBuffer.allocateDirect(Math.max(1, n) * 4).order(ByteOrder.nativeOrder()).asIntBuffer();
        b.put(a, 0, n).flip();
        return b;
    }

    /** takes the last skinned pose */
    public void upload() {
        int size = FORMAT.getSize();
        float[] p = mesh.outPos, n = mesh.outNrm;
        for (int v = 0, o = 0, a = 0; v < mesh.vertices(); v++, o += size, a += 3) {
            vertices.putFloat(o, p[a]).putFloat(o + 4, p[a + 1]).putFloat(o + 8, p[a + 2]);
            vertices.put(o + 24, (byte) (n[a] * 127)).put(o + 25, (byte) (n[a + 1] * 127)).put(o + 26, (byte) (n[a + 2] * 127));
        }
    }

    private void tint(float r, float g, float b) {
        int c = (int) (b * 255) << 16 | (int) (g * 255) << 8 | (int) (r * 255);
        if (c == color) return;
        color = c;
        int size = FORMAT.getSize();
        for (int v = 0; v < mesh.vertices(); v++) {
            int o = v * size + 20;
            vertices.put(o, (byte) c).put(o + 1, (byte) (c >> 8)).put(o + 2, (byte) (c >> 16)).put(o + 3, (byte) 255);
        }
    }

    public void draw(ResourceLocation texture, float r, float g, float b) {
        tint(r, g, b);
        bind(texture);
        emit(all);
    }

    /** only the triangles that have something in the (mostly black) glow texture */
    public void drawGlow(ResourceLocation texture, float strength) {
        tint(strength, strength, strength);
        IntBuffer lit = glow.computeIfAbsent(texture, this::litTriangles);
        bind(texture);
        if (lit.limit() > 0) emit(lit);
    }

    private IntBuffer litTriangles(ResourceLocation texture) {
        int[] idx = mesh.indices, out = new int[idx.length];
        int n = 0;
        try (InputStream in = Minecraft.getMinecraft().getResourceManager().getResource(texture).getInputStream()) {
            BufferedImage img = ImageIO.read(in);
            int w = img.getWidth(), h = img.getHeight();
            for (int i = 0; i < idx.length; i += 3) {
                boolean lit = false;
                for (int s = 0; s < 28 && !lit; s++) { // barycentric grid
                    int a = s % 7, b = s / 7;
                    float u = a / 6f, v = b / 3f * (1 - u), t = 1 - u - v, x = 0, y = 0;
                    float[] k = {t, u, v};
                    for (int c = 0; c < 3; c++) { x += k[c] * mesh.uv[idx[i + c] * 2]; y += k[c] * mesh.uv[idx[i + c] * 2 + 1]; }
                    int rgb = img.getRGB(Math.min(w - 1, Math.max(0, (int) (x * w))), Math.min(h - 1, Math.max(0, (int) (y * h))));
                    lit = (rgb >> 16 & 255) + (rgb >> 8 & 255) + (rgb & 255) > 12;
                }
                if (lit) for (int c = 0; c < 3; c++) out[n++] = idx[i + c];
            }
        } catch (Exception e) {
            return ints(idx, idx.length);
        }
        return ints(out, n);
    }

    /** sculpted meshes carry big textures: without mipmaps they shimmer from a few blocks away */
    private static void bind(ResourceLocation texture) {
        Minecraft.getMinecraft().getTextureManager().bindTexture(texture);
        int id = Minecraft.getMinecraft().getTextureManager().getTexture(texture).getGlTextureId();
        if (!FILTERED.add(id)) return;
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL, 3);
        GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR_MIPMAP_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
    }

    /** after a resource reload */
    public static void clear() { CACHE.clear(); FILTERED.clear(); }

    private void emit(IntBuffer idx) {
        int size = FORMAT.getSize(), on = 0;
        try {
            for (; on < FORMAT.getElementCount(); on++) FORMAT.getElement(on).getUsage().preDraw(FORMAT, on, size, vertices);
            GL11.glDrawElements(GL11.GL_TRIANGLES, idx);
        } finally {
            while (on-- > 0) FORMAT.getElement(on).getUsage().postDraw(FORMAT, on, size, vertices);
        }
        GlStateManager.resetColor();
    }
}
