/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.client;

import com.electrifiedded.archaiclib.modern.block.PlacedState;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.IBlockAccess;
import net.minecraftforge.client.model.BakedModelWrapper;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/** Textures that go on over neighbouring blocks. The block has to be {@code looksAround()}. */
public class ConnectedModel extends BakedModelWrapper<IBakedModel> {
    /** how the pictures lie in the sheet */
    public enum Kind { ALL(8), RECTANGLE(4), HORIZONTAL(2), VERTICAL(2), /** horizontal with another order of the pictures */ ROW(2), /** roofs: edges slope down where nothing follows */ ROOF(4); final int size; Kind(int n) { size = n; } }

    /** @param from texture of the plain model; {@code to} = the sheet that takes its place */
    public record Sheet(String from, String to, Kind kind) {
        public Sheet { ModelSprites.stitch(to); }
    }

    public interface Rule {
        /** null = this quad stays */
        @Nullable Sheet sheet(IBlockState s, EnumFacing face, TextureAtlasSprite sprite);
        default Sheet sheetAt(PlacedState s, EnumFacing face, TextureAtlasSprite sprite) { return sheet(s.plain, face, sprite); }
        boolean joins(IBlockAccess w, BlockPos pos, BlockPos other, EnumFacing face);
        /** where the top and the right of the picture point to, for models that lie on their side */
        default EnumFacing[] picture(IBlockState s, EnumFacing face) { return upright(face); }
        /** the picture in the sheet, if the neighbours do not decide; -1 = they do */
        default int fixedCell(PlacedState s, EnumFacing face) { return -1; }
    }

    /** {up, right} of a picture on a block that stands upright */
    public static EnumFacing[] upright(EnumFacing f) {
        EnumFacing right = f.getAxis() == EnumFacing.Axis.X ? EnumFacing.SOUTH : EnumFacing.WEST, up = f.getAxis().isHorizontal() ? EnumFacing.UP : EnumFacing.NORTH;
        if (f.getAxisDirection() == EnumFacing.AxisDirection.POSITIVE) right = right.getOpposite();
        if (f == EnumFacing.DOWN) { up = up.getOpposite(); right = right.getOpposite(); }
        return new EnumFacing[]{up, right};
    }

    /** the same on a body whose model is made for z and turned to x (item vault) */
    public static EnumFacing[] vault(EnumFacing f, EnumFacing.Axis a) {
        boolean x = a == EnumFacing.Axis.X, positive = f.getAxisDirection() == EnumFacing.AxisDirection.POSITIVE;
        EnumFacing up = f.getAxis().isHorizontal() ? EnumFacing.UP : EnumFacing.NORTH, right = f.getAxis() == EnumFacing.Axis.X ? EnumFacing.SOUTH : EnumFacing.WEST;
        if (f.getAxis() == EnumFacing.Axis.Y) { if (x) { up = up.rotateY(); right = right.rotateY(); } }
        else if (f.getAxis() != a) { up = x ? EnumFacing.EAST : EnumFacing.NORTH; right = positive ? EnumFacing.UP : EnumFacing.DOWN; }
        if (positive) right = right.getOpposite();
        if (f == EnumFacing.DOWN) { up = up.getOpposite(); right = right.getOpposite(); }
        return new EnumFacing[]{up, right};
    }

    /** the same on a cube_column that lies along {@code a} */
    public static EnumFacing[] lying(EnumFacing f, EnumFacing.Axis a) {
        if (a == EnumFacing.Axis.Y) return upright(f);
        boolean x = a == EnumFacing.Axis.X, positive = f.getAxisDirection() == EnumFacing.AxisDirection.POSITIVE;
        EnumFacing up = f.getAxis().isHorizontal() ? EnumFacing.UP : EnumFacing.NORTH, right = f.getAxis() == EnumFacing.Axis.X ? EnumFacing.SOUTH : EnumFacing.WEST;
        if (f.getAxis() == EnumFacing.Axis.Y) { if (x) { up = up.rotateY(); right = right.rotateY(); } }
        else if (f.getAxis() != a) { up = x ? EnumFacing.EAST : EnumFacing.NORTH; right = positive ? EnumFacing.UP : EnumFacing.DOWN; }
        if (positive) right = right.getOpposite();
        if (f == EnumFacing.DOWN) { up = up.getOpposite(); right = right.getOpposite(); }
        boolean flip = !positive && (x ? f.getAxis() != a : f != EnumFacing.NORTH);
        if (flip) { right = right.getOpposite(); if (f != (x ? EnumFacing.NORTH : EnumFacing.WEST)) up = up.getOpposite(); }
        return new EnumFacing[]{up, right};
    }

    private final Rule rule;
    public ConnectedModel(IBakedModel m, Rule r) { super(m); rule = r; }

    /** one block with one texture on all sides */
    public static Rule simple(Sheet sheet) {
        return new Rule() {
            @Override public Sheet sheet(IBlockState s, EnumFacing face, TextureAtlasSprite sprite) { return sheet; }
            @Override public boolean joins(IBlockAccess w, BlockPos pos, BlockPos other, EnumFacing face) {
                net.minecraft.block.Block b = w.getBlockState(pos).getBlock();
                return w.getBlockState(other).getBlock() == b && w.getBlockState(other.offset(face)).getBlock() != b;
            }
        };
    }

    @Override
    public List<BakedQuad> getQuads(IBlockState s, EnumFacing side, long rand) {
        List<BakedQuad> l = super.getQuads(s instanceof PlacedState ? ((PlacedState) s).plain : s, side, rand);
        return s instanceof PlacedState ? connect((PlacedState) s, l) : l;
    }

