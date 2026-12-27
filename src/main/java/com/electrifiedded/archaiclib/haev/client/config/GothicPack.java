package com.electrifiedded.archaiclib.haev.client.config;

import com.electrifiedded.archaiclib.client.resources.ArchaicPackInstaller;
import com.electrifiedded.archaiclib.haev.Tags;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.IResourcePack;
import net.minecraft.client.resources.data.IMetadataSection;
import net.minecraft.client.resources.data.MetadataSerializer;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.client.event.ConfigChangedEvent;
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
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.SoftReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * The Gothic texture pack ({@link TexturePacks}). Its pictures lie in {@code assets/archaiclib/gothic} as JPEG: colour
 * without light ({@code _c}), normals and metal ({@code _n}), height, roughness and occlusion ({@code _m}); they are
 * painted by {@code tools/gothic/gothic.py}. The game gets PNG files with soft light baked in, the Horror shader
 * reads the originals. It stands before the player's own packs, so those can replace any picture.
 */
@Mod.EventBusSubscriber(modid = Tags.MOD_ID, value = Side.CLIENT)
public final class GothicPack implements IResourcePack {
    public static final GothicPack INSTANCE = new GothicPack();
    public static final int SIZE = 1024;

    private static final String BLOCKS = "minecraft:textures/blocks/", OWN = "archaiclib:textures/blocks/";
    /** Path in the game to the name of the picture here, or to a file as it is. */
    private static final Map<String, String> FILES = new HashMap<>();
    static {
        for (String s : new String[]{"planks_oak", "log_oak", "log_oak_top", "crafting_table_top", "crafting_table_side", "crafting_table_front",
                "furnace_side", "furnace_top", "furnace_front_off", "furnace_front_on", "torch_on"}) FILES.put(BLOCKS + s + ".png", s);
        FILES.put(OWN + "gothic_iron.png", "gothic_iron");
        FILES.put(OWN + "gothic_flame.png", "gothic_flame");
        FILES.put(OWN + "gothic_flame.png.mcmeta", "gothic_flame.mcmeta");
        FILES.put("minecraft:models/block/normal_torch.json", "torch.json");
        FILES.put("minecraft:models/block/normal_torch_wall.json", "torch_wall.json");
        FILES.put("minecraft:models/item/torch.json", "torch_item.json");
    }

    private final Map<String, SoftReference<byte[]>> painted = new HashMap<>();
    private static boolean active;

    private GothicPack() {}

    /** Before the first loading of resources. */
    public static void install() {
        active = TexturePacks.gothic.enabled;
        ArchaicPackInstaller.addDefaultPack(INSTANCE);
    }

    public static boolean active() { return active; }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void changed(ConfigChangedEvent.OnConfigChangedEvent e) {
        if (!Tags.MOD_ID.equals(e.getModID()) || active == TexturePacks.gothic.enabled) return;
        active = TexturePacks.gothic.enabled;
        Minecraft mc = Minecraft.getMinecraft();
        mc.addScheduledTask(mc::refreshResources);
    }

    /** True when the game shows our picture and not one of a pack above. */
    public static boolean shows(String texture) {
        if (!active) return false;
        try (var r = Minecraft.getMinecraft().getResourceManager().getResource(new ResourceLocation(BLOCKS + texture + ".png"))) {
            return INSTANCE.getPackName().equals(r.getResourcePackName());
        } catch (IOException e) {
            return false;
        }
    }

    private static InputStream open(String file) throws IOException {
        InputStream in = GothicPack.class.getResourceAsStream("/assets/archaiclib/gothic/" + file);
        if (in == null) throw new FileNotFoundException(file);
        return in;
    }

    /** Pixels of a picture as 0xRRGGBB. {@code map}: c, n or m. */
    public static int[] pixels(String name, char map) throws IOException {
        BufferedImage img;
        try (InputStream in = open(name + "_" + map + ".jpg")) { img = ImageIO.read(in); }
        return img.getRGB(0, 0, img.getWidth(), img.getHeight(), null, 0, img.getWidth());
    }

