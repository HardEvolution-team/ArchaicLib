package com.electrifiedded.archaiclib.client;

import com.electrifiedded.archaiclib.Reference;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;

/**
 * Safety net against mods that change GL colour/blend/alpha with raw GL11 calls (bypassing
 * GlStateManager's cache) and never restore them. Vanilla then calls GlStateManager.color(1,1,1,1),
 * the cache says "already set", the call is skipped and hearts/food/hotbar render translucent.
 * Right before each vanilla HUD element draws (LOWEST priority Pre), the real GL state and the cache
 * are forced back in sync to the default HUD state.
 */
@Mod.EventBusSubscriber(modid = Reference.MOD_ID, value = Side.CLIENT)
public final class HudStateGuard {

    private HudStateGuard() {}

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = false)
    public static void onPre(RenderGameOverlayEvent.Pre event) {
        switch (event.getType()) {
            case ALL: case HOTBAR: case HEALTH: case FOOD: case ARMOR: case AIR:
            case EXPERIENCE: case HEALTHMOUNT: case JUMPBAR:
                resync();
                break;
            default:
                break;
        }
    }

    /** Forces real GL state and GlStateManager's cache to opaque white, normal alpha blending, alpha test on. */
    public static void resync() {
        // colour: resetColor() invalidates the cache so the next color() is really issued
        GlStateManager.resetColor();
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        // blend func: set raw, then the cache (re-issued only if the cache disagreed)
        GL14.glBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
        GlStateManager.tryBlendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA,
            GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA, GlStateManager.SourceFactor.ONE,
            GlStateManager.DestFactor.ZERO);
        // alpha test on with vanilla threshold
        GL11.glEnable(GL11.GL_ALPHA_TEST);
        GlStateManager.enableAlpha();
        GL11.glAlphaFunc(GL11.GL_GREATER, 0.1F);
        GlStateManager.alphaFunc(GL11.GL_GREATER, 0.1F);
    }
}
