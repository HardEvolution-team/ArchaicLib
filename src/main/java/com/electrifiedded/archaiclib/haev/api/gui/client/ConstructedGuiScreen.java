package com.electrifiedded.archaiclib.haev.api.gui.client;

import com.electrifiedded.archaiclib.haev.api.gui.ConstructedContainer;
import com.electrifiedded.archaiclib.haev.api.gui.GuiBuilder;
import com.electrifiedded.archaiclib.haev.api.gui.GuiElement;
import com.electrifiedded.archaiclib.haev.api.gui.GuiFormat;
import com.electrifiedded.archaiclib.haev.api.gui.GuiHooks;
import com.electrifiedded.archaiclib.haev.api.gui.GuiTheme;
import com.electrifiedded.archaiclib.haev.api.gui.IGuiHost;
import com.electrifiedded.archaiclib.haev.api.gui.elements.BarElement;
import com.electrifiedded.archaiclib.haev.api.gui.elements.ButtonElement;
import com.electrifiedded.archaiclib.haev.api.gui.elements.FluidTankElement;
import com.electrifiedded.archaiclib.haev.api.gui.elements.ImageElement;
import com.electrifiedded.archaiclib.haev.api.gui.elements.IntFieldElement;
import com.electrifiedded.archaiclib.haev.api.gui.elements.ItemIconElement;
import com.electrifiedded.archaiclib.haev.api.gui.elements.KeyBindElement;
import com.electrifiedded.archaiclib.haev.api.gui.elements.SliderElement;
import com.electrifiedded.archaiclib.haev.api.gui.elements.LabelElement;
import com.electrifiedded.archaiclib.haev.api.gui.elements.LampElement;
import com.electrifiedded.archaiclib.haev.api.gui.elements.PanelElement;
import com.electrifiedded.archaiclib.haev.api.gui.elements.RecipeAreaElement;
import com.electrifiedded.archaiclib.haev.api.gui.elements.ScrollGridElement;
import com.electrifiedded.archaiclib.haev.api.gui.elements.SlotElement;
import com.electrifiedded.archaiclib.haev.api.gui.elements.TextElement;
import com.electrifiedded.archaiclib.haev.api.gui.elements.TooltipElement;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.resources.I18n;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.SoundEvents;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.text.TextFormatting;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidTank;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.lwjgl.opengl.GL11;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Generic screen built from an {@link IGuiHost}'s declared layout. Renders everything the builder
 * declared over either a fixed custom background or an auto nine-patch panel tinted by the
 * {@link GuiTheme}: slot frames (normal, big result, faded hints), panels, gradient/striped bars with
 * eased animation, glass-look tanks with gauge marks, hover/press/disabled buttons and toggles,
 * lamps, item displays, rich text, tooltips and JEI hotspots. The tile writes no client code.
 *
 * <p>It renders the same {@link GuiBuilder} instance the client container was built from, so values
 * mirrored by the container's sync are exactly what the elements read.
 */
@SideOnly(Side.CLIENT)
public class ConstructedGuiScreen extends GuiContainer {

    private static final ResourceLocation BG = new ResourceLocation("archaiclib", "textures/gui/base/background.png");
    private static final ResourceLocation SLOT = new ResourceLocation("archaiclib", "textures/gui/base/slot.png");
    private static final int BG_W = 176, BG_H = 166, BORDER = 4;
    private static final int LEGACY_LABEL_GREY = 0x404040;

    private final GuiBuilder layout;
    private final String title;
    private final int labelY;
    private final ResourceLocation customBg;
    private final int customBgW, customBgH;

    // animation state
    private final Map<BarElement, Float> shownFill = new IdentityHashMap<>();
    private long lastFrameMs = -1;
    private float frameDt;
    private final Map<IntFieldElement, GuiTextField> fields = new LinkedHashMap<>();
    private ButtonElement pressed;
    private long pressedAt;
    // slider being dragged (local value until release) and key-bind button waiting for a key
    private SliderElement dragging;
    private int dragValue;
    private KeyBindElement capturing;
    private ScrollGridElement scrollDrag; // scroll bar being dragged

    public ConstructedGuiScreen(IGuiHost host, TileEntity tile, EntityPlayer player) {
        this(new ConstructedContainer(host, tile, player));
    }

    /** A player-bound window (no tile, no reach check) - see {@link com.electrifiedded.archaiclib.haev.api.gui.PlayerGuis}. */
    public ConstructedGuiScreen(IGuiHost host, net.minecraft.util.math.BlockPos pos, EntityPlayer player) {
        this(new ConstructedContainer(host, pos, player));
    }

    private ConstructedGuiScreen(ConstructedContainer container) {
        super(container);
        GuiBuilder b = container.layout();
        this.layout = b;
        this.title = b.title();
        this.xSize = b.xSize();
        this.ySize = b.ySize();
        this.labelY = b.playerInvLabelY();
        this.customBg = b.bgTexture();
        this.customBgW = b.bgW();
        this.customBgH = b.bgH();
    }

    // =====================================================================
    // Int fields (numeric text boxes)
    // =====================================================================

    @Override
    public void initGui() {
        super.initGui();
        org.lwjgl.input.Keyboard.enableRepeatEvents(true);
        fields.clear();
        int id = 200;
        for (GuiElement e : layout.elements()) {
            if (!(e instanceof IntFieldElement)) continue;
            IntFieldElement el = (IntFieldElement) e;
            GuiTextField f = new GuiTextField(id++, fontRenderer, guiLeft + el.x(), guiTop + el.y(), el.width(), el.height());
            f.setMaxStringLength(11);
            f.setText(String.valueOf(el.value()));
            fields.put(el, f);
        }
    }

    @Override
    public void onGuiClosed() {
        commitFocused();
        org.lwjgl.input.Keyboard.enableRepeatEvents(false);
        super.onGuiClosed();
    }

    @Override
    public void updateScreen() {
        super.updateScreen();
        for (Map.Entry<IntFieldElement, GuiTextField> en : fields.entrySet()) {
            GuiTextField f = en.getValue();
            f.updateCursorCounter();
            if (!f.isFocused()) {
                String v = String.valueOf(en.getKey().value());
                if (!v.equals(f.getText())) f.setText(v);
            }
        }
    }

    private boolean anyFieldFocused() {
        for (GuiTextField f : fields.values()) if (f.isFocused()) return true;
        return false;
    }

    /** Send the typed value of every focused field (if it changed) and unfocus it. */
    private void commitFocused() {
        for (Map.Entry<IntFieldElement, GuiTextField> en : fields.entrySet()) {
            GuiTextField f = en.getValue();
            if (f.isFocused()) {
                commit(en.getKey(), f);
                f.setFocused(false);
            }
        }
    }

    private void commit(IntFieldElement el, GuiTextField f) {
        long v;
        try {
            String t = f.getText().trim();
            v = t.isEmpty() ? el.min() : Long.parseLong(t);
        } catch (NumberFormatException ex) {
            v = el.min();
        }
        int value = el.clamp(v);
        f.setText(String.valueOf(value));
        if (value == el.value()) return;
        sendField(el.index(), value);
    }

