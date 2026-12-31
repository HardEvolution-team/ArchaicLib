package com.electrifiedded.archaiclib.haev.client.config;

import com.electrifiedded.archaiclib.haev.HaevModule;
import com.electrifiedded.archaiclib.haev.Tags;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.resources.IResourcePack;
import net.minecraft.client.resources.data.IMetadataSection;
import net.minecraft.client.resources.data.MetadataSerializer;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.event.TextureStitchEvent;
import net.minecraftforge.client.resource.VanillaResourceType;
import net.minecraftforge.fml.client.FMLClientHandler;
import net.minecraftforge.fml.client.event.ConfigChangedEvent;
import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Predicate;

/**
 * The Gothic texture pack ({@link TexturePacks}). Its pictures lie in {@code assets/archaiclib/gothic} as JPEG, painted by
 * {@code tools/gothic/gothic.py}; {@code pack.txt} says which texture of the game or of a mod gets which picture in which
 * colours, so one picture serves many blocks. The block atlas gets them from {@link GothicSprite}, made ready on other
 * threads; the Horror shader reads the relief of the same pictures. The pack stands above all other resource packs.
 */
@Mod.EventBusSubscriber(modid = Tags.MOD_ID, value = Side.CLIENT)
public final class GothicPack implements IResourcePack {
    public static final GothicPack INSTANCE = new GothicPack();
    /** Side of the colours; normals and heights have half of it. */
    public static final int SIZE = 1024;

    /** One painted picture. {@code depth} of its relief in blocks, {@code endless} if it goes on over its edges. */
    public record Picture(String name, float depth, boolean endless, boolean clear) {}

    /** A texture of the game: factors for the plain and the tinted part of the picture, sRGB. */
    public record Texture(String name, Picture picture, int mode, float[] plain, float[] tinted) {
        /** The tinted part has the colour of the biome. */
        public boolean biome() { return mode == 1; }

        /** Textures with the same one look the same. */
        List<Object> look() { return List.of(picture.name, mode, plain[0], plain[1], plain[2], tinted[0], tinted[1], tinted[2]); }
    }

    private static final int OVERLAY = 2;
    private static final Map<String, Picture> PICTURES = new LinkedHashMap<>();
    /** By the name of the sprite, {@code minecraft:blocks/stone}. Only textures of mods that are here. */
    private static final Map<String, Texture> TEXTURES = new HashMap<>();
    /** Path in the game to a file as it is. */
    private static final Map<String, String> FILES = Map.of(
            "archaiclib:textures/blocks/gothic_flame.png.mcmeta", "gothic_flame.mcmeta",
            "minecraft:models/block/normal_torch.json", "torch.json",
            "minecraft:models/block/normal_torch_wall.json", "torch_wall.json",
            "minecraft:models/item/torch.json", "torch_item.json");
    private static final String FLAME = "archaiclib:textures/blocks/gothic_flame.png";
    private static final Set<String> DOMAINS = new HashSet<>();

    private static final ExecutorService WORKERS = Executors.newFixedThreadPool(Math.max(2, Math.min(8, Runtime.getRuntime().availableProcessors() - 2)), r -> {
        Thread t = new Thread(r, "ArchaicLib Gothic");
        t.setDaemon(true);
        t.setPriority(Thread.NORM_PRIORITY - 1);
        return t;
    });

    private static boolean active;
    private static int resolution;
    private static Map<String, GothicSprite> sprites = Map.of();

    private GothicPack() {}

    /** Before the first loading of resources. */
    public static void install() {
        active = com.electrifiedded.archaiclib.config.Modules.gothicTextures;
        resolution = TexturePacks.gothic.resolution.side;
        if (active) prepare();
    }

    public static boolean active() { return active; }

    public static ExecutorService workers() { return WORKERS; }

    /** The list of packs the game is about to load, with this one above all the others. See {@code GothicPackOrderMixin}. */
    public static List<IResourcePack> onTop(List<IResourcePack> packs) {
        if (!active) return packs;
        List<IResourcePack> out = new ArrayList<>(packs);
        out.remove(INSTANCE);
        out.add(INSTANCE);
        return out;
    }

    /** Null if the pack is off or has nothing for it. */
    public static Texture texture(String sprite) { return active ? TEXTURES.get(sprite) : null; }

    /** Pictures that the shader draws itself: with a relief, or church windows. */
    public static List<Picture> reliefs() {
        Set<Picture> used = new HashSet<>();
        for (Texture t : TEXTURES.values()) used.add(t.picture);
        List<Picture> out = new ArrayList<>();
        for (Picture p : PICTURES.values()) if ((p.depth > 0 || window(p.name)) && used.contains(p)) out.add(p);
        return out;
    }

