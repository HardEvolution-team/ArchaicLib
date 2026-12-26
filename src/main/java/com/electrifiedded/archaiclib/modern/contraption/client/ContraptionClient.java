/*
 * Derived from Create (https://github.com/Creators-of-Create/Create), code licence MIT,
 * Copyright (c) The Create Team / The Creators of Create. Rewritten for 1.12.2. The full notice: META-INF/licenses/create-MIT.txt
 */
package com.electrifiedded.archaiclib.modern.contraption.client;

import com.electrifiedded.archaiclib.modern.contraption.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.*;
import net.minecraftforge.client.event.MouseEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.client.registry.RenderingRegistry;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import javax.annotation.Nullable;

/** Drawing contraptions and clicking on their blocks. */
public final class ContraptionClient {
    private ContraptionClient() {}
    private static boolean installed;

    /** preInit, client */
    public static synchronized void install() {
        if (installed) return;
        installed = true;
        RenderingRegistry.registerEntityRenderingHandler(EntityContraption.class, RenderContraption::new);
        RenderingRegistry.registerEntityRenderingHandler(EntityGlue.class, m -> new Render<EntityGlue>(m) {
            @Override public void doRender(EntityGlue e, double x, double y, double z, float a, float b) {}
            @Nullable @Override protected net.minecraft.util.ResourceLocation getEntityTexture(EntityGlue e) { return null; }
        });
        MinecraftForge.EVENT_BUS.register(ContraptionClient.class);
    }

    public static final class Target { public EntityContraption entity; public RayTraceResult hit; public double distance; }

    /** the block of a contraption the player looks at, if nothing is nearer */
    @Nullable
    public static Target target() {
        Minecraft mc = Minecraft.getMinecraft();
        EntityPlayerSP p = mc.player;
        if (p == null || mc.world == null || mc.playerController == null) return null;
        Vec3d from = p.getPositionEyes(1);
        double most = mc.playerController.getBlockReachDistance();
        if (mc.objectMouseOver != null && mc.objectMouseOver.typeOfHit != RayTraceResult.Type.MISS) most = Math.min(most, mc.objectMouseOver.hitVec.distanceTo(from));
        Vec3d to = from.add(p.getLook(1).scale(most));
        Target best = null;
        for (EntityContraption e : mc.world.getEntitiesWithinAABB(EntityContraption.class, new AxisAlignedBB(from, to).grow(1))) {
            if (e.contraption == null) continue;
            Vec3d a = e.toLocal(from, 1), b = e.toLocal(to, 1);
            RayTraceResult r = trace(e.contraption, a, b);
            if (r == null || best != null && r.hitVec.distanceTo(a) >= best.distance) continue;
            best = new Target();
            best.entity = e; best.hit = r; best.distance = r.hitVec.distanceTo(a);
        }
        return best;
    }

    @Nullable
    private static RayTraceResult trace(Contraption c, Vec3d a, Vec3d b) {
        RayTraceResult best = null;
        AxisAlignedBB way = new AxisAlignedBB(a, b);
        for (BlockPos p : BlockPos.getAllInBox(new BlockPos(way.minX, way.minY, way.minZ), new BlockPos(way.maxX, way.maxY, way.maxZ))) {
            MovedBlock m = c.blocks.get(p);
            RayTraceResult r = m == null ? null : m.state.collisionRayTrace(c.world(), m.pos, a, b);
            if (r != null && (best == null || r.hitVec.squareDistanceTo(a) < best.hitVec.squareDistanceTo(a))) best = r;
        }
        return best;
    }

    @SubscribeEvent
    public static void click(MouseEvent e) {
        Minecraft mc = Minecraft.getMinecraft();
        if (!e.isButtonstate() || e.getButton() - 100 != mc.gameSettings.keyBindUseItem.getKeyCode() || mc.currentScreen != null || mc.player == null || mc.player.isSpectator()) return;
        Target t = target();
        if (t == null) return;
        for (EnumHand h : EnumHand.values()) {
            if (!t.entity.use(mc.player, h, t.hit.getBlockPos(), t.hit.sideHit)) continue;
            ContraptionNet.use(t.entity, h, t.hit.getBlockPos(), t.hit.sideHit);
            mc.player.swingArm(h);
            e.setCanceled(true);
            return;
        }
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e) { if (e.phase == TickEvent.Phase.END) RenderContraption.sweep(); }
}
