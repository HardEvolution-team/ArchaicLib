package com.electrifiedded.archaiclib.original;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.Remapper;

import java.io.*;
import java.lang.invoke.MethodHandles;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * Runs engine-independent classes of an ARR original straight from the player's own copy of the original jar
 * (archaic_originals), so the port ships none of that code and still behaves exactly like the original.
 *
 * <p>A JSON spec (kept in the port's resources) says which classes to take and how to adapt them:
 * <pre>
 * {
 *   "classes": ["com/author/mod/brain/", "com/author/mod/common/Rig"],   // "pkg/" = all classes of that package, else class + its inner classes
 *   "types":   {"com/author/mod/": "com/me/port/", "net/minecraft/world/level/Level": "net/minecraft/world/World"},  // "x/" = prefix
 *   "methods": {"net/minecraft/world/level/Level.m_141937_()I": "com/me/port/compat/Bridge.minY"},  // call -> static bridge, receiver first
 *   "fields":  {"net/minecraft/tags/BlockTags.f_13035_": "com/me/port/compat/Bridge.LEAVES"}       // GETSTATIC -> bridge field
 * }
 * </pre>
 * Method/field keys use the ORIGINAL names; bridge descriptors are the original ones with "types" applied.
 * Every call that reaches Minecraft should go through a bridge (the bridge is compiled normally and gets reobfuscated).
 *
 * <p>Runtime: {@link #load} in the port's mod constructor, before any class that uses the loaded ones is touched.
 * Build time: {@link #main} writes the same remapped classes into a jar for {@code compileOnly} (never shipped).
 */
public final class OriginalCode {
    private static final Logger LOG = LogManager.getLogger("ArchaicLib/OriginalCode");

    private OriginalCode() {}

    public static final class Spec {
        final List<String> classes = new ArrayList<>();
        final Map<String, String> types = new LinkedHashMap<>();
        final Map<String, String> methods = new HashMap<>();
        final Map<String, String> fields = new HashMap<>();

        public static Spec parse(Reader r) {
            JsonObject o = new JsonParser().parse(r).getAsJsonObject();
            Spec s = new Spec();
            for (JsonElement e : o.getAsJsonArray("classes")) s.classes.add(e.getAsString());
            if (o.has("types")) for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("types").entrySet()) s.types.put(e.getKey(), e.getValue().getAsString());
            if (o.has("methods")) for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("methods").entrySet()) s.methods.put(e.getKey(), e.getValue().getAsString());
            if (o.has("fields")) for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("fields").entrySet()) s.fields.put(e.getKey(), e.getValue().getAsString());
            return s;
        }

        /** @param entry jar entry like {@code a/b/C$D.class} */
        public boolean wants(String entry) {
            if (!entry.endsWith(".class")) return false;
            String n = entry.substring(0, entry.length() - 6);
            for (String p : classes) {
                if (p.endsWith("/")) {
                    if (n.startsWith(p) && n.indexOf('/', p.length()) < 0) return true;
                } else if (n.equals(p) || n.startsWith(p + "$")) return true;
            }
            return false;
        }

        String mapType(String internal) {
            String exact = types.get(internal);
            if (exact != null) return exact;
            String best = null;
            for (String k : types.keySet()) if (k.endsWith("/") && internal.startsWith(k) && (best == null || k.length() > best.length())) best = k;
            return best == null ? internal : types.get(best) + internal.substring(best.length());
        }
    }

    /** Remaps one class file. */
    public static byte[] remap(Spec spec, byte[] original) {
        ClassReader cr = new ClassReader(original);
        ClassWriter cw = new ClassWriter(0);
        Remapper rm = new Remapper() {
            @Override public String map(String internalName) { return spec.mapType(internalName); }
        };
        ClassVisitor redirect = new ClassVisitor(Opcodes.ASM9, new ClassRemapper(cw, rm)) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String desc, String sig, String[] ex) {
                return new MethodVisitor(Opcodes.ASM9, super.visitMethod(access, name, desc, sig, ex)) {
                    @Override
                    public void visitMethodInsn(int op, String owner, String mname, String mdesc, boolean itf) {
                        String to = spec.methods.get(owner + "." + mname + mdesc);
                        if (to != null) {
                            int dot = to.lastIndexOf('.');
                            String d = op == Opcodes.INVOKESTATIC ? mdesc : "(L" + owner + ";" + mdesc.substring(1);
                            super.visitMethodInsn(Opcodes.INVOKESTATIC, to.substring(0, dot), to.substring(dot + 1), d, false);
                        } else super.visitMethodInsn(op, owner, mname, mdesc, itf);
                    }

                    @Override
                    public void visitFieldInsn(int op, String owner, String fname, String fdesc) {
                        String to = op == Opcodes.GETSTATIC ? spec.fields.get(owner + "." + fname) : null;
                        if (to != null) {
                            int dot = to.lastIndexOf('.');
                            super.visitFieldInsn(op, to.substring(0, dot), to.substring(dot + 1), fdesc);
                        } else super.visitFieldInsn(op, owner, fname, fdesc);
                    }
                };
            }
        };
        cr.accept(redirect, 0);
        return cw.toByteArray();
    }

    /** All wanted classes of a jar, remapped; key = new internal name. */
    public static Map<String, byte[]> collect(Spec spec, File jar) throws IOException {
        Map<String, byte[]> out = new LinkedHashMap<>();
        try (ZipFile z = new ZipFile(jar)) {
            for (Enumeration<? extends ZipEntry> en = z.entries(); en.hasMoreElements(); ) {
                ZipEntry e = en.nextElement();
                if (!spec.wants(e.getName())) continue;
                byte[] b;
                try (InputStream in = z.getInputStream(e)) { b = readAll(in); }
                String n = e.getName().substring(0, e.getName().length() - 6);
                out.put(spec.mapType(n), remap(spec, b));
            }
        }
        return out;
    }

    /**
     * Defines the remapped original classes in the port's class loader.
     *
     * @param anchors one class of the port in every package the loaded classes land in (an empty marker class is enough)
     * @return number of classes defined; throws when the original jar is missing, since the port cannot run without it
     */
    public static int load(String portModId, InputStream specJson, Class<?>... anchors) {
        File jar = OriginalModAssets.jarOf(portModId);
        if (jar == null) throw new IllegalStateException("[" + portModId + "] the original mod jar is missing from "
                + OriginalModAssets.folder().getAbsolutePath() + " - this port runs the original's own logic from it. "
                + "Download the original from its page (see the mod description) and put the jar there.");
        Spec spec;
        try (Reader r = new InputStreamReader(specJson, StandardCharsets.UTF_8)) { spec = Spec.parse(r); }
        catch (IOException e) { throw new UncheckedIOException(e); }
        Map<String, byte[]> classes;
        try { classes = collect(spec, jar); }
        catch (IOException e) { throw new UncheckedIOException("[" + portModId + "] cannot read " + jar, e); }
        if (classes.isEmpty()) throw new IllegalStateException("[" + portModId + "] " + jar.getName() + " holds none of the expected classes - wrong file?");

        Map<String, MethodHandles.Lookup> lookups = new HashMap<>();
        for (Class<?> a : anchors) {
            try { lookups.put(pkg(a.getName().replace('.', '/')), MethodHandles.privateLookupIn(a, MethodHandles.lookup())); }
            catch (IllegalAccessException e) { throw new IllegalStateException(e); }
        }
        Set<String> done = new HashSet<>();
        for (String n : classes.keySet()) define(n, classes, lookups, done, portModId);
        LOG.info("[{}] {} classes of the original loaded from {}", portModId, done.size(), jar.getName());
        return done.size();
    }

    private static void define(String n, Map<String, byte[]> all, Map<String, MethodHandles.Lookup> lookups, Set<String> done, String port) {
        if (done.contains(n)) return;
        done.add(n);
        byte[] b = all.get(n);
        ClassReader cr = new ClassReader(b);
        // supertypes first: defineClass resolves them immediately
        if (all.containsKey(cr.getSuperName())) define(cr.getSuperName(), all, lookups, done, port);
        for (String i : cr.getInterfaces()) if (all.containsKey(i)) define(i, all, lookups, done, port);
        MethodHandles.Lookup l = lookups.get(pkg(n));
        if (l == null) throw new IllegalStateException("[" + port + "] no anchor class in package " + pkg(n));
        try { l.defineClass(b); }
        catch (IllegalAccessException | LinkageError e) { throw new IllegalStateException("[" + port + "] cannot define " + n, e); }
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        for (int k; (k = in.read(buf)) > 0; ) bo.write(buf, 0, k);
        return bo.toByteArray();
    }

    private static String pkg(String internal) {
        int i = internal.lastIndexOf('/');
        return i < 0 ? "" : internal.substring(0, i);
    }

    /** Build tool: {@code OriginalCode <spec.json> <original.jar> <out.jar>} - remapped classes for compileOnly. */
    public static void main(String[] a) throws IOException {
        Spec spec;
        try (Reader r = new InputStreamReader(new FileInputStream(a[0]), StandardCharsets.UTF_8)) { spec = Spec.parse(r); }
        Map<String, byte[]> classes = collect(spec, new File(a[1]));
        File out = new File(a[2]);
        if (out.getParentFile() != null) out.getParentFile().mkdirs();
        try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(out))) {
            for (Map.Entry<String, byte[]> e : classes.entrySet()) {
                z.putNextEntry(new ZipEntry(e.getKey() + ".class"));
                z.write(e.getValue());
                z.closeEntry();
            }
        }
        System.out.println("OriginalCode: " + classes.size() + " classes -> " + out);
    }
}