    /** For a game without the shader: light from above, hollows dark. */
    private static BufferedImage paint(String name) throws IOException {
        int[] c = pixels(name, 'c');
        int w = name.equals("gothic_flame") ? 512 : SIZE, h = c.length / w;
        if (name.equals("gothic_flame")) {
            for (int i = 0; i < c.length; i++) {
                int top = Math.max(c[i] >> 16 & 255, Math.max(c[i] >> 8 & 255, c[i] & 255));
                c[i] = top < 96 ? 0xC02000 : c[i] | 0xFF000000;       // clear pixels keep a fire colour for the mipmaps
            }
        } else {
            int[] n = pixels(name, 'n'), m = pixels(name, 'm');
            for (int i = 0; i < c.length; i++) {
                float x = (n[i] >> 16 & 255) / 127.5f - 1, y = (n[i] >> 8 & 255) / 127.5f - 1, z = (float) Math.sqrt(Math.max(.02f, 1 - x * x - y * y));
                float glow = Math.max(0, Math.min(1, ((n[i] & 255) - 170) / 60f)), light = Math.max(0, -.30f * x - .60f * y + .74f * z);
                float gleam = (float) Math.pow(light, 24) * (1 - (m[i] >> 8 & 255) / 255f) * 46;
                float k = (.45f + .82f * light) * (.35f + .65f * (m[i] & 255) / 255f);
                k += (1 - k) * glow;
                gleam *= 1 - glow;
                c[i] = 0xFF000000 | shade(c[i] >> 16 & 255, k, gleam) << 16 | shade(c[i] >> 8 & 255, k, gleam) << 8 | shade(c[i] & 255, k, gleam);
            }
        }
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        out.setRGB(0, 0, w, h, c, 0, w);
        return out;
    }

    private static int shade(int c, float k, float gleam) { return Math.min(255, (int) (c * k + gleam)); }

    private static byte[] png(String name) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(1 << 22);
        ImageWriter writer = ImageIO.getImageWritersByFormatName("png").next();
        ImageWriteParam p = writer.getDefaultWriteParam();
        p.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        p.setCompressionQuality(.9f);                                   // it is read back at once: quick, not small
        try (ImageOutputStream to = ImageIO.createImageOutputStream(out)) {
            writer.setOutput(to);
            writer.write(null, new IIOImage(paint(name), null, null), p);
        } finally {
            writer.dispose();
        }
        return out.toByteArray();
    }

    @Override
    public InputStream getInputStream(ResourceLocation at) throws IOException {
        String name = active ? FILES.get(at.toString()) : null;
        if (name == null) throw new FileNotFoundException(at.toString());
        if (name.indexOf('.') >= 0) return open(name);
        synchronized (name) {                                           // loaders may ask from many threads
            byte[] data;
            synchronized (painted) {
                SoftReference<byte[]> r = painted.get(name);
                data = r == null ? null : r.get();
            }
            if (data == null) {
                data = png(name);
                synchronized (painted) { painted.put(name, new SoftReference<>(data)); }
            }
            return new ByteArrayInputStream(data);
        }
    }

    @Override
    public boolean resourceExists(ResourceLocation at) { return active && FILES.containsKey(at.toString()); }

    /** For {@code VintageFixCompat}. */
    public List<String> listPaths(Predicate<String> filter) {
        List<String> out = new ArrayList<>();
        if (active) for (String s : FILES.keySet()) {
            String full = "assets/" + s.replace(':', '/');
            if (filter.test(full)) out.add(full);
        }
        return out;
    }

    @Override
    public Set<String> getResourceDomains() { return Set.of("minecraft", "archaiclib"); }

    @Override
    public <T extends IMetadataSection> T getPackMetadata(MetadataSerializer serializer, String section) { return null; }

    @Override
    public BufferedImage getPackImage() throws IOException { throw new FileNotFoundException("pack.png"); }

    @Override
    public String getPackName() { return "ArchaicLib Gothic"; }
}
