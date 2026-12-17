package com.electrifiedded.archaiclib.modern.client;

import com.electrifiedded.archaiclib.modern.gui.ModernGuis;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.I18n;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.util.function.BooleanSupplier;

/**
 * Base of MCreator 1.20 GUI screens (AbstractContainerScreen with imageWidth/Height and leftPos/topPos):
 * {@link #image} = guiGraphics.blit(tex, left+x, top+y, u, v, w, h, texW, texH), {@link #label} = drawString with
 * the 1.20 ARGB int color, {@link #button}/{@link #imageButton} = Button.builder / ImageButton whose press goes to
 * the server handler ({@code ModernGuis.onButton}) and is optionally run client side too. Visibility conditions
 * (button.visible = XProcedure) are suppliers re-read every frame. Does not pause the game.
 */
@SideOnly(Side.CLIENT)
public abstract class GuiModern extends GuiScreen {
    public final String id;
    protected final int imageWidth, imageHeight;
    protected int leftPos, topPos;
    boolean closedByServer;

    protected GuiModern(String id, int imageWidth, int imageHeight) {
        this.id = id;
        this.imageWidth = imageWidth;
        this.imageHeight = imageHeight;
    }

    @Override
    public void initGui() {
        super.initGui();
        buttonList.clear();
        leftPos = (width - imageWidth) / 2;
        topPos = (height - imageHeight) / 2;
        addWidgets();
    }

    /** add buttons here with {@link #button} / {@link #imageButton} (MCreator init()) */
    protected void addWidgets() {}

    /** background images (MCreator renderBg), coordinates relative to leftPos/topPos */
    protected void drawBg(int mouseX, int mouseY, float partial) {}

    /** labels (MCreator renderLabels), coordinates relative to leftPos/topPos */
    protected void drawLabels(int mouseX, int mouseY) {}

    @Override
    public void drawScreen(int mouseX, int mouseY, float partial) {
        drawDefaultBackground();
        GlStateManager.color(1, 1, 1, 1);
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);
        drawBg(mouseX, mouseY, partial);
        GlStateManager.disableBlend();
        for (GuiButton b : buttonList) if (b instanceof Btn) ((Btn) b).refresh();
        super.drawScreen(mouseX, mouseY, partial);
        GlStateManager.pushMatrix();
        GlStateManager.translate(leftPos, topPos, 0);
        drawLabels(mouseX, mouseY);
        GlStateManager.popMatrix();
    }

    /** blit of a whole texture region; texW/texH = the PNG's size as MCreator declares it */
    protected void image(ResourceLocation tex, int x, int y, float u, float v, int w, int h, int texW, int texH) {
        mc.getTextureManager().bindTexture(tex);
        GlStateManager.color(1, 1, 1, 1);
        GlStateManager.enableBlend();
        drawModalRectWithCustomSizedTexture(leftPos + x, topPos + y, u, v, w, h, texW, texH);
    }

    protected void image(ResourceLocation tex, int x, int y, int w, int h) { image(tex, x, y, 0, 0, w, h, w, h); }

    /** drawString(font, text, x, y, color, shadow=false); text is a lang key when it contains no space and translates */
    protected void label(String keyOrText, int x, int y, int argb) {
        String s = I18n.hasKey(keyOrText) ? I18n.format(keyOrText) : keyOrText;
        fontRenderer.drawString(s, x, y, argb | (argb >>> 24 == 0 ? 0xFF000000 : 0), false);
    }

    /** vanilla-looking button; press -&gt; server handler of this screen (button id), plus {@code clientAction} if non-null */
    protected GuiButton button(int buttonId, String keyOrText, int x, int y, int w, int h, BooleanSupplier visible, Runnable clientAction) {
        String s = I18n.hasKey(keyOrText) ? I18n.format(keyOrText) : keyOrText;
        Btn b = new Btn(buttonList.size(), buttonId, leftPos + x, topPos + y, w, h, s, null, 0, 0, visible, clientAction);
        buttonList.add(b);
        return b;
    }

    /** MCreator ImageButton: texture atlas with the normal sprite at v=0 and the hovered one at v=h (texW x 2h) */
    protected GuiButton imageButton(int buttonId, ResourceLocation atlas, int x, int y, int w, int h, int texW, int texH,
                                    BooleanSupplier visible, Runnable clientAction) {
        Btn b = new Btn(buttonList.size(), buttonId, leftPos + x, topPos + y, w, h, "", atlas, texW, texH, visible, clientAction);
        buttonList.add(b);
        return b;
    }

    @Override
    protected void actionPerformed(GuiButton b) {
        if (!(b instanceof Btn)) return;
        Btn m = (Btn) b;
        if (m.serverId >= 0) ModernGuis.pressButton(id, m.serverId);
        if (m.clientAction != null) m.clientAction.run();
    }

    @Override
    public void onGuiClosed() {
        if (!closedByServer) ModernGuis.notifyClosed(id);
    }

    @Override
    public boolean doesGuiPauseGame() { return false; }

    /** a button: serverId -1 = client only */
    protected static final class Btn extends GuiButton {
        final int serverId;
        final ResourceLocation atlas;
        final int texW, texH;
        final BooleanSupplier vis;
        final Runnable clientAction;

        Btn(int listId, int serverId, int x, int y, int w, int h, String text, ResourceLocation atlas, int texW, int texH,
            BooleanSupplier vis, Runnable clientAction) {
            super(listId, x, y, w, h, text);
            this.serverId = serverId;
            this.atlas = atlas;
            this.texW = texW;
            this.texH = texH;
            this.vis = vis;
            this.clientAction = clientAction;
        }

        void refresh() { if (vis != null) visible = vis.getAsBoolean(); }

        @Override
        public void drawButton(net.minecraft.client.Minecraft mc, int mx, int my, float partial) {
            if (atlas == null) { super.drawButton(mc, mx, my, partial); return; }
            if (!visible) return;
            hovered = mx >= x && my >= y && mx < x + width && my < y + height;
            mc.getTextureManager().bindTexture(atlas);
            GlStateManager.color(1, 1, 1, 1);
            GlStateManager.enableBlend();
            drawModalRectWithCustomSizedTexture(x, y, 0, hovered ? height : 0, width, height, texW, texH);
        }
    }
}
