package com.electrifiedded.archaiclib.mixin.flux;

import com.electrifiedded.archaiclib.flux.core.FluxConfig;
import com.electrifiedded.archaiclib.flux.core.FluxText;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraftforge.fml.client.config.GuiConfig;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Every string drawn or measured goes through {@link FluxText}, so RF/FE amounts in tooltips,
 * GUIs and chat show as HYEU whatever the mod built them from (lang file, hardcoded, formatted).
 * Width and wrapping see the same rewritten text as drawing, so layouts stay aligned.
 */
@Mixin(FontRenderer.class)
public abstract class FontRendererMixin {
    /** Not in config menus: the modes FE and EU would both read HYEU. */
    @Unique
    private static String uf$rewrite(String text) {
        return FluxConfig.hyeuText && !(Minecraft.getMinecraft().currentScreen instanceof GuiConfig) ? FluxText.rewrite(text) : text;
    }

    @ModifyVariable(method = "renderString", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private String uf$draw(String text) {
        return uf$rewrite(text);
    }

    @ModifyVariable(method = "getStringWidth", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private String uf$width(String text) {
        return uf$rewrite(text);
    }

    @ModifyVariable(method = "listFormattedStringToWidth", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private String uf$wrap(String text) {
        return uf$rewrite(text);
    }

    @ModifyVariable(method = "trimStringToWidth(Ljava/lang/String;IZ)Ljava/lang/String;", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private String uf$trim(String text) {
        return uf$rewrite(text);
    }
}