    /** FIELD_HEADER, field index, 4 value bytes (big-endian) — see ConstructedContainer#enchantItem. */
    private void sendField(int index, int value) {
        int wid = inventorySlots.windowId;
        mc.playerController.sendEnchantPacket(wid, GuiBuilder.FIELD_HEADER);
        mc.playerController.sendEnchantPacket(wid, index);
        for (int shift = 24; shift >= 0; shift -= 8) {
            mc.playerController.sendEnchantPacket(wid, (value >>> shift) & 0xFF);
        }
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) throws IOException {
        if (capturing != null) {
            // waiting for a key: Escape cancels, Backspace/Delete clears, anything else binds
            if (keyCode == org.lwjgl.input.Keyboard.KEY_BACK || keyCode == org.lwjgl.input.Keyboard.KEY_DELETE) {
                GuiKeyBinds.set(capturing.bindId(), org.lwjgl.input.Keyboard.KEY_NONE);
            } else if (keyCode != org.lwjgl.input.Keyboard.KEY_ESCAPE && keyCode != org.lwjgl.input.Keyboard.KEY_NONE) {
                GuiKeyBinds.set(capturing.bindId(), keyCode);
            }
            capturing = null;
            mc.getSoundHandler().playSound(PositionedSoundRecord.getMasterRecord(SoundEvents.UI_BUTTON_CLICK, 1F));
            return;
        }
        if (anyFieldFocused()) {
            if (keyCode == org.lwjgl.input.Keyboard.KEY_RETURN || keyCode == org.lwjgl.input.Keyboard.KEY_NUMPADENTER) {
                commitFocused();
                return;
            }
            if (keyCode == org.lwjgl.input.Keyboard.KEY_ESCAPE) {
                for (GuiTextField f : fields.values()) f.setFocused(false); // cancel the edit, keep the window
                return;
            }
            if (Character.isDigit(typedChar) || typedChar < 32 || typedChar == 127) {
                for (GuiTextField f : fields.values()) f.textboxKeyTyped(typedChar, keyCode);
            }
            return;
        }
        super.keyTyped(typedChar, keyCode);
    }

    // =====================================================================
    // Frame
    // =====================================================================

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        long now = Minecraft.getSystemTime();
        frameDt = lastFrameMs < 0 ? 0f : Math.min(0.25f, (now - lastFrameMs) / 1000f);
        lastFrameMs = now;

        drawDefaultBackground();
        super.drawScreen(mouseX, mouseY, partialTicks);
        drawCompactCounts(); // under the tooltip
        renderHoveredToolTip(mouseX, mouseY);

