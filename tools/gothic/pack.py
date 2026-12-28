"""python pack.py <minecraft client jar> <mods folder> [sheet.jpg]: writes assets/archaiclib/gothic/pack.txt - which texture of the game
gets which picture and in which colours. From the jars only average colours are taken, never pixels.

pic <name> <depth of the relief in blocks> <1 = endless> <1 = has alpha>
tex <texture> <picture> <mode> <factors r g b of the plain part> <of the tinted part>      (factors in sRGB)
Modes: 0 as it is, 1 the tinted part takes the colour of the biome, 2 only the tinted part is drawn (overlay)."""
import glob, io, os, re, sys, zipfile
import numpy as np
from PIL import Image, ImageDraw
from gothic import ALL, OUT, MEANS, depth_of
from machines import MACHINES, MORE
MORE = MORE | MACHINES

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

# Machines. "mach": the casing in the colour of the edge of the original, the light in its brightest colour if the name says that it runs;
# "lit": it always does; "tier": as mach, the casing has a little of that colour too; "fire": fire or cold coal; "panel": colour of the
# middle; "hole": nothing is drawn. Textures with holes or joined to their neighbours (CTM) stay as they are.
mach, lit, tier, fire, panel, two = "mach", "lit", "tier", "fire", "panel", "two"
A_ = r"(_active|_on)?"
RULES["minecraft"] += [(r"glazed_terracotta_\w+", "glazed", two), (r"enchanting_table_top", "altar", own)]
RULES["ic2"] += [
    (r"barrel_bottomtop|wood_scaffold_bottomtop", "planks_b", avg), (r"barrel_sides|resource/rubber_wood_(sides|(dry|wet)_leftrightback)", "bark_b", avg), (r"barrel_tap|resource/rubber_wood_wet_front", "bark_tap", "resin"), (r"resource/rubber_wood_dry_front", "bark_tap", "dry"),
    (r"resource/rubber_wood_(dry_|wet_)?bottomtop", "log_oak_top", "heartwood"), (r"explosive/itnt_sides", "tnt_side", own), (r"explosive/(itnt|nuke)_top", "tnt_top", own), (r"explosive/(itnt|nuke)_bottom", "tnt_bottom", own), (r"explosive/nuke_sides|resource/uranium_block_bottomtop", "m_sign", lit),
    (r"resource/uranium_block_sides", "m_window", lit), (r"bronze_tank_side", "m_tubes", mach), (r"bronze_tank_cap", "m_top", mach), (r"iron_scaffold_sides", "truss", "whole"), (r"wood_scaffold_sides", "truss_wood", "whole"), (r"iron_scaffold_bottomtop", "plate", mineral), (r"resource/(advanced_)?machine", "m_top", mach),
    (r"steam/burning_box_front_active", "furnace_front_on", own), (r"steam/burning_box_front|steam/coke_kiln", "furnace_front_off", own), (r"steam/coke_kiln_active", "furnace_front_on", own), (r"steam/burning_box_top" + A_, "m_check", mach), (r"steam/coke_kiln_grate", "m_vent", mach), (r"steam/coke_kiln_hatch", "m_coil", mach),
    (r".*/sorting_machine_.*|.*/mining_pipe.*|personal/personal_chest.*", None, own),
    (r".*/(generator_front|solid_heat_generator_back|iron_furnace_front|electric_furnace_front)" + A_, "m_fire", fire), (r".*/(geo_generator_front|fluid_heat_generator_back)" + A_, "m_tubes3", mach),
    (r".*/(kinetic_generator_back|magnetizer_front)" + A_, "m_node", mach), (r".*/((wind_|steam_|stirling_|electric_)?kinetic_generator_front|(water|wind)_kinetic_generator_back|manual_kinetic_generator_sides|water_generator_(left|right))" + A_, "m_ring", mach),
    (r".*/(rt_generator_sides|rt_heat_generator_leftright|nuclear_reactor_top|reactor_chamber_sides)", "m_sign", lit), (r".*/(rt_(heat_)?generator_top|(water|wind)_generator_(back|front)|electric_kinetic_generator_back|steam_kinetic_generator_(back|left|right|leftright)|water_kinetic_generator_front|condenser_top|centrifuge_top|(advanced_)?miner_bottom)" + A_, "m_fan", mach),
    (r".*/(semifluid_generator_(front|leftright)|fluid_heat_generator_leftright|pump_leftright|steam_generator_(left|right|leftright)|tank_side|ore_washing_plant_(left|right)|extractor_leftright|electric_heat_generator_back|solid_heat_generator_(left|right)|liquid_heat_exchanger_(left|right|leftright)|condenser_(left|right|leftright)|metal_former_front|fermenter_leftright|reactor_fluid_port)" + A_, "m_tubes", mach),
    (r".*/(solar_generator_top|solar_distiller_(sides|top))", "m_solar", panel), (r".*/(stirling_generator_front|\w+_heat_generator_front|stirling_kinetic_generator_(bottomtop|leftrightback)|fermenter_front|liquid_heat_exchanger_front|blast_furnace_front|reactor_redstone_port|fluid_regulator_front)" + A_, "m_coil", mach),
    (r".*/(stirling_generator_back|fluid_bottler_front|canner_front|extractor_front|solid_canner_front|cropmatron_top)" + A_, "m_retort", mach), (r".*/(electric_heat_generator_(leftright|top)|electric_kinetic_generator_(leftright|top)|(blast_furnace|centrifuge|induction_furnace)_(leftright|top)|pump_front|rci_(lzh|rsh)_sides)" + A_, "m_check", mach),
    (r".*/(rt_heat_generator_back|condenser_(front|back|frontback)|centrifuge_front|tesla_coil_sides|iron_furnace_leftrightback)" + A_, "m_vent", mach), (r".*/(nuclear_reactor_(front|leftrightback)_active)|.*/teleporter_sides_active", "m_window", lit), (r".*/(nuclear_reactor_sides|fluid_regulator_(left|right|leftright|back)|steam_generator_(front|back|frontback)|ore_washing_plant_front|fermenter_back|teleporter_sides)" + A_, "m_window", mach),
    (r".*/(chunk_loader_side" + A_ + r"|(weighted_)?(fluid|item)_distributor_.*)", "m_arrows", lit), (r".*/(fluid_bottler_leftright|canner_(left|right|leftright)|cropmatron_(sides|leftright|back|front)|mass_fabricator_(back|left|right)|electrolyzer_(sides|leftrightback))" + A_, "m_tube", mach), (r".*/(advanced_)?miner_leftright" + A_, "m_tube", lit),
    (r".*/industrial_workbench_top", "crafting_table_top", own), (r".*/uu_assembly_bench_top", "altar", own), (r".*/item_buffer_.*", "coffer", own), (r".*/(luminator|terraformer_sides)" + A_, "m_core", mach), (r".*/teleporter_top" + A_ + r"|.*/advanced_miner_bottom_active", "m_rose", mach), (r".*/(mass_fabricator_front|scanner_top)", "m_rose", lit), (r".*/matter_generator_front" + A_, "m_rose", mach),
    (r".*/(block_cutter_(front|leftright)|(macerator|recycler)_top|crop_harvester_(sides|top))" + A_, "m_saw", mach), (r".*/(induction_furnace_front|metal_former_top|compressor_front|macerator_front|recycler_front|(advanced_)?miner_front)" + A_, "m_press", mach),
    (r".*/pattern_storage_(frontback|leftright)", "m_cells", mach), (r".*/replicator_(front|back|left|right)" + A_, "m_runes", mach), (r".*/replicator_top" + A_, "m_core", mach), (r".*/(scanner_(front|back|leftright)|energy_o_mat_front|trade_o_mat_front|trading_terminal_front)", "m_screen", lit),
    (r"wiring/.*(batbox|cesu|mfe|mfsu)_front" + A_, "m_node", lit), (r"wiring/.*(batbox|cesu|mfe|mfsu)_top" + A_, "m_cells", lit), (r"wiring/.*(batbox|cesu|mfe|mfsu)_bottom(top)?", "m_top", mach), (r"wiring/.*mfsu_.*", "m_vent", mach), (r"wiring/.*(batbox|cesu|mfe)_.*", "m_side", mach), (r"wiring/transformer/.*_front" + A_, "m_nodes", lit), (r"wiring/transformer/.*", "m_node", lit),
    (r"generator/reactor/reactor_vessel_plain", "plate", mineral), (r"(generator|machine|personal)/.*_(bottom|top|bottomtop|hatch)" + A_, "m_top", mach), (r"(generator|machine|personal)/.*", "m_side", mach)]
