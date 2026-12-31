package com.electrifiedded.archaiclib.hyg;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.texture.TextureUtil;
import net.minecraft.entity.Entity;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.relauncher.Side;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

import java.nio.ByteBuffer;
import java.util.List;

/**
 * 512x512 world-wrapped map of flattened vegetation, one texel per block.
 * RGBA: r = flatten amount, g/b = direction the plants lie towards, a = Y level.
 * Only active texels are decayed, and only touched rows are uploaded.
 */
@Mod.EventBusSubscriber(value = Side.CLIENT, modid = Tags.MOD_ID)
public class TrampleMap {

    public static final int MAP_SIZE = 512;
    private static final int PIXELS = MAP_SIZE * MAP_SIZE;

    private static int textureId = -1;
    private static final byte[] data = new byte[PIXELS * 4];
    private static final int[] active = new int[PIXELS];
    private static final boolean[] isActive = new boolean[PIXELS];
    private static int activeCount = 0;
    private static int dirtyMinRow = MAP_SIZE, dirtyMaxRow = -1;
    private static ByteBuffer uploadBuf;
    private static int fadeAccumulator = 0;

    private static void init() {
        if (textureId != -1) return;
        textureId = TextureUtil.glGenTextures();
        uploadBuf = BufferUtils.createByteBuffer(PIXELS * 4);
        for (int i = 0; i < PIXELS; i++) {
            data[i * 4 + 1] = (byte) 128;
            data[i * 4 + 2] = (byte) 128;
        }
        uploadBuf.put(data).flip();
        GlStateManager.bindTexture(textureId);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL11.GL_REPEAT);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL11.GL_REPEAT);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, MAP_SIZE, MAP_SIZE, 0,
                GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, uploadBuf);
        GlStateManager.bindTexture(0);
    }

    /** False while nothing is flattened: shaders skip the map then. */
    public static boolean hasTrampled() {
        return activeCount > 0;
    }

    public static int getTextureId() {
        init();
        return textureId;
    }

    /** Forget all trampling (world change). */
    public static void clear() {
        for (int i = 0; i < activeCount; i++) {
            int p = active[i];
            isActive[p] = false;
            data[p * 4] = 0;
            markRow(p / MAP_SIZE);
        }
        activeCount = 0;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.world == null || mc.isGamePaused()) return;
        if (!GrassConfig.trample.enableTrampling || !com.electrifiedded.archaiclib.config.Modules.grass) {
            if (activeCount > 0) clear();
            flush();
            return;
        }
        init();

        decay();

        Entity player = mc.player;
        double range = GrassConfig.performance.trampleEntityRange;
        double rangeSq = range * range;
        float baseRadius = GrassConfig.trample.trampleRadius;
        List<Entity> entities = mc.world.loadedEntityList;
        for (int e = 0, size = entities.size(); e < size; e++) {
            Entity entity = entities.get(e);
            if (!entity.onGround) continue; // flying / jumping entities don't flatten grass
            if (player != null && entity.getDistanceSq(player) > rangeSq) continue;

            double mx = entity.posX - entity.lastTickPosX;
            double mz = entity.posZ - entity.lastTickPosZ;
            double speed = Math.sqrt(mx * mx + mz * mz);
            boolean moving = speed > 0.01;
            if (!moving && (entity.ticksExisted & 31) != 0) continue;
            stamp(entity, baseRadius, moving ? mx / speed : 0, moving ? mz / speed : 0, moving);
        }

        flush();
    }

    private static void decay() {
        int recoveryTicks = Math.max(1, GrassConfig.trample.recoveryTimeSeconds * 20);
        fadeAccumulator += 255 * 1000 / recoveryTicks + 1;
        int dec = fadeAccumulator / 1000;
        if (dec <= 0) return;
        fadeAccumulator %= 1000;

        for (int i = activeCount - 1; i >= 0; i--) {
            int p = active[i];
            int v = (data[p * 4] & 0xFF) - dec;
            if (v <= 0) {
                v = 0;
                isActive[p] = false;
                active[i] = active[--activeCount];
            }
            data[p * 4] = (byte) v;
            markRow(p / MAP_SIZE);
        }
    }

    private static void stamp(Entity entity, float baseRadius, double dirX, double dirZ, boolean moving) {
        // Stamp size follows the hitbox width (player = 0.6 is the reference)
        float radius = baseRadius * Math.max(0.4f, Math.min(3.0f, entity.width / 0.6f));
        int r = (int) Math.ceil(radius);
        int ey = Math.floorMod((int) Math.floor(entity.posY + 0.01), 256); // stored in one byte, compared modulo 256 (world is 4096 tall)
        int bx = (int) Math.floor(entity.posX);
        int bz = (int) Math.floor(entity.posZ);

        for (int ox = -r; ox <= r; ox++) {
            for (int oz = -r; oz <= r; oz++) {
                double cx = bx + ox + 0.5 - entity.posX;
                double cz = bz + oz + 0.5 - entity.posZ;
                double d = Math.sqrt(cx * cx + cz * cz);
                if (d > radius + 0.5) continue;

                float intensity = (float) Math.max(0.0, 1.0 - d / (radius + 0.5));
                int add = (int) (intensity * (moving ? 382 : 200));
                if (add <= 0) continue;

                int mapX = Math.floorMod(bx + ox, MAP_SIZE);
                int mapZ = Math.floorMod(bz + oz, MAP_SIZE);
                int p = mapZ * MAP_SIZE + mapX;
                int idx = p * 4;

                int cur = data[idx] & 0xFF;
                int curY = data[idx + 3] & 0xFF;
                int dyw = Math.abs(curY - ey); if (cur > 0 && Math.min(dyw, 256 - dyw) > 1) cur = 0;
                int result = Math.min(255, cur + add);

                // Plants lie along the walking direction, splayed outwards from the feet
                double rx = d > 1e-3 ? cx / d : 0, rz = d > 1e-3 ? cz / d : 0;
                double nx = rx * 0.7 + dirX * 1.2, nz = rz * 0.7 + dirZ * 1.2;
                double oldX = ((data[idx + 1] & 0xFF) / 127.5 - 1.0) * cur;
                double oldZ = ((data[idx + 2] & 0xFF) / 127.5 - 1.0) * cur;
                nx = nx * add + oldX;
                nz = nz * add + oldZ;
                double nl = Math.sqrt(nx * nx + nz * nz);
                if (nl > 1e-4) { nx /= nl; nz /= nl; } else { nx = 0; nz = 0; }

                data[idx] = (byte) result;
                data[idx + 1] = (byte) Math.round((nx * 0.5 + 0.5) * 255);
                data[idx + 2] = (byte) Math.round((nz * 0.5 + 0.5) * 255);
                data[idx + 3] = (byte) ey;
                if (!isActive[p]) {
                    isActive[p] = true;
                    active[activeCount++] = p;
                }
                markRow(mapZ);
            }
        }
    }

    private static void markRow(int row) {
        if (row < dirtyMinRow) dirtyMinRow = row;
        if (row > dirtyMaxRow) dirtyMaxRow = row;
    }

    private static void flush() {
        if (dirtyMaxRow < dirtyMinRow || textureId == -1) return;
        int rows = dirtyMaxRow - dirtyMinRow + 1;
        uploadBuf.clear();
        uploadBuf.put(data, dirtyMinRow * MAP_SIZE * 4, rows * MAP_SIZE * 4).flip();
        GlStateManager.bindTexture(textureId);
        GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, dirtyMinRow, MAP_SIZE, rows,
                GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, uploadBuf);
        GlStateManager.bindTexture(0);
        dirtyMinRow = MAP_SIZE;
        dirtyMaxRow = -1;
    }
}
