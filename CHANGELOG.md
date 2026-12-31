# Changelog

## 3.73.69.18
- Sub-levels, first stage (`modern.sublevel`, server side): structures of blocks that fall, turn and collide, as in Sable (own code, physics by Rapier). Blocks live in far plots of the same world with their tiles; sub-levels split when they come apart and are saved with the world. Command `/sublevel`.
- **Players do not see them yet**: client rendering, standing on them and using their blocks come next, so assembled blocks look as if they vanished.
- The physics library is in the jar for Windows x64 only.

## 3.72.69.18
- `entity.EntityScale`: the size of a creature as a whole (hit box, eye height, model, reach for creatures), synced.
- `client.Tipsy`: a drunk player - rolling camera, wandering steps, drifting aim.
- `PipeFx.STEAMING`: fluids that steam above the pipes that carry them.

## 3.71.69.18
- `block.TileStanding` and `client.StandingRenderer`: a few small things standing on one block (bottles, glasses), with their sync, rocking and the choice of one by the clicked point.

## 3.70.69.18
- `PipeFlow.drive` / `relax`: a machine can put pressure on a fixed way of pipes without a pump.
- `ModernRecipes.into` (recipes of an addon in the machines of its host), `variants` and `extra`.
- `ModernAssetFixer`: block and item textures that are wider than high (1.14+) are made square.

## 3.69.69.18
- `XnaParticles`: particle systems of XNA games (Particles 3D) with the arithmetic of their shader, from a JSON of settings.
- `SheetBlasts`: explosions from sprite sheets. `SurfaceDecals`: pictures of any size cut to the real faces of blocks. `ScreenSplats`: blood on the lens, camera shake.
- `TumblingParts`: thrown models that roll, bounce and settle.
- `HitShapes` and `BoneSpheres`: hit spheres on the bones of a `BakedSkin`, for guns and, as entity parts, for everything else.
- `SphereMob`: a mob without vanilla tasks that chooses its clips, is hit on its bones and wounds without the knock back of Minecraft.
- `GunSpec.wall`, `GunSpec.launch`, `GunClient.hud`, `GunClient.shotEffect`; `FxNet`: one message for client effects.

## 3.68.69.18
- `ai.WalkWatchdog`: notices a mob that wants to walk but stays on one spot, whatever the reason: plan again, give the target up, rescue.
- `ai.SwatNearby`: peaceful mobs hit enemies within reach while they keep working or running away.
- `ai.WalkArea`: which cells of a room can really be walked to.

## 3.68.68.18
- `SpriteBatch.standing`: upright frame of a sprite sheet (flames).
- `Flight.center` and `Flight.box`: replacements for client-only parts of `AxisAlignedBB`. Beams, projectiles, blasts and combat rays no longer crash a dedicated server.

## 3.67.68.18

- `modern.weapon.FuelField`: fuel spilled over blocks that catches fire, spreads from stain to stain and burns out, or explodes.
- `modern.weapon.BeamTrace.assist`: aim assist for ricochets.
- `modern.weapon.StyleMeter.add` with a boss multiplier and separate weights for wearing out and recovering.

## 3.66.68.18

Fast shooters:

- `modern.movement.MomentumMotion`: a player controller with its own 8 ms physics step: air strafing, dash, slide, slam, wall jumps, wall cling, slide-storage jumps, blast launches. `ArenaMotion` stays for old mods.
- `modern.weapon.StyleMeter`: ranks, freshness of weapons and decay. `RateBank`: resources with a rate per second.
- `modern.client.UnityCanvas` with `tools/unity_ui.py`: UI trees of Unity prefabs, layout, sliced and filled images, sliders, text; flat or in the world.
- `UnityRig.mix`: poses blend by turning the bones; models no longer collapse in transitions with large angles.
- `modern.client.SpriteBatch`: unlit sprites, line renderers, trails and electric arcs like in Unity.
- `modern.weapon.BeamTrace`: beams from any point with contact points and bounces. `HitZone`: head, body, limb of any mob. `GrowingBlast`: an explosion as a growing sphere.

## 3.65.68.18

- Unified Flux is now a part of the library (`archaiclib.flux`, see FLUX.md): EU, FE, RF, J, MJ and gJ are one energy, 1:1. It is off by default. It switches itself on if `config/unifiedflux.cfg` of the standalone mod is found, and takes over its settings. Remove the standalone jar: while it is installed, the module stays off.
- Unified Flux can be switched off for each mod: IC2, GregTech, Mekanism, Galacticraft, BuildCraft, HBM (`flux.cfg`).
- All modules are now switched in one file, `config/archaiclib/modules.cfg`, or on the first page of the config menu. Switches from the older files are moved there by themselves.
- New switches: grass as a whole, explosions, realistic electricity, energy blocks, pipes, hatches, test machines, structure tools, 1.8 resource packs, JEI pages.

## 3.56.68.17

- `modern.weapon.ShotTarget`: an entity learns where a bullet of a fire arm struck it, for weak points and armour.

## 3.55.68.17

Crowds of monsters:

- `modern.wave.Waves`: a queue of monsters that come at a player a few at a time, with a boss bar.
- `modern.model.BakedSkin`: a mesh can share the baked animation of another one (-1 frames and the source id).
- `modern.client.RenderBakedChaser` draws every second baked frame, halving the display lists.

## 3.54.68.17

Shooting effects for gun ports:

- `modern.client.MuzzleFlash`: side and front flashes from an atlas.
- `modern.client.ShellCasings`: casings that fly out, bounce and clink; `GunSpec.shell` and `GunSpec.revolver`.
- `modern.weapon.EntityRocket`, `modern.client.RenderBakedRocket`: a launcher round in place of an instant explosion (`GunSpec.rocket`).
- `GunClient.ICON` no longer tilts the gun by itself: the display block of the item model places it in slots and hands.

## 3.53.68.17

First person arms for ports of XNA games:

- `modern.model.SkinRig`, `modern.client.SkinRigRenderer`: skinned characters whose pose is computed while the game runs: clips, blending of single bones, turns of bones.
- `GunClient.view`: a gun can draw its own first person view and gets the times of the last shot, reload and draw.

## 3.52.68.17

XNA games for ports:

- `modern.model.BakedSkin`, `modern.client.BakedSkinRenderer`: meshes with bone matrices baked for every frame (XNA SkinningDataX), and static meshes.
- `modern.weapon` (`GunSpec`, `ItemGun`, `GunNet`) and `modern.client.GunClient`: fire arms with magazine, reload, ray or explosive shots, their model in the hand and in the inventory.
- `modern.entity.BakedChaser`, `modern.client.RenderBakedChaser`: a monster drawn from a baked skin.

## 3.51.68.17

Particles of Unity games for ports:

- `tools/unity_particles.py`: the particle systems of a prefab (AssetRipper export) become numbers: bursts, rates, cone and sphere, size and colour over the life, spin, speed limit, collision, sub emitters, mesh particles.
- `modern.client.UnityParticles`: plays them in the world. Also marks on walls (bullet holes, blood) that go with their block, and tracers.

## 3.50.68.17

Models of Unity games for ports:

- `tools/unity_rig.py`: a prefab or a part of a scene (AssetRipper export) becomes one `.rig` file with materials, bones, anchors and the original animation clips. Curves are evaluated as Unity does it.
- `modern.model.UnityRig`, `RigPlayer`: load such a file, play its clips and fade between them.
- `modern.client.RigRenderer`: draws it with the lighting of Unity's Standard shader (diffuse, emission, one sun, one point light, fog), scaled by the light of the game.
- `modern.model.UnityMesh`: static meshes of Unity 2018 without conversion.

## 3.49.68.17

Upscalers and frame generation with the Horror shader (needs Exterminatus and Illuminatus):

- With Horror on, the upscaler settings on the Illuminatus page work: FSR 2, FSR 3.1, DLSS and, with DLSS, frame generation. Before, they needed a shader pack of Illuminatus. Without any shaders they stay locked as before.
- DLSS of Illuminatus beta 0.2 works again on RTX 30 cards with Cleanroom 0.7.21 (LWJGL 3.4.3), with shader packs too.
- The world and the shader are drawn at the lower resolution. Film grain is added after upscaling; the sharpness of the upscaler replaces that of Horror.

## 3.49.68.15

Faster machines (measured with the machines of the Create port, frames per second before and after):

| scene | before | after |
|---|---|---|
| 24 belts with 430 items | 194 | 790 |
| 432 machines | 340 | 1140 |
| turning platform with 225 cogwheels | 505 | 1400 |
| 5184 cogwheels | 185 | 560 |

- `modern.client.Pose`: a matrix with the method names of `GlStateManager`. One renderer draws through it into the batch, or straight to GL where instancing is not possible. `Pose.direct` for fluids and text, `Pose.item` for items, `Pose.moved` for scrolling textures.
- Items lying on belts, depots and in filter slots are instanced too. Items with a glint, half transparent items and those with a renderer of their own are drawn as before.
- `PartRenderer.batched()`, `BatchedTiles`: tiles that do not turn can join the batch. Sliding doors, flap curtains and value boxes do.
- Tiles of the batch are drawn without setting up light and textures in GL for each one; block state and light of rotating parts are looked up once a tick instead of several times a frame.
- Contraptions: tiles are instanced, blocks are kept in cubes of 8 and drawn anew one by one when the light changes, instead of all at once.
- Rotation networks: when many parts are placed or change their speed in one tick, the stress is added up once and not once for each part. Source checks are spread over several ticks.

## 3.48.68.15

