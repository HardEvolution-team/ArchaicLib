package com.electrifiedded.archaiclib.haev.api.multiblock.client.scene;

import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockRendererDispatcher;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.renderer.tileentity.TileEntityRendererDispatcher;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.init.Blocks;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.BlockRenderLayer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.minecraftforge.client.ForgeHooksClient;
import net.minecraftforge.client.MinecraftForgeClient;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import org.lwjgl.opengl.GL11;
import org.lwjgl.util.glu.GLU;

import javax.annotation.Nullable;
import javax.vecmath.Vector3f;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.function.Consumer;

/**
 * Renders a fake world of blocks into an arbitrary rectangle of the screen with its own camera
 * — the engine behind the rotating 3D multiblock preview. Ported from GregTech's
 * {@code client.renderer.scene.WorldSceneRenderer}, with GT-only deps removed: the CodeChicken
 * {@code Vector3} camera math is inlined, {@code ObjectOpenHashSet} → {@link LinkedHashSet},
 * and the tiny GL helpers (viewport rect, clear color) are folded in.
 */
@SideOnly(Side.CLIENT)
public abstract class WorldSceneRenderer {

    protected static final FloatBuffer MODELVIEW_MATRIX_BUFFER = ByteBuffer.allocateDirect(16 * 4)
            .order(ByteOrder.nativeOrder()).asFloatBuffer();
    protected static final FloatBuffer PROJECTION_MATRIX_BUFFER = ByteBuffer.allocateDirect(16 * 4)
            .order(ByteOrder.nativeOrder()).asFloatBuffer();
    protected static final IntBuffer VIEWPORT_BUFFER = ByteBuffer.allocateDirect(16 * 4)
            .order(ByteOrder.nativeOrder()).asIntBuffer();
    protected static final FloatBuffer PIXEL_DEPTH_BUFFER = ByteBuffer.allocateDirect(4)
            .order(ByteOrder.nativeOrder()).asFloatBuffer();
    protected static final FloatBuffer OBJECT_POS_BUFFER = ByteBuffer.allocateDirect(3 * 4)
            .order(ByteOrder.nativeOrder()).asFloatBuffer();

    /** Screen rectangle (window pixels). */
    protected static final class Rect {
        final int x, y, width, height;
        Rect(int x, int y, int width, int height) { this.x = x; this.y = y; this.width = width; this.height = height; }
    }

    public final World world;
    public final Collection<BlockPos> renderedBlocks = new LinkedHashSet<>();
    private Consumer<WorldSceneRenderer> beforeRender;
    private Consumer<WorldSceneRenderer> afterRender;
    private Consumer<net.minecraft.util.math.RayTraceResult> onLookingAt;
    private int clearColor;
    private net.minecraft.util.math.RayTraceResult lastTraceResult;
    private Vector3f eyePos = new Vector3f(0, 0, 10f);
    private Vector3f lookAt = new Vector3f(0, 0, 0);
    private Vector3f worldUp = new Vector3f(0, 1, 0);

    /** Block geometry compiled into display lists (one per render layer); -1 = none. */
    private boolean cacheGeometry;
    private int cacheBase = -1;
    private boolean cacheDirty = true;

    public WorldSceneRenderer(World world) {
        this.world = world;
    }

    public WorldSceneRenderer setBeforeWorldRender(Consumer<WorldSceneRenderer> cb) { this.beforeRender = cb; return this; }
    public WorldSceneRenderer setAfterWorldRender(Consumer<WorldSceneRenderer> cb) { this.afterRender = cb; return this; }
    public WorldSceneRenderer setOnLookingAt(Consumer<net.minecraft.util.math.RayTraceResult> cb) { this.onLookingAt = cb; return this; }

    public WorldSceneRenderer addRenderedBlocks(@Nullable Collection<BlockPos> blocks) {
        if (blocks != null) this.renderedBlocks.addAll(blocks);
        return this;
    }

    /**
     * Compile the block geometry once into display lists instead of re-tessellating every frame
     * (needed for big structures — tens of thousands of blocks). Call {@link #invalidateCache()}
     * whenever {@link #renderedBlocks} or the world's visible content changes. TESRs are still
     * drawn live.
     */
    public WorldSceneRenderer setCacheGeometry(boolean cache) {
        this.cacheGeometry = cache;
        if (!cache) releaseCache();
        return this;
    }

    /** Drop the compiled geometry; it is rebuilt on the next frame. */
    public void invalidateCache() {
        this.cacheDirty = true;
    }

    /** Free the display lists (e.g. when the preview is discarded). */
    public void releaseCache() {
        if (cacheBase >= 0) {
            GL11.glDeleteLists(cacheBase, BlockRenderLayer.values().length);
            cacheBase = -1;
        }
        cacheDirty = true;
    }

    public void setClearColor(int clearColor) { this.clearColor = clearColor; }
    public net.minecraft.util.math.RayTraceResult getLastTraceResult() { return lastTraceResult; }
    public Vector3f getEyePos() { return eyePos; }
    public Vector3f getLookAt() { return lookAt; }