CELLS = [(r".*(energy_cell)[0-7]?", "m_cells", "charge"), (r"(improved_)?condenser", "m_core", lit), (r"crafting/(crafting_storage|storage|accelerator|coprocessor)_\w*(?<!light)|crafting/accelerator", "m_core", lit), (r".*interface\w*_arrow", "m_arrows", lit), (r"(?!interface_)\w*interface(perfect|quantum|patterns)?(_alternate)?|interface_alternate|\w+_access_node|advanced_me_collector", "m_coil", lit),
    (r"(controller|controller_column)", "m_runes", mach), (r"controller_inside_[ab]", "m_runes", mach), (r"controller(_column)?_(lights|conflict)", "m_runes", "solid"), (r"controller(_column)?_powered", "m_side", "hole"),
    (r"io_port(imp)?", "m_tubes3", lit), (r"io_port(imp)?_off", "m_tubes3", mach), (r"(io_port(imp)?|spatial_io_port)_side(_off)?|cell_workbench_side", "m_vent", mach), (r"spatial_io_port", "m_window", lit), (r"spatial_io_port_off", "m_window", mach), (r"(\w+_|inscriber/|chest/)?(bottom|top)|\w+_station_bottom|driveimp_(top|bottom)", "m_top", mach), (r"(security_station|drive|driveimp)_side|chest/side|vibration_chamber", "m_side", mach)]
