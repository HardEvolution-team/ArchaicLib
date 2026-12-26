package com.electrifiedded.archaiclib.haev.api.ree.wire;

import com.electrifiedded.archaiclib.haev.api.ree.Polarity;
import net.minecraft.util.EnumFacing;

/**
 * A logical 1×1×1 REE cell. Position and kind are compactly stored in {@code packed}; a separate
 * six-bit contact mask declares which faces of a copper strand actually expose conductor. Thus two
 * visually adjacent thin strands do not short unless both explicitly expose the shared face.
 *
 * <p>Equality deliberately remains position+kind only: a cell can contain one physical strand, whose
 * contact mask is updated atomically by {@link WireStore}. Legacy packed-only NBT reads as all faces
 * exposed, preserving every existing world exactly as it conducted before the contact migration.
 */
public final class WireVoxel {

    public enum Kind { NEUTRAL, POSITIVE, NEGATIVE, IRON }

    private static final int POS_BITS = 12;
    /** All six faces exposed — legacy behavior and machine socket default. */
    public static final int ALL_CONTACTS = (1 << EnumFacing.VALUES.length) - 1;
    /**
     * Bit 6 of the contact byte: BARE conductor (no insulation). A bare strand conducts through every
     * face it physically touches another conductor on, can arc, leak into water and shock entities.
     * Old worlds never set it, so they load exactly as before.
     */
    public static final int BARE = 1 << 6;
    private static final int STORED = ALL_CONTACTS | BARE;

    private final short packed;
    private final byte contacts;

    public WireVoxel(int x, int y, int z, Polarity polarity) {
        this(x, y, z, polarity == Polarity.POSITIVE ? Kind.POSITIVE : Kind.NEGATIVE, ALL_CONTACTS);
    }

    public WireVoxel(int x, int y, int z, Kind kind) {
        this(x, y, z, kind, kind == Kind.IRON ? 0 : ALL_CONTACTS);
    }

    private WireVoxel(int x, int y, int z, Kind kind, int contacts) {
        if ((x | y | z) < 0 || x > 15 || y > 15 || z > 15) {
            throw new IllegalArgumentException("voxel out of 0..15 range: " + x + "," + y + "," + z);
        }
        this.packed = (short) ((x & 0xF) | ((y & 0xF) << 4) | ((z & 0xF) << 8)
                | ((kind.ordinal() & 0x3) << POS_BITS));
        this.contacts = (byte) (kind == Kind.IRON ? 0 : contacts & STORED);
    }

    private WireVoxel(short packed, int contacts) {
        this.packed = packed;
        this.contacts = (byte) (kindFrom(packed) == Kind.IRON ? 0 : contacts & STORED);
    }

    /** Legacy conductor: every face exposed, used by existing APIs and legacy worlds. */
    public static WireVoxel wire(int x, int y, int z) { return new WireVoxel(x, y, z, Kind.NEUTRAL, ALL_CONTACTS); }
    /** New thin insulated strand: no exposed conductor until a tool explicitly joins a face. */
    public static WireVoxel isolatedWire(int x, int y, int z) { return new WireVoxel(x, y, z, Kind.NEUTRAL, 0); }
    /** Bare (uninsulated) conductor: touches = connections, exposed to arcs, water and bodies. */
    public static WireVoxel bareWire(int x, int y, int z) { return new WireVoxel(x, y, z, Kind.NEUTRAL, ALL_CONTACTS | BARE); }
    public static WireVoxel iron(int x, int y, int z) { return new WireVoxel(x, y, z, Kind.IRON, 0); }

    /** Packed-only legacy format: all copper faces exposed, exactly as prior versions behaved. */
    public static WireVoxel fromPacked(short packed) { return new WireVoxel(packed, ALL_CONTACTS); }
    public static WireVoxel fromPacked(short packed, int contacts) { return new WireVoxel(packed, contacts); }

    public short packed() { return packed; }
    public int contacts() { return isBare() ? ALL_CONTACTS : contacts & ALL_CONTACTS; }
    /** The full stored byte (contacts + BARE flag) — what NBT and packets must carry. */
    public int storedContacts() { return contacts & STORED; }
    public boolean isBare() { return (contacts & BARE) != 0; }
    public WireVoxel withBare(boolean bare) {
        return new WireVoxel(packed, bare ? (contacts & STORED) | BARE | ALL_CONTACTS : (contacts & ALL_CONTACTS));
    }
    public int x() { return packed & 0xF; }
    public int y() { return (packed >> 4) & 0xF; }
    public int z() { return (packed >> 8) & 0xF; }
    public Kind kind() { return kindFrom(packed); }
    private static Kind kindFrom(short packed) { return Kind.values()[(packed >> POS_BITS) & 0x3]; }

    public boolean isNeutral() { return kind() == Kind.NEUTRAL; }
    public boolean isIron() { return kind() == Kind.IRON; }
    public boolean connects(EnumFacing face) { return !isIron() && (contacts() & (1 << face.getIndex())) != 0; }
    public WireVoxel withContact(EnumFacing face) { return new WireVoxel(packed, storedContacts() | (1 << face.getIndex())); }
    public WireVoxel withoutContact(EnumFacing face) {
        return isBare() ? this : new WireVoxel(packed, storedContacts() & ~(1 << face.getIndex()));
    }

    public Polarity polarity() {
        return switch (kind()) {
            case POSITIVE -> Polarity.POSITIVE;
            case NEGATIVE -> Polarity.NEGATIVE;
            case NEUTRAL, IRON -> null;
        };
    }

    public int color() {
        if (isIron()) return 0xFF8A8A8E;
        if (isBare()) return 0xFFC87F4A; // bright copper
        Polarity p = polarity();
        return p == null ? 0xFF0A0A0A : p.color;
    }

    /** Copper fuses by material/rail compatibility; physical joining additionally requires contacts. */
    public boolean fusesWith(WireVoxel other) {
        if (isIron() || other.isIron()) return isIron() && other.isIron();
        Polarity a = polarity(), b = other.polarity();
        return a == null || b == null || a == b;
    }

    @Override public boolean equals(Object o) { return o instanceof WireVoxel other && other.packed == packed; }
    @Override public int hashCode() { return Short.hashCode(packed); }
    @Override public String toString() { return "WireVoxel[" + x() + "," + y() + "," + z() + " " + kind() + " contacts=" + contacts() + (isBare() ? " bare" : "") + "]"; }
}