Ponder (after Create's Ponder library, MIT):

- `modern.ponder`: animated scenes that explain blocks, played from the schematics and texts of the original mod. A mod registers scenes and tags with `PonderIndex.plugin`; holding W over an item opens them, `/ponder` the index.
- Machines, particles, items, minecarts and parrots work inside a scene, which is a small world of its own (`IRelayWorld`).

Turning machine parts:

- `RotorBatch` draws all shafts, cogwheels, belts and similar parts of a frame together (instancing, needs OpenGL 3.3; otherwise part by part as before). 5184 cogwheels: 26-30 fps before, 190-300 after. Renderers join with `KineticRenderer.batched()`; `-Darchaiclib.rotorBatch=false` turns it off.

Newer Minecraft names:

- Repeaters, comparators, powered rails, lit lamps, furnaces and unlit redstone torches of newer schematics are placed properly.
- `ModernItems.exact` finds items of other mods with "copper" and similar words in their names.

## 3.47.68.15

Horror shader:

- Light no longer lags behind: beams, fog around lamps and light on surfaces leave far less of a trail when you move, and beams are no longer smeared over near walls. The fog is computed for every pixel of its map in every frame and follows the distance of the light itself.
- A lamp that is switched off goes dark at once instead of fading for half a second; the eye gets used to the dark and to light faster.
- The same at low frame rates: old light is forgotten by time, not by frames.
- Machines of iron with a picture of the Gothic pack no longer mirror the world over their whole front.

Gothic texture pack:

- 34 new pictures, most of them for machines: casings, louvres, fire boxes, vials, fans, presses, saws, retorts, church windows, rose windows, screens, accumulators, cut stones, electrodes, solar panels; also drawers, chests, scaffolds, glazed terracotta and the enchanting table. 132 pictures for 3050 textures instead of 98 for 554.
- Nearly all machines, generators, storages and transformers of IC2, blocks of Applied Energistics 2 and its addons, machines of Mekanism, Thermal Expansion, Ender IO, Draconic Evolution, Advanced Solar Panels, IC2 What The Hell, Storage Drawers. The casing has the colour of the original, light has its brightest colour; running machines glow, idle ones are dark.
- Relief on blocks whose look is kept in their tile entity (machines, cables of light in ME controllers), on the right side and in the right state.
- Textures that look the same share one place in the atlas.

## 3.47.68.14

For developers: `crafting.RecipePrices`, prices of all items derived from the prices of raw materials through crafting and smelting recipes. The work is linear in the number of recipes and runs a slice per tick, so it is safe in packs with tens of thousands of recipes.

## 3.47.67.14

Gothic texture pack:

- 98 pictures for more than 550 textures instead of 11: stone, ores, earth, sand, wood, wool, concrete, glazed and stained glass, doors, books, pumpkins, machines of stone, the Nether and the End.
- Mods too: ores, blocks of metal and gems, stones, planks and casings of Thermal, IC2, Mekanism, Galacticraft, Forestry, Quark, Applied Energistics 2, Ender IO, Draconic Evolution, Avaritia and others, in their own colours.
- Relief under the Horror shader for all of them. It is read from the model of the block, so slabs, stairs, doors, turned logs and blocks of mods have it as well.
- Lighter: one picture takes a seventh of the space in the jar and a quarter of the video memory.
- Faster: pictures are made on several threads while the game goes on, without PNG files in between. Switching the pack loads only textures and models again.
- Church windows: stained glass has lead between its pieces under the Horror shader too, and the sky behind it keeps the colour of the glass instead of fading into fog.
- The pack stands above the player's resource packs.
- New setting: size of the pictures without the Horror shader (256, 512, 1024).

For developers: `client.texture.Dxt5`, a quick DXT5 packer with mipmaps.

## 3.47.67.13

Texture packs:

- New group "Texture Packs" in the mod's settings, beside "World Shaders". Everything in it is off by default.
- First pack, Gothic: 1024x1024 oak logs and planks, furnace (cold and burning), crafting table and torches. Torches get a model of their own: shaft with iron bands, cage, burning coal and moving flames. The player's own resource packs still go above it.
- With the Horror shader these blocks have real depth: the eye looks into the relief, the sun, lamps and the torch in the hand light its slopes and cast shadows inside it, iron gleams, embers glow. Depth and shadows can be set. Other shader packs show the pictures without the depth.

## 3.47.67.12

Horror shader:

- Dropped items that glow (torches, glowstone, lava buckets, any block with light) light their surroundings, in the colour of the block. Up to 16 nearest ones; the option for held torches switches both.
- Leaves flicker much less: their shade no longer changes at random from frame to frame, and their surfaces are found from the block grid instead of the depth of see-through pixels.
- No more dark patches between many torches: torches are not merged into one lamp in between, and a place can be lit by 64 lamps instead of 16. Where lamps are very dense their reach shrinks smoothly.
- Blocks are clean: stains, grain and puddles in dry weather are off. The new option "Dirt on blocks" brings them back.
- Beams and mist are smooth, without grain and dirty clots.
- Faster: no reflections on dry blocks, unchanged sections of the world are not sent to the graphics card again, changed ones take less time per frame, fewer questions to the driver.

## 3.47.67.11

Realistic energy engine:

- Large networks: sparse solver, no more searches over every pair of points. 40 lamps on one line solve in about 5 ms.
- Coils: any two coils with wire wound next to each other or on one iron core are coupled by their real geometry, also when they belong to different networks. Two coils on an iron frame are a transformer; a short DC pulse in a small coil raises a pulse in a bigger one beside it.
- Arcs: roots slide evenly along the wires, the channel bends in long smooth waves and is pushed by magnetic fields. A mains arc no longer sees false voltage peaks at every current zero, which made it jump back to the bottom of a Jacob's ladder.
- Of several gaps only the weakest breaks down; it takes the voltage off the others.
- A flame anywhere between the wires lowers the breakdown voltage there: a candle lights a ladder too wide to start by itself.
- Arc graphics: thinner channel, continuous motion, no hard-edged glow.
- New item: Electromagnetic Meter. Look at a wire: voltage (RMS and peak), current, frequency, source power. Elsewhere: strength and direction of the magnetic field. Right-click places the second probe.
- The magnetometer also reads fields of coils outside its own network.
- `/reedemo` builds one scene with all of it.
- Build script: `extra_jvm_args` works again.

## 3.47.67.10
### Added
- `modern.map.MapMarks`: marks with a picture and a name on filled maps, like banners of newer versions.
- `CartLinks.share`: two carts that carry the same blocks.
- `Schematic`: files of newer Minecraft versions are translated (`NEWER` for data of tiles); `MIRRORS` for data that point somewhere.
- `MoveRules.Turned`: a tile that keeps directions or places and turns them itself. `Placing.way`. `RailTarget.mirror`.

## 3.46.67.10
### Added
- `modern.rail`: rails with bends, their graph, signals, points on rails, things that ride them.
- `modern.build`: schematics, what they cost, printing them block by block, brushes, mirrors.
- `modern.display`: sources, targets and split-flap text. `modern.advance.Awards`: advancements from code. `modern.cart`: carts linked to each other.
- `modern.logistics`: stock of many inventories, addresses. `modern.gui`: panels and menus with ghost slots.
- `StateMappers`: state mappers given in preInit no longer overwrite each other. `SoundScapes`, `PotionMixing`, `PortalProbe`, `HandSenders`.
- `ModernAssetFixer`: pictures of the stonecutter, smooth stone and concrete powder.
### Changed
- `ItemCost`: a block without an item of its own costs what it drops.
### Fixed
- `ModernObjLoader` drew helper shapes that stand before the first material.
- Motion of a contraption is known to all its parts, not only to active ones.
- A sound registered twice returns the first one.

## 3.45.67.10
### Added
- `modern.contraption`: pieces of the world that move: assembling, entity, collision with turned boxes, rendering, storage, parts that work while they move.
- `BlockDressed` and `DressedModel`: a small block that takes the looks of a full one.
- `PartialModel.turn`: the same model moved by a matrix. `ItemModelParts`: several added parts, another model outside of slots (`inHand`).
- `ModernAssetFixer`: vanilla rails, piston and copper pictures; armor trims are taken out of item models.
### Changed
- `ModernBlock.isSideSolid` follows the face shape of blocks that are no full cube.
### Fixed
- Super glue and collisions no longer call client-only vanilla methods on a server.

## 3.44.67.10
### Added
- `modern.recipe.Assembly` and `AssemblyItem`: recipes of several machine steps (`ModernRecipes.sequences`); machines find the steps with `find` like their own recipes.
- `ModernRecipes.tag`: items for a modern tag without an ore dictionary name; `Processing.roll(ItemStack, Random)` for results that depend on the item.
- `modern.machine.FakeHand`: a machine that uses and hits as a player would, keeps the drops and shows no screens.
- `ArchaicJei.GridCategory.from(Block)`: icon of a block that has no item yet in preInit.
- `Carried.stay`: an item on a line waits for something that takes it.

## 3.43.67.10
### Added
- `modern.recipe.ItemGrid`: items in a grid of any size that machines hand on to each other.
- `ModernRecipes.grid`: shaped recipes of any size that belong to a machine.
- `TileKinetic.ownCapacity`: generators whose strength changes.

## 3.42.67.10
### Added
- `modern.block`: `ModernLadder`, `ModernSeat` (with `EntitySeat`), `ModernSlidingDoor` (drawn by `SlidingDoorRenderer`).
- `modern.world.LayeredDeposits`: deposits out of layers of stone.
- `ConnectedModel`: roofs, rows, pillars and bodies that lie on their side, pictures chosen by place.
- `ModernRecipes` reads stonecutting recipes for machines.
- `IMultiTile.multiMaxLength(width)`.
### Fixed
- Models with `cube_column_horizontal` as parent were missing; panes can have connected textures.

## 3.41.67.10
### Added
- `modern.fluid.pipe`: `PipeFlow` (fluid part of a pipe tile), `PumpFlow`, `PipeGraph`, `OpenEnd` (pipes that end in the open), `PipeReactions` (fluids that meet).
- `modern.fluid`: `FluidArea` (drains and fills lakes), `WorldFluids`, `FluidItems` (fluids into and out of items), `PotionFluid`, `FluidText`.
- `modern.multi`: `MultiBlocks` joins equal tiles to one body, such as a tank.
- `modern.client`: `ConnectedModel` (textures that go on over neighbouring blocks), `ModelWraps`, `FluidModels` (fluid blocks without files), `FluidParticle`; `FluidBox` draws boxes of any size.
- `ModernBlock.looksAround` with `PlacedState`: models that depend on the blocks around.
- Machine recipes with potions as fluid.
### Fixed
- Textures of fluids that no model shows were missing.

## 3.40.67.10
### Added
- `modern.redstone`: `BlockDiode` (plate with an input at its back and an output at its front), `LinkNetwork` (redstone without wires, by a pair of items), `ItemField`.
- `BlockTargeted`: works on the block at one of six sides. `ModernBlock.lookOrder`, `ModernContent.sound`, `TileModern.look` (tiles that hold a part of the block state).
- `modern.net.TileMessages`: from the screen of a tile to the tile. `modern.client.PartRenderer`: tiles with moving or coloured parts.
- `IValueHost.valuesOn`: several fields on one side.
- Modern assets: models of several parts (`neoforge:composite`).
### Fixed
- Flat items in a value field sat inside its frame. Modern assets: texture of the lit redstone torch.

## 3.39.67.10
### Added
- `modern.filter`: `FilterSlot` (a place on a tile for an item that says what may pass, with an amount), `ItemFilter` (list and attribute filters with their screen), `ItemAttributes`.
- `modern.value`: `IValueHost` (a different field on each side), `ChoiceBox` (one of several modes with icons), items and icons in a field.
- `ModernMenus.container`: containers with a screen of their own. `ItemMoves.take` can ask for an exact amount.

## 3.38.67.10
### Added
- `modern.air`: `AirCurrent` (stream of air that pushes or pulls entities and works on items, also on belts and depots), `AirProcess` with washing, haunting, smoking and blasting, `AirParticle`.
- `modern.world.BlockCutter`: breaks a block and collects its drops, fells trees, cacti, sugar cane and chorus plants.
- `modern.kinetics.TileBlockBreaker`: drills and saws. `modern.logistics.WorkPiece`: one stack in work and its results.
- `IItemCarrier.eachCarried`, `ItemLine.each`, `Carried.airType`/`airTime`.
- Modern assets: the anvil texture and the model `block/air` have a 1.12 counterpart.

## 3.37.67.10
### Added
- `ILineTaker`, `ILineTunnel`: tiles above an `ItemLine` that take items off it or that they pass through (funnel, tunnel). `ISideInput.carriesFunnel`.
- `ItemMoves`: takes one kind of item out of any inventory. `Flap`, `modern.client.FlapCurtain`: swinging rubber strips.
- `modern.block.TileBlockEvents`: short messages to the clients through block events.
- `ModernShapes.fromNorth`.

## 3.36.67.10
### Added
- `modern.logistics.ItemLine`: items moving along a line of blocks (belts): spacing, machines above, passing on to `ISideInput` blocks, falling off, saving. `EntityCarrier`: moves mobs and players on such a line. `ISideInput.slideIn`.
- `ModelSprites.stitchTall` (sprites that are not square, which 1.12 refuses), `moved` (scrolling textures).
- `ModernShapes`: `fromSouth`, `union`, `trace` for blocks made of several boxes.
- `IWrenchable.wrenchedAt`: where the wrench hit the block. `KineticRenderer.extras`.

## 3.35.67.10
### Added
- `ModernRecipes`: fluids (`Processing.fluids`, `fluidResults`; names with `.fluid(id, name)`) and heat (`Processing.heat`, `IHeater` for the block below).
- `modern.recipe.RecipeIndex`: finds the recipes for what lies in an inventory without trying all of them; crafting table recipes for machines (`shapeless`, `compressing`). `RecipeTake`: takes the items and fluids of a recipe.
- `modern.fluid.FluidRow`: small tanks side by side, each with another fluid.
- `modern.logistics`: items riding on a block. `Carried`, `IItemCarrier` (depot, belt), `IItemProcessor` (machine above it), `ISideInput`.
- `modern.block.TileModern`: ticking tile that sends itself once per tick.
- `modern.client.FluidBox`, `LyingItems`, `ModelSprites.stitch`.
- `TileKinetic.minimumSpeed`: parts that need a certain speed say so.
- `-Darchaiclib.rconOnServerThread=true`: RCON commands run in the server thread (for tests).
- JEI pages of machine recipes: up to nine inputs, equal ones in one slot, fluids, heat, more than one catalyst.

## 3.34.67.10
### Added
- `modern.recipe.ModernRecipes`: crafting, smelting and machine recipes of a 1.21 original jar on 1.12. Common tags -> ore dictionary in both directions, conditions, chances. Recipes with items 1.12 does not have are left out, and so are those that would multiply an item (ink sac = black dye).
- `modern.recipe.ItemApplication`: an item used on a block in the world makes another block.
- `ArchaicJei.registerMachineCategory`: such recipes in JEI.
- `ModernItems.exact`: no look-alikes. `ModernFeatures.ore`: veins.
### Fixed
- `ModernItems`: grass, fern, the tall flowers, podzol and red sand gave the wrong item.
- Item temperature: a server crash when an RCON command added an entity in the same moment.

## 3.33.67.10
### Added
- `modern.client.ModernObjLoader`: 1.14+ model json with `"loader": "neoforge:obj"` (block states, item models, part models) for every `ModernAssetFixer` domain.
- `modern.client.ModelSprites`, `PartialModel.variant`: a model with other sprites (one template for every kind of wood).
- `modern.world.ModernWoods` (planks -> log, modded wood too), `modern.world.ModernFluids.flow`.
- `modern.kinetics.ItemKinetic`: places a part only where it fits. `modern.goggles.IGoggleProxy`: a block of a structure shows the information of its main block.
- `IValueBox.valueTapped`, `valueReach`: a short "use" on the field.

## 3.32.67.10
### Fixed
- Value box slider: on Cleanroom the cursor was put into the mirrored row, so opening and closing it reversed a motor.
- `ModernBlock`: no false "states do not fit in meta" warning for blocks that mark computed props in the constructor.

## 3.31.67.10
### Added
- `modern.value`: numbers set in the world. `IValueBox` on a tile: a field on the block, hold "use" for a slider; input, checks and network in `ValueBoxes`.
- `modern.goggles`: `IGoggleInfo` lines beside the crosshair, some of them only with goggles (`Goggles.install`, `alsoWorn`).
- `modern.wrench`: `IWrenchable`, `WrenchItem`.
- `modern.placement`: `PlacementHelpers`, "use" puts a block where it belongs, with a preview.
- `modern.client.ItemModelParts`: another item model on the head, added parts.
- `modern.kinetics`: `BlockKineticDual`, `BlockKineticHorizontal`, `KineticText`; every `BlockKinetic` can be wrenched, tiles tell stress and overstress; `speedTo`/`speedFrom` for parts without a fixed ratio; smoke at overstress.
- `ModernProps`: `HORIZONTAL_AXIS`, `ALONG_FIRST`.

## 3.30.67.10
### Added
- `modern.kinetics`: rotation networks in the manner of Create (rules derived from its MIT code, notice in META-INF/licenses). `TileKinetic`, `TileGenerator`, `BlockKinetic`, `IRotor`, `ISplitShaft`, `StressValues`, `KineticConfig`: shafts, small and large cogwheels, split shafts, speed and stress. Long lines do not grow the call stack, unloaded chunks are never loaded for a look at them.
- `modern.kinetics.client`: moving parts. `PartialModel` (models without a block state), `KineticRenderer`, `ShaftEndsRenderer`, `RotorMesh`, `KineticClock`.
- `ModernLang`: 1.13+ `lang/*.json` of an original jar served as 1.12 `.lang`.
- `ModernShapes`: turns a box to a side or an axis.
### Fixed
- `ModernAssetFixer`: ends of stripped logs.

## 3.29.67.10
### Added
- `GeoAnimator`: additive animation of vanilla 1.19+ Java models. `state`, `layer`, `walk` (animateWalk: clip time follows the limb swing), `headLook`, `motion`.
- `RenderGeoEntity`: `overlay` (one more texture over the model), `alpha` (body opacity), `glow` with a changing strength.
- `ModernTools.Armor.geo(model, texture)`: armour with a 3D geo model that follows the body of the wearer (`GeoArmorModel`).
- `RenderGeoArrow`: arrows with a geo model. `GeoRenderer.renderInModelSpace`, `Pose.drop`.

## 3.28.67.10
### Changed
- `modern.crawl`: the limbs of `CrawlVisual` are rewritten.
  - Steps follow the clock of a gait: a slow walk moves one limb after another, a fast one is a diagonal trot. Step length and time on the ground depend on speed.
  - Every hold is chosen out of many places near the wanted one, by reach, height, surface, crossing of limbs and free way for the elbow.
  - Hands and feet swing over what lies between two holds, stay within the reach of the arm, roll from heel to toe and never jump.
  - The body rises before a step, sooner at a run; the neck lifts the head over steps; the hips stay up on the way down until the feet have left.
  - Stance changes and body shifts start and stop softly. The gaze turns at a limited speed and does not go over the shoulder.
- `CrawlRig`: `stride`, `strideGain`, `maxStride`, `trotFrom`, `splay`.

## 3.27.67.10
### Changed
- `modern.crawl`: more natural movement, made for big creatures. The hips are towed behind the chest along its trail and no longer cut through corners; the body rests on springs and does not jump with the path; the spine bends in turns and from floor to wall; shoulders and hips turn with the steps; slow creatures move one limb after another, fast ones in diagonal pairs; feet are placed ahead of the motion, lifted over obstacles and set down softly. Step length and time follow the size.
- `CrawlBody`: walks straight over open floor instead of cell by cell; `turn`, `tilt`, `girth`. `CrawlNav`: `tall`, `lowCost`, `sideCost` lead a tall creature through roomy places. `EntityCrawler.posture()`.

## 3.26.67.10
### Added
- `modern.mesh`: sculpted skinned meshes in the `.iksm` format. `IksmMesh` (loader and skinning), `IksmPose`, `TwoBoneIk`, `client.IksmModel` (drawing, glow pass, mipmaps for big textures).
- `modern.crawl`: creatures that move over any surface, without animation files. `CrawlNav` finds paths over floors, walls, ceilings, trees and through one block holes; `CrawlBody` moves along them, leaps and falls; `EntityCrawler` is the entity base; `client.CrawlVisual` puts every hand and foot on real blocks, bends the body to the free height, folds fingers over edges and lets hair and loose parts hang down.

## 3.25.67.10
### Changed
- New version scheme `major.backport.port.haev`: modern backports, old-version ports and HaEv (shaders, grass, explosions, utilities) are counted apart. Major 3: HaEv UtilAPI and HellYeahGrass are now parts of the library. The code is the same as in 2.27.75.

## 2.27.75
### Changed
- Horror shader is about twice as fast with the same picture:
  - rays cross empty air in steps of 4, 8 and 16 blocks and need one texture read per step;
  - light, fog, clouds and blurred reflections are traced for a quarter of their pixels per frame and put together from the previous frames, at the same speed of settling on any frame rate;
  - water and glass are looked for in one walk; the frame is read in place instead of being copied; smaller bloom textures.
- Far terrain of Hydra Dominatus gets coarser where the haze hides its detail anyway: about half of the polygons. New setting `farDetail` (0 = leave it as Hydra Dominatus is set).
- `-Darchaiclib.shaderTimings=true` measures with GPU timestamps and no longer slows the game down.

## 2.27.74
### Added
- Horror shader: coloured light. Every lamp shines in its own colour (taken from the texture, so blocks of any mod work) with soft ray-traced shadows, its own highlight on wet and polished surfaces and a glow in the fog.
- Stained glass colours the light that passes through it, from the sun, the moon and lamps, from any side; several panes filter one another. Coloured beams hang in the dust indoors.
- Light bounces off blocks once and takes their colour (`quality` 1 and 2).
- Reflections: what is not on the screen is traced among the blocks. Glass, ice, polished stone and metal blocks reflect.
### Fixed
- Horror shader works with the far terrain of Hydra Dominatus: it was painted over with sky. Now it is lit, shaded by hills and sinks into the haze; the haze is thinner when there is far terrain.
- Walls next to a lamp no longer glow by themselves.
- Water stayed flat blue and glass opaque when Hydra Dominatus had nothing to draw.
### Changed
- Horror shader: clearer colours, thinner mist near the ground, bright coloured light keeps its colour instead of turning white.

## 2.27.73
### Changed
- Horror shader written anew. It was a colour filter over the finished picture; now the world is drawn unlit and all light is computed in HDR: voxel-traced soft shadows of the sun and moon, ambient occlusion, directional fire light, damp surfaces with texture relief, puddles, eyes and lamps that really glow.
- Lit fog with light shafts, low mist outdoors and dust indoors; underwater, blindness and fog of other mods are respected.
- Volumetric ray-marched clouds with their own shadows, moonlit edges and lightning inside, a cratered moon, stars.
- Dark water and wet ground reflect the scene and the sky.
- Bloom, eye adaptation, filmic tone curve, edge smoothing, film grain.
- A torch in the hand lights the surroundings (`heldLight`).
- New settings in `config/archaiclib/world_shaders.cfg`: `quality`, `brightness`, `desaturation`, `fog`, `damp`, `reflections`, `detail`, `bloom`, `heldLight`, `aberration`. `strength` and `ink` are gone. Steps aside while a shader pack is active.

## 2.27.72
### Changed
- HellYeahGrass realistic style redone after photos of a real lawn: up to 320 thin curved blades per block (was 48) growing in tufts, with veins, dry blades, broad weed leaves, thin patches, and soil under them instead of the pixel texture.
- Grass light: sun shining through blades, dark depth between them, shade cast by taller grass towards the sun, sky sheen.
- Grass speed: density follows the size on screen, five blade LODs, chunks split into 8x8 / 4x4 cells, noise from a texture, 20 bytes per block instead of 56, front-to-back order, chunks hidden behind terrain are skipped (`occlusionCulling`), rebuilds limited to about 2 ms per frame.
- Untouched old values in `config/archaiclib/hyg.cfg` move to the new defaults once.
### Fixed
- Vegetation never appeared in a chunk that had none (or only far below / above) until the chunk was reloaded.

## 2.27.71
### Fixed
- Horror shader: no white halo around silhouettes against the sky, nights are readable again.

## 2.27.70
### Changed
- Horror shader redone in a black metal / DSBM style: no fog, sharp near-monochrome image, deep blacks, ink outlines, red stays blood red. The `mist` setting is replaced by `sharpness`, `contrast`, `ink` and `blood`.

## 2.27.69
### Added
- HellYeahGrass 1.5 (grass, cattails, vines) is now part of ArchaicLib (`com.electrifiedded.archaiclib.hyg`), settings in `config/archaiclib/hyg.cfg` (an old `config/hyg.cfg` is copied). With the standalone `hyg` mod installed the lib's copy stays off.
### Removed
- Lumenized emissive bloom (LGPL code) with its chunk render layer, mixins, shaders and settings.
- The unused "World shaders" settings (`config/archaiclib/shaders.cfg`) and the unused `arc` shader. REE and explosion shaders are unchanged.

## 2.26.69
### Added
- One log line per finished HaEv explosion: source, radius, blocks broken, entities hit and damaged.

## 2.26.68
### Fixed
- HaEv explosions (also replaced vanilla ones) did no damage and broke nothing when a mod block threw in `getExplosionResistance` (Thermal Foundation ore fluids). A throwing block or entity is now skipped with one warning.
### Changed
- Explosion visuals follow the burst height: free-air bursts are an even sphere without dirt jets, stem or ground dust; ground bursts keep the lobes and the mushroom. Under water there is spray instead of fire and dust.

## 2.26.67
### Added
- HaEv UtilAPI is now part of ArchaicLib (`com.electrifiedded.archaiclib.haev`): GUI constructor, multiblock framework and hatches, energy and item/fluid pipes, Realistic Energy Engine, explosions, bloom, item temperature and climate, example machines. Remove the standalone `haevutilapi` jar.
- Old worlds: `haevutilapi:` ids are remapped to `archaiclib:`, settings are copied from `config/haevutilapi` to `config/archaiclib`.
### Changed
- Climate and item temperature are off by default (`config/archaiclib/climate`, `enabled`).

## 2.25.67
### Added (modern backports)
- Babaika mods: config `new_design` (on by default) renders the `_new` design files of the port, false keeps the original ones.

## 2.24.67
### Added (modern backports)
- Switchable designs for geo entities: `RenderGeoEntity.designs(() -> "_new")` picks `*_new` model, animation, texture and glow files and falls back to the original ones (`GeoDesigns`).

## 2.23.67
### Fixed
- JEI/HEI info pages with a structure grid, materials and tool slots could still stick out of the screen at big GUI scales (only the text was moved to a second page). Whole blocks now continue on following pages and a page is at most 128 px tall.

## 2.23.66
### Changed (modern backports)
- `modern.babaika`: `smart_ai` is now one mind (`BabaikaBrain`) instead of tweaks on top of the original goals. It plays an encounter in acts: stalk, show itself, staring game, creep up behind, hunt by sight, search, slip away. `smart_ai=false` keeps the original goals. New `BabaikaSpec` temperament fields (ACTS_*, REACT_*, CREEP_CHANCE, TOY_CHANCE), config `chase_speed_limit`, command `mode`; removed `flee_return_chance`, `stare_creep_chance`.
### Added (modern backports)
- `modern.entity.HunterPathFinder`: A* with a 1500 node budget, used by `HunterNavigate`. The vanilla finder stops after 200 nodes, so in caves hunters got stubs of paths and ran into walls.
### Fixed (modern backports)
- Babaikas: posture follows the path instead of the block they face, closed doors count as a way in, no hits through walls, teleports only to places connected to the player, no vanishing in plain sight.

## 2.22.66
### Added (modern backports)
- `original.OriginalCode`: runs engine-independent classes of an ARR original straight from the player's copy of the original jar (archaic_originals). A JSON spec lists the classes, type renames and bridge redirects for every Minecraft call; the classes are remapped with ASM and defined in the port's class loader, so the port ships none of that code and still behaves exactly like the original. `main` writes the same classes into a compile-only jar for the port's build.
- `OriginalModAssets.jarOf(portModId)`.

## 2.21.66
### Added (old ports)
- `legacy.util.ForgeDirection`: 1.7.10 ForgeDirection (offsets, opposites, rotation, VALID_DIRECTIONS) with EnumFacing/BlockPos conversions.
- `foundry` package: shared machine-mod foundation for the RotaryCraft family ports (filled step by step).

## 2.21.65
### Fixed
- JEI/HEI info pages taller than 140 px are split: the text continues on extra pages (title shows 1/2, 2/2...). Long descriptions no longer push the recipe window off the screen at big GUI scales.

## 2.21.64
### Added (modern backports)
- `MeshEmitter.trianglesLit` + `MeshEmitter.LIT` vertex format: per-vertex packed light (lightmap), for long meshes that span many blocks (1.17+ `light` argument of `VertexConsumer.vertex`).

## 2.20.64
### Added (modern backports)
- `modern.entity.ModernSerializers.VEC3D`: exact double Vec3 data-manager serializer. Vanilla `ROTATIONS` wraps values with `% 360` and must not carry positions.

## 2.19.64
### Added (modern backports)
- `modern.world.VoxelQuery`: block-exact collision queries for creatures that run their own physics (wall/ceiling crawlers, IK walkers): solid / full-cube tests, collision boxes, DDA raycast through partial shapes, nearest-surface probe with a blended normal. JOML vectors; unloaded chunks read as stone, so probes never load chunks.
- `modern.client.MeshEmitter`: immediate triangle output for CPU-skinned or deformed meshes (the 1.12 stand-in for a 1.17+ `VertexConsumer` loop), with per-triangle filter and computed UVs.

## 2.18.64
### Fixed (modern backports)
- `HunterMobility` watchdog only judges a mob that is trying to move: standing still on purpose (stare, freeze, peek, ambush) was treated as stuck and got path clears, random hops, side steps and mantle teleports.
- Wall climbing starts only after 3 ticks pressed into the wall and only when the path does not go around it (corner clipping started climbs on walls it was rounding).
- Straight approach only after 10 ticks without a path, instead of overriding the move target every tick between repaths.
- Unstuck hop goes roughly towards the goal, not in a random direction.
- `HunterNavigate` is a ground navigator now: the vanilla climber navigator kept walking straight at a stale target after every failed or cleared path, into walls.

## 2.17.64
### Added (modern backports)
- `modern.entity.HunterMobility`: movement brain for horror hunters without block breaking/placing - wall climbing only where it leads somewhere, ladders/vines both ways, crawl-gap detection, fast real swimming (steer, dive, climb out), overhang/ledge mantle (beats the "pillar + blocks around it" trick), straight approach when the path runs out, stuck watchdog (repath, hop, opening search, mantle; `stuckLevel()`).
- `modern.entity.HunterNavigate`: climber navigator that plans through water.
### Changed
- Babaika forks use HunterMobility (climbing no longer needs a target, swimming for every fork, `BabaikaNavigate` extends `HunterNavigate`).

## 2.16.64
### Fixed (modern backports: freezes when a horror mob hits you)
- New `modern.client.ClientWarmup`: textures and geo models are loaded a little each tick once a world is open, not in the frame they are first needed. `ModernOverlays.fullscreen` / `frames` register their pictures automatically (Antlers blood, Hybrid VX jumpscare frames, Anomaly jumpscare), `ModernOverlays.preload(...)` for pictures a port binds itself; `RenderGeoEntity` parses its geo + animation files and compiles display lists ahead.
- `ModernPostEffects`: each post shader is built once and swapped in and out instead of being recompiled every time the condition starts (`loadShader` hitch); a shader the player picked is still left alone.
- `ModernWorld.heightNoLeaves`, `HorrorFx.distantSound`, `HorrorFx.spawnAround` never load or generate a chunk (spawns up to 80 blocks away could generate terrain on the server thread); `spawnAround` returns null there.

## 2.15.64
### Added (modern backports)
- `modern.horror.StalkerSense`: player view cone + line of sight (`seenBy`, `watcher`, `exposed`), cover spots no player can see (`hiddenSpot`), spots out of view but in line of sight (`revealSpot`), `behind`, `intercept`, `ground`, `snuffLights` (torches go out, mobGriefing).
- `modern.horror.Hearing`: player noises per dimension (mining, placing, fighting, doors/chests, sprinting, jumping; sneaking halves them), `heard(world, at, range, maxAge)`, `loudness(player, ticks)`.
- `modern.horror.VictimMemory`: per-player persisted counters for escalating monsters.
### Changed (babaika forks: Goatman/Cave Dweller, Steve Dweller, Assimilator, Frank Mimicker, Hydra, Pale Hound)
- Smarter stalking (config `smart_ai`, default on): creeps from cover to cover where nobody sees it, freezes when glimpsed, slips back into cover if watched, follows noises, peeks out to be spotted, walks up behind a player who keeps their back turned; puts out torches as it passes (`douse_lights`).
- During a stare: look away and it may be closer when you look back (`stare_creep_chance`).
- After fleeing it may hide and come back once instead of leaving (`flee_return_chance`).
- Chase: a target that broke line of sight for 3 s finds it waiting ahead of them (once per chase).
- Spawns never in a player's view; cave noises come from the creature's direction; mining/fighting/running brings the next spawn sooner (`hearing_range`).
### Fixed
- Babaika target goals kept running after the attack target was cleared, so a creature could not be spotted again.

## 2.14.64
### Fixed (modern backports)
- `potion.ModernEffects` Darkness: fog now follows 1.19 `DarknessFogFunction` (end = lerp(blend, render distance, 15), start = 0.75 * end) with a 1 s fade; was a pulsing fog down to 6 blocks that hid dark mobs completely.
### Added (modern backports)
- `block.ModernAssetFixer`: 1.13 flattening table for vanilla texture names in converted models (oak_planks -> planks_oak, logs, leaves, doors, wool/terracotta/glass/concrete colors, stone bricks...), plus `textureAlias(modern, legacy)` for extras.

## 2.13.64
### Added (modern backports)
- `modern.gui.ModernMenus`/`ModernMenu` + client `GuiModernMenu`: MCreator 1.20 "GUI with slots" on a 1.12 container: custom slots by MCreator index (input/output/display), player inventory, background images, ImageButtons to server logic, "while open" tick, on-take and on-close procedures, input items returned on close.

## 2.12.64
### Added (modern backports)
- `modern.gui.ModernGuis` + `modern.client.ModernScreens`/`GuiModern`/`GuiImageBook`: MCreator 1.20 "GUI with menu" screens without containers: server opens a client screen by id, tracks the open one (`isOpen` = `containerMenu instanceof XMenu`), button presses go to per-screen server handlers; base screen with MCreator blit/label/ImageButton coordinates; image page book with arrows.

## 2.11.64
### Added (modern backports)
- `modern.world.ModernTrees`: 1.20 `minecraft:tree` features (straight/cherry trunk, blob/cherry foliage, attached_to_leaves decorator) as 1.12 generators for saplings and worldgen.

## 2.10.64
### Added (modern backports)
- `ModernItem.onUse/onUseOnBlock/onHurtEnemy` and `ModernTools.Sword.onHurtEnemy/onUse`: 1.20 item procedures as lambdas.

## 2.9.64
### Fixed
- `ModernBlock`: boolean properties default to false like 1.20 (1.12 picked true).

## 2.8.64
### Added (modern backports)
- `modern.block.ModernBehavior`: MCreator procedure slots as lambdas on `ModernBlock`/`ModernFlower`/`ModernPane` (`behavior().onTick/tickEvery/onAdded/onCollide/onUse/onNeighbor/onBroken/onDisplay/power`) + state helpers (`copyProps`, `getInt`, `with`, `direction`).
### Changed
- `ModernPillar` passes right-clicks without an axe to the block's behaviour.

## 2.7.64
### Added (modern backports)
- `modern.block.ModernAssetFixer`: serves 1.20 block/item assets of an original jar to 1.12 (model parents mapped to 1.12 twins, vanilla texture folders, blockstate keys re-sorted/cleaned/expanded for the 1.12 block, multipart `when` cleaned, wall none/low/tall, button face+facing).
- `OriginalModAssets.addTransformer`: rewrite resources served from original jars.
- `modern.block` families under 1.20 property names: `ModernBlock` (any properties incl. MCreator `blockstate`, meta packing, placement modes, per-state shapes), `ModernPillar` (axe stripping), `ModernSlab`+`ModernSlabItem`, `ModernStairs`, `ModernWall`, `ModernFence`, `ModernFenceGate`, `ModernDoor`, `ModernTrapDoor`, `ModernButton`, `ModernPressurePlate`, `ModernPane`, `ModernLeaves`, `ModernSapling`, `ModernFlower`, `ModernDoublePlant`; `ModernSpec` = 1.20 block properties; `ModernProps` = 1.20 property names.
- `modern.block.ModernContent`: registers blocks/items under 1.20 ids with items, translation keys, tab and item models.

## 2.6.64
### Added (modern backports)
- `modern.data.PlayerVars`: MCreator player variables per namespace (`PlayerVars.of(player, ns).get/set/add/countDown/getBool/getString`), saved in the player's data, kept on death/dimension change and synced to the owning client.
- `modern.net.ModernNet`: lib network channel; `particles(world, id, x, y, z, count, dx, dy, dz, speed)` = 1.20 `ServerLevel.sendParticles` for modern vanilla ids and registered `ModernParticles` types.
- `ModernParticles.spawnAny(...)`: spawn by modern id (campfire smoke, poof, drips, ash, soul...) or registered type.
- `modern.horror.FearMeter`: a per-player fear meter with tiers, natural/dark/day rates, sleep/fishing/food relief, sources that raise it, panic attacks and an event table (`on(ticks, rollsPerTier, action)`).
- `modern.horror.HorrorFx`: vanish, "who looks at this entity" (`watcher`, `looksAt` with block occlusion), `facingEachOther`, distant sounds, hold a victim in front, spawn in front / around a player.
- `modern.horror.Breach`: break glass in a box and restore it later (saved), bash wooden doors.
- `modern.entity.ModernFreeze`: 1.17 powder-snow freezing (ticks frozen, slowness, damage, client frost overlay).
- `ModernOverlays`: animated frame overlays (`frames`, `seq`), frost, custom drawers, inventory-screen HUD (`inventory`), `blit`.
- `modern.client.ModernPostEffects`: post shader while a condition holds, FOV override (`fovWhile`, `jitter`).
- `EntityGeoMob`: synced state animation (`setStateAnimation`, `stateAnim(controller)`) for MCreator "set animation" procedures.

## 2.5.64
### Added (modern backports)
- `modern.world.ModernFeatures`: 1.18+ placed features from a biome modifier (rarity_filter/count, in_square, heightmap WORLD_SURFACE or OCEAN_FLOOR, biome filter, simple_block) as a 1.12 world generator.
- `modern.world.ModernGameRules`: mod game rules (1.14+ GameRules.register). The rule is added to each world when it loads, so `/gamerule` works and the value is saved.
- `modern.client.ModernOverlays`: MCreator full-screen overlays (a texture stretched over the screen while a condition holds, optional alpha function).
- `modern.client.ModernParticles`: 1.14+ sprite-set particles. The frames are stitched into the block atlas; frame cycling or age-stretched frames, size, lifetime, gravity.
- `ModernTemplate.Options.ignore(...)` / `ModernStructures.Single.ignore(...)`: the 1.20 block_ignore processor for any block ids.
- `modern.entity.ModernGoals.when(goal, condition)`: MCreator goals with a condition procedure (checked in canUse and canContinueToUse), mutex bits kept.
- `ModernWorld.within(...)`: entity search that stays cheap for MCreator's huge boxes (players from the player list, the loaded entity list past 256 blocks). `nearest` and `any` use it.
- `modern.block.BlockModernFacing`: MCreator rotatable custom-model block (facing, per-facing pixel shapes, fixed drop, render layer).
- `modern.entity.ModernSpawns`: SpawnPlacements-style spawn predicates that replace the vanilla rule; `unique(...)` = MCreator NONE(X, size).
- `EntityGeoMob.isAggressive()`: synced "has a target" flag (1.19 Mob.isAggressive) for client animation predicates.
- `ModernMobs.replace(old, factory)`: variant swap (despawn + summon in place).
- `OriginalModAssets.readOriginal` reads from the classpath when the port registered no original (ports of permissively licensed mods ship the original's data files). Template and loot loading go through it.

## 2.4.64
### Added (modern backports)
- `modern.babaika`: a factory for Cave Dweller-style stalker mobs ("babaika"). `BabaikaSpec` holds everything a fork changes (ids, sounds, render scale, head bone, stats, config defaults, behaviour switches); `BabaikaFactory.register(mod, event, spec, EntityClass)` sets up the config file, sounds, entity + egg, spawn/noise timers, the `/<modid>` test command and the geo renderer with the eyes glow. A port is now a 25-line mod class plus its assets.
- Shared behaviour covers Goatman and the upstream Cave Dweller 1.6 additions (fights back when hurt, non-player targets, shield disabling, noise-to-target option), plus per-fork switches: Pale Hound (smashes fragile blocks, swims, hunts mobs, flees with Darkness when hurt or burning, wolf ambience, armor) and Hydra (stalks towards players, ring teleport, close spawns without a path).
- Spawner counts live babaikas once a second instead of every tick.

## 2.3.64
### Fixed (modern backports)
- Glowing geo layers (`LayerGeoGlow`, 1.20 RenderType.eyes) were dimmed by the world light when Exterminatus is installed: it overrides the fullbright lightmap coords. Without a shader pack the glow pass now turns the lightmap off, so eyes are fully bright at night; with a pack it still goes through the eyes stage. Debug switch `-Darchaiclib.debugGlow=true` tints glow layers green.

## 2.2.64
### Added (modern backports)
- `modern.world.ModernTemplate`: 1.17+ structure templates (.nbt) read from a port's original jar and placed in a 1.12 world with rotation, block_ignore-air, beard_box (box cleared, ground layer bearded down), chest loot tables, container items, bed colours and entities (villagers keep their mapped profession). Works inside lag-free `ChunkStagedGen` jobs.
- `modern.world.ModernBlockStates`: flattened 1.13+ block states -> 1.12 (colour, wood and stone families, slabs/stairs/walls, props copied by name, closest look for blocks 1.12 lacks: deepslate, blackstone, basalt, tuff, lanterns, froglights...). Overridable per id.
- `modern.world.ModernItems`: 1.13+ item ids -> 1.12 item + meta (block items through ModernBlockStates), 1.20 stack NBT.
- `modern.world.ModernLoot`: 1.20 loot tables from the original jar converted to 1.12 LootTables (items mapped, set_potion -> set_nbt, pool names, unknown functions dropped); `fill(world, id, inventory, rand)`.
- `modern.world.ModernStructures`: data-driven structures (structure_set random_spread with the exact 1.20 chunk math) as a world generator: random rotation, MOTION_BLOCKING_NO_LEAVES surface, biome predicate, config switch.
- `modern.entity.ModernVillagers` + `modern.client.ModernVillagerSkins`: 1.14+ professions with BasicItemListing trades per level; the 1.14 overlay texture is layered over the 1.12 villager / zombie villager skin at runtime.

## 2.1.64
New version scheme: 2.X.Y, where X counts the modern-backport track (mods from 1.16-1.21 brought down to 1.12) and Y the old-port track (1.5-1.8 mods, was 1.64.0). Ports that require archaiclib 1.x keep working.
### Added (modern backports, new `modern` package)
- `modern.geo`: own GeckoLib-format engine, no GeckoLib dependency. `GeoModel` (Bedrock .geo.json 1.12.0+: per-face and box UV, bone/cube pivots and rotations, inflate, mirror), `GeoAnimation` (.animation.json: rotation/position/scale, pre/post, all GeckoLib easings with args, catmullrom, step, loop/once/hold_on_last_frame), `Molang` (math.*, query.anim_time/life_time, variables; constants folded), `GeoAnimator` (GeckoLib-style controllers with transition blending and pose hooks).
- `modern.geo.client`: `RenderGeoEntity` (RenderLivingBase-based, so hurt flash, death tilt and layers stay vanilla; bones as display lists), `LayerGeoGlow` (1.20 RenderType.eyes), `GeoResources` (loads through resource packs and original jars, cleared on F3+T).
- `compat.ExterminatusCompat`: emissive layers are drawn inside Exterminatus' eyes stage, so shader packs (Illuminatus) treat them as glowing. No-op without Exterminatus.
- `modern.entity.EntityGeoMob` (synced one-shot animations and texture variant, damage immunities by 1.20 damage type), `ModernMobs` (lookAt, moveTo, 1.20 damage type keys), `ModernPlayers` (gamemode checks, grant advancement, stop sounds).
- `modern.world.ModernWorld` (nearest/any in AABB.ofSize, MOTION_BLOCKING_NO_LEAVES height, isDay, visual lightning, play sound by id, MCreator raycast, spreadplayers), `modern.tags.ModernBlockTags` (1.13+ block tags as predicates), `modern.data.ModernVars` (MCreator map variables as WorldSavedData), `modern.util.ServerWork` (queueServerWork).
- `modern.potion.ModernEffects.DARKNESS` (`archaiclib:darkness`): the 1.19 Darkness effect, a black pulsing fog that closes in around the player.

## 1.64.0
### Added
- `legacy.client.LegacyConnectedTextures`: the common 1.7 47-tile connected texture scheme (8 neighbours in the face plane -> tile 0..46), for world-aware `getIcon` overrides of `LegacyBlock`.
- `legacy.entity.LegacyTravel.travelToDimension(entity, dim, x, y, z)`: 1.7 `travelToDimension` + `setPositionAndUpdate` without the vanilla nether-portal search.
### Fixed
- LegacyBlock models with bounds outside 0..1 (1.7 oversized blocks such as 4x4 floor runes) stretch the whole icon over that axis like 1.7 RenderBlocks, instead of reading past the sprite.

## 1.63.1
### Fixed
- 1.7 tools/swords (`isFull3D`) baked through `ArchaicItem.registerMetaTexture` (model `<item>/meta_<n>`) got `item/generated` instead of `item/handheld`: they were held like flat items in third person.

## 1.63.0
### Added
- `IItemRenderer.ignoresHandSide()`: two-handed 1.7 first-person renderers (draw both arms themselves) get the unmirrored main-hand transform in the off hand too.

## 1.62.0
Also contains everything from 1.56.0-1.61.0 (not published separately): `LegacyItems17`, `LegacySheetPotion`, world-aware 1.7 `getIcon` in LegacyBlock models, `LegacyBlockLeaves` + `LegacyTreeGen`, `client.model.LegacyObjModel`, `legacy.item.LegacyArmor` (needed by Thaumcraft 4 Legacy).
### Added
- `jei.ArchaicJei.GridRecipe.footer(String...)` + `GridCategory.footer(int)`: extra text lines under a JEI grid recipe (vis/essentia cost etc.).

## 1.61.0
### Added
- `legacy.item.LegacyArmor`: 1.7 `ItemArmor` shape (int armor type 0-3, `getArmorTexture17`/`getArmorModel17` with the 1.7 slot, `prepare` part visibility, `material()` with 1.7 reduction order, dye-colour NBT helpers).

## 1.60.0
### Added
- `client.model.LegacyObjModel`: 1.7 `AdvancedModelLoader`/`IModelCustom` OBJ models (renderAll/renderPart/renderOnly/renderAllExcept, groups from g/o, fan triangulation, 1.7 V flip, lazy load from resources).

### Fixed
- `LegacyItemIcons.bakeAll` skips items that have a full `IItemRenderer` (registered before it), so they get the builtin model instead of a missing 1.7 icon in the GUI.

## 1.59.0
### Added
- `legacy.block.LegacyBlockLeaves`: 1.7 `BlockLeaves` (meta bit 4 player-placed, bit 8 check decay, 1.7 decay search, `beginLeavesDecay`, shears, fast-graphics opacity/culling, rain drips).
- `legacy.world.LegacyTreeGen`: 1.7 `WorldGenAbstractTree` with int coordinates and `setBlockAndNotifyAdequately(world, x, y, z, block, meta)`.

## 1.58.0
### Added
- `LegacyBlock`: 1.7 world-aware icons (`getIcon(IBlockAccess, x, y, z, side)`: connected/position-random textures) are honoured by the generated block model. Blocks overriding it get an unlisted `LegacyMetaBlock.RENDER_KEY`; each distinct (meta, 6 icons) combination becomes a render key above 15 and is baked once.
- `IArchaicRenderBlock.getArchaicIcon(side, key)` / `getArchaicBaseKey(key)` (model icon lookup and the meta behind a world-variant key).

## 1.57.0
### Added
- `legacy.item.LegacySheetPotion`: base for 1.7 mod potions with an icon in the mod's own atlas (`setIconIndex` cells), drawn through the Forge inventory and HUD hooks (the 1.7 bind-in-getStatusIconIndex trick shows wrong icons on the 1.12 HUD).

## 1.56.0
### Added
- `legacy.item.LegacyItems17`: 1.7 MCP names of `Blocks`/`Items` fields (as in decompiled 1.7 source) -> 1.12 item/block/block-item/stack (renames such as `potionitem` -> `potion`; blocks without item give an empty stack).

## 1.55.0
### Added
- Before downloading original mod files the client shows a confirmation window ("Do you confirm that ArchaicLib downloads these files? Yes/No") listing every file and each of its links with a checkbox to disable it; optional "remember my answer". Stored in `config/archaiclib/originals_consent.json`; window can be turned off with `askBeforeDownload` in `originals.cfg`.

## 1.54.0
### Fixed
- `ai.path.Goal.near` measures the vertical distance to the mob's body (feet to 1.5 above) instead of the feet: a chest on a shelf two blocks above the floor could not be reached from any cell, so the search used its whole node budget (slowing every other mob's search) and failed. New helper `Goal.bodyDy`.

## 1.53.0
### Added
- `crafting.LegacyCraftingContainer`: rectangular grids (width x height, e.g. the 3x6 Extended Workbench), plus overridable `computeResult` (custom recipe fallbacks) and `isBenchValid` (multiblock benches made from several blocks).

## 1.52.1
### Fixed
- Swords, tools and other 1.7 `isFull3D()` weapons from ported mods were held like flat items; they now use the `item/handheld` pose like vanilla swords (reported for Ultimate Pun and Shadow World, affects all ports).

## 1.52.0
### Added
- Bow pull animation for ported 1.7 items: LegacyItemIcons samples 1.7 `getIcon(stack, pass, player, usingItem, useRemaining)` per use tick into model frames; plain ItemBow subclasses with the vanilla icon get the vanilla pull frames. API: `ArchaicItem.registerUseFrames`.
## 1.51.0
### Added
- `legacy.world.LegacyBiome`: base for 1.7 BiomeGenBase subclasses (setters for the private final temperature/rainfall/heights/snow/rain/name fields, 1.7 decorate(x,z) and tree-picker bridges, block top/filler setters).
- `legacy.world.LegacyPlantGen`: 1.7 WorldGenTallGrass/DeadBush/Flowers for mod plants.
- `legacy.world.LegacyGenUtil.chunkLoaded`: 1.7 chunkExists.
- `LegacyChunkGenerator.substituteTerrain` (swap blocks before biome surface/caves) + `vanillaPopulate` flag.
- `LegacyLayerBiomeProvider(genBiomes, index, spawnBiomes)` for 1.7 WorldChunkManagers with own GenLayers.
- `LegacyEntityList`: 1.7 names with a different mod prefix / vanilla renames, `idFor`, `setSpawnerMob`.
- Test aid `/archaicgen <dim> <cx> <cz> <r>` (only with `-Darchaiclib.testCommands=true`).
## 1.50.0
### Fixed
- `client.HudStateGuard`: hearts/food/XP/hotbar no longer render translucent when some mod leaks raw GL11 colour/blend/alpha state (GlStateManager cache desync). Real GL state + cache are resynced right before each vanilla HUD element.

## 1.49.0
### Added
- `legacy.block.LegacyBlock` (+ `LegacyBlockBush`, `LegacyBlockFalling`, `LegacyBlockRotatedPillar`, `LegacyBlockVine`, `LegacyBlockTorch`): 1.12 blocks with the 1.7.10 method shapes bridged from the 1.12 ones; icons/render types via IArchaicRenderBlock.
- `legacy.client.LegacyItemIcons`: generated item models from unchanged 1.7 `registerIcons`/`getIconFromDamage` code, item colours, `icon(item, meta)` for renderers.
- `legacy.client.LegacyRenderLivingBase`: 1.7 `shouldRenderPass`/`setRenderPassModel` as a layer.
- `LegacyDirection`, `LegacyClientPlayer`, `LegacyFacing` 1.7 field names, `LegacyRecipes.addRecipe(IRecipe)`, `LegacyChestGenHooks.addItem(category, content)`.
### Changed
- `IIcon`/`IIconRegister` are no longer client-only (ported common classes create IIcon arrays).
- `LegacyGameRegistry.registerBlock(block, ItemBlockClass, name, ctorArgs...)`: the 1.7 FML form that builds the ItemBlock reflectively from a `(Block, args...)` constructor.

## 1.48.0
### Added
- `OriginalModAssets.legacyRoot(domain, jarPrefix)`: serve textures of pre-1.6 originals (1.5.2 and older zips have no `assets/` folder, e.g. `mods/<mod>/textures/...`); aliases of such a domain resolve inside that folder too, so odd old names like `item.Creature Stick.png` get clean 1.12 names. VintageFix listing included.
- `legacy.client.LegacyTechneModel`: data-driven replacement for 1.2-1.7 Techne-exported models (box rows + optional animator lambda for the old setRotationAngles body). Tables can be generated from decompiled models with `_tools/techne2table.py`.
- `LegacyClassStructure.Dialect`: replay structure classes of other versions; `Dialect.V152` reads obfuscated 1.5.2 classes (`setBlock(x,y,z,blockId)` with `Block.blockID` ints, numeric ids), `Dialect.custom` for more.
- `legacy.sound.LegacyWavSounds`: play pre-1.6 `.wav` sounds from the original (registers paulscode's WAV codec; listed sound files are looked up as `.wav`).
- Test aid: JVM flag `-Darchaiclib.keepEntitiesTicking=true` keeps entities updating on a server without players (1.12 freezes them after 300 ticks), for RCON behaviour tests.
### Fixed
- `LegacySpawns`: water creatures (`WATER_CREATURE`) now get the `IN_WATER` spawn placement; before they defaulted to on-ground placement and never spawned naturally.
## 1.47.0
### Added
- `jei.ArchaicJei.registerInfoCategory`: JEI/HEI info pages (InfoEntry/Layer) - structure pattern layers (cycled, hover tooltips), rotating entity preview, auto-counted materials, extra item slots and wrapped description text. For mobs built from blocks, shrines, NPC jobs.

## 1.46.1
### Fixed
- `LegacyChunkGenerator`: crash (ConcurrentModificationException in StructureStart.generateStructure) when entering a legacy dimension with structures (e.g. Shadow World): re-entrant populate calls from cascading chunk loads are now deferred until the outer structure pass finishes.

## 1.46.0
### Added
- `world.ParallelRays`: runs an old explosion's ray-cast slices on all cores (read-only phase; slices touching unloaded chunks are replayed on the server thread, result identical).
- `BlockPosSet` accepts adds from worker threads (per-thread shards) and skips consecutive duplicate ray steps.

## 1.45.0
### Added
- `util.BlockPosSet`: long-keyed `Set<BlockPos>` (1.12 BlockPos.hashCode collides badly; big blasts spent seconds in HashSet.add).
- `BlastBatch.packetSample(list)`: caps the block list sent in `SPacketExplosion` (client froze breaking 100k+ blocks with particles).

## 1.44.1
### Changed
- `BlastBatch` resends touched chunks once at the end of the server tick (TNT chains no longer resend the same chunks per blast).
### Added
- `BlastBatch.rayGrid(configured, power, stepScale)`: caps an old explosion's ray grid to what its radius needs.

## 1.44.0
### Added
- `world.BlastBatch`: open/close around a mass block edit (old copy-pasted explosions) - setBlockState writes straight into chunks without per-block lighting, neighbour cascades or block packets; on close one border neighbour pass, lazy relight and whole-chunk resend. Backed by a `World.setBlockState` mixin.

## 1.43.0
### Added
- `legacy.world.LegacyStructureComponent`: the 1.7 `StructureComponent` API (int `coordBaseMode`, Block+meta placement without 1.12 rotation, `fillWithBlocks`/`fillWithMetadataBlocks`/`fillWithRandomizedBlocks`, the 1.7 `getMetadataWithOffset`, `BlockSelector`, chest/door helpers) so decompiled 1.7 villages/strongholds port line by line.
- `legacy.world.LegacyChestContent`: 1.7 `WeightedRandomChestContent` + its chest fill algorithm.
- `LegacyChunkGenerator.structure(MapGenStructure, aliases...)`: mod structures (1.7 villageGenerator etc.) recorded per chunk, placed in populate, found by `/locate` and `findNearestStructure` (1.7 names as aliases).
- `LegacyClassStructure` now also records the chest and spawner set-up of replayed 1.7 schematics (`getTileEntity` -> `generateChestContents(rand, Loot, te, n)` / `setEntityName("Mob")`) and hands them to a new `TileListener` after placing the blocks.
- `client.texture.AngleSprite`: 1.7 custom-compass sprite (animated strip whose frame follows an angle, with the 1.7 needle damping).
- `legacy.world.LegacyChunkedStructure`: one or more replayed `LegacyClassStructure`s at a fixed origin, pre-split per chunk and written straight into each chunk's `ChunkPrimer` during generation (no cascading loads) - for giant 1.7 schematics that the original placed from a single populate call.
- `IArchaicRenderBlock.RENDER_LADDER` (1.7 render type 8): a double-sided plane 0.05 from the wall picked by the 1.7 meta 2..5 (signs, notes, ladders and other wall-hung flat blocks).

## 1.42.0
### Added
- `original.OriginalDownloader`: ARR ports no longer need the player to hunt for the original mod file. Every port ships `archaic_originals.json` (file name, SHA-256, size, original page, download mirrors - CurseForge CDN first, then the authors' official pages/GitHub/MCArchive/Wayback copies of the official site). At start-up ArchaicLib downloads missing files into `archaic_originals/`, checks size + SHA-256, and tries the next mirror on failure.
- A mirror may serve a zip: the manifest's `inner` names the file to extract from it.
- `alternatives` in a manifest entry: another acceptable build (own hash/mirrors) tried when all mirrors of the main file fail.
- Mirrors may be `scrape:<page> <regex>`: the page is opened and the current download link (sites with expiring links) is taken from it; the SHA-256 check still decides.
- Short stall timeout (`stallTimeoutSeconds`, default 5): a dead link is skipped after 5 s of silence, a slow but steady download is never cut off.
- Loading-screen progress bar while downloading (file name and MB done / total).
- Per-mod editable sources: the manifest is copied to `config/archaiclib/originals/<port>.json`; edit links there (set `"locked": true` to keep your edits across updates). `config/archaiclib/originals.cfg`: `autoDownload` (default true), `stallTimeoutSeconds`.
- Main-menu banner when something could not be downloaded; click it for the list with "Download" links, "Open folder" and "Retry download". One chat message with clickable links after joining a world.
### Changed
- The missing-originals screen no longer pops up by itself on the main menu; it opens from the banner.

## 1.41.0
### Added
- `legacy.world.LegacyChestGenHooks`: 1.7 ChestGenHooks.addItem categories (dungeonChest, pyramidJungleChest, ...) on 1.12 loot tables, plus `fillChest` for 1.7 generateChestContents in world gen.
- `LegacyArrows.shot(world, shooter, velocity)`: 1.7 `new EntityArrow(world, shooter, velocity)` bow shot.

## 1.40.1
### Fixed
- `LegacyModSounds.autoRegister` crashed ("missing /assets/<modid>/sounds.json") for ports that ship no original assets: sounds.json is now read from the original jar in `archaic_originals`; if it is nowhere, a warning is logged instead of crashing.

## 1.40.0
### Added
- `util.FastRandom`: drop-in `java.util.Random` (SplitMix64, no atomic CAS per call) + `FastRandom.shared()` per-thread instance; ported mods use it in place of `new Random()`.
- `LegacyWorld.rpos(x,y,z)`: per-thread reusable read-only position.
### Changed (performance)
- `LegacyBlockIds.state(block, meta)` caches the 16 meta states per block (no getStateFromMeta/try-catch per setBlock).
- `LegacyWorld.getBlock/getBlockMetadata/isAirBlock/blockExists` and `LegacyBlockIds.getBlock/getMeta` no longer allocate a BlockPos.
- `LegacyWorld.setBlock` rejects y outside 0..255 before allocating; `LegacyBlockIds.setBlock` routes through it.
- `LegacySounds.get` caches registry lookups of non-legacy sound names.

## 1.39.1
### Changed
- Staged sapling/grass growth runs the real vanilla generators (`ChunkStagedGen.deferOp`) instead of a simplified copy.

## 1.39.0
### Added
- `ChunkStagedGen.registerOp/deferOp`: persistent deferred real-world operations (vanilla generators) run as soon as their whole area is loaded and has its staged blocks; never load a chunk.
- `world.StagedWorld`: drop-in `LegacyWorld` facade for old structure generators; inside a `ChunkStagedGen` job all reads/writes (blocks, tile entities, height, top solid block, sky, biome, freeze); sapling/grass growth uses the real vanilla generators via `deferOp` go to the staged session, outside it behaves like `LegacyWorld`.
- `ChunkStagedGen.spawnEntity`: structure entities are spawned only when their chunk really exists (stored as NBT with the chunk's pending blocks and spawned right after them); never loads a chunk.

## 1.38.0
### Added
- `client.skin.LegacyPlayerSkins`: skin of any account by player name (Mojang profile service + vanilla SkinManager, 64x64/slim, cached; default Steve/Alex while loading/offline) - replacement for the dead skins.minecraft.net / s3 MinecraftSkins downloads; `isModernLayout(texture)` (64x64 vs 64x32 skin).
- `world.DeferredWorldGen`: run old populate-time structure code at the end of the server tick (no cascading worldgen).
- `LegacyWorld`: getHeightValue, getTopBlock, getTopSolidOrLiquidBlock, canBlockSeeTheSky, canBlockFreeze, doesBlockHaveSolidTopSurface, growSapling, grow, newPainting (1.7 direction).
- `LegacyEntityHelper.copyDataFrom` (1.7 Entity.copyDataFrom).
- `ArchaicItem.registerMetaTextureLayers`: multi-layer generated item models (1.7 multi render pass items, spawn eggs).
### Fixed
- `LegacyRecipes.addRecipe`: 1.7-style sloppy shaped recipes (undefined pattern chars = empty slot, unused/null keys) no longer crash on 1.12.

## 1.37.0
### Added
- `OriginalModAssets.mapDomain(portDomain, originalDomain)`: serve an original jar domain under the port's own modid (the original domain is no longer exposed, so it cannot clash with the real mod).

## 1.24.2
### Fixed
- Villagers walked into door frames and then popped onto the wall top: the 1.24.1 "passed the centre" arrival now only applies to really fast mobs (>0.22 b/t) and never at doors, gates or 1-wide gaps; `SmartGroundNavigator` pop-out ignores doors/gates/fences closing on the mob (only full solid blocks count), searches at most 1 block up and prefers the same level.

## 1.24.1
### Fixed
- `ai.SmartMoveHelper`: walking speed is capped at speed x BASE movement attribute x 1.25 (speed potions/modifiers no longer make mobs run past waypoints and dither), and mobs brake near the target instead of overshooting. Optional absolute cap `setMaxAiSpeed`.
- `ai.path.PathAgent`: a mob that ran past a cell centre counts as arrived (no turning back); the path index catches up when it is already in the next cell; obstacles are dug only while the mob stands at the move's start/end cell, and it stands still while digging (fast tools no longer break blocks that are not in its way).

## 1.24.0
### Added
- JEI: recipes registered with `LegacyRecipes.addConditionalRecipe` / `addConditionalShapelessRecipe` are hidden while their condition is false (old mods swapped recipes at runtime, e.g. easy/hard variants) - no more two recipes for one item where only one works.
- `archaic_originals` now also accepts `.pak` files (zip sound packs the original mods downloaded).

## 1.23.2
### Fixed
- `ai.path.PathSearch`: short trips round a long wall (a row of houses with all doors on the far side) no longer end in "no path": the node floor is now 8000 (10000 for goals above), and a search may run 1200 ticks under the shared time budget instead of 400.

## 1.23.1
### Fixed
- VintageFix compatibility: textures served by ArchaicLib resource packs (original-jar assets, 1.8 model converter) are now listed for VintageFix's dynamic texture pass - items/blocks of ported mods are no longer purple-black with VintageFix installed.

## 1.23.0
### Fixed
- `ai.path.PathAgent`: a mob no longer stands forever digging at a block that never goes (dig work per move is limited, then the cell is avoided and the path planned anew), nor pushes for the full move timeout against something the plan did not see (no step closer for 30 ticks: one jump, then replan).
- Cells that keep failing get dearer each time (40, 160, 640... ticks), so the next plans really go round them instead of back into the same corner.
- Standing on a slab, the lower half of a stair or a bed: the path is planned from the cell above that block, not from inside it.
- Paths never dig a block that a torch, lever, button, sign, ladder, trapdoor, door, rail, carpet or a small tile-entity block (mod markers) is fixed to. New `TerrainAssist.supportsSomething(world, pos)`.
- Goals above the mob get a bigger node budget (4000) so pillars and steps are actually tried before "no path".
- No cell to plan from for 3 seconds (wedged, hanging): the agent reports FAILED instead of searching forever.

## 1.22.0
### Added
- `world.ChunkBlast`: huge spherical explosions without freezing the server - carved chunk by chunk (nearest first) under a per-tick time budget, so it spreads as a visible shock wave. Whole sections are dropped at once, edge sections cleared without neighbour updates; liquids and tile entities go too, bedrock-hard blocks optionally kept; saved-but-unloaded chunks are loaded from disk and wiped (never generated); entities in the volume go to a callback; wave-front particles for nearby players.

## 1.21.0
### Added
- `ai.path`: a path planner and follower for ground mobs that dig and build (the approach of Baritone, written anew for 1.12):
  - `PathSearch`: incremental A* over moves (walk, diagonal without corner clipping, jump up, step down, fall, ladders, water surface, dig down, pillar up). Costs are in ticks, so a block's real dig time competes with walking around it. Doors and gates are passed square-on only. Never loads chunks. All searches share a 3 ms per tick budget. Far goals get the best partial path and the next piece from its end; a near goal that is walled in gets "no path", not a walk into the nearest corner.
  - `PathAgent`: walks the path cell centre to cell centre, digs and places through `Hooks`, re-checks the next moves against the world, replans when pushed off or blocked, and makes a cell that keeps failing expensive for a while.
  - `PathRules` (what the mob may break or place, penalties: farmland, crops, tree tops), `Goal.near/at`, `CellCache`, `PathCosts`.
### Changed
- `ai.SmartGroundNavigator`: own path following - doors, gates, trapdoors and one-wide gaps are entered square-on (the mob lines up with the cell centre first, no shortcut past or diagonally into them); shortcuts must be clear along both body edges, not only the centre line. Fixes mobs wedged in door frames and on corners.
### Added
- `SmartGroundNavigator.isPassageBlock`, `TerrainAssist.isHarmlessPlacement(world, pos[, checkFloor])`: no helper blocks near doors/gates/ladders/beds/stairs/paths/farmland or on non-natural floors.

## 1.20.0
### Added
- `client.texture.CompositeTexture`: runtime texture built from another (e.g. another mod's) texture - bigger canvas, copy/recolor regions and `box(...)` that paints a full ModelBox UV layout sampled from a base region (saturation/brightness/noise, shaded faces, outlined edges). Lets a port add bones to a foreign model without shipping images; rebuilt on resource reload, HD-pack aware.
- `client.model.ModelAnim`: procedural animation helpers (ease/window/pulse, attack wind-up/strike/recover weights, additive and mirrored rotations).
- `client.model.ScalableModelRenderer`: ModelRenderer with its own scale around its pivot.

## 1.18.0
### Added
- `structure.Blueprint`: buildings in the vanilla structure template format (structure block `.nbt`): read/write, capture from the world, `Placement` (rotation + mirror like vanilla templates, "in front of an anchor" placement, ground layer), optional `archaicFront`/`archaicGround` keys.
- `structure.BlockItems`: survival building rules per block state - item it takes (double slabs, buckets, seeds, dirt for grass/farmland), lenient "already built" matching, build phase (solid / attached / liquid), companion placement (doors, beds, tall plants).
- `BlockItems.isFarmCrop`, `placedState` (dirt for farmland/path/grass), `isSource`, `isInfiniteWater`; `Blueprint.Entry` constructor is public.
- `client.GhostBlockRenderer`: see-through hologram of blocks baked into a display list (blueprint projections).

## 1.17.0
### Added
- `world.ToolChoice`: best tool from a bag for a block (drops first, then speed), `isShovelBlock`, effective dig speed.
- `ai.TerrainAssist.sightBlocker(mob, pos)`: first block between the mob's eyes and a target block (dig-through for ore behind a wall).

## 1.16.0
### Fixed
- Item models of normal 1.12 mods were rendered through the 1.8 legacy engine when the mod jar has no `pack.mcmeta` (blocks on the ground too big, swords/buckets wrong in hand).
- 1.7 `IItemRenderer` items (scythes, portal guns, other 3D items) now use the exact 1.7.10 transforms in first person, third person, GUI and on the ground, including the non-helper equipped path; the holder entity is passed to renderers again. Left hand is a mirror of the right.

## 1.15.0
### Added
- `ai.SmartMoveHelper`: move helper that jumps when a step-up is blocked (vanilla never jumps with stepHeight 1), no spinning around a target straight above/below, paddles against water currents.
- `ai.TerrainAssist`: plans one block action (break / place step / bridge / pillar) to get a stuck ground mob toward its target; `isNaturalTerrain` filter for world-generated blocks.

## 1.14.0
Big update since 1.5.1 (everything below is now available to ports).

### Added
- **1.14.0** - `LegacyWorld` / `LegacyMOP` (1.7 world and ray-trace calls), `LegacyTileEntity`, `LegacyItem`, `LegacyEntityHelper` (look vector, riders, death sounds), `LegacyRenderBlocks`, conditional recipes, held-item renderers (3D model only in hand).
- **1.13.0** - `LegacyMetaBlock` (raw 0..15 metadata blocks with per-meta bounds), `LegacyTechneTESR`, `LegacyBiomes` (server-safe biome names).
- **1.12.0** - `LegacyFluids` and `LegacyBucketHandler` (1.7 fluids and buckets).
- **1.11.0** - legacy particle names, chat broadcast, numeric block ids + meta, server-safe reading of original-mod data files; more 1.7 sound names.
- **1.10.0** - automatic SoundEvent registration from sounds.json, legacy spawn helpers, generic textured living renderer, spawn eggs in the entity registry helper.
- **1.9.0** - `DigSafety` for digging NPCs (liquids, lava, safe standing spots, quench, harvest check).
- **1.8.0** / **1.7.0** - `RecipeGrid` (real crafting with remaining items), ghost recipe grid + JEI/HEI transfer.
- **1.6.0** - smart ground navigator (doors, fence gates, leaves, stuck watchdog).

### Fixed
- 1.7 item renderers now face the right way in the inventory (yaw 225 -> -45).