RULES["appliedenergistics2"] += [(r"tnt_side", "tnt_side", own), (r"tnt_top", "tnt_top", own), (r"tnt_bottom", "tnt_bottom", own), (r"energy_acceptor", "m_node", lit), (r"vibration_chamber_front" + A_, "m_fire", fire), (r"crafting/unit", "m_core", mach), (r"quartz_growth_accelerator_on", "m_rose", lit), (r"quartz_growth_accelerator", "m_rose", mach), (r"quartz_growth_accelerator_side_on", "m_window", lit), (r"quartz_growth_accelerator_side", "m_window", mach), (r"cell_workbench", "m_press", mach),
    (r"grindstone_(bottom|top)|security_station_top|chest/top", None, own), *CELLS]
RULES["crazyae"] = [(r"solars/\w+_solar_top", "m_solar", panel), (r"solars/basic_solar_main", "m_top", mach), (r"energy_acceptor", "m_node", lit), (r"grindstone.*|inscriber/.*|mechanical/.*|charger.*|security_station_top", None, own), *CELLS]
RULES["nae2"] = [(r"exposer", "m_ring", mach), *CELLS]
RULES["ae2fc"] = [(r"(fluid|gas)_discretizer", "m_core", lit), (r"fluid_packet_decoder", "m_coil", lit), (r"fluid_level_maintainer", "m_screen", lit), (r"fluid_level_maintainer_side", "m_side", mach), (r"fluid_assembler", "m_check", lit), (r"(fluid_pattern|ultimate)_encoder_side", "m_vent", mach), (r"(fluid_pattern|ultimate)_encoder_top", "m_rose", mach), (r"burette_.*", None, own), *CELLS]
RULES["ae2stuff"] = [(r"grower/top" + "_(on|off)", "m_rose", mach), (r"grower/side_(on|off)", "m_window", mach), (r"wireless(_hub)?/side_(on|off).*", "m_coil", mach), (r"inscriber/side_(on|off)", "m_press", mach), (r"inscriber/(top|bottom)", "m_top", mach)]
RULES["ae2enhanced"] = [(r"(assembly|hyperdimensional)_controller", "m_screen", lit), (r"causal_anchor_core|computation_core|hyperdimensional_singularity_core", "m_rose", lit), *CELLS]
RULES["threng"] += [(r"big_assembler/controller" + A_, "m_screen", mach), (r"big_assembler/io_port" + A_, "m_ring", mach), (r"big_assembler/module_cpu" + A_, "m_core", mach), (r"big_assembler/module_pattern" + A_, "m_cells", mach), (r"big_assembler/vent" + A_, "m_vent", mach), (r"big_assembler/frame" + A_, "m_coil", mach), (r"machine/(aggregator|level_maintainer)" + A_, "m_screen", mach), (r"machine/centrifuge" + A_, "m_fan", mach), (r"machine/energizer" + A_, "m_tubes", mach), (r"machine/etcher" + A_, "m_press", mach), (r"machine/fast_crafter" + A_, "m_check", mach)]
TE_ = r"machine/machine_(face|active)_"; TD_ = r"device/device_(face|active)_"
RULES["thermalexpansion"] = [*[(TE_ + n, p, h) for n, p, h in (("brewer", "m_retort", mach), ("centrifuge", "m_fan", mach), ("charger", "m_tubes", mach), ("compactor|smelter_", "m_press", mach), ("crafter", "m_check", mach), ("furnace|" + TE_ + "smelter", "m_fire", fire), ("insolator", "m_tube", mach), ("precipitator", "m_window", mach), ("pulverizer", "m_press", mach), ("sawmill", "m_saw", mach))],
    *[(TD_ + n, p, mach) for n, p in (("diffuser", "m_vent"), ("factorizer", "m_nodes"), ("fluid_buffer", "m_tubes"), ("item_buffer", "m_arrows"), ("lexicon", "m_runes"), ("mob_catcher", "m_ring"), ("xp_collector", "m_core"))],
    *[(r"apparatus/apparatus_(face|active)_" + n, p, mach) for n, p in (("activator", "m_node"), ("breaker", "m_saw"), ("collector", "m_fan"))], (r"(apparatus/apparatus|machine/machine|device/device)_side", "m_side", mach), (r"(machine/machine|device/device)_(top|bottom)|storage/cache_(top|bottom)_\w", "m_top", mach), (r"storage/cache_side_\w", "m_tube", lit), (r"storage/cache_face_\w", "plate", mineral)]
