package com.electrifiedded.archaiclib.haev.example.ree.part.client;

import com.electrifiedded.archaiclib.haev.api.ree.part.PartPicker;
import com.electrifiedded.archaiclib.haev.example.ree.net.ReeNetwork;
import com.electrifiedded.archaiclib.haev.example.ree.part.PartMessages;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;
import net.minecraftforge.client.event.DrawBlockHighlightEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.fml.common.eventhandler.EventPriority;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.network.FMLNetworkEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.lwjgl.opengl.GL11;

/**
 * Makes parts tangible. Parts are not blocks, so vanilla never targets them; this picks the part
 * body under the crosshair and, when it is nearer than any block:
 * <ul>
 *   <li>outlines the whole part (like a block's selection box);</li>
 *   <li>right-click → use (open its settings, or flip a switch);</li>
 *   <li>left-click → pick it up.</li>
 * </ul>
 * The click is cancelled locally and sent to the server as a {@link PartMessages.Action}.
 */
@SideOnly(Side.CLIENT)
public final class PartInputHandler {

    private long lastBreakMs;

    private static PartPicker.Hit<ClientPart> pickInFront() {
        Minecraft mc = Minecraft.getMinecraft();
        EntityPlayer player = mc.player;
        if (player == null || mc.world == null || ClientPartStore.all().isEmpty()) return null;
        double reach = mc.playerController == null ? 5.0 : mc.playerController.getBlockReachDistance();
        Vec3d eye = player.getPositionEyes(1.0F);
        PartPicker.Hit<ClientPart> hit = PartPicker.pick(ClientPartStore.all(), eye, player.getLookVec(), reach);
        if (hit == null) return null;
        RayTraceResult over = mc.objectMouseOver;
        if (over != null && over.typeOfHit != RayTraceResult.Type.MISS && over.hitVec != null
                && over.hitVec.squareDistanceTo(eye) + 1e-6 < hit.distanceSq()) {
            return null; // a block/entity is in front of the part
        }
        return hit;
    }

    private static void send(int id, byte action) {
        ReeNetwork.CHANNEL.sendToServer(new PartMessages.Action(id, action));
    }

    // ------------------------------------------------------------------
    // Clicks
    // ------------------------------------------------------------------

    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!event.getWorld().isRemote) return;
        PartPicker.Hit<ClientPart> hit = pickInFront();
        if (hit == null) return;
        event.setCanceled(true);
        event.setCancellationResult(EnumActionResult.SUCCESS);
        if (event.getHand() == EnumHand.MAIN_HAND) {
            send(hit.part().id(), PartMessages.Action.USE);
            event.getEntityPlayer().swingArm(EnumHand.MAIN_HAND);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (!event.getWorld().isRemote) return;
        PartPicker.Hit<ClientPart> hit = pickInFront();
        if (hit == null) return;
        event.setCanceled(true);
        event.setCancellationResult(EnumActionResult.SUCCESS);
        if (event.getHand() == EnumHand.MAIN_HAND) send(hit.part().id(), PartMessages.Action.USE);
    }

    @SubscribeEvent
    public void onRightClickEmpty(PlayerInteractEvent.RightClickEmpty event) {
        if (event.getHand() != EnumHand.MAIN_HAND) return;
        PartPicker.Hit<ClientPart> hit = pickInFront();
        if (hit != null) send(hit.part().id(), PartMessages.Action.USE);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onLeftClickBlock(PlayerInteractEvent.LeftClickBlock event) {
        if (!event.getWorld().isRemote) return;
        PartPicker.Hit<ClientPart> hit = pickInFront();
        if (hit == null) return;
        event.setCanceled(true);
        tryBreak(hit);
    }

    @SubscribeEvent
    public void onLeftClickEmpty(PlayerInteractEvent.LeftClickEmpty event) {
        PartPicker.Hit<ClientPart> hit = pickInFront();
        if (hit != null) tryBreak(hit);
    }

    private void tryBreak(PartPicker.Hit<ClientPart> hit) {
        long now = System.currentTimeMillis();
        if (now - lastBreakMs < 250) return;
        lastBreakMs = now;
        send(hit.part().id(), PartMessages.Action.BREAK);
    }

    @SubscribeEvent
    public void onDisconnect(FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
        Minecraft.getMinecraft().addScheduledTask(ClientPartStore::clear);
    }

    // ------------------------------------------------------------------
    // Selection outline
    // ------------------------------------------------------------------

    @SubscribeEvent
    public void onDrawHighlight(DrawBlockHighlightEvent event) {
        PartPicker.Hit<ClientPart> hit = pickInFront();
        if (hit == null) return;
        Minecraft mc = Minecraft.getMinecraft();
        EntityPlayer player = mc.player;
        float t = event.getPartialTicks();
        double px = player.lastTickPosX + (player.posX - player.lastTickPosX) * t;
        double py = player.lastTickPosY + (player.posY - player.lastTickPosY) * t;
        double pz = player.lastTickPosZ + (player.posZ - player.lastTickPosZ) * t;
        AxisAlignedBB box = PartPicker.bounds(hit.part());
        if (box == null) return;
        box = box.grow(0.003).offset(-px, -py, -pz);

        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
        GlStateManager.glLineWidth(2.0F);
        GlStateManager.disableTexture2D();
        GlStateManager.depthMask(false);
        Tessellator tess = Tessellator.getInstance();
        BufferBuilder buf = tess.getBuffer();
        buf.begin(GL11.GL_LINES, DefaultVertexFormats.POSITION_COLOR);
        edges(buf, box);
        tess.draw();
        GlStateManager.depthMask(true);
        GlStateManager.enableTexture2D();
        GlStateManager.disableBlend();
        event.setCanceled(true);
    }

    private static void edges(BufferBuilder b, AxisAlignedBB x) {
        double[][] c = {
                {x.minX, x.minY, x.minZ}, {x.maxX, x.minY, x.minZ}, {x.maxX, x.minY, x.maxZ}, {x.minX, x.minY, x.maxZ},
                {x.minX, x.maxY, x.minZ}, {x.maxX, x.maxY, x.minZ}, {x.maxX, x.maxY, x.maxZ}, {x.minX, x.maxY, x.maxZ}};
        int[][] e = {{0, 1}, {1, 2}, {2, 3}, {3, 0}, {4, 5}, {5, 6}, {6, 7}, {7, 4}, {0, 4}, {1, 5}, {2, 6}, {3, 7}};
        for (int[] k : e) {
            b.pos(c[k[0]][0], c[k[0]][1], c[k[0]][2]).color(0, 0, 0, 110).endVertex();
            b.pos(c[k[1]][0], c[k[1]][1], c[k[1]][2]).color(0, 0, 0, 110).endVertex();
        }
    }
}