    /** Coloured glass: the shader needs to know where the lead is. */
    public static boolean window(String picture) { return picture.equals("stained_glass"); }

    private static void read() {
        if (!PICTURES.isEmpty()) return;
        try (BufferedReader in = new BufferedReader(new InputStreamReader(open("pack.txt"), StandardCharsets.UTF_8))) {
            for (String line; (line = in.readLine()) != null; ) {
                String[] p = line.split(" ");
                if (p[0].equals("pic")) PICTURES.put(p[1], new Picture(p[1], Float.parseFloat(p[2]), p[3].equals("1"), p[4].equals("1")));
                else if (p[0].equals("tex")) {
                    String domain = p[1].substring(0, p[1].indexOf(':'));
                    if (!domain.equals("minecraft") && !Loader.isModLoaded(domain)) continue;
                    float[] f = new float[6];
                    for (int i = 0; i < 6; i++) f[i] = Float.parseFloat(p[4 + i]);
                    String name = p[1].replace("%20", " ");
                    TEXTURES.put(name, new Texture(name, PICTURES.get(p[2]), Integer.parseInt(p[3]), new float[]{f[0], f[1], f[2]}, new float[]{f[3], f[4], f[5]}));
                    DOMAINS.add(domain);
                }
            }
        } catch (IOException | RuntimeException e) {
            HaevModule.LOGGER.error("The Gothic pack cannot be read", e);
        }
        DOMAINS.add("minecraft");
        DOMAINS.add("archaiclib");
    }

