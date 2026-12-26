package com.electrifiedded.archaiclib.modern.block;

import net.minecraft.block.properties.PropertyBool;
import net.minecraft.block.properties.PropertyDirection;
import net.minecraft.block.properties.PropertyEnum;
import net.minecraft.block.properties.PropertyInteger;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.IStringSerializable;

/** 1.20 BlockStateProperties under their 1.20 names, so the original blockstate json matches. */
public final class ModernProps {
    private ModernProps() {}

    /** DirectionalBlock.FACING (6 ways) */
    public static final PropertyDirection FACING6 = PropertyDirection.create("facing");
    /** HorizontalDirectionalBlock.FACING */
    public static final PropertyDirection FACING4 = PropertyDirection.create("facing", EnumFacing.Plane.HORIZONTAL);
    public static final PropertyEnum<EnumFacing.Axis> AXIS = PropertyEnum.create("axis", EnumFacing.Axis.class);
    /** BlockStateProperties.HORIZONTAL_AXIS */
    public static final PropertyEnum<EnumFacing.Axis> HORIZONTAL_AXIS = PropertyEnum.create("axis", EnumFacing.Axis.class, EnumFacing.Axis.X, EnumFacing.Axis.Z);
    /** of the two axes across a facing the first one (x before y before z) */
    public static final PropertyBool ALONG_FIRST = PropertyBool.create("axis_along_first");
    public static final PropertyBool LIT = PropertyBool.create("lit");
    public static final PropertyBool HANGING = PropertyBool.create("hanging");
    public static final PropertyBool OPEN = PropertyBool.create("open");
    public static final PropertyBool POWERED = PropertyBool.create("powered");

    private static final PropertyInteger[] BLOCKSTATE = new PropertyInteger[16];

    /** MCreator's IntegerProperty "blockstate" 0..max (picks the model variant). Shared instances. */
    public static synchronized PropertyInteger blockstate(int max) {
        if (BLOCKSTATE[max] == null) BLOCKSTATE[max] = PropertyInteger.create("blockstate", 0, max);
        return BLOCKSTATE[max];
    }

    public static PropertyInteger integer(String name, int min, int max) { return PropertyInteger.create(name, min, max); }

    /** 1.20 AttachFace (FaceAttachedHorizontalDirectionalBlock.FACE) */
    public enum AttachFace implements IStringSerializable {
        FLOOR, WALL, CEILING;
        @Override public String getName() { return name().toLowerCase(java.util.Locale.ROOT); }
    }
    public static final PropertyEnum<AttachFace> FACE = PropertyEnum.create("face", AttachFace.class);

    /** the same three under another name, see {@code BlockTargeted} */
    public static final PropertyEnum<AttachFace> TARGET = PropertyEnum.create("target", AttachFace.class);

    /** 1.20 WallSide */
    public enum WallSide implements IStringSerializable {
        NONE, LOW, TALL;
        @Override public String getName() { return name().toLowerCase(java.util.Locale.ROOT); }
    }

    /** 1.20 SlabType */
    public enum SlabType implements IStringSerializable {
        BOTTOM, TOP, DOUBLE;
        @Override public String getName() { return name().toLowerCase(java.util.Locale.ROOT); }
    }

    /** 1.20 DoubleBlockHalf */
    public enum Half implements IStringSerializable {
        LOWER, UPPER;
        @Override public String getName() { return name().toLowerCase(java.util.Locale.ROOT); }
    }
}
