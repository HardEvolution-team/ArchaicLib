"""python pack.py <minecraft client jar> <mods folder> [sheet.jpg]: writes assets/archaiclib/gothic/pack.txt - which texture of the game
gets which picture and in which colours. From the jars only average colours are taken, never pixels.

pic <name> <depth of the relief in blocks> <1 = endless> <1 = has alpha>
tex <texture> <picture> <mode> <factors r g b of the plain part> <of the tinted part>      (factors in sRGB)
Modes: 0 as it is, 1 the tinted part takes the colour of the biome, 2 only the tinted part is drawn (overlay)."""
import glob, io, os, re, sys, zipfile
import numpy as np
from PIL import Image, ImageDraw
from gothic import ALL, OUT, MEANS, depth_of
from blocks import MORE

DYES = "black blue brown cyan gray green light_blue lime magenta orange pink purple red silver white yellow".split()
own, avg, mineral, ore = "own", "avg", "mineral", "ore"
# texture (full match), picture, how it is coloured
RULES = {"minecraft": [
    (r"stone", "stone", own), (r"cobblestone", "cobble", own), (r"cobblestone_mossy", "cobble_mossy", own), (r"stonebrick", "stonebrick", own), (r"stonebrick_mossy", "stonebrick_mossy", own),
    (r"stonebrick_cracked", "stonebrick_cracked", own), (r"stonebrick_carved", "carved", own), (r"stone_slab_(top|side)", "polished", own), (r"stone_granite", "granite", own), (r"stone_diorite", "diorite", own),
    (r"stone_andesite", "andesite", own), (r"stone_\w+_smooth", "polished", avg), (r"brick", "bricks", own), (r"nether_brick", "bricks_dark", own), (r"red_nether_brick", "bricks_dark", avg), (r"end_bricks", "bricks_grey", avg),
    (r"sandstone_normal|red_sandstone_normal", "sandstone", avg), (r"(red_)?sandstone_carved", "sandstone_carved", avg), (r"(red_)?sandstone_bottom", "sandstone_bottom", avg), (r"(red_)?sandstone_(smooth|top)", "polished", avg),
    (r"quartz_block_(side|top|bottom)", "polished", avg), (r"quartz_block_chiseled(_top)?", "carved", avg), (r"quartz_block_lines|purpur_pillar|bone_block_side", "flutes", avg), (r"quartz_block_lines_top|purpur_pillar_top|bone_block_top", "flutes_top", avg),
    (r"purpur_block", "pavement", avg), (r"prismarine_bricks", "pavement", avg), (r"prismarine_dark", "stonebrick", avg), (r"prismarine_rough", "cobble", avg), (r"end_stone", "endstone", own), (r"bedrock", "stone", avg), (r"obsidian", "obsidian", own),
    (r"coal_block", "coalblock", own), (r"sponge", "sponge", own), (r"sponge_wet", "sponge", avg), (r"gravel", "gravel", own), (r"dirt", "dirt", own), (r"coarse_dirt", "coarse", own), (r"grass_top", "grass", "biome"),
    (r"grass_side", "grass_side", "green"), (r"grass_side_overlay", "grass_side", "overlay"), (r"grass_side_snowed", "grass_side", "snow"), (r"dirt_podzol_side", "grass_side", "litter"), (r"mycelium_side", "grass_side", "threads"),
    (r"dirt_podzol_top", "podzol", own), (r"mycelium_top", "mycelium", own), (r"grass_path_top", "path", own), (r"grass_path_side", "dirt", own), (r"farmland_dry", "farmland", own), (r"farmland_wet", "farmland", avg),
    (r"sand", "sand", own), (r"red_sand", "sand", avg), (r"concrete_powder_\w+", "sand", avg), (r"clay", "clay", own), (r"soul_sand", "soulsand", own), (r"netherrack", "netherrack", own), (r"nether_wart_block", "warts", own), (r"snow", "snow", own),
    (r"ice_packed", "ice", own), (r"(iron|gold)_ore", "ore_metal", ore), (r"(diamond|emerald|coal)_ore", "ore_gem", ore), (r"(redstone|lapis)_ore", "ore_dust", ore), (r"quartz_ore", "ore_nether", ore), (r"(iron|gold)_block", "metal", mineral),
    (r"(diamond|emerald|lapis|redstone)_block", "jewels", mineral), (r"planks_(birch|jungle)", "planks_b", avg), (r"planks_(spruce|acacia|big_oak)", "planks_c", avg), (r"log_birch", "birch", own), (r"log_(spruce|jungle|big_oak|acacia)", "bark_b", avg),
    (r"log_(birch|spruce|jungle|big_oak|acacia)_top", "log_oak_top", "heartwood"), (r"wool_colored_\w+", "wool", avg), (r"concrete_(?!powder)\w+", "plaster", avg), (r"hardened_clay(_stained_\w+)?", "tiles", avg), (r"hay_block_side", "hay_side", own), (r"hay_block_top", "hay_top", own),
    (r"bookshelf", "bookshelf", own), (r"noteblock|jukebox_side", "noteblock", own), (r"jukebox_top", "jukebox_top", own), (r"door_wood_lower|door_(birch|spruce|jungle|acacia|dark_oak)_lower", "door_low", "door"), (r"door_wood_upper|door_(birch|spruce|jungle|acacia|dark_oak)_upper", "door_up", "door"),
    (r"trapdoor", "trapdoor", own), (r"tnt_side", "tnt_side", own), (r"tnt_top", "tnt_top", own), (r"tnt_bottom", "tnt_bottom", own), (r"dispenser_front_(horizontal|vertical)", "dispenser", own), (r"dropper_front_(horizontal|vertical)", "dropper", own),
    (r"piston_top_normal", "piston_top", own), (r"piston_top_sticky", "piston_sticky", own), (r"piston_side", "piston_side", own), (r"piston_bottom", "furnace_top", own), (r"redstone_lamp_off", "lamp_off", own), (r"redstone_lamp_on", "lamp_on", own),
    (r"sea_lantern", "sea_lantern", own), (r"glowstone", "glowstone", own), (r"magma", "magma", own), (r"pumpkin_side", "pumpkin_side", own), (r"pumpkin_face_off", "pumpkin_face", own), (r"pumpkin_face_on", "pumpkin_lit", own), (r"pumpkin_top", "pumpkin_top", own),
    (r"melon_side", "pumpkin_side", avg), (r"melon_top", "pumpkin_top", avg), (r"glass", "glass", own), (r"glass_(?!pane)\w+", "stained_glass", mineral), (r"leaves_(oak|jungle|big_oak)", "leaves", "biome"), (r"leaves_(birch|acacia)", "leaves_small", "biome"),
    (r"leaves_spruce", "leaves_needle", "biome"), (r"ladder", "ladder", own),
    *[(k, k, own) for k in "planks_oak log_oak log_oak_top crafting_table_top crafting_table_side crafting_table_front furnace_side furnace_top furnace_front_off furnace_front_on torch_on".split()]],
 "thermalfoundation": [(r"ore/ore_(?!fluid)\w+", "ore_metal", ore), (r"storage/block_(charcoal|coke)", "coalblock", avg), (r"storage/block_\w+", "metal", mineral)],
 "ic2": [(r"resource/(copper|tin|lead)_ore", "ore_metal", ore), (r"resource/uranium_ore", "ore_gem", ore), (r"resource/basalt", "cobble", avg), (r"resource/(bronze|copper|lead|silver|steel|tin)_block", "metal", mineral), (r"resource/reinforced_stone", "stonebrick", avg),
         (r"cf/wall_\w+", "plaster", avg), (r"cf/(reinforced_)?foam", "endstone", avg), (r"steam/refractory_bricks", "bricks_grey", avg), (r"steam/casing_side", "plate", mineral)],
 "mekanism": [(r"(copper|lead|osmium|tin)ore", "ore_metal", ore), (r"(fluorite|uranium)ore", "ore_gem", ore), (r"(bronze|copper|lead|osmium|steel|tin|uranium)block", "metal", mineral), (r"coalblock", "coalblock", avg), (r"saltblock", "snow", avg), (r"boiler_casing|thermal_evaporation_block", "plate", mineral)],
 "mekanismgenerators": [(r"(fission_reactor|turbine)_casing", "plate", mineral)],
 "mekanismecoenergistics": [(r"(titanium|iridium|uranium)ore", "ore_metal", ore), (r"(titanium|iridium|uranium)block", "metal", mineral)],
 "galacticraftcore": [(r"ore_\w+", "ore_metal", ore), (r"moonore_sapphire", "ore_gem", ore), (r"moonore_cheese", "ore_dust", ore), (r"block_(aluminum|copper|meteoric_iron|tin)", "metal", mineral), (r"block_silicon", "jewels", mineral), (r"brick", "bricks_grey", avg), (r"deco_block", "polished", avg)],
 "galacticraftplanets": [(r"ore_(aluminum|copper|galena|ilmenite|iron|tin)\w*", "ore_metal", "ore_host"), (r"ore_(quartz|silicon|solar)\w*", "ore_gem", "ore_host"), (r"block_(lead|titanium)", "metal", mineral), (r"(dungeon_)?brick\w*", "bricks_grey", avg), (r"cobblestone", "cobble", avg), (r"venus_rock_(0|1|3|scorched)", "stone", avg), (r"venus_rock_2", "magma", own)],
 "forestry": [(r"ores/(copper|tin)", "ore_metal", ore), (r"ores/apatite", "ore_gem", ore), (r"ash_brick", "bricks_grey", avg), (r"ash", "sand", avg), (r"soil/(bog|humus|peat)", "coarse", avg), (r"wood/planks\.[a-m]\w*", "planks_b", avg), (r"wood/planks\.[n-z]\w*", "planks_c", avg), (r"storage/\w+", "metal", mineral)],
 "quark": [(r"stone_(basalt|jasper|limestone|marble|slate)", "stone", avg), (r"stone_(basalt|jasper|limestone|marble|slate)_smooth", "polished", avg), (r"stone_\w+_bricks", "stonebrick", avg), (r"stone_\w+_carved", "carved", avg), (r"stone_(\w+_)?pavement", "pavement", avg),
           (r"stained_planks_\w+", "planks_c", avg), (r"cobbed_stone", "cobble", avg), (r"(red_|soul_)?sandstone_bricks|sandy_bricks|snow_bricks|charred_nether_bricks|glazed_nether_brick|overrides/brick", "bricks_grey", avg), (r"soul_sandstone_side", "sandstone", avg), (r"soul_sandstone_carved", "sandstone_carved", avg),
           (r"soul_sandstone_bottom", "sandstone_bottom", avg), (r"soul_sandstone_(smooth|top)", "polished", avg), (r"iron_plate(_rusted)?", "plate", mineral), (r"charcoal_block", "coalblock", avg), (r"biotite_block_(side|top|bottom)", "polished", avg), (r"biotite_block_lines", "flutes", avg), (r"biotite_block_lines_top", "flutes_top", avg),
           (r"biotite_block_chiseled(_top)?", "carved", avg), (r"biotite_ore", "ore_end", "biotite"), (r"bookshelf_\w+", "bookshelf", own), (r"(icy|fire)_stone", "cobble", avg), (r"(icy|fire)_stone_bricks", "stonebrick", avg), (r"magma_bricks", "magma", own), (r"sugar_block", "snow", avg), (r"gravisand", "sand", avg), (r"duskbound_block|midori_block", "pavement", avg),
           (r"overrides/stone_(andesite|diorite|granite)", None, own), (r"netherrack_bricks|red_netherrack_bricks", "bricks_grey", avg)],
 "appliedenergistics2": [(r"quartz_ore|charged_quartz_ore", "ore_gem", ore), (r"quartz_block|fluix_block", "jewels", mineral), (r"chiseled_quartz_block_(side|top)", "carved", avg), (r"quartz_pillar_side", "flutes", avg), (r"quartz_pillar_top", "flutes_top", avg), (r"sky_stone_block", "stone", avg), (r"smooth_sky_stone_block", "polished", avg), (r"sky_stone_brick", "stonebrick", avg), (r"sky_stone_small_brick", "bricks_grey", avg)],
 "enderio": [(r"block_alloy_(?!smelter)\w+", "metal", mineral), (r"block_dark_steel_\w*pressure_plate", None, own), (r"block_(soul_|enhanced_)?machine_(bottom|template)", "plate", mineral), (r"block_reinforced_obsidian", "obsidian", own)],
 "draconicevolution": [(r"animated/draconium_ore", "ore_gem", ore), (r"animated/draconium_ore_nether", "ore_nether", ore), (r"animated/draconium_ore_end", "ore_end", ore), (r"draconium_block(_charged)?|draconic_block", "metal", mineral), (r"animated/infused_obsidian", "obsidian", own), (r"machine_side", "plate", mineral)],
 "avaritia": [(r"deadrock[1-3]", "stonebrick_cracked", avg), (r"deadrock0", "stone", avg), (r"deadrock4", "carved", avg)],
 "thermalcultivation": [(r"soil/soil_\w+", "coarse", avg)],
 "gravisuite": [], "threng": [(r"machine/machine_side", "plate", mineral)], "mia": [(r"biomesoplenty/white_sandstone_bricks", "bricks_grey", avg)],
 "extrautils2": [], "cyclicmagic": [(r"peat_(un)?baked", "coarse", avg)],
}
STATIC = {"green": (74, 92, 44), "snow": (214, 222, 232), "litter": (104, 68, 36), "threads": (122, 106, 122)}


