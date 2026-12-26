package com.electrifiedded.archaiclib.haev.example.machine.gui;

import com.electrifiedded.archaiclib.haev.example.machine.TileTestAssembler;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.util.ResourceLocation;

/**
 * Screen for the Test Assembler controller. Draws (over the shared GT background):
 * a status line (formed / running / idle), a progress arrow, and a buffered-EU bar. Progress
 * and energy come from the container's synced window properties, so the arrow animates live.
 * Bars are drawn procedurally (filled rectangles) so no extra textures are required.
 */
public class GuiTestAssembler extends GuiContainer {

    private static final ResourceLocation BG = new ResourceLocation("archaiclib", "textures/gui/base/background.png");
    private final ContainerTestAssembler container;
    private final TileTestAssembler tile;
    private final String title;

    public GuiTestAssembler(InventoryPlayer playerInv, TileTestAssembler tile) {
        super(new ContainerTestAssembler(playerInv, tile));
        this.container = (ContainerTestAssembler) this.inventorySlots;
        this.tile = tile;
        this.xSize = 176;
        this.ySize = 166;
        this.title = net.minecraft.client.resources.I18n.format("tile.archaiclib.test_assembler.name");
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        this.drawDefaultBackground();
        super.drawScreen(mouseX, mouseY, partialTicks);
        this.renderHoveredToolTip(mouseX, mouseY);
    }

    @Override
    protected void drawGuiContainerBackgroundLayer(float partialTicks, int mouseX, int mouseY) {
        GlStateManager.color(1F, 1F, 1F, 1F);
        this.mc.getTextureManager().bindTexture(BG);
        int x = (this.width - this.xSize) / 2;
        int y = (this.height - this.ySize) / 2;
        drawTexturedModalRect(x, y, 0, 0, this.xSize, this.ySize);

        // Progress arrow (filled proportion of a 100px track) at y+40.
        int duration = tile.getDurationForDisplay();
        int progress = tile.getProgress();
        int pct = (duration > 0) ? Math.min(100, progress * 100 / duration) : 0;
        int trackX = x + 40, trackY = y + 40, trackW = 96, trackH = 10;
        drawRect(trackX, trackY, trackX + trackW, trackY + trackH, 0xFF303030);
        drawRect(trackX, trackY, trackX + trackW * pct / 100, trackY + trackH, 0xFF33CC33);

        // EU bar (fraction of a nominal 100k capacity) at y+56.
        int energy = container.getClientEnergy();
        int euW = Math.min(trackW, (int) ((long) energy * trackW / 100_000L));
        drawRect(trackX, y + 56, trackX + trackW, y + 56 + trackH, 0xFF303030);
        drawRect(trackX, y + 56, trackX + euW, y + 56 + trackH, 0xFFFFCC00);
    }

    @Override
    protected void drawGuiContainerForegroundLayer(int mouseX, int mouseY) {
        this.fontRenderer.drawString(title, 8, 6, 0x404040);

        boolean formed = container.getClientFormed();
        int duration = tile.getDurationForDisplay();
        int progress = tile.getProgress();
        int pct = (duration > 0) ? Math.min(100, progress * 100 / duration) : 0;
        String status = !formed ? "Not formed" : (duration > 0 ? "Running " + pct + "%" : "Idle");
        int color = !formed ? 0xC03030 : (duration > 0 ? 0x2E8B2E : 0x606060);
        this.fontRenderer.drawString(status, 40, 30, color);

        this.fontRenderer.drawString("EU: " + container.getClientEnergy(), 40, 58 + 2, 0x404040);
        this.fontRenderer.drawString(
                net.minecraft.client.resources.I18n.format("container.inventory"), 8, this.ySize - 94, 0x404040);
    }
}
