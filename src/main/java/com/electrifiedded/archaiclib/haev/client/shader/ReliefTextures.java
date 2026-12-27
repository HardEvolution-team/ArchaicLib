package com.electrifiedded.archaiclib.haev.client.shader;

import com.electrifiedded.archaiclib.haev.HaevModule;
import com.electrifiedded.archaiclib.haev.client.config.GothicPack;
import net.minecraft.block.BlockFurnace;
import net.minecraft.block.BlockLog;
import net.minecraft.block.BlockOldLog;
import net.minecraft.block.BlockPlanks;
import net.minecraft.block.BlockWoodSlab;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;

import static org.lwjgl.opengl.GL11.*;

/**
 * Pictures of the Gothic pack with their relief, for {@code horror/relief.glsl}: two texture arrays, colour + height
 * and normal + roughness + metal. They are decoded beside the game and used once they are there.
 */
final class ReliefTextures {
    /** Layers, in the order relief.glsl knows them by. */
    private static final String[] LAYERS = {"planks_oak", "log_oak", "log_oak_top", "crafting_table_top", "crafting_table_side", "crafting_table_front",
            "furnace_side", "furnace_top", "furnace_front_off", "furnace_front_on"};
    private static final int LEVEL = GothicPack.SIZE * GothicPack.SIZE * 4;

    private static boolean[] ours;
    private CompletableFuture<ByteBuffer[]> loading;
    private int paints, reliefs;

    /** Forgets which pictures are ours, after the resources have changed. */
    static void reset() { ours = null; }

    /**
     * What the cell of a block is made of, 0 = nothing of ours. 1 planks, 2 slabs and stairs of planks, 3-5 log along y, x, z,
     * 6 log with bark all around, 7 crafting table, 8-11 furnace looking north, south, west, east, 12-15 the same burning.
     */
    static byte code(IBlockState state) {
        if (!GothicPack.active()) return 0;
        Block b = state.getBlock();
        if (b == Blocks.PLANKS) return state.getValue(BlockPlanks.VARIANT) == BlockPlanks.EnumType.OAK && ours(0, 0) ? (byte) 1 : 0;
        if (b == Blocks.OAK_STAIRS) return (byte) (ours(0, 0) ? 2 : 0);
        if (b == Blocks.WOODEN_SLAB || b == Blocks.DOUBLE_WOODEN_SLAB)
            return state.getValue(BlockWoodSlab.VARIANT) == BlockPlanks.EnumType.OAK && ours(0, 0) ? (byte) 2 : 0;
        if (b == Blocks.LOG) {
            if (state.getValue(BlockOldLog.VARIANT) != BlockPlanks.EnumType.OAK || !ours(1, 2)) return 0;
            BlockLog.EnumAxis a = state.getValue(BlockLog.LOG_AXIS);
            return (byte) (a == BlockLog.EnumAxis.Y ? 3 : a == BlockLog.EnumAxis.X ? 4 : a == BlockLog.EnumAxis.Z ? 5 : 6);
        }
        if (b == Blocks.CRAFTING_TABLE) return (byte) (ours(3, 5) && ours(0, 0) ? 7 : 0);
        if (b == Blocks.FURNACE || b == Blocks.LIT_FURNACE)
            return (byte) (ours(6, 9) ? (b == Blocks.FURNACE ? 6 : 10) + state.getValue(BlockFurnace.FACING).getIndex() : 0);
        return 0;
    }

    private static boolean ours(int from, int to) {
        if (ours == null) {
            ours = new boolean[LAYERS.length];
            for (int i = 0; i < ours.length; i++) ours[i] = GothicPack.shows(LAYERS[i]);
        }
        for (int i = from; i <= to; i++) if (!ours[i]) return false;
        return true;
    }

    /** Binds both arrays; false while there is nothing to show. The caller has unbound the unpack buffer. */
    boolean bind(int paintUnit, int reliefUnit) {
        if (!GothicPack.active()) return false;
        if (loading == null) loading = CompletableFuture.supplyAsync(ReliefTextures::decode);
        if (!loading.isDone()) return false;
        if (paints == 0) {
            ByteBuffer[] data = loading.join();
            if (data == null) return false;
            GL13.glActiveTexture(paintUnit);
            paints = upload(data[0], GL21.GL_SRGB8_ALPHA8);
            GL13.glActiveTexture(reliefUnit);
            reliefs = upload(data[1], GL_RGBA8);
            loading = CompletableFuture.completedFuture(null);          // lets go of the pixels
        }
        GL13.glActiveTexture(paintUnit);
        glBindTexture(GL30.GL_TEXTURE_2D_ARRAY, paints);
        GL13.glActiveTexture(reliefUnit);
        glBindTexture(GL30.GL_TEXTURE_2D_ARRAY, reliefs);
        return true;
    }

    private static ByteBuffer[] decode() {
        try {
            ByteBuffer color = BufferUtils.createByteBuffer(LEVEL * LAYERS.length), relief = BufferUtils.createByteBuffer(LEVEL * LAYERS.length);
            IntStream.range(0, LAYERS.length).parallel().forEach(layer -> {
                try {
                    int[] c = GothicPack.pixels(LAYERS[layer], 'c'), n = GothicPack.pixels(LAYERS[layer], 'n'), m = GothicPack.pixels(LAYERS[layer], 'm');
                    int at = layer * LEVEL;
                    for (int i = 0; i < c.length; i++, at += 4) {
                        float hollow = .45f + .55f * (m[i] & 255) / 255f;     // sRGB values, so this bites harder than it looks
                        if ((n[i] & 255) > 200) hollow = 1;
                        color.put(at, (byte) ((c[i] >> 16 & 255) * hollow)).put(at + 1, (byte) ((c[i] >> 8 & 255) * hollow))
                                .put(at + 2, (byte) ((c[i] & 255) * hollow)).put(at + 3, (byte) (m[i] >> 16));
                        relief.put(at, (byte) (n[i] >> 16)).put(at + 1, (byte) (n[i] >> 8)).put(at + 2, (byte) (m[i] >> 8)).put(at + 3, (byte) n[i]);
                    }
                } catch (IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
            });
            return new ByteBuffer[]{color, relief};
        } catch (RuntimeException e) {
            HaevModule.LOGGER.error("[Shaders] relief of the Gothic pack cannot be read", e);
            return null;
        }
    }

    private static int upload(ByteBuffer data, int format) {
        int id = glGenTextures(), target = GL30.GL_TEXTURE_2D_ARRAY;
        glBindTexture(target, id);
        glTexParameteri(target, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_LINEAR);
        glTexParameteri(target, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        glTexParameteri(target, GL_TEXTURE_WRAP_S, GL_REPEAT);
        glTexParameteri(target, GL_TEXTURE_WRAP_T, GL_REPEAT);
        glTexParameterf(target, 0x84FE, 8);                             // anisotropic filtering
        GL12.glTexImage3D(target, 0, format, GothicPack.SIZE, GothicPack.SIZE, LAYERS.length, 0, GL_RGBA, GL_UNSIGNED_BYTE, data);
        GL30.glGenerateMipmap(target);
        return id;
    }

    void delete() {
        if (paints != 0) glDeleteTextures(paints);
        if (reliefs != 0) glDeleteTextures(reliefs);
        paints = reliefs = 0;
        loading = null;
        reset();
    }
}