def lin(c): return (np.asarray(c, np.float32) / 255) ** 2.2
def average(px, w=None):
    a = lin(px); return ((a * (1 if w is None else w[:, None])).sum(0) / (len(a) if w is None else max(w.sum(), 1e-6))) ** (1 / 2.2)


def tone(c, dark=.80, pale=.78):
    """The colour of the game in the light of this pack: a little darker and duller."""
    g = float(np.dot(c, (.3, .59, .11))); c = (g + (c - g) * pale) * dark; top = max(c.max(), 1e-3); return np.clip(c * (min(top, .5 + (top - .5) * .45) / top), .012, 1)


def main(client, mods, sheet=None):
    found = {}
    for jar in [client, *sorted(glob.glob(mods + "/*.jar"))]:
        try: z = zipfile.ZipFile(jar)
        except Exception: continue
        for n in z.namelist():
            m = re.match(r"assets/([^/]+)/textures/(blocks?/(.*))\.png$", n)
            if not m or m[1] not in RULES: continue
            for rx, pic, how in RULES[m[1]]:
                if re.fullmatch(rx, m[3]):
                    if pic:
                        try: im = Image.open(io.BytesIO(z.read(n))).convert("RGBA")
                        except Exception: break
                        w, h = im.size; found[f"{m[1]}:{m[2]}"] = (pic, how, im.crop((0, 0, w, min(w, h))))
                    break
    used = sorted({v[0] for v in found.values()} | {"gothic_iron"}); lines = []; view = []
    for p in used: d, e = depth_of(p); lines.append(f"pic {p} {d:.3f} {int(e)} {int(d == 0)}")
    found["archaiclib:blocks/gothic_iron"] = ("gothic_iron", own, None)
    for t, (pic, how, im) in sorted(found.items()):
        plain, tinted, share = np.load(f"{MEANS}/{pic}.npy"); share = share[0]; f, g, mode = np.ones(3), np.ones(3), 0
        px = None if im is None else np.asarray(im).reshape(-1, 4)
        if px is not None: px = px[px[:, 3] > 40][:, :3].astype(np.float32)
        div = lambda c, base: np.clip(c / np.maximum(base, .02), .03, 3.2)
        if how == avg: f = div(tone(average(px)), plain)
        elif how == "door": f = div(tone(average(px)), plain) if "wood" not in t else f
        elif how == mineral: g = div(tone(average(px), .90, .92), tinted)
        elif how == "heartwood":
            q = np.asarray(im.resize((16, 16), 0))[4:12, 4:12, :3].reshape(-1, 3).astype(np.float32); f = div(tone(average(q)), plain)
        elif how in (ore, "ore_host", "biotite"):
            mid = np.median(px, 0); d = np.abs(px - mid).sum(1) + 2.2 * np.abs((px.max(1) - px.min(1)) - (mid.max() - mid.min())); k = d >= np.quantile(d, .82)
            bright = px[k].sum(1) >= np.quantile(px[k].sum(1), .35) if "coal" not in t and "biotite" not in t and "titanium" not in t else px[k].sum(1) <= np.quantile(px[k].sum(1), .5)
            g = div(np.clip(average(px[k][bright]) * .90, .03, .80), tinted)
            if how == "ore_host": f = div(tone(mid / 255), plain)
        elif how == "biome": g, mode = np.array((1.25,) * 3) if "leaves" in t else np.array((1.45,) * 3), 1
        elif how == "overlay": g, mode = np.array((1.45,) * 3), 2
        elif how in STATIC: g = div(np.array(STATIC[how]) / 255, tinted)
        if t.endswith("/grass_side"): mode = 1
        lines.append(f"tex {t} {pic} {mode} " + " ".join(f"{v:.3f}" for v in (*f, *g))); view.append((t, pic, f, g, mode, im))
    lines += ["file archaiclib:blocks/gothic_flame gothic_flame 4"]
    open(os.path.join(OUT, "pack.txt"), "w", newline="\n").write("\n".join(lines) + "\n")
    print(len(used), "pictures for", len(view), "textures"); left = {*ALL, *MORE} - set(used); print("not used:", left)
    if sheet:
        c = 20; W = Image.new("RGB", (c * 98, (len(view) + c - 1) // c * 108)); d = ImageDraw.Draw(W); cache = {}
        for i, (t, pic, f, g, mode, im) in enumerate(view):
            if pic not in cache: cache[pic] = [np.asarray(Image.open(f"{OUT}/{pic}_{s}.jpg").resize((96, 96), 4), np.float32) / 255 for s in "cm"]
            a, b = cache[pic]; k = np.clip((b[..., 1:2] - .05) / .2, 0, 1); q = a * (f * (1 - k) + g * k * ((.5, .68, .3) if mode else 1)) * b[..., 2:3]
            x, y = i % c * 98, i // c * 108; W.paste(Image.fromarray((np.clip(q * 1.25, 0, 1) * 255).astype(np.uint8)), (x, y))
            if im: W.paste(im.convert("RGB").resize((24, 24), 0), (x, y))
            d.text((x, y + 96), t.split("/")[-1][:16], fill="white")
        W.save(sheet, quality=88)


if __name__ == "__main__": main(*sys.argv[1:])