    protected final List<BakedQuad> connect(PlacedState s, List<BakedQuad> l) {
        if (l.isEmpty()) return l;
        List<BakedQuad> out = new ArrayList<>(l.size());
        int[] near = new int[6];
        for (BakedQuad q : l) {
            EnumFacing f = q.getFace();
            Sheet t = f == null ? null : rule.sheetAt(s, f, q.getSprite());
            if (t == null || ModelSprites.sprite(t.from) != q.getSprite()) { out.add(q); continue; }
            int i = f.getIndex();
            int c = rule.fixedCell(s, f);
            if (c < 0) {
                if (near[i] == 0) near[i] = look(s, f) | 1 << 8;
                c = cell(t.kind, near[i] & 255);
            }
            out.add(move(q, ModelSprites.sprite(t.to), t.kind.size, c));
        }
        return out;
    }

    private static final int UP = 1, DOWN = 2, LEFT = 4, RIGHT = 8, UL = 16, UR = 32, DL = 64, DR = 128;

    private int look(PlacedState s, EnumFacing f) {
        EnumFacing[] at = rule.picture(s.plain, f);
        EnumFacing up = at[0], right = at[1];
        BlockPos p = s.pos, l = p.offset(right, -1), r = p.offset(right);
        int n = 0;
        if (rule.joins(s.world, p, p.offset(up), f)) n |= UP;
        if (rule.joins(s.world, p, p.offset(up, -1), f)) n |= DOWN;
        if (rule.joins(s.world, p, l, f)) n |= LEFT;
        if (rule.joins(s.world, p, r, f)) n |= RIGHT;
        if ((n & (UP | LEFT)) == (UP | LEFT) && rule.joins(s.world, p, l.offset(up), f)) n |= UL;
        if ((n & (UP | RIGHT)) == (UP | RIGHT) && rule.joins(s.world, p, r.offset(up), f)) n |= UR;
        if ((n & (DOWN | LEFT)) == (DOWN | LEFT) && rule.joins(s.world, p, l.offset(up, -1), f)) n |= DL;
        if ((n & (DOWN | RIGHT)) == (DOWN | RIGHT) && rule.joins(s.world, p, r.offset(up, -1), f)) n |= DR;
        return n;
    }

    private static int cell(Kind k, int n) {
        boolean u = (n & UP) != 0, d = (n & DOWN) != 0, l = (n & LEFT) != 0, r = (n & RIGHT) != 0, ul = (n & UL) != 0, ur = (n & UR) != 0, dl = (n & DL) != 0, dr = (n & DR) != 0;
        switch (k) {
            case HORIZONTAL: return (r ? 1 : 0) + (l ? 2 : 0);
            case ROW: return l && r ? 1 : l ? 2 : r ? 3 : 0;
            case ROOF: return roof(u, d, l, r, ul, ur, dl, dr);
            case VERTICAL: return (u ? 1 : 0) + (d ? 2 : 0);
            case RECTANGLE: return (l && r ? 2 : l ? 3 : r ? 1 : 0) + 4 * (u && d ? 1 : u ? 2 : d ? 0 : 3);
            default:
        }
        int x = (u ? 1 : 0) + (d ? 2 : 0), y = (l ? 1 : 0) + (r ? 2 : 0), edges = 4 - Integer.bitCount(n & 15);
        if (edges == 0) { x += (ur ? 1 : 0) + (ul ? 2 : 0); y += (dr ? 2 : 0) + (dl ? 1 : 0); }
        else if (edges == 1) {
            boolean a = !r ? dl : !l ? dr : !d ? ul : dl, b = !r ? ul : !l ? ur : !d ? ur : dr;
            if (a || b) { y = !r ? 4 : !l ? 5 : !d ? 6 : 7; x = -1 + (a ? 1 : 0) + (b ? 2 : 0); }
        } else if (edges == 2 && (ul || dl || ur || dr)) x += 3;
        return x + 8 * y;
    }

    private static int roof(boolean u, boolean d, boolean l, boolean r, boolean ul, boolean ur, boolean dl, boolean dr) {
        boolean left = !l && r && (u || d), right = l && !r && (u || d);
        if (d && !u && (l || r)) return left ? dr ? 0 : 5 : right ? dl ? 2 : 5 : 1;
        if (!d && u && (l || r)) return left ? ur ? 8 : 5 : right ? ul ? 10 : 5 : 9;
        if (left) return 4;
        if (right) return 6;
        if (!u || !d || !l || !r) return 5;
        if (dl && ur) { if (ul && !dr) return 12; if (dr && !ul) return 15; if (!dr) return 7; }
        if (dr && ul) { if (ur && !dl) return 13; if (dl && !ur) return 14; if (!dl) return 11; }
        return 5;
    }

    private static BakedQuad move(BakedQuad q, TextureAtlasSprite to, int size, int cell) {
        TextureAtlasSprite from = q.getSprite();
        int[] d = q.getVertexData().clone();
        int n = q.getFormat().getIntegerSize(), uv = q.getFormat().getUvOffsetById(0) / 4;
        for (int i = 0; i < 4; i++) {
            float u = (Float.intBitsToFloat(d[i * n + uv]) - from.getMinU()) / (from.getMaxU() - from.getMinU()), v = (Float.intBitsToFloat(d[i * n + uv + 1]) - from.getMinV()) / (from.getMaxV() - from.getMinV());
            d[i * n + uv] = Float.floatToRawIntBits(to.getInterpolatedU((u + cell % size) / size * 16));
            d[i * n + uv + 1] = Float.floatToRawIntBits(to.getInterpolatedV((v + cell / size) / size * 16));
        }
        return new BakedQuad(d, q.getTintIndex(), q.getFace(), to, q.shouldApplyDiffuseLighting(), q.getFormat());
    }
}