        Slot hovered = getSlotUnderMouse();
        if (hovered == null || !hovered.getHasStack()) drawElementTooltips(mouseX, mouseY);
    }

    private ConstructedContainer container() {
        return (ConstructedContainer) inventorySlots;
    }

    /**
     * Abbreviated counts (950, 12.3k, 1.23M) in the corner of bulk-storage slots, shrunk to fit the cell.
     * The slot itself holds a 1-item placeholder, so vanilla draws no number of its own.
     */
    private void drawCompactCounts() {
        GlStateManager.disableLighting();
        GlStateManager.disableDepth();
        GlStateManager.disableBlend();
        for (Slot slot : inventorySlots.inventorySlots) {
            if (!(slot instanceof SlotElement.Compact) || !slot.getHasStack() || !slot.isEnabled()) continue;
            int count = container().bulkCount(slot);
            if (count <= 1) continue;
            String label = GuiFormat.si(count);
            int tw = fontRenderer.getStringWidth(label);
            float scale = tw <= 16 ? 1f : Math.max(0.5f, 16f / tw);
            int color = count >= 1_000_000 ? 0xFFAA00 : count >= 10_000 ? 0x55FFFF : 0xFFFFFF;
            GlStateManager.pushMatrix();
            // bottom-right of the 16x16 item, like the vanilla count
            GlStateManager.translate(guiLeft + slot.xPos + 17, guiTop + slot.yPos + 17 - 8 * scale, 300f);
            GlStateManager.scale(scale, scale, 1f);
            fontRenderer.drawStringWithShadow(label, -tw, 0, color);
            GlStateManager.popMatrix();
        }
        GlStateManager.enableDepth();
        GlStateManager.enableLighting();
        GlStateManager.color(1F, 1F, 1F, 1F);
    }

    /** Bulk slots: exact count, stack breakdown, capacity and (with Shift) the click controls. */
    @Override
    protected void renderHoveredToolTip(int mouseX, int mouseY) {
        Slot slot = getSlotUnderMouse();
        if (!(slot instanceof SlotElement.Compact) || !slot.getHasStack() || !mc.player.inventory.getItemStack().isEmpty()) {
            super.renderHoveredToolTip(mouseX, mouseY);
            return;
        }
        ItemStack stack = slot.getStack();
        int count = container().bulkCount(slot);
        List<String> tip = new ArrayList<>(getItemToolTip(stack));
        int at = Math.min(1, tip.size());
        tip.add(at++, TextFormatting.GRAY + I18n.format("archaiclib.gui.bulk.count", TextFormatting.WHITE + GuiFormat.group(count)));
        int max = stack.getMaxStackSize();
        if (max > 1 && count > max) {
            int rest = count % max;
            tip.add(at++, TextFormatting.DARK_GRAY + (rest == 0
                    ? I18n.format("archaiclib.gui.bulk.stacks_even", GuiFormat.group(count / max))
                    : I18n.format("archaiclib.gui.bulk.stacks", GuiFormat.group(count / max), rest)));
        }
        int limit = slot.getItemStackLimit(stack);
        if (limit < Integer.MAX_VALUE) {
            tip.add(at++, TextFormatting.DARK_GRAY + I18n.format("archaiclib.gui.bulk.capacity", GuiFormat.group(limit)));
        }
        if (isShiftKeyDown()) {
            for (String k : new String[]{"take", "put", "shift", "drop"}) {
                tip.add(TextFormatting.DARK_AQUA + I18n.format("archaiclib.gui.bulk.ctl." + k));
            }
        } else {
            tip.add(TextFormatting.DARK_GRAY + "" + TextFormatting.ITALIC + I18n.format("archaiclib.gui.bulk.hint"));
        }
        net.minecraft.client.gui.FontRenderer font = stack.getItem().getFontRenderer(stack);
        net.minecraftforge.fml.client.config.GuiUtils.preItemToolTip(stack);
        drawHoveringText(tip, mouseX, mouseY, font == null ? fontRenderer : font);
        net.minecraftforge.fml.client.config.GuiUtils.postItemToolTip();
    }

    @Override
    protected void drawGuiContainerBackgroundLayer(float partialTicks, int mouseX, int mouseY) {
        GuiTheme theme = layout.theme();
        GlStateManager.color(1F, 1F, 1F, 1F);

        // Panel background: fixed custom art, or a theme-tinted nine-patch stretched to (xSize, ySize).
        if (customBg != null) {
            mc.getTextureManager().bindTexture(customBg);
            Gui.drawModalRectWithCustomSizedTexture(guiLeft, guiTop, 0, 0, xSize, ySize, customBgW, customBgH);
        } else {
            tint(theme.panelTint);
            mc.getTextureManager().bindTexture(BG);
            ninePatch(guiLeft, guiTop, xSize, ySize);
        }
        GlStateManager.color(1F, 1F, 1F, 1F);

        List<GuiElement> els = layout.elements();
        for (GuiElement e : els) {
            if (e instanceof PanelElement) drawPanel((PanelElement) e, theme);
            else if (e instanceof ImageElement) drawImage((ImageElement) e);
        }

        drawSlotFrames(theme);

        for (GuiElement e : els) {
            if (e instanceof BarElement) drawBar((BarElement) e, theme);
            else if (e instanceof FluidTankElement) drawTank((FluidTankElement) e);
            else if (e instanceof ButtonElement) drawButton((ButtonElement) e, mouseX, mouseY);
            else if (e instanceof SliderElement) drawSlider((SliderElement) e, mouseX, mouseY, theme);
            else if (e instanceof KeyBindElement) drawKeyBind((KeyBindElement) e, mouseX, mouseY);
            else if (e instanceof LampElement) drawLamp((LampElement) e);
            else if (e instanceof ScrollGridElement) drawScrollBar((ScrollGridElement) e, mouseX, mouseY, theme);
            else if (e instanceof ItemIconElement && ((ItemIconElement) e).framed()) drawSlotFrame(guiLeft + e.x(), guiTop + e.y(), theme);
        }

        drawItems(theme);
        for (GuiTextField f : fields.values()) f.drawTextBox();
        GlStateManager.color(1F, 1F, 1F, 1F);
    }

    @Override
    protected void drawGuiContainerForegroundLayer(int mouseX, int mouseY) {
        GuiTheme theme = layout.theme();
        if (!title.isEmpty()) {
            String t = I18n.format(title);
            int tx = layout.titleCentered() ? (xSize - fontRenderer.getStringWidth(t)) / 2 : 8;
            fontRenderer.drawString(t, tx, 6, theme.titleColor);
        }
        if (labelY >= 0) fontRenderer.drawString(I18n.format("container.inventory"), 8, labelY, theme.textColor);

        for (GuiElement e : layout.elements()) {
            if (e instanceof LabelElement) {
                LabelElement l = (LabelElement) e;
                int color = l.color() == LEGACY_LABEL_GREY && theme != GuiTheme.VANILLA ? theme.textColor : l.color();
                fontRenderer.drawString(l.text(), l.x(), l.y(), color);
            } else if (e instanceof TextElement) {
                drawText((TextElement) e, theme);
            }
        }
        GlStateManager.color(1F, 1F, 1F, 1F);
    }

    // =====================================================================
    // Slots & items
    // =====================================================================

    private void drawSlotFrames(GuiTheme theme) {
        for (Slot s : inventorySlots.inventorySlots) {
            if (!s.isEnabled()) continue;
            if (s instanceof SlotElement.Big) drawBigFrame(guiLeft + s.xPos - 5, guiTop + s.yPos - 5, theme);
            else drawSlotFrame(guiLeft + s.xPos - 1, guiTop + s.yPos - 1, theme);
        }
    }

    private void drawSlotFrame(int x, int y, GuiTheme theme) {
        tint(theme.slotTint);
        mc.getTextureManager().bindTexture(SLOT);
        Gui.drawModalRectWithCustomSizedTexture(x, y, 0, 0, 18, 18, 18, 18);
        GlStateManager.color(1F, 1F, 1F, 1F);
    }

    /** 26x26 result frame: vanilla slot bevel with a thicker rim. */
    private void drawBigFrame(int x, int y, GuiTheme theme) {
        int dark = mul(0xFF373737, theme.slotTint), light = mul(0xFFFFFFFF, theme.slotTint), fill = mul(0xFF8B8B8B, theme.slotTint);
        drawRect(x, y, x + 26, y + 26, mul(0xFFC6C6C6, theme.slotTint));
        drawRect(x, y, x + 25, y + 1, dark);
        drawRect(x, y, x + 1, y + 25, dark);
        drawRect(x + 1, y + 25, x + 26, y + 26, light);
        drawRect(x + 25, y + 1, x + 26, y + 26, light);
        drawRect(x + 3, y + 3, x + 23, y + 4, dark);
        drawRect(x + 3, y + 3, x + 4, y + 23, dark);
        drawRect(x + 4, y + 22, x + 23, y + 23, light);
        drawRect(x + 22, y + 4, x + 23, y + 23, light);
        drawRect(x + 4, y + 4, x + 22, y + 22, fill);
    }

    /** Faded slot hints + item displays. */
    private void drawItems(GuiTheme theme) {
        RenderHelper.enableGUIStandardItemLighting();
        int veil = (mul(0xFF8B8B8B, theme.slotTint) & 0xFFFFFF) | 0xB0000000;
        for (Slot s : inventorySlots.inventorySlots) {
            if (s.getHasStack() || !(s instanceof SlotElement.Hinted) || !s.isEnabled()) continue;
            ItemStack hint = ((SlotElement.Hinted) s).hint();
            if (hint.isEmpty()) continue;
            int x = guiLeft + s.xPos, y = guiTop + s.yPos;
            itemRender.renderItemAndEffectIntoGUI(hint, x, y);
            GlStateManager.disableLighting();
            GlStateManager.disableDepth();
            drawRect(x, y, x + 16, y + 16, veil);
            GlStateManager.enableDepth();
            RenderHelper.enableGUIStandardItemLighting();
        }
        for (GuiElement e : layout.elements()) {
            if (!(e instanceof ItemIconElement)) continue;
            ItemIconElement el = (ItemIconElement) e;
            ItemStack st = el.stack();
            if (st.isEmpty()) continue;
            int x = guiLeft + el.itemX(), y = guiTop + el.itemY();
            itemRender.renderItemAndEffectIntoGUI(st, x, y);
            itemRender.renderItemOverlayIntoGUI(fontRenderer, st, x, y, null);
        }
        RenderHelper.disableStandardItemLighting();
        GlStateManager.disableLighting();
        GlStateManager.color(1F, 1F, 1F, 1F);
    }

    /** The displayed (non-slot) item under the mouse, for JEI R/U lookups. Empty if none. */
    public ItemStack getStackUnderMouse(int mouseX, int mouseY) {
        for (GuiElement e : layout.elements()) {
            if (e instanceof ItemIconElement && hit(e, mouseX, mouseY)) return ((ItemIconElement) e).stack();
        }
        return ItemStack.EMPTY;
    }

    // =====================================================================
    // Panels, images, lamps, text
    // =====================================================================

    private void drawPanel(PanelElement p, GuiTheme theme) {
        int x = guiLeft + p.x(), y = guiTop + p.y(), x2 = x + p.width(), y2 = y + p.height();
        switch (p.style()) {
            case RAISED:
                drawRect(x, y, x2, y2, mul(0xFFC6C6C6, theme.panelTint));
                drawRect(x, y, x2 - 1, y + 1, 0xFFFFFFFF);
                drawRect(x, y, x + 1, y2 - 1, 0xFFFFFFFF);
                drawRect(x + 1, y2 - 1, x2, y2, mul(0xFF555555, theme.panelTint));
                drawRect(x2 - 1, y + 1, x2, y2, mul(0xFF555555, theme.panelTint));
                break;
            case DARK:
                drawRect(x, y, x2, y2, 0xFF0A0A0C);
                gradient(x + 1, y + 1, x2 - 1, y2 - 1, lighten(theme.trackColor, 0.10f), theme.trackColor, false);
                drawRect(x + 1, y + 1, x2 - 1, y + 2, 0x18FFFFFF);
                break;
            case FRAME:
                int c = (theme.textColor & 0xFFFFFF) | 0x50000000;
                drawRect(x, y, x2, y + 1, c);
                drawRect(x, y2 - 1, x2, y2, c);
                drawRect(x, y + 1, x + 1, y2 - 1, c);
                drawRect(x2 - 1, y + 1, x2, y2 - 1, c);
                break;
            case SUNKEN:
            default:
                drawRect(x, y, x2, y2, mul(0xFF8B8B8B, theme.slotTint));
                drawRect(x, y, x2 - 1, y + 1, mul(0xFF373737, theme.slotTint));
                drawRect(x, y, x + 1, y2 - 1, mul(0xFF373737, theme.slotTint));
                drawRect(x + 1, y2 - 1, x2, y2, 0xFFFFFFFF);
                drawRect(x2 - 1, y + 1, x2, y2, 0xFFFFFFFF);
                break;
        }
    }

    private void drawImage(ImageElement im) {
        tint(im.tint());
        GlStateManager.enableBlend();
        mc.getTextureManager().bindTexture(im.texture());
        Gui.drawModalRectWithCustomSizedTexture(guiLeft + im.x(), guiTop + im.y(), im.u(), im.v(),
                im.width(), im.height(), im.texW(), im.texH());
        GlStateManager.disableBlend();
        GlStateManager.color(1F, 1F, 1F, 1F);
    }

    private void drawLamp(LampElement l) {
        int x = guiLeft + l.x(), y = guiTop + l.y(), s = l.width();
        int rgb = l.color();
        boolean lit = rgb != 0;
        if (lit) {
            // soft glow: two translucent rings
            drawRect(x - 2, y - 2, x + s + 2, y + s + 2, (rgb & 0xFFFFFF) | 0x22000000);
            drawRect(x - 1, y - 1, x + s + 1, y + s + 1, (rgb & 0xFFFFFF) | 0x3A000000);
        }
        drawRect(x, y, x + s, y + s, 0xFF151515);
        int core = lit ? 0xFF000000 | rgb : 0xFF3A3A3A;
        gradient(x + 1, y + 1, x + s - 1, y + s - 1, lighten(core, lit ? 0.35f : 0.1f), darken(core, 0.25f), false);
        drawRect(x + 1, y + 1, x + 3, y + 2, lit ? 0xC0FFFFFF : 0x40FFFFFF); // specular
    }

    private void drawText(TextElement t, GuiTheme theme) {
        String s = t.text();
        if (s.isEmpty()) return;
        int color = t.color() < 0 ? theme.textColor : t.color();
        float sc = t.scale();
        int tw = Math.round(fontRenderer.getStringWidth(s) * sc);
        int x = t.x();
        if (t.width() > 0) {
            if (t.align() == TextElement.Align.CENTER) x = t.x() + (t.width() - tw) / 2;
            else if (t.align() == TextElement.Align.RIGHT) x = t.x() + t.width() - tw;
        }
        if (sc == 1f) {
            fontRenderer.drawString(s, x, t.y(), color, t.shadow());
        } else {
            GlStateManager.pushMatrix();
            GlStateManager.translate(x, t.y(), 0);
            GlStateManager.scale(sc, sc, 1);
            fontRenderer.drawString(s, 0, 0, color, t.shadow());
            GlStateManager.popMatrix();
        }
    }

    // =====================================================================
    // Bars
    // =====================================================================

    private float animatedFill(BarElement bar) {
        float target = (float) bar.fill();
        if (!bar.smooth()) return target;
        Float cur = shownFill.get(bar);
        float v;
        if (cur == null || target < cur - 0.25f) v = target; // first frame / reset: snap
        else v = cur + (target - cur) * Math.min(1f, frameDt * 12f);
        if (Math.abs(v - target) < 0.001f) v = target;
        shownFill.put(bar, v);
        return v;
    }

    private void drawBar(BarElement bar, GuiTheme theme) {
        int x = guiLeft + bar.x(), y = guiTop + bar.y(), w = bar.width(), h = bar.height();
        float f = animatedFill(bar);

        if (bar.textured()) {
            GlStateManager.color(1F, 1F, 1F, 1F);
            GlStateManager.enableBlend(); // art may carry real alpha (flame/arrow have no background box)
            GlStateManager.tryBlendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                    GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);
            mc.getTextureManager().bindTexture(bar.texture());
            Gui.drawModalRectWithCustomSizedTexture(x, y, bar.bgU(), bar.bgV(), w, h, bar.texW(), bar.texH());
            int dw = w, dh = h, dx = x, dy = y, u = bar.fgU(), v = bar.fgV();
            switch (bar.direction()) {
                case UP:    dh = Math.round(h * f); dy = y + h - dh; v = bar.fgV() + h - dh; break;
                case DOWN:  dh = Math.round(h * f); break;
                case LEFT:  dw = Math.round(w * f); dx = x + w - dw; u = bar.fgU() + w - dw; break;
                case RIGHT: dw = Math.round(w * f); break;
            }
            if (dw > 0 && dh > 0) {
                Gui.drawModalRectWithCustomSizedTexture(dx, dy, u, v, dw, dh, bar.texW(), bar.texH());
            }
            GlStateManager.disableBlend();
            return;
        }

        if (bar.style() == BarElement.Style.FLAT || w < 3 || h < 3) {
            drawRect(x, y, x + w, y + h, theme.trackColor);
            int[] r = fillRect(bar, x, y, w, h, f);
            if (r[2] > 0 && r[3] > 0) drawRect(r[0], r[1], r[0] + r[2], r[1] + r[3], bar.color());
            GlStateManager.color(1F, 1F, 1F, 1F);
            return;
        }

        // bevelled track
        drawRect(x, y, x + w, y + h, darken(theme.trackColor, 0.5f));
        int ix = x + 1, iy = y + 1, iw = w - 2, ih = h - 2;
        gradient(ix, iy, ix + iw, iy + ih, darken(theme.trackColor, 0.15f), lighten(theme.trackColor, 0.08f), false);

        int[] r = fillRect(bar, ix, iy, iw, ih, f);
        int fx = r[0], fy = r[1], fw = r[2], fh = r[3];
        if (fw > 0 && fh > 0) {
            int c = bar.color() | 0xFF000000;
            boolean vertical = bar.vertical();
            // gradient across the bar (perpendicular to growth)
            gradient(fx, fy, fx + fw, fy + fh, lighten(c, 0.35f), darken(c, 0.30f), vertical);
            // gloss
            if (vertical) drawRect(fx, fy, fx + 1, fy + fh, 0x50FFFFFF);
            else drawRect(fx, fy, fx + fw, fy + 1, 0x60FFFFFF);
            // stripes while working
            if (bar.style() == BarElement.Style.STRIPED && f > 0f && f < 1f) stripes(fx, fy, fw, fh, vertical);
            // bright leading edge
            if (f > 0f && f < 1f) {
                switch (bar.direction()) {
                    case RIGHT: drawRect(fx + fw - 1, fy, fx + fw, fy + fh, 0x90FFFFFF); break;
                    case LEFT:  drawRect(fx, fy, fx + 1, fy + fh, 0x90FFFFFF); break;
                    case UP:    drawRect(fx, fy, fx + fw, fy + 1, 0x90FFFFFF); break;
                    case DOWN:  drawRect(fx, fy + fh - 1, fx + fw, fy + fh, 0x90FFFFFF); break;
                }
            }
        }
        GlStateManager.color(1F, 1F, 1F, 1F);
    }

    /** {x, y, w, h} of the filled part of a bar box. */
    private static int[] fillRect(BarElement bar, int x, int y, int w, int h, float f) {
        int fx = x, fy = y, fw = w, fh = h;
        switch (bar.direction()) {
            case RIGHT: fw = Math.round(w * f); break;
            case LEFT:  fw = Math.round(w * f); fx = x + w - fw; break;
            case DOWN:  fh = Math.round(h * f); break;
            case UP:    fh = Math.round(h * f); fy = y + h - fh; break;
        }
        return new int[]{fx, fy, fw, fh};
    }

    /** Moving diagonal stripes clipped to the box. */
    private void stripes(int x, int y, int w, int h, boolean vertical) {
        int period = 8;
        int offset = (int) ((Minecraft.getSystemTime() / 45) % period);
        scissor(x, y, w, h);
        GlStateManager.disableTexture2D();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);
        Tessellator t = Tessellator.getInstance();
        BufferBuilder bb = t.getBuffer();
        bb.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
        int len = vertical ? h : w, thick = vertical ? w : h;
        for (int s = -thick - period; s < len + period; s += period) {
            int a = s + (vertical ? -offset : offset);
            if (vertical) {
                // stripes travel upward
                quad(bb, x, y + a, x + w, y + a + w, x + w, y + a + w + period / 2, x, y + a + period / 2);
            } else {
                quad(bb, x + a, y + h, x + a + h, y, x + a + h + period / 2, y, x + a + period / 2, y + h);
            }
        }
        t.draw();
        GlStateManager.disableBlend();
        GlStateManager.enableTexture2D();
        GL11.glDisable(GL11.GL_SCISSOR_TEST);
    }

    private static void quad(BufferBuilder bb, double x1, double y1, double x2, double y2,
                             double x3, double y3, double x4, double y4) {
        // counter-clockwise for GUI space
        bb.pos(x1, y1, 0).color(255, 255, 255, 46).endVertex();
        bb.pos(x4, y4, 0).color(255, 255, 255, 46).endVertex();
        bb.pos(x3, y3, 0).color(255, 255, 255, 46).endVertex();
        bb.pos(x2, y2, 0).color(255, 255, 255, 46).endVertex();
    }

    private void scissor(int x, int y, int w, int h) {
        ScaledResolution sr = new ScaledResolution(mc);
        int s = sr.getScaleFactor();
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        GL11.glScissor(x * s, mc.displayHeight - (y + h) * s, Math.max(0, w * s), Math.max(0, h * s));
    }

    // =====================================================================
    // Tanks
    // =====================================================================

    private void drawTank(FluidTankElement el) {
        int x = guiLeft + el.x(), y = guiTop + el.y(), w = el.width(), h = el.height();
        FluidTank tank = el.tank();
        FluidStack fluid = tank == null ? null : tank.getFluid();

        if (el.textured()) {
            GlStateManager.color(1F, 1F, 1F, 1F);
            mc.getTextureManager().bindTexture(el.texture());
            Gui.drawModalRectWithCustomSizedTexture(x, y, el.bgU(), el.bgV(), w, h, el.texW(), el.texH());
            if (fluid != null && fluid.amount > 0) {
                int cap = Math.max(1, tank.getCapacity());
                int iw = el.fluidW(), ih = el.fluidH();
                int filled = Math.max(1, (int) Math.min(ih, (long) fluid.amount * ih / cap));
                drawFluid(x + el.fluidDX(), y + el.fluidDY() + ih - filled, iw, filled, fluid);
            }
            if (el.hasOverlay()) {
                GlStateManager.color(1F, 1F, 1F, 1F);
                GlStateManager.enableBlend();
                mc.getTextureManager().bindTexture(el.texture());
                Gui.drawModalRectWithCustomSizedTexture(x + el.overlayDX(), y + el.overlayDY(),
                        el.overlayU(), el.overlayV(), el.overlayW(), el.overlayH(), el.texW(), el.texH());
                GlStateManager.disableBlend();
            }
            return;
        }

        // procedural glass tank
        drawRect(x, y, x + w, y + h, 0xFF4A4A4A);
        gradient(x + 1, y + 1, x + w - 1, y + h - 1, 0xFF161618, 0xFF26262A, false);
        int iw = w - 2, ih = h - 2;
        if (fluid != null && fluid.amount > 0 && iw > 0 && ih > 0) {
            int cap = Math.max(1, tank.getCapacity());
            int filled = Math.max(1, (int) Math.min(ih, (long) fluid.amount * ih / cap));
            drawFluid(x + 1, y + 1 + ih - filled, iw, filled, fluid);
            drawRect(x + 1, y + 1 + ih - filled, x + 1 + iw, y + 2 + ih - filled, 0x50FFFFFF); // meniscus
        }
        // gauge marks on the right
        for (int q = 1; q < 4; q++) {
            int my = y + 1 + ih - ih * q / 4;
            int len = q == 2 ? Math.max(2, iw / 2) : Math.max(1, iw / 3);
            drawRect(x + w - 1 - len, my, x + w - 1, my + 1, 0x90FFFFFF);
        }
        // glass gloss
        drawRect(x + 2, y + 1, x + 3, y + h - 1, 0x38FFFFFF);
        drawRect(x + 3, y + 1, x + 4, y + h - 1, 0x18FFFFFF);
        GlStateManager.color(1F, 1F, 1F, 1F);
    }

    /** Tile the fluid's still sprite over box (x,y,w,h). */
    private void drawFluid(int x, int y, int w, int h, FluidStack fluid) {
        if (fluid.getFluid() == null) return;
        ResourceLocation still = fluid.getFluid().getStill(fluid);
        if (still == null) return;
        TextureAtlasSprite sprite = mc.getTextureMapBlocks().getAtlasSprite(still.toString());
        mc.getTextureManager().bindTexture(TextureMap.LOCATION_BLOCKS_TEXTURE);
        int color = fluid.getFluid().getColor(fluid);
        GlStateManager.enableBlend();
        GlStateManager.color(((color >> 16) & 0xFF) / 255F, ((color >> 8) & 0xFF) / 255F, (color & 0xFF) / 255F, 1F);
        Tessellator t = Tessellator.getInstance();
        BufferBuilder bb = t.getBuffer();
        bb.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX);
        for (int i = 0; i < w; i += 16) {
            for (int j = 0; j < h; j += 16) {
                int dw = Math.min(w - i, 16);
                int dh = Math.min(h - j, 16);
                int dx = x + i;
                int dy = y + h - j - dh;
                float minU = sprite.getMinU();
                float maxU = sprite.getInterpolatedU(dw);
                float minV = sprite.getInterpolatedV(16F - dh);
                float maxV = sprite.getMaxV();
                bb.pos(dx, dy + dh, zLevel).tex(minU, maxV).endVertex();
                bb.pos(dx + dw, dy + dh, zLevel).tex(maxU, maxV).endVertex();
                bb.pos(dx + dw, dy, zLevel).tex(maxU, minV).endVertex();
                bb.pos(dx, dy, zLevel).tex(minU, minV).endVertex();
            }
        }
        t.draw();
        GlStateManager.disableBlend();
        GlStateManager.color(1F, 1F, 1F, 1F);
    }

    // =====================================================================
    // Buttons
    // =====================================================================

    private void drawButton(ButtonElement btn, int mouseX, int mouseY) {
        int x = guiLeft + btn.x(), y = guiTop + btn.y(), w = btn.width(), h = btn.height();
        boolean enabled = btn.isEnabled();
        boolean hover = enabled && hit(btn, mouseX, mouseY);
        boolean down = btn == pressed && Minecraft.getSystemTime() - pressedAt < 140;

        if (btn.texture() != null) {
            GlStateManager.color(1F, 1F, 1F, 1F);
            mc.getTextureManager().bindTexture(btn.texture());
            int u = btn.on() ? w : 0; // 2-state atlas: off at u=0, on at u=w
            Gui.drawModalRectWithCustomSizedTexture(x, y, u, 0, w, h, btn.texW(), btn.texH());
            if (hover) drawRect(x, y, x + w, y + h, 0x30FFFFFF);
            if (!enabled) drawRect(x, y, x + w, y + h, 0x80000000);
            return;
        }

        String label = btn.label();
        ItemStack icon = btn.icon();
        boolean toggle = btn.look() == ButtonElement.Look.TOGGLE;
        if (label == null && icon.isEmpty() && !toggle) {
            // legacy captionless state button
            drawRect(x, y, x + w, y + h, btn.on() ? 0xFF2E8B2E : 0xFF8B2E2E);
            if (hover) drawRect(x, y, x + w, y + h, 0x30FFFFFF);
            return;
        }

        // body
        drawRect(x, y, x + w, y + h, 0xFF000000);
        int top, bottom;
        if (!enabled) { top = 0xFF9C9C9C; bottom = 0xFF8A8A8A; }
        else if (down) { top = 0xFF8E8E8E; bottom = 0xFFB8B8B8; }
        else if (hover) { top = 0xFFE6EEFF; bottom = 0xFFAEBCDC; }
        else { top = 0xFFDADADA; bottom = 0xFFA6A6A6; }
        boolean sel = btn.isHighlighted();
        if (sel) { top = 0xFF7FA8E0; bottom = 0xFFB9D2F2; }
        gradient(x + 1, y + 1, x + w - 1, y + h - 1, top, bottom, false);
        if (sel) {
            drawRect(x - 1, y - 1, x + w + 1, y, 0xFF3FA9F5);
            drawRect(x - 1, y + h, x + w + 1, y + h + 1, 0xFF3FA9F5);
            drawRect(x - 1, y, x, y + h, 0xFF3FA9F5);
            drawRect(x + w, y, x + w + 1, y + h, 0xFF3FA9F5);
        } else if (!down) {
            drawRect(x + 1, y + 1, x + w - 1, y + 2, 0x90FFFFFF);
            drawRect(x + 1, y + 2, x + 2, y + h - 1, 0x60FFFFFF);
            drawRect(x + 1, y + h - 2, x + w - 1, y + h - 1, 0x40000000);
        } else {
            drawRect(x + 1, y + 1, x + w - 1, y + 2, 0x50000000);
        }

        int shift = down ? 1 : 0;
        int cx = x + 4 + shift;
        if (toggle) {
            int ls = Math.min(6, h - 6);
            int ly = y + (h - ls) / 2 + shift;
            int col = btn.on() ? 0xFF35D04A : 0xFFD03535;
            drawRect(cx - 1, ly - 1, cx + ls + 1, ly + ls + 1, 0xFF202020);
            gradient(cx, ly, cx + ls, ly + ls, lighten(col, 0.3f), darken(col, 0.2f), false);
            if (btn.on()) drawRect(cx - 2, ly - 2, cx + ls + 2, ly + ls + 2, (col & 0xFFFFFF) | 0x30000000);
            cx += ls + 4;
        }
        if (!icon.isEmpty()) {
            int ix = (label == null || label.isEmpty()) && !toggle ? x + (w - 16) / 2 + shift : cx;
            int iy = y + (h - 16) / 2 + shift;
            RenderHelper.enableGUIStandardItemLighting();
            itemRender.renderItemAndEffectIntoGUI(icon, ix, iy);
            RenderHelper.disableStandardItemLighting();
            GlStateManager.disableLighting();
            cx = ix + 18;
        }
        if (label != null && !label.isEmpty()) {
            int textColor = enabled ? 0x202020 : 0x606060;
            int tw = fontRenderer.getStringWidth(label);
            int left = toggle || !icon.isEmpty() ? cx : x;
            int area = x + w - left;
            int tx = left + Math.max(0, (area - tw) / 2) + (toggle || !icon.isEmpty() ? 0 : shift);
            fontRenderer.drawString(label, tx, y + (h - 8) / 2 + shift, textColor);
        }
        GlStateManager.color(1F, 1F, 1F, 1F);
    }

    // =====================================================================
    // Sliders & key binds
    // =====================================================================

    private void drawSlider(SliderElement sl, int mouseX, int mouseY, GuiTheme theme) {
        int x = guiLeft + sl.x(), y = guiTop + sl.y(), w = sl.width(), h = sl.height();
        boolean enabled = sl.isEnabled();
        int value = sl == dragging ? dragValue : sl.value();
        float f = sl.max() == sl.min() ? 0f : (value - sl.min()) / (float) (sl.max() - sl.min());

        // sunken track with the filled part in the accent colour
        drawRect(x, y, x + w, y + h, 0xFF000000);
        gradient(x + 1, y + 1, x + w - 1, y + h - 1, darken(theme.trackColor, 0.2f), lighten(theme.trackColor, 0.1f), false);
        int fillW = Math.round((w - 2) * f);
        if (fillW > 0) {
            int c = (enabled ? theme.accent : 0xFF707070) | 0xFF000000;
            gradient(x + 1, y + 1, x + 1 + fillW, y + h - 1, lighten(c, 0.25f), darken(c, 0.35f), false);
            drawRect(x + 1, y + 1, x + 1 + fillW, y + 2, 0x50FFFFFF);
        }
        // knob
        int kw = 6;
        int kx = x + 1 + Math.round((w - 2 - kw) * f);
        boolean hover = enabled && (sl == dragging || hit(sl, mouseX, mouseY));
        drawRect(kx, y, kx + kw, y + h, 0xFF000000);
        gradient(kx + 1, y + 1, kx + kw - 1, y + h - 1, hover ? 0xFFF4F8FF : 0xFFDADADA, hover ? 0xFFB4C2E0 : 0xFF9A9A9A, false);
        // caption
        String label = sl.label(value);
        if (!label.isEmpty()) {
            int tw = fontRenderer.getStringWidth(label);
            fontRenderer.drawString(label, x + (w - tw) / 2, y + (h - 8) / 2 + 1, enabled ? 0xFFFFFF : 0xA0A0A0, true);
        }
        if (!enabled) drawRect(x, y, x + w, y + h, 0x60000000);
        GlStateManager.color(1F, 1F, 1F, 1F);
    }

    private boolean overBar(ScrollGridElement g, int mouseX, int mouseY) {
        int[] b = g.barBounds();
        int x = guiLeft + b[0], y = guiTop + b[1];
        return mouseX >= x && mouseX < x + b[2] && mouseY >= y && mouseY < y + b[3];
    }

    /** Sunken track + raised thumb; row counter under the thumb while there is something to scroll. */
    private void drawScrollBar(ScrollGridElement g, int mouseX, int mouseY, GuiTheme theme) {
        int[] b = g.barBounds();
        int x = guiLeft + b[0], y = guiTop + b[1], w = b[2], h = b[3];
        drawRect(x, y, x + w, y + h, mul(0xFF8B8B8B, theme.slotTint));
        drawRect(x, y, x + w - 1, y + 1, mul(0xFF373737, theme.slotTint));
        drawRect(x, y, x + 1, y + h - 1, mul(0xFF373737, theme.slotTint));
        drawRect(x + 1, y + h - 1, x + w, y + h, 0xFFFFFFFF);
        drawRect(x + w - 1, y + 1, x + w, y + h, 0xFFFFFFFF);
        int[] t = g.thumb();
        int ty = guiTop + t[0], th = t[1];
        boolean on = g.scrollable();
        boolean hover = on && (g == scrollDrag || (mouseX >= x && mouseX < x + w && mouseY >= ty && mouseY < ty + th));
        int top = !on ? 0xFF9C9C9C : hover ? 0xFFE6EEFF : 0xFFDADADA;
        int bottom = !on ? 0xFF8A8A8A : hover ? 0xFFAEBCDC : 0xFFA6A6A6;
        drawRect(x + 1, ty, x + w - 1, ty + th, 0xFF000000);
        gradient(x + 2, ty + 1, x + w - 2, ty + th - 1, top, bottom, true);
        drawRect(x + 2, ty + 1, x + w - 2, ty + 2, 0x90FFFFFF);
        // grip lines
        int mid = ty + th / 2;
        for (int k = -2; k <= 2; k += 2) drawRect(x + 4, mid + k, x + w - 4, mid + k + 1, on ? 0x60000000 : 0x30000000);
        GlStateManager.color(1F, 1F, 1F, 1F);
    }

    private void drawKeyBind(KeyBindElement kb, int mouseX, int mouseY) {
        int x = guiLeft + kb.x(), y = guiTop + kb.y(), w = kb.width(), h = kb.height();
        boolean waiting = kb == capturing;
        boolean hover = hit(kb, mouseX, mouseY);
        drawRect(x, y, x + w, y + h, 0xFF000000);
        int top = waiting ? 0xFFFFF2B0 : hover ? 0xFFE6EEFF : 0xFFDADADA;
        int bottom = waiting ? 0xFFD8B840 : hover ? 0xFFAEBCDC : 0xFFA6A6A6;
        gradient(x + 1, y + 1, x + w - 1, y + h - 1, top, bottom, false);
        drawRect(x + 1, y + 1, x + w - 1, y + 2, 0x90FFFFFF);
        String label = waiting ? "> ? <" : GuiKeyBinds.keyName(kb.bindId());
        if (fontRenderer.getStringWidth(label) > w - 4) label = fontRenderer.trimStringToWidth(label, w - 6);
        int tw = fontRenderer.getStringWidth(label);
        fontRenderer.drawString(label, x + (w - tw) / 2, y + (h - 8) / 2, waiting ? 0x6A4A00 : 0x202020);
        GlStateManager.color(1F, 1F, 1F, 1F);
    }

    @Override
    protected void mouseClickMove(int mouseX, int mouseY, int clickedMouseButton, long timeSinceLastClick) {
        if (scrollDrag != null) {
            scrollDrag.setScroll(scrollDrag.scrollAt(mouseY - guiTop));
            return;
        }
        if (dragging != null) {
            dragValue = dragging.valueAt(mouseX - guiLeft - dragging.x());
            return;
        }
        super.mouseClickMove(mouseX, mouseY, clickedMouseButton, timeSinceLastClick);
    }

    @Override
    protected void mouseReleased(int mouseX, int mouseY, int state) {
        if (scrollDrag != null) {
            scrollDrag = null;
            return;
        }
        if (dragging != null) {
            SliderElement sl = dragging;
            dragging = null;
            if (dragValue != sl.value()) sendField(sl.index(), dragValue);
            return;
        }
        super.mouseReleased(mouseX, mouseY, state);
    }

    @Override
    public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        int wheel = org.lwjgl.input.Mouse.getEventDWheel();
        if (wheel == 0 || dragging != null) return;
        int mx = org.lwjgl.input.Mouse.getEventX() * width / mc.displayWidth;
        int my = height - org.lwjgl.input.Mouse.getEventY() * height / mc.displayHeight - 1;
        for (GuiElement e : layout.elements()) {
            if (!(e instanceof ScrollGridElement)) continue;
            ScrollGridElement g = (ScrollGridElement) e;
            if (!g.scrollable() || !(g.overGrid(mx - guiLeft, my - guiTop) || overBar(g, mx, my))) continue;
            int step = isShiftKeyDown() ? g.visibleRows() : 1;
            g.setScroll(g.scroll() + (wheel > 0 ? -step : step));
            return;
        }
        for (GuiElement e : layout.elements()) {
            if (!(e instanceof SliderElement) || !hit(e, mx, my)) continue;
            SliderElement sl = (SliderElement) e;
            if (!sl.isEnabled()) return;
            int step = isShiftKeyDown() ? 1 : Math.max(1, (sl.max() - sl.min()) / 20);
            int v = sl.clamp((long) sl.value() + (wheel > 0 ? step : -step));
            if (v != sl.value()) sendField(sl.index(), v);
            return;
        }
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) throws IOException {
        if (capturing != null) {
            capturing = null; // a click anywhere cancels the key capture
            return;
        }
        for (GuiElement e : layout.elements()) {
            if (e instanceof ScrollGridElement && mouseButton == 0 && overBar((ScrollGridElement) e, mouseX, mouseY)) {
                ScrollGridElement g = (ScrollGridElement) e;
                if (g.scrollable()) {
                    scrollDrag = g;
                    g.setScroll(g.scrollAt(mouseY - guiTop));
                }
                return;
            }
            if (!hit(e, mouseX, mouseY)) continue;
            if (e instanceof SliderElement && mouseButton == 0 && ((SliderElement) e).isEnabled()) {
                dragging = (SliderElement) e;
                dragValue = dragging.valueAt(mouseX - guiLeft - dragging.x());
                return;
            }
            if (e instanceof KeyBindElement) {
                if (mouseButton == 1) GuiKeyBinds.set(((KeyBindElement) e).bindId(), org.lwjgl.input.Keyboard.KEY_NONE);
                else if (mouseButton == 0) capturing = (KeyBindElement) e;
                mc.getSoundHandler().playSound(PositionedSoundRecord.getMasterRecord(SoundEvents.UI_BUTTON_CLICK, 1F));
                return;
            }
        }
        super.mouseClicked(mouseX, mouseY, mouseButton);
        // numeric boxes: focus the one under the cursor, commit the others
        boolean hitField = false;
        for (Map.Entry<IntFieldElement, GuiTextField> en : fields.entrySet()) {
            GuiTextField f = en.getValue();
            boolean wasFocused = f.isFocused();
            f.mouseClicked(mouseX, mouseY, mouseButton);
            if (f.isFocused()) hitField = true;
            else if (wasFocused) commit(en.getKey(), f);
        }
        if (hitField) return;
        for (GuiElement e : layout.elements()) {
            if (!hit(e, mouseX, mouseY)) continue;
            if (e instanceof ButtonElement) {
                ButtonElement btn = (ButtonElement) e;
                if (!btn.isEnabled()) continue;
                int id = mouseButton == 0 ? btn.id() : mouseButton == 1 ? btn.altId() : -1;
                if (id < 0) continue;
                mc.playerController.sendEnchantPacket(inventorySlots.windowId, id);
                mc.getSoundHandler().playSound(PositionedSoundRecord.getMasterRecord(SoundEvents.UI_BUTTON_CLICK, 1F));
                pressed = btn;
                pressedAt = Minecraft.getSystemTime();
            } else if (e instanceof RecipeAreaElement && mouseButton == 0 && GuiHooks.showRecipeCategories != null) {
                String[] uids = ((RecipeAreaElement) e).uids();
                if (uids.length > 0) GuiHooks.showRecipeCategories.accept(Arrays.asList(uids));
            }
        }
    }

    // =====================================================================
    // Tooltips
    // =====================================================================

    private void drawElementTooltips(int mouseX, int mouseY) {
        List<GuiElement> els = layout.elements();
        for (int i = els.size() - 1; i >= 0; i--) {
            GuiElement e = els.get(i);
            if (!hit(e, mouseX, mouseY)) continue;
            if (e instanceof TooltipElement) {
                List<String> lines = ((TooltipElement) e).lines();
                if (lines != null && !lines.isEmpty()) {
                    drawHoveringText(lines, mouseX, mouseY);
                    return;
                }
            } else if (e instanceof FluidTankElement) {
                drawHoveringText(tankTooltip((FluidTankElement) e), mouseX, mouseY);
                return;
            } else if (e instanceof ItemIconElement) {
                ItemStack st = ((ItemIconElement) e).stack();
                if (!st.isEmpty()) {
                    renderToolTip(st, mouseX, mouseY);
                    return;
                }
            } else if (e instanceof KeyBindElement) {
                drawHoveringText(Arrays.asList(
                        I18n.format("archaiclib.gui.keybind.title", TextFormatting.YELLOW + GuiKeyBinds.keyName(((KeyBindElement) e).bindId())),
                        TextFormatting.GRAY + I18n.format("archaiclib.gui.keybind.hint")), mouseX, mouseY);
                return;
            } else if (e instanceof RecipeAreaElement && GuiHooks.hasRecipeViewer()) {
                drawHoveringText(I18n.format("jei.tooltip.show.recipes"), mouseX, mouseY);
                return;
            }
        }
    }

    private static List<String> tankTooltip(FluidTankElement el) {
        List<String> lines = new ArrayList<>();
        FluidTank tank = el.tank();
        FluidStack f = tank == null ? null : tank.getFluid();
        int cap = tank == null ? 0 : tank.getCapacity();
        if (el.label() != null && !el.label().isEmpty()) lines.add(TextFormatting.GRAY + el.label());
        if (f == null || f.amount <= 0) {
            lines.add(TextFormatting.DARK_GRAY + I18n.format("archaiclib.gui.empty"));
            lines.add(TextFormatting.GRAY + "0 / " + GuiFormat.group(cap) + " mB");
        } else {
            lines.add(TextFormatting.AQUA + f.getLocalizedName());
            lines.add(TextFormatting.GRAY + GuiFormat.group(f.amount) + " / " + GuiFormat.group(cap) + " mB");
            lines.add(TextFormatting.DARK_GRAY + GuiFormat.percent(cap <= 0 ? 0 : (double) f.amount / cap));
        }
        return lines;
    }

    // =====================================================================
    // Drawing helpers
    // =====================================================================

    private boolean hit(GuiElement e, int mouseX, int mouseY) {
        int x = guiLeft + e.x(), y = guiTop + e.y();
        return mouseX >= x && mouseX < x + e.width() && mouseY >= y && mouseY < y + e.height();
    }

    /** Filled rect with a 2-colour gradient: top->bottom, or left->right when {@code horizontal}. */
    private void gradient(int x1, int y1, int x2, int y2, int c1, int c2, boolean horizontal) {
        if (x2 <= x1 || y2 <= y1) return;
        GlStateManager.disableTexture2D();
        GlStateManager.enableBlend();
        GlStateManager.disableAlpha();
        GlStateManager.tryBlendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);
        GlStateManager.shadeModel(GL11.GL_SMOOTH);
        Tessellator t = Tessellator.getInstance();
        BufferBuilder bb = t.getBuffer();
        bb.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
        int tl = c1, tr = horizontal ? c2 : c1, bl = horizontal ? c1 : c2, br = c2;
        vtx(bb, x2, y1, tr);
        vtx(bb, x1, y1, tl);
        vtx(bb, x1, y2, bl);
        vtx(bb, x2, y2, br);
        t.draw();
        GlStateManager.shadeModel(GL11.GL_FLAT);
        GlStateManager.disableBlend();
        GlStateManager.enableAlpha();
        GlStateManager.enableTexture2D();
    }

    private void vtx(BufferBuilder bb, int x, int y, int argb) {
        bb.pos(x, y, zLevel).color((argb >> 16) & 0xFF, (argb >> 8) & 0xFF, argb & 0xFF, (argb >>> 24) & 0xFF).endVertex();
    }

    private static void tint(int rgb) {
        GlStateManager.color(((rgb >> 16) & 0xFF) / 255F, ((rgb >> 8) & 0xFF) / 255F, (rgb & 0xFF) / 255F, 1F);
    }

    /** Multiply an ARGB colour by an RGB tint (alpha kept). */
    private static int mul(int argb, int tint) {
        int r = ((argb >> 16) & 0xFF) * ((tint >> 16) & 0xFF) / 255;
        int g = ((argb >> 8) & 0xFF) * ((tint >> 8) & 0xFF) / 255;
        int b = (argb & 0xFF) * (tint & 0xFF) / 255;
        return (argb & 0xFF000000) | (r << 16) | (g << 8) | b;
    }

    private static int lighten(int argb, float k) {
        int r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, b = argb & 0xFF;
        r += (int) ((255 - r) * k);
        g += (int) ((255 - g) * k);
        b += (int) ((255 - b) * k);
        return (argb & 0xFF000000) | (r << 16) | (g << 8) | b;
    }

    private static int darken(int argb, float k) {
        int r = (int) (((argb >> 16) & 0xFF) * (1 - k));
        int g = (int) (((argb >> 8) & 0xFF) * (1 - k));
        int b = (int) ((argb & 0xFF) * (1 - k));
        return (argb & 0xFF000000) | (r << 16) | (g << 8) | b;
    }

    /** Stretch a {@link #BG_W}x{@link #BG_H} panel with a {@link #BORDER}px border to (w,h). */
    private void ninePatch(int dx, int dy, int w, int h) {
        int b = BORDER;
        int siw = BG_W - 2 * b, sih = BG_H - 2 * b;
        int diw = w - 2 * b, dih = h - 2 * b;
        blit(dx, dy, 0, 0, b, b, b, b);
        blit(dx + w - b, dy, BG_W - b, 0, b, b, b, b);
        blit(dx, dy + h - b, 0, BG_H - b, b, b, b, b);
        blit(dx + w - b, dy + h - b, BG_W - b, BG_H - b, b, b, b, b);
        blit(dx + b, dy, b, 0, siw, b, diw, b);
        blit(dx + b, dy + h - b, b, BG_H - b, siw, b, diw, b);
        blit(dx, dy + b, 0, b, b, sih, b, dih);
        blit(dx + w - b, dy + b, BG_W - b, b, b, sih, b, dih);
        blit(dx + b, dy + b, b, b, siw, sih, diw, dih);
    }

    private void blit(int dx, int dy, int su, int sv, int sw, int sh, int dw, int dh) {
        Gui.drawScaledCustomSizeModalRect(dx, dy, su, sv, sw, sh, dw, dh, BG_W, BG_H);
    }
}
