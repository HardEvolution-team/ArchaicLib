package com.electrifiedded.archaiclib.modern.client;

import com.electrifiedded.archaiclib.modern.gui.ModernMenu;
import com.electrifiedded.archaiclib.modern.gui.ModernMenus;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/** screen of a {@link ModernMenus.Spec}: backgrounds, image buttons (press -> server Logic.button), slots, tooltips */
@SideOnly(Side.CLIENT)
public class GuiModernMenu extends GuiContainer {
    protected final ModernMenu menu;

    public GuiModernMenu(ModernMenu menu) {
        super(menu);
        this.menu = menu;
        xSize = menu.spec.width;
        ySize = menu.spec.height;
    }

    @Override
    public void initGui() {
        super.initGui();
        buttonList.clear();
        int i = 0;
        for (ModernMenus.ButtonSpec b : menu.spec.buttons) buttonList.add(new ImgBtn(i++, guiLeft + b.x, guiTop + b.y, b));
    }

    @Override
    public void drawScreen(int mx, int my, float partial) {
        drawDefaultBackground();
        super.drawScreen(mx, my, partial);
        renderHoveredToolTip(mx, my);
    }

    @Override
    protected void drawGuiContainerBackgroundLayer(float partial, int mx, int my) {
        GlStateManager.color(1, 1, 1, 1);
        GlStateManager.enableBlend();
        for (ResourceLocation t : menu.spec.backgrounds) {
            mc.getTextureManager().bindTexture(t);
            drawModalRectWithCustomSizedTexture(guiLeft, guiTop, 0, 0, xSize, ySize, xSize, ySize);
        }
        GlStateManager.disableBlend();
    }

    @Override
    protected void actionPerformed(GuiButton b) {
        if (b instanceof ImgBtn) mc.playerController.sendEnchantPacket(inventorySlots.windowId, b.id);
    }

    static final class ImgBtn extends GuiButton {
        final ModernMenus.ButtonSpec spec;
        ImgBtn(int id, int x, int y, ModernMenus.ButtonSpec s) { super(id, x, y, s.w, s.h, ""); spec = s; }

        @Override
        public void drawButton(net.minecraft.client.Minecraft mc, int mx, int my, float partial) {
            if (!visible) return;
            hovered = mx >= x && my >= y && mx < x + width && my < y + height;
            mc.getTextureManager().bindTexture(spec.atlas);
            GlStateManager.color(1, 1, 1, 1);
            GlStateManager.enableBlend();
            drawModalRectWithCustomSizedTexture(x, y, 0, hovered ? height : 0, width, height, spec.texW, spec.texH);
        }
    }
}