    /** Starts to make the sprites on other threads; the returned one is done when all of them are. */
    private static CompletableFuture<?> prepare() {
        read();
        Map<Picture, List<GothicSprite>> byPicture = new HashMap<>();
        Map<String, GothicSprite> all = new HashMap<>();
        Map<Picture, Integer> uses = new HashMap<>();
        Map<List<Object>, List<Texture>> looks = new LinkedHashMap<>();
        for (Texture t : TEXTURES.values()) looks.computeIfAbsent(t.look(), k -> new ArrayList<>()).add(t);
        for (List<Texture> l : looks.values()) uses.merge(l.get(0).picture, 1, Integer::sum);
        for (List<Texture> l : looks.values()) {
            Texture t = l.get(0);
            // A picture in many colours is a plain one: a smaller size keeps the atlas small.
            int n = uses.get(t.picture);
            GothicSprite s = new GothicSprite(t, n > 24 ? resolution / 4 : n > 8 ? resolution / 2 : resolution);
            for (int i = 1; i < l.size(); i++) all.put(l.get(i).name, new GothicSprite(l.get(i), s));
            all.put(t.name, s);
            byPicture.computeIfAbsent(t.picture, k -> new ArrayList<>()).add(s);
        }
        List<CompletableFuture<?>> work = new ArrayList<>();
        for (var e : byPicture.entrySet()) {
            work.add(CompletableFuture.runAsync(() -> {
                try {
                    Lit lit = light(e.getKey(), e.getValue().get(0).side());
                    for (GothicSprite s : e.getValue()) s.paint(lit);
                } catch (IOException x) {
                    throw new java.io.UncheckedIOException(x);
                }
            }, WORKERS));
        }
        CompletableFuture<?> done = CompletableFuture.allOf(work.toArray(CompletableFuture[]::new));
        for (GothicSprite s : all.values()) s.wait = done;
        sprites = all;
        return done;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void stitch(TextureStitchEvent.Pre e) {
        TextureMap map = e.getMap();
        if (!active || !map.getBasePath().equals("textures") || map != Minecraft.getMinecraft().getTextureMapBlocks()
                && Minecraft.getMinecraft().getTextureMapBlocks() != null) return;
        if (sprites.isEmpty() || sprites.values().iterator().next().used) prepare();      // F3+T
        for (GothicSprite s : sprites.values()) {
            s.used = true;
            map.setTextureEntry(s);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void stitched(TextureStitchEvent.Post e) {
        if (e.getMap() != Minecraft.getMinecraft().getTextureMapBlocks()) return;
        for (GothicSprite s : sprites.values()) s.join();
        for (GothicSprite s : sprites.values()) s.release();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void changed(ConfigChangedEvent.OnConfigChangedEvent e) {
        boolean on = com.electrifiedded.archaiclib.config.Modules.gothicTextures;
        int side = TexturePacks.gothic.resolution.side;
        if (!Tags.MOD_ID.equals(e.getModID()) || active == on && (!on || resolution == side)) return;
        resolution = side;
        Minecraft mc = Minecraft.getMinecraft();
        long start = System.nanoTime();
        // The game goes on while the pictures are made, then only models and textures are loaded again: no sounds, languages or shaders.
        CompletableFuture<?> ready = on ? prepare() : CompletableFuture.completedFuture(null);
        ready.whenComplete((r, x) -> mc.addScheduledTask(() -> {
            if (com.electrifiedded.archaiclib.config.Modules.gothicTextures != on || TexturePacks.gothic.resolution.side != side) return;    // changed again meanwhile
            active = on;
            long made = System.nanoTime();
            FMLClientHandler.instance().refreshResources(VanillaResourceType.TEXTURES, VanillaResourceType.MODELS);
            if (!on) sprites = Map.of();
            HaevModule.LOGGER.info("Gothic pack {}: pictures {} ms, reload {} ms", on ? "on" : "off", (made - start) / 1_000_000, (System.nanoTime() - made) / 1_000_000);
        }));
    }

    private static InputStream open(String file) throws IOException {
        InputStream in = GothicPack.class.getResourceAsStream("/assets/archaiclib/gothic/" + file);
        if (in == null) throw new FileNotFoundException(file);
        return in;
    }

    /** Pixels of a picture as 0xFFRRGGBB. {@code map}: c, n or m, see gothic.py. */
    public static int[] pixels(String name, char map) throws IOException {
        BufferedImage img;
        try (InputStream in = open(name + "_" + map + ".jpg")) {
            img = ImageIO.read(new javax.imageio.stream.MemoryCacheImageInputStream(in));     // no temporary files
        }
        int w = img.getWidth(), h = img.getHeight();
        if (img.getType() != BufferedImage.TYPE_3BYTE_BGR) return img.getRGB(0, 0, w, h, null, 0, w);
        byte[] b = ((DataBufferByte) img.getRaster().getDataBuffer()).getData();
        int[] out = new int[w * h];
        for (int i = 0, k = 0; i < out.length; i++, k += 3) out[i] = 0xFF000000 | (b[k + 2] & 255) << 16 | (b[k + 1] & 255) << 8 | b[k] & 255;
        return out;
    }

    /** A square picture in another size, both powers of two. */
    public static int[] resize(int[] px, int side) {
        int from = (int) Math.round(Math.sqrt(px.length));
        while (from > side) {
            px = com.electrifiedded.archaiclib.client.texture.Dxt5.half(px, from);
            from >>= 1;
        }
        while (from < side) {
            int to = from * 2, mask = from - 1;
            int[] out = new int[to * to];
            for (int y = 0; y < to; y++) for (int x = 0; x < to; x++) {
                int x0 = x >> 1, y0 = y >> 1, x1 = Math.max(0, Math.min(mask, x0 + (x & 1) * 2 - 1)), y1 = Math.max(0, Math.min(mask, y0 + (y & 1) * 2 - 1));
                int a = px[y0 * from + x0], b = px[y0 * from + x1], c = px[y1 * from + x0], d = px[y1 * from + x1], v = 0;
                for (int s = 0; s < 32; s += 8) v |= ((a >>> s & 255) * 9 + ((b >>> s & 255) + (c >>> s & 255)) * 3 + (d >>> s & 255) + 8 >> 4) << s;
                out[y * to + x] = v;
            }
            px = out;
            from = to;
        }
        return px;
    }

    /** A picture under soft light, not tinted yet. {@code gleam} and {@code part}: how much of the tinted colour, 0..255. */
    record Lit(int side, int[] color, byte[] gleam, byte[] part, byte[] alpha) {}

    /** For a game without the shader: light from above. */
    static Lit light(Picture pic, int side) throws IOException {
        int[] c = resize(pixels(pic.name, 'c'), side), n = resize(pixels(pic.name, 'n'), side), m = resize(pixels(pic.name, 'm'), side);
        byte[] gleams = new byte[c.length], part = new byte[c.length], alpha = new byte[c.length];
        for (int i = 0; i < c.length; i++) {
            float x = (n[i] >> 16 & 255) / 127.5f - 1, y = (n[i] >> 8 & 255) / 127.5f - 1, z = (float) Math.sqrt(Math.max(.02f, 1 - x * x - y * y));
            int kind = m[i] >> 8 & 255;
            float glow = Math.max(0, Math.min(1, (kind - 170) / 60f)), light = Math.max(0, -.30f * x - .60f * y + .74f * z);
            float l2 = light * light, l4 = l2 * l2, l8 = l4 * l4;
            float k = .47f + .84f * light;
            k += (1 - k) * glow;
            c[i] = 0xFF000000 | Math.min(255, (int) ((c[i] >> 16 & 255) * k)) << 16 | Math.min(255, (int) ((c[i] >> 8 & 255) * k)) << 8 | Math.min(255, (int) ((c[i] & 255) * k));
            gleams[i] = (byte) (l8 * l8 * l8 * (1 - (n[i] & 255) / 255f) * 46 * (1 - glow));
            float t = Math.max(0, Math.min(1, (kind - 13) / 51f));
            part[i] = (byte) (t * t * (3 - 2 * t) * 255);
            alpha[i] = pic.clear ? (byte) m[i] : -1;
        }
        return new Lit(side, c, gleams, part, alpha);
    }

    /** The picture as one texture of the game. */
    static int[] tint(Lit lit, Texture t) {
        int[] out = new int[lit.color.length];
        float[] f = t.plain, g = t.tinted;
        // Glass and leaves have hard edges, unless the glass is coloured.
        boolean hard = t.picture.clear && !t.picture.name.startsWith("stained");
        for (int i = 0; i < out.length; i++) {
            int c = lit.color[i], shine = lit.gleam[i] & 255, a = t.mode == OVERLAY ? lit.part[i] & 255 : lit.alpha[i] & 255;
            float k = (lit.part[i] & 255) / 255f;
            if (hard) a = a > 127 ? 255 : 0;
            out[i] = a << 24 | Math.min(255, (int) ((c >> 16 & 255) * (f[0] + (g[0] - f[0]) * k)) + shine) << 16
                    | Math.min(255, (int) ((c >> 8 & 255) * (f[1] + (g[1] - f[1]) * k)) + shine) << 8 | Math.min(255, (int) ((c & 255) * (f[2] + (g[2] - f[2]) * k)) + shine);
        }
        return out;
    }

    private static BufferedImage flame() throws IOException {
        int[] c = pixels("gothic_flame", 'c');
        int w = 256, h = c.length / w;
        for (int i = 0; i < c.length; i++) {
            int top = Math.max(c[i] >> 16 & 255, Math.max(c[i] >> 8 & 255, c[i] & 255));
            if (top < 96) c[i] = 0xC02000;                              // clear pixels keep a fire colour for the mipmaps
        }
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        out.setRGB(0, 0, w, h, c, 0, w);
        return out;
    }

    private static InputStream png(BufferedImage img) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(1 << 20);
        ImageWriter writer = ImageIO.getImageWritersByFormatName("png").next();
        ImageWriteParam p = writer.getDefaultWriteParam();
        p.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        p.setCompressionQuality(.9f);                                   // it is read back at once: quick, not small
        try (ImageOutputStream to = ImageIO.createImageOutputStream(out)) {
            writer.setOutput(to);
            writer.write(null, new IIOImage(img, null, null), p);
        } finally {
            writer.dispose();
        }
        return new ByteArrayInputStream(out.toByteArray());
    }

    private static Texture at(ResourceLocation at) {
        String path = at.getPath();
        if (!path.startsWith("textures/block") || !path.endsWith(".png")) return null;
        return TEXTURES.get(at.getNamespace() + ":" + path.substring(9, path.length() - 4));
    }

    /** The atlas does not ask here, only mods that read files of textures by themselves: a small picture is enough for them. */
    @Override
    public InputStream getInputStream(ResourceLocation at) throws IOException {
        if (active) {
            String name = at.toString(), file = FILES.get(name);
            if (file != null) return open(file);
            if (name.equals(FLAME)) return png(flame());
            Texture t = at(at);
            if (t != null) {
                int side = 128;
                BufferedImage img = new BufferedImage(side, side, BufferedImage.TYPE_INT_ARGB);
                img.setRGB(0, 0, side, side, tint(light(t.picture, side), t), 0, side);
                return png(img);
            }
        }
        throw new FileNotFoundException(at.toString());
    }

    @Override
    public boolean resourceExists(ResourceLocation at) {
        if (!active) return false;
        String name = at.toString();
        return FILES.containsKey(name) || name.equals(FLAME) || at(at) != null;
    }

    /** For {@code VintageFixCompat}. */
    public List<String> listPaths(Predicate<String> filter) {
        List<String> out = new ArrayList<>();
        if (!active) return out;
        for (String s : FILES.keySet()) out.add("assets/" + s.replace(':', '/'));
        out.add("assets/" + FLAME.replace(':', '/'));
        for (String s : TEXTURES.keySet()) out.add("assets/" + s.replace(":", "/textures/") + ".png");
        out.removeIf(filter.negate());
        return out;
    }

    @Override
    public Set<String> getResourceDomains() { return DOMAINS; }

    @Override
    public <T extends IMetadataSection> T getPackMetadata(MetadataSerializer serializer, String section) { return null; }

    @Override
    public BufferedImage getPackImage() throws IOException { throw new FileNotFoundException("pack.png"); }

    @Override
    public String getPackName() { return "ArchaicLib Gothic"; }
}