RULES["enderio"] += [(r"block_(soul_|enhanced_|simple_)?machine_(side|back)", "m_side", mach), (r"block_(soul_|enhanced_|simple_)?machine_(top|bottom|template)|block_tank_(top|bottom)_advanced", "m_top", mach), (r"(block_)?(enhanced_|simple_)?sagmill_front" + A_, "m_press", mach), (r"block_(enhanced_)?alloy_smelter_front" + A_ + r"|alloy_smelter_(simple_front|front_on_simple)|block_stirling_gen_(simple_)?front_(on|off)", "m_fire", fire),
    (r"block_(enhanced_|simple_)?wired_charger", "m_tubes", lit), (r"block_wireless_charger_(on|off)", "m_tubes", mach), (r"block_slice_and_splice_front" + A_, "m_saw", mach), (r"block_painter_front_(on|off)", "m_tubes3", mach), (r"block_crafter_(simple_)?(side|solid|top)", "m_check", mach), (r"block_buffer_\w+|block_capacitor_bank_creative", "m_cells", lit), (r"block_vacuum_chest", "m_core", lit), (r"block_xp_vacuum" + A_, "m_core", mach), (r"block_attractor_side" + A_, "m_rose", mach)]
RULES["draconicevolution"] += [(r"machine_top", "m_top", mach), (r"(animated/)?machine_fan" + A_, "m_fan", mach), (r"(animated/)?generator_front" + A_, "m_fire", fire), (r"(animated/)?grinder_front" + A_, "m_saw", mach), (r"energy_storage_core", "m_core", lit), (r"machine_io_[io]", "m_arrows", lit), (r"tele?t?eporter_front", "m_rose", lit), (r"diss_enchanter_top", "altar", own)]
K_ = [("smelt", "m_fire", "tierfire"), ("crush|compress|recycler|rolling|stamping", "m_press", "mek"), ("saw|brushed|turning", "m_saw", "mek"), ("enrich|alloy", "m_coil", "mek"), ("combin|separator", "m_tubes", "mek"), ("purif|injec", "m_window", "mek"), ("infus|extractor|prc", "m_retort", "mek"), ("organicfarm|nucleo", "m_rose", "mek"), ("oredic|assemblic", "m_screen", lit)]
RULES["mekanism"] += [(r"(?!bin/).*[-~].*|(bin|overlay|models?|security\w*|qio\w*|solid_fuel\w*|fuelwood\w*|digital\w*)/.*", None, own), *[(rf"(factory/\w+/)?\w*({k})\w*/\w*front(on|_active)?", p, h) for k, p, h in K_], (r"\w+/top_active", "m_rose", lit), (r"dimensional_stabilizer/side" + A_, "m_window", mach),
    (r"(factory/\w+/\w+|\w*(smelt|crush|enrich|compress|purif|injec|combin|sawmill|organicfarm|oredic|assemblic|recycler|rolling|stamping|brushed|turning|alloy|dimension)\w*)/\w*(bottom|top)(on|_active)?", "m_top", "mek"), (r"(factory/\w+/\w+)/\w*(back|left|right|side)(on|_active)?", "m_vent", "mek"), (r"\w*(smelt|crush|enrich|compress|purif|injec|combin|sawmill|organicfarm|oredic|assemblic|recycler|rolling|stamping|brushed|turning|alloy)\w*/\w*(back|left|right|side)(on|_active)?", "m_side", "mek"), (r"steelcasing", "m_top", mach)]
