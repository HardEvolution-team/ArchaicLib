/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.client;

import com.electrifiedded.archaiclib.modern.block.ModernSlidingDoor;
import com.electrifiedded.archaiclib.modern.kinetics.client.*;
import net.minecraft.block.Block;
import net.minecraft.block.BlockDoor;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.util.EnumFacing;

import java.util.*;

public class SlidingDoorRenderer extends PartRenderer<ModernSlidingDoor.Tile> {
    private final Map<Block, PartialModel[]> folds = new IdentityHashMap<>();
    /** the two wings of a folding door, each two blocks high */
    public SlidingDoorRenderer fold(Block b, String left, String right) { folds.put(b, new PartialModel[]{PartialModel.of(left), PartialModel.of(right)}); return this; }

    @Override protected boolean batched() { return true; }
    @Override
    protected void parts(ModernSlidingDoor.Tile t, IBlockState s, float partial) {
        s = s.getActualState(t.getWorld(), t.getPos());
        EnumFacing f = s.getValue(BlockDoor.FACING), to = ModernSlidingDoor.slidesTo(s);
        float v = t.slid(partial), out = Math.min(1, v * 10) / 32, sq = v * v;
        Pose.translate(f.getXOffset() * out, 0, f.getZOffset() * out);
        PartialModel[] wings = folds.get(s.getBlock());
        if (wings != null && v > 0) {
            boolean flip = s.getValue(BlockDoor.HINGE) == BlockDoor.EnumHingePosition.RIGHT;
            float k = flip ? -1 : 1;
            for (int i = 0; i < 2; i++) {
                boolean left = i == 0;
                Pose.pushMatrix();
                EnumFacing side = f.rotateY();
                turn(side == EnumFacing.NORTH ? 180 : side == EnumFacing.EAST ? 90 : side == EnumFacing.WEST ? -90 : 0, 0);
                if (flip) Pose.translate(0, 0, 1);
                Pose.rotate(91 * k * sq, 0, 1, 0);
                if (!left) { Pose.translate(0, 0, k / 2); Pose.rotate(-181 * k * sq, 0, 1, 0); }
                if (flip) Pose.translate(0, 0, -.5f);
                draw(wings[left ^ flip ? 0 : 1], s);
                Pose.popMatrix();
            }
            return;
        }
        Pose.translate(to.getXOffset() * sq * 13 / 16, 0, to.getZOffset() * sq * 13 / 16);
        s = s.withProperty(BlockDoor.OPEN, false);
        for (BlockDoor.EnumDoorHalf h : BlockDoor.EnumDoorHalf.values()) {
            IBlockState x = s.withProperty(BlockDoor.HALF, h);
            Pose.pushMatrix();
            if (h == BlockDoor.EnumDoorHalf.UPPER) Pose.translate(0, 1, 0);
            RotorMesh.draw(Minecraft.getMinecraft().getBlockRendererDispatcher().getModelForState(x), x);
            Pose.popMatrix();
        }
    }
}
