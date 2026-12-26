/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.rail;

import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.*;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.*;
import net.minecraft.util.EnumFacing.Axis;
import net.minecraft.util.math.*;
import net.minecraft.world.*;

import javax.annotation.Nullable;
import java.util.*;
import java.util.function.*;

/** Something that drives on rails: a train. */
public interface Rider {
    UUID riderId();
    @Nullable RailGraph graph();
    void graph(RailGraph g);
    boolean isOn(RailGraph.Node n);
    /** its rails are gone or changed: look for them again */
    void lose();
    /** signals of this way changed */
    void changed(RailGraph.Edge e);
    void before();
    void drive();
    boolean gone();
    /** stands before a signal: it goes first when the way is free */
    boolean waits();
    NBTTagCompound writeRider();
}