RULES["advanced_solar_panels"] = [(r"\w+ solar top", "m_solar", panel), (r"\w+ solar bottom", "m_top", mach), (r"\w+ solar side( alt)?", "m_side", mach), (r"quantum generator( active)?", "m_rose", lit)]
RULES["storagedrawers"] = [(r"drawers_(?!comp|raw)\w+_front_1", "drawer1", avg), (r"drawers_(?!comp|raw)\w+_front_2", "drawer2", avg), (r"drawers_(?!comp|raw)\w+_front_4", "drawer4", avg), (r"drawers_(?!comp|raw)\w+_(side|trim)", "planks_c", avg), (r"drawers_controller_front", "m_screen", mach)]
T_ = r"_t\d+"
RULES["icwth"] = [(r".*overlay.*|.*cable.*|.*glass.*|.*mfsu.*", None, own), *[(rf".*({k}){T_}_front{A_}", p, h) for k, p, h in (("(?<!blast_)furnace", "m_fire", fire), ("compressor|macerator|recycler", "m_press", tier), ("extractor", "m_retort", tier), ("former", "m_tubes", tier), ("plant", "m_window", tier), ("centrifuge", "m_vent", tier), ("assembler", "m_screen", lit), ("rep|replicator", "m_runes", tier), ("fab|fabricator", "m_rose", tier))],
    (r".*macerator_t\d+_top" + A_, "m_saw", tier), (r".*former_t\d+_top" + A_, "m_press", tier), (r".*centrifuge_t\d+_top" + A_, "m_fan", tier), (r".*(extractor|plant)_t\d+_side", "m_tubes", tier), (r".*centrifuge_t\d+_side", "m_check", tier), (r".*assembler_(t\d+|advanced)_top|.*assembler_top", "m_fan", lit), (r".*rep_t\d+_(back|side)", "m_runes", tier), (r".*rep_t\d+_top" + A_, "m_core", tier),
    (r".*reactor_t\d+_side" + A_, "m_window", mach), (r".*(reactor_t\d+_top|(chamber|rtg)_t\d+_side" + A_ + ")", "m_sign", lit), (r".*rtg_t\d+_top" + A_, "m_fan", mach), (r".*generator_t\d+_back", "m_ring", mach), (r".*generator_t\d+_front", "m_fan", mach), (r"assembler/hatch_fluid_t\d+", "m_retort", lit), (r"assembler/hatch_input_t\d+", "m_arrows", lit), (r"assembler/hatch_output_t\d+", "m_coil", lit), (r"assembler/hatch_upgrade_t\d+", "m_cells", lit),
    (r"assembler/part_casing_t\d+", "m_side", tier), (r"assembler/part_emitter_t\d+|.*(condenser|projector)_t\d+", "m_core", lit), (r"assembler/part_frame_t\d+", "m_vent", tier), (r"assembler/assembler_advanced_(front|front_active)|assembler/assembler_front" + A_, "m_screen", lit), (r"blast_bricks", "bricks", avg), (r"blast_controller_front", "furnace_front_off", own), (r"blast_controller_front_active", "furnace_front_on", own),
    (r".*(?<!frame)(?<!casing)_t\d+_(bottom|top)", "m_top", tier), (r".*_t\d+_(side|back|leftright)|assembler/assembler_advanced_side", "m_side", tier), (r"assembler/assembler_advanced_bottom", "m_top", mach)]
