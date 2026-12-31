package com.electrifiedded.archaiclib.haev.integration.jei;

import com.electrifiedded.archaiclib.haev.api.multiblock.MultiblockPreviewRegistry;
import com.electrifiedded.archaiclib.haev.example.machine.MultiblockRecipe;
import com.electrifiedded.archaiclib.haev.example.machine.MultiblockRecipeMap;
import com.electrifiedded.archaiclib.haev.example.machine.TestAssemblerBootstrap;
import mezz.jei.api.IGuiHelper;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.IModRegistry;
import mezz.jei.api.JEIPlugin;
import net.minecraft.item.ItemStack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * JEI integration for the multiblock framework. Auto-discovers two kinds of pages with no
 * per-machine wiring:
 *
 * <ul>
 *   <li><b>3D structure previews</b> — one rotating-scene category per controller registered in
 *       {@link MultiblockPreviewRegistry} (the Test Assembler registers itself).</li>
 *   <li><b>Recipe pages</b> — one category per {@link MultiblockRecipeMap}; every machine that
 *       creates a recipe map gets a page.</li>
 * </ul>
 *
 * Discovered automatically via {@link JEIPlugin} when Had Enough Items (JEI) is present.
 */
@JEIPlugin
public class JEICompat implements IModPlugin {

    @Override
    public void register(IModRegistry registry) {
        if (!com.electrifiedded.archaiclib.config.Modules.AtStart.JEI_PAGES) return;
        // Constructed GUIs: JEI lookups (R/U) on displayed items.
        registry.addAdvancedGuiHandlers(new ConstructedGuiJeiHandler());

        IGuiHelper guiHelper = registry.getJeiHelpers().getGuiHelper();

        // Multiblock structure previews: one 3D category per registered controller, so clicking
        // a controller item opens exactly its own structure page.
        for (MultiblockPreviewRegistry.Entry e : MultiblockPreviewRegistry.entries()) {
            MultiblockPreviewCategory cat = new MultiblockPreviewCategory(guiHelper, e);
            registry.addRecipeCategories(cat);
            registry.addRecipes(
                    Collections.singletonList(new MultiblockPreviewWrapper(e,
                            e.effect instanceof com.electrifiedded.archaiclib.haev.api.multiblock.client.scene.ScenePostEffect
                                    ? (com.electrifiedded.archaiclib.haev.api.multiblock.client.scene.ScenePostEffect) e.effect : null)),
                    MultiblockPreviewCategory.uidFor(e.id));
            if (e.catalyst != null && !e.catalyst.isEmpty()) {
                registry.addRecipeCatalyst(e.catalyst, MultiblockPreviewCategory.uidFor(e.id));
            }
        }

        // A JEI recipe page for every multiblock recipe map (one category per map).
        for (MultiblockRecipeMap map : MultiblockRecipeMap.REGISTRY.values()) {
            MultiblockRecipeCategory cat = new MultiblockRecipeCategory(guiHelper, map);
            registry.addRecipeCategories(cat);
            List<MultiblockRecipeWrapper> wrappers = new ArrayList<>();
            for (MultiblockRecipe recipe : map.getRecipes()) {
                wrappers.add(new MultiblockRecipeWrapper(recipe));
            }
            registry.addRecipes(wrappers, MultiblockRecipeCategory.uidFor(map.getId()));
            ItemStack catalyst = catalystFor(map.getId());
            if (!catalyst.isEmpty()) {
                registry.addRecipeCatalyst(catalyst, MultiblockRecipeCategory.uidFor(map.getId()));
            }
        }
    }

    /** Controller item to show as the JEI catalyst for a recipe map, by map id. */
    private static ItemStack catalystFor(String mapId) {
        if ("test_assembler".equals(mapId) && TestAssemblerBootstrap.block != null) {
            return new ItemStack(TestAssemblerBootstrap.block);
        }
        return ItemStack.EMPTY;
    }

    /** Hands constructed GUIs a way to open recipe categories (their "Show Recipes" hotspots). */
    @Override
    public void onRuntimeAvailable(mezz.jei.api.IJeiRuntime runtime) {
        com.electrifiedded.archaiclib.haev.api.gui.GuiHooks.showRecipeCategories = uids -> runtime.getRecipesGui().showCategories(uids);
    }
}
