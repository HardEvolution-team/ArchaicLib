/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.filter.client;

import com.electrifiedded.archaiclib.modern.filter.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.I18n;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.text.TextFormatting;
import org.lwjgl.input.Mouse;

import java.io.IOException;
import java.util.*;

/** Screen of an {@link ItemFilter}. The layout is the one of Create's filters.png. */
public class GuiFilter extends GuiContainer {
    public static String textures = "create:textures/gui/";
    private static final int CLOSE = 200, PLUS = 201, MINUS = 202;

    private final FilterMenu menu;
    private final int sheetHeight;
    private int pick;
    private List<ItemAttributes.Entry> offered = new ArrayList<>();

    public GuiFilter(FilterMenu m) {
        super(m);
        menu = m;
        sheetHeight = m.attributes ? 85 : 99;
        xSize = m.attributes ? 241 : 214;
        ySize = sheetHeight + 4 + 108;
    }

    @Override
    public void initGui() {
        super.initGui();
        buttonList.clear();
        if (menu.attributes) {
            button(FilterMenu.ANY, 38, 61, 10, "attribute_filter.allow_list_disjunctive");
            button(FilterMenu.ALL, 56, 61, 11, "attribute_filter.allow_list_conjunctive");
            button(FilterMenu.NONE, 74, 61, 12, "attribute_filter.deny_list");
            button(PLUS, 182, 26, 0, "attribute_filter.add_attribute");
            button(MINUS, 200, 26, 4 * 16 + 7, "attribute_filter.add_inverted_attribute");
        } else {
            button(FilterMenu.DENY, 18, 75, 8, "filter.deny_list");
            button(FilterMenu.ALLOW, 36, 75, 9, "filter.allow_list");
            button(FilterMenu.RESPECT, 60, 75, 13, "filter.respect_data");
            button(FilterMenu.IGNORE, 78, 75, 14, "filter.ignore_data");
        }
        button(FilterMenu.CLEAR, xSize - 62, sheetHeight - 24, 1, null);
        button(CLOSE, xSize - 33, sheetHeight - 24, 16, null);
        look();
    }
    private void button(int id, int x, int y, int icon, String key) { buttonList.add(new Icon(id, guiLeft + x, guiTop + y, icon, key)); }

    private void look() {
        List<ItemAttributes.Entry> l = menu.offered();
        boolean same = l.size() == offered.size();
        for (int i = 0; same && i < l.size(); i++) same = l.get(i).about(offered.get(i));
        offered = l;
        if (!same) pick = 0;
        pick = MathHelper.clamp(pick, 0, Math.max(0, l.size() - 1));
        for (GuiButton b : buttonList) switch (b.id) {
            case FilterMenu.DENY: b.enabled = !menu.deny; break;
            case FilterMenu.ALLOW: b.enabled = menu.deny; break;
            case FilterMenu.RESPECT: b.enabled = !menu.respect; break;
            case FilterMenu.IGNORE: b.enabled = menu.respect; break;
            case FilterMenu.ANY: case FilterMenu.ALL: case FilterMenu.NONE: b.enabled = menu.mode != b.id - FilterMenu.ANY; break;
            case PLUS: case MINUS: b.enabled = !l.isEmpty() && !menu.has(l.get(pick)); break;
            default:
        }
    }

    @Override public void updateScreen() { super.updateScreen(); look(); }

    @Override
    protected void actionPerformed(GuiButton b) {
        if (b.id == CLOSE) { mc.player.closeScreen(); return; }
        int id = b.id == PLUS || b.id == MINUS ? FilterMenu.ADD + pick * 2 + (b.id == MINUS ? 1 : 0) : b.id;
        if (menu.enchantItem(mc.player, id)) mc.playerController.sendEnchantPacket(menu.windowId, id);
        look();
    }

    private boolean onPick(int x, int y) { return menu.attributes && isPointInRegion(39, 26, 137, 18, x, y); }