MACHINE = {mach, lit, tier, fire, panel, "mek", "tierfire", "solid", "hole", "whole", "charge"}
TIERS = {"basic": (96, 230, 150), "advanced": (240, 74, 80), "elite": (84, 190, 240), "ultimate": (190, 100, 240)}
STATIC = {"green": (74, 92, 44), "snow": (214, 222, 232), "litter": (104, 68, 36), "threads": (122, 106, 122)}


def lin(c): return (np.asarray(c, np.float32) / 255) ** 2.2
def average(px, w=None):
    a = lin(px); return ((a * (1 if w is None else w[:, None])).sum(0) / (len(a) if w is None else max(w.sum(), 1e-6))) ** (1 / 2.2)


def tone(c, dark=.80, pale=.78):
    """The colour of the game in the light of this pack: a little darker and duller."""
    g = float(np.dot(c, (.3, .59, .11))); c = (g + (c - g) * pale) * dark; top = max(c.max(), 1e-3); return np.clip(c * (min(top, .5 + (top - .5) * .45) / top), .012, 1)


def plain_of(im):
    """Colour of the casing: what lies along the edge of the original."""
    a = np.asarray(im.resize((16, 16), 0), np.float32); k = np.zeros((16, 16), bool); k[1:15, 1:15] = True; k[3:13, 3:13] = False; p = a[k]; p = p[p[:, 3] > 40][:, :3]
    return average(p[p.sum(1) >= np.median(p.sum(1))]) if len(p) else np.full(3, .5)


def step(v): q = 50 if v < .3 else 25; return round(float(v) * q) / q        # textures that look the same share a place in the atlas


def bright_of(px):
    """The most coloured and brightest of the original, made as bright as light."""
    top, low = px.max(1), px.min(1); w = (top - low) + top * .12; k = w >= np.quantile(w, .90); c = average(px[k], w[k]); return np.clip(c / max(c.max(), .05) * .95, .02, 1)


def main(client, mods, sheet=None):
    found = {}
    for jar in [client, *(j for d in mods.split(";") for j in sorted(glob.glob(d + "/*.jar")))]:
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
                        if how in MACHINE:
                            if how not in ("solid", "hole", "whole") and (np.asarray(im)[..., 3] < 40).mean() > .02: break
                            try:
                                if b"ctm" in z.read(n + ".mcmeta"): break
                            except KeyError: pass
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
        if how in MACHINE and how not in ("hole", "whole"):
            runs = how in (lit, "solid") or bool(re.search(r"(active|_on|fronton|/side_on\w*|topon)$|_on_simple$|_active_\w+$", t)); p, b = plain_of(im), bright_of(px); kind = re.search(r"factory/(\w+)/", t)
            if kind: b = np.array(TIERS.get(kind[1], (96, 230, 150))) / 255
            if how == tier: p = p * .62 + b * float(np.dot(p, (.3, .59, .11))) * .55
            if pic not in ("m_solar", "furnace_front_on"): f = div(tone(p, .45, .72), plain)
            if how in (fire, "tierfire"): g = np.ones(3) if runs else np.array((.10, .09, .09))
            elif how == panel: c = average(px); g = div(np.clip(c / max(c.max(), .05) * np.clip(c.max(), .20, .42), .02, 1), tinted)
            elif how == "charge": n = re.search(r"cell(\d)$", t); g = div(b * (1 if not n else .18 + .82 * int(n[1]) / 7), tinted)
            elif pic == "m_sign": g = div(b * .80, tinted)
            else: g = div(b * (1.05 if runs else .13), tinted) if runs or b.max() - b.min() > .25 else div(np.full(3, .10), tinted)
        elif how == "hole": mode = 2
        elif how == "resin": g = div(np.array((222, 128, 34)) / 255, tinted)
        elif how == "dry": g = div(np.array((70, 48, 30)) / 255, tinted)
        elif how == two: f, g = div(tone(average(px)), plain), div(tone(bright_of(px), .9, .8), tinted)
        elif how == avg: f = div(tone(average(px)), plain)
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
        lines.append(f"tex {t.replace(chr(32), '%20')} {pic} {mode} " + " ".join(f"{step(v):.3f}" for v in (*f, *g))); view.append((t, pic, f, g, mode, im))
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
