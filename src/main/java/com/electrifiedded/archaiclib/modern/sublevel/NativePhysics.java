package com.electrifiedded.archaiclib.modern.sublevel;

import com.electrifiedded.archaiclib.ExampleMod;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;

/** The Rapier scene behind {@link SubLevels}; the Rust side is in {@code native/sublevel}. Handles are not thread safe. */
final class NativePhysics {
    private NativePhysics() {}

    private static Boolean loaded;

    static synchronized boolean available() {
        if (loaded != null) return loaded;
        loaded = false;
        String os = System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("win") ? "windows" : "linux";
        String arch = System.getProperty("os.arch").contains("aarch64") ? "arm64" : "x64";
        String name = System.mapLibraryName("archaic_sublevel");
        String path = "/natives/archaic_sublevel/" + os + "-" + arch + "/" + name;
        try (InputStream in = NativePhysics.class.getResourceAsStream(path)) {
            if (in == null) {
                ExampleMod.LOGGER.error("Sub-levels need a native library that is not in this build: {}", path);
                return false;
            }
            Path dir = Files.createTempDirectory("archaic_sublevel");
            Path file = dir.resolve(name);
            Files.copy(in, file, StandardCopyOption.REPLACE_EXISTING);
            file.toFile().deleteOnExit();
            dir.toFile().deleteOnExit();
            System.load(file.toAbsolutePath().toString());
            loaded = true;
        } catch (IOException | UnsatisfiedLinkError e) {
            ExampleMod.LOGGER.error("Could not load the physics library of sub-levels", e);
        }
        return loaded;
    }

    static native long create(double gx, double gy, double gz, double drag, double[] config);
    static native void destroy(long scene);
    static native void addBody(long scene, int id, double[] pose);
    static native void removeBody(long scene, int id);
    static native void setMass(long scene, int id, double mass, double[] inertia);
    static native void clearShapes(long scene, int id);
    static native void addVoxels(long scene, int id, int[] voxels, double ox, double oy, double oz, double friction, double restitution);
    static native void addBoxes(long scene, int id, double[] boxes, double friction, double restitution);
    static native void setTerrainVoxel(long scene, int x, int y, int z, boolean filled, double friction, double restitution);
    static native void setTerrainBoxes(long scene, int x, int y, int z, double[] boxes, double friction, double restitution);
    static native void step(long scene, double seconds);
    static native void read(long scene, int id, double[] out14);
    static native void teleport(long scene, int id, double[] pose);
    static native void addVelocity(long scene, int id, double x, double y, double z, double ax, double ay, double az);
    static native void impulse(long scene, int id, double px, double py, double pz, double x, double y, double z);
    static native void wakeUp(long scene, int id);
}