    @Override
    public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        int d = Integer.signum(Mouse.getEventDWheel()), x = Mouse.getEventX() * width / mc.displayWidth, y = height - Mouse.getEventY() * height / mc.displayHeight - 1;
        if (d != 0 && onPick(x, y)) { pick -= d; look(); }
    }

    @Override
    protected void mouseClicked(int x, int y, int b) throws IOException {
        super.mouseClicked(x, y, b);
        if (onPick(x, y) && !offered.isEmpty()) { pick = Math.floorMod(pick + (b == 1 ? -1 : 1), offered.size()); look(); }
    }

    @Override
    protected void drawGuiContainerBackgroundLayer(float partial, int mx, int my) {
        GlStateManager.color(1, 1, 1, 1);
        GlStateManager.enableBlend();
        mc.getTextureManager().bindTexture(new ResourceLocation(textures + "player_inventory.png"));
        drawTexturedModalRect(guiLeft + menu.left - 8, guiTop + menu.top - 18, 0, 0, 176, 108);
        mc.getTextureManager().bindTexture(new ResourceLocation(textures + "filters.png"));
        drawTexturedModalRect(guiLeft, guiTop, 0, menu.attributes ? 99 : 0, xSize, sheetHeight);
    }

    @Override
    protected void drawGuiContainerForegroundLayer(int mx, int my) {
        String t = mc.player.getHeldItemMainhand().getDisplayName();
        fontRenderer.drawString(t, (xSize - 8 - fontRenderer.getStringWidth(t)) / 2, 4, menu.attributes ? 0x592424 : 0x303030);
        fontRenderer.drawString(mc.player.inventory.getDisplayName().getUnformattedText(), menu.left, menu.top - 12, 0x404040);
        if (!menu.attributes) return;
        String s = offered.isEmpty() ? TextFormatting.ITALIC + tr("attribute_filter.add_reference_item") : offered.get(pick).text();
        if (fontRenderer.getStringWidth(s) > 126) s = fontRenderer.trimStringToWidth(s, 120) + "...";
        fontRenderer.drawStringWithShadow(s, 43, 31, 0xF3EBDE);
        GlStateManager.disableDepth();
        String n = String.valueOf(menu.chosen.size());
        fontRenderer.drawStringWithShadow(n, 33 - fontRenderer.getStringWidth(n), 71, 0xFFFFFF);
        GlStateManager.enableDepth();
    }

    private static String tr(String k) { return I18n.format(ItemFilter.prefix + k); }

    @Override
    public void drawScreen(int mx, int my, float partial) {
        drawDefaultBackground();
        super.drawScreen(mx, my, partial);
        if (menu.attributes && isPointInRegion(16, 62, 16, 16, mx, my)) {
            List<String> l = new ArrayList<>();
            l.add(TextFormatting.YELLOW + tr("attribute_filter." + (menu.chosen.isEmpty() ? "no_selected_attributes" : "selected_attributes")));
            for (ItemAttributes.Entry e : menu.chosen) l.add(TextFormatting.GRAY + "- " + e.text());
            drawHoveringText(l, mx, my);
            return;
        }
        if (onPick(mx, my) && !offered.isEmpty()) {
            List<String> l = new ArrayList<>();
            l.add(TextFormatting.BLUE + menu.shown.getStackInSlot(0).getDisplayName() + "...");
            int from = Math.max(0, Math.min(pick - 5, offered.size() - 11));
            for (int i = from; i < Math.min(offered.size(), from + 11); i++) l.add((i == pick ? TextFormatting.WHITE + "-> " : TextFormatting.GRAY + "> ") + offered.get(i).text());
            drawHoveringText(l, mx, my);
            return;
        }
        for (GuiButton b : buttonList) {
            String k = ((Icon) b).key;
            if (k == null || !b.isMouseOver()) continue;
            List<String> l = new ArrayList<>();
            l.add(tr(k));
            if (b.id < CLOSE) for (String s : fontRenderer.listFormattedStringToWidth(tr(k + ".description"), 180)) l.add(TextFormatting.GRAY + s);
            drawHoveringText(l, mx, my);
            return;
        }
        renderHoveredToolTip(mx, my);
    }

    /** a button with a picture of the icon sheet (column + row * 16) */
    public static final class Icon extends GuiButton {
        final int icon;
        final String key;
        public Icon(int id, int x, int y, int icon, String key) { super(id, x, y, 18, 18, ""); this.icon = icon; this.key = key; }

        @Override
        public void drawButton(Minecraft mc, int mx, int my, float partial) {
            hovered = mx >= x && my >= y && mx < x + 18 && my < y + 18;
            GlStateManager.color(1, 1, 1, 1);
            mc.getTextureManager().bindTexture(new ResourceLocation(textures + "widgets.png"));
            drawTexturedModalRect(x, y, !enabled ? 90 : hovered ? Mouse.isButtonDown(0) ? 36 : 18 : 0, 0, 18, 18);
            mc.getTextureManager().bindTexture(new ResourceLocation(textures + "icons.png"));
            drawTexturedModalRect(x + 1, y + 1, icon % 16 * 16, icon / 16 * 16, 16, 16);
        }
    }
}