    public void setCameraLookAt(Vector3f eyePos, Vector3f lookAt, Vector3f worldUp) {
        this.eyePos = eyePos; this.lookAt = lookAt; this.worldUp = worldUp;
    }

    /** Orbit camera: place the eye at {@code radius} around {@code lookAt} at the given angles. */
    public void setCameraLookAt(Vector3f lookAt, double radius, double rotationPitch, double rotationYaw) {
        this.lookAt = lookAt;
        // vecX = (cos p, 0, sin p); vecY = (0, tan y * |vecX|, 0); pos = normalize(vecX+vecY) * radius
        double vx = Math.cos(rotationPitch), vz = Math.sin(rotationPitch);
        double magXZ = Math.sqrt(vx * vx + vz * vz);
        double vy = Math.tan(rotationYaw) * magXZ;
        double len = Math.sqrt(vx * vx + vy * vy + vz * vz);
        if (len == 0) len = 1;
        this.eyePos = new Vector3f(
                (float) (vx / len * radius + lookAt.x),
                (float) (vy / len * radius + lookAt.y),
                (float) (vz / len * radius + lookAt.z));
    }

    public void render(float x, float y, float width, float height, int mouseX, int mouseY) {
        Rect rect = getViewport((int) x, (int) y, (int) width, (int) height);
        Rect mouse = getViewport(mouseX, mouseY, 0, 0);
        mouseX = mouse.x;
        mouseY = mouse.y;
        setupCamera(rect);
        drawWorld();
        this.lastTraceResult = null;
        if (onLookingAt != null && mouseX > rect.x && mouseX < rect.x + rect.width
                && mouseY > rect.y && mouseY < rect.y + rect.height) {
            Vector3f hitPos = unProject(mouseX, mouseY);
            net.minecraft.util.math.RayTraceResult result = rayTrace(hitPos);
            if (result != null) {
                this.lastTraceResult = result;
                onLookingAt.accept(result);
            }
        }
        resetCamera();
    }

    protected Rect getViewport(int x, int y, int width, int height) {
        return new Rect(x, y, width, height);
    }

    protected void setupCamera(Rect rect) {
        GlStateManager.pushAttrib();
        Minecraft.getMinecraft().entityRenderer.disableLightmap();
        GlStateManager.disableLighting();
        GlStateManager.enableDepth();
        GlStateManager.enableBlend();
        GlStateManager.viewport(rect.x, rect.y, rect.width, rect.height);
        clearView(rect.x, rect.y, rect.width, rect.height);

        GlStateManager.matrixMode(GL11.GL_PROJECTION);
        GlStateManager.pushMatrix();
        GlStateManager.loadIdentity();
        float aspectRatio = rect.width / (rect.height * 1.0f);
        GLU.gluPerspective(60.0f, aspectRatio, 0.1f, 10000.0f);

        GlStateManager.matrixMode(GL11.GL_MODELVIEW);
        GlStateManager.pushMatrix();
        GlStateManager.loadIdentity();
        GLU.gluLookAt(eyePos.x, eyePos.y, eyePos.z, lookAt.x, lookAt.y, lookAt.z, worldUp.x, worldUp.y, worldUp.z);
    }

    protected void clearView(int x, int y, int width, int height) {
        int c = clearColor;
        GlStateManager.clearColor(((c >> 16) & 0xFF) / 255f, ((c >> 8) & 0xFF) / 255f,
                (c & 0xFF) / 255f, ((c >> 24) & 0xFF) / 255f);
        GlStateManager.clear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
    }

    protected static void resetCamera() {
        Minecraft mc = Minecraft.getMinecraft();
        GlStateManager.viewport(0, 0, mc.displayWidth, mc.displayHeight);
        GlStateManager.matrixMode(GL11.GL_PROJECTION);
        GlStateManager.popMatrix();
        GlStateManager.matrixMode(GL11.GL_MODELVIEW);
        GlStateManager.popMatrix();
        GlStateManager.disableBlend();
        GlStateManager.disableDepth();
        GlStateManager.popAttrib();
    }

