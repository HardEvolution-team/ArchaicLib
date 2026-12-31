package com.electrifiedded.archaiclib;

import com.electrifiedded.archaiclib.config.EarlyConfig;
import com.electrifiedded.archaiclib.flux.core.FluxSwitches;
import net.minecraft.launchwrapper.Launch;
import net.minecraftforge.fml.relauncher.IFMLLoadingPlugin;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.util.Map;

// The patches load while other classes are being transformed; running them through the chain again can loop.
@IFMLLoadingPlugin.TransformerExclusions("com.electrifiedded.archaiclib.flux.asm.")
public class ExampleLoadingPlugin implements IFMLLoadingPlugin {
    public ExampleLoadingPlugin() {
        File game = Launch.minecraftHome == null ? new File(".") : Launch.minecraftHome;
        EarlyConfig.load(new File(game, "config").toPath());
    }

    // Asked when all coremods are on the class path, so a standalone Unified Flux is seen.
    @Override
    public @Nullable String[] getASMTransformerClass() {
        return FluxSwitches.ACTIVE ? new String[]{"com.electrifiedded.archaiclib.flux.asm.EnergyTransformer"} : null;
    }

    @Override
    public @Nullable String getModContainerClass() {
        return FluxSwitches.ACTIVE && FluxSwitches.covers("ic2/") ? "com.electrifiedded.archaiclib.flux.UnifiedFluxAlias" : null;
    }

    @Override
    public @Nullable String getSetupClass() {
        return null;
    }

    @Override
    public void injectData(Map<String, Object> map) {}

    @Override
    public @Nullable String getAccessTransformerClass() {
        return null;
    }
}