    protected void drawWorld() {
        if (beforeRender != null) beforeRender.accept(this);

        Minecraft mc = Minecraft.getMinecraft();
        GlStateManager.enableCull();
        GlStateManager.enableRescaleNormal();
        RenderHelper.disableStandardItemLighting();
        mc.entityRenderer.disableLightmap();
        mc.renderEngine.bindTexture(TextureMap.LOCATION_BLOCKS_TEXTURE);
        BlockRenderLayer oldRenderLayer = MinecraftForgeClient.getRenderLayer();
        GlStateManager.disableLighting();
        GlStateManager.enableTexture2D();
        GlStateManager.enableAlpha();

        try {
            BlockRenderLayer[] layers = BlockRenderLayer.values();
            if (cacheGeometry && (cacheBase < 0 || cacheDirty)) {
                if (cacheBase < 0) cacheBase = GL11.glGenLists(layers.length);
                for (int i = 0; i < layers.length; i++) {
                    ForgeHooksClient.setRenderLayer(layers[i]);
                    GL11.glNewList(cacheBase + i, GL11.GL_COMPILE);
                    tessellateLayer(mc, layers[i]);
                    GL11.glEndList();
                }
                cacheDirty = false;
            }
            for (int i = 0; i < layers.length; i++) {
                BlockRenderLayer layer = layers[i];
                ForgeHooksClient.setRenderLayer(layer);
                int pass = layer == BlockRenderLayer.TRANSLUCENT ? 1 : 0;
                setDefaultPassRenderState(pass);
                if (cacheGeometry && cacheBase >= 0) GL11.glCallList(cacheBase + i);
                else tessellateLayer(mc, layer);
            }
        } finally {
            ForgeHooksClient.setRenderLayer(oldRenderLayer);
        }

        RenderHelper.enableStandardItemLighting();
        GlStateManager.enableLighting();

        for (int pass = 0; pass < 2; pass++) {
            ForgeHooksClient.setRenderPass(pass);
            setDefaultPassRenderState(pass);
            for (BlockPos pos : renderedBlocks) {
                TileEntity tile = world.getTileEntity(pos);
                if (tile != null && tile.shouldRenderInPass(pass)) {
                    TileEntityRendererDispatcher.instance.render(tile, pos.getX(), pos.getY(), pos.getZ(), 0);
                }
            }
        }
        ForgeHooksClient.setRenderPass(-1);
        GlStateManager.enableDepth();
        GlStateManager.disableBlend();
        GlStateManager.depthMask(true);

        if (afterRender != null) afterRender.accept(this);
    }

    /** Tessellate and draw (or compile, inside a display list) one render layer of the shown blocks. */
    private void tessellateLayer(Minecraft mc, BlockRenderLayer layer) {
        BufferBuilder buffer = Tessellator.getInstance().getBuffer();
        buffer.begin(GL11.GL_QUADS, DefaultVertexFormats.BLOCK);
        BlockRendererDispatcher dispatcher = mc.getBlockRendererDispatcher();
        for (BlockPos pos : renderedBlocks) {
            IBlockState state = world.getBlockState(pos);
            Block block = state.getBlock();
            if (block == Blocks.AIR) continue;
            state = state.getActualState(world, pos);
            if (block.canRenderInLayer(state, layer)) {
                dispatcher.renderBlock(state, pos, world, buffer);
            }
        }
        Tessellator.getInstance().draw();
        buffer.setTranslation(0, 0, 0);
    }

    public static void setDefaultPassRenderState(int pass) {
        GlStateManager.color(1, 1, 1, 1);
        if (pass == 0) {
            GlStateManager.enableDepth();
            GlStateManager.disableBlend();
            GlStateManager.depthMask(true);
        } else {
            GlStateManager.enableBlend();
            GlStateManager.blendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GlStateManager.depthMask(false);
        }
    }

    public net.minecraft.util.math.RayTraceResult rayTrace(Vector3f hitPos) {
        Vec3d startPos = new Vec3d(this.eyePos.x, this.eyePos.y, this.eyePos.z);
        hitPos.scale(2);
        Vec3d endPos = new Vec3d((hitPos.x - startPos.x), (hitPos.y - startPos.y), (hitPos.z - startPos.z));
        return this.world.rayTraceBlocks(startPos, endPos);
    }

    public static Vector3f unProject(int mouseX, int mouseY) {
        GL11.glReadPixels(mouseX, mouseY, 1, 1, GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, PIXEL_DEPTH_BUFFER);
        PIXEL_DEPTH_BUFFER.rewind();
        float pixelDepth = PIXEL_DEPTH_BUFFER.get();
        PIXEL_DEPTH_BUFFER.rewind();

        GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX, MODELVIEW_MATRIX_BUFFER);
        GL11.glGetFloat(GL11.GL_PROJECTION_MATRIX, PROJECTION_MATRIX_BUFFER);
        GL11.glGetInteger(GL11.GL_VIEWPORT, VIEWPORT_BUFFER);
        MODELVIEW_MATRIX_BUFFER.rewind();
        PROJECTION_MATRIX_BUFFER.rewind();
        VIEWPORT_BUFFER.rewind();

        GLU.gluUnProject(mouseX, mouseY, pixelDepth, MODELVIEW_MATRIX_BUFFER, PROJECTION_MATRIX_BUFFER,
                VIEWPORT_BUFFER, OBJECT_POS_BUFFER);
        VIEWPORT_BUFFER.rewind();
        PROJECTION_MATRIX_BUFFER.rewind();
        MODELVIEW_MATRIX_BUFFER.rewind();
        OBJECT_POS_BUFFER.rewind();

        float posX = OBJECT_POS_BUFFER.get();
        float posY = OBJECT_POS_BUFFER.get();
        float posZ = OBJECT_POS_BUFFER.get();
        OBJECT_POS_BUFFER.rewind();
        return new Vector3f(posX, posY, posZ);
    }
}
