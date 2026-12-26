package com.electrifiedded.archaiclib.haev.example.ree.part;

import com.electrifiedded.archaiclib.haev.api.ree.part.PartInstance;
import com.electrifiedded.archaiclib.haev.api.ree.part.ReePartManager;
import com.electrifiedded.archaiclib.haev.example.ree.net.ReeNetwork;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.SoundEvents;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.SoundCategory;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;

import java.util.Collection;

/**
 * Server side of part visibility: pushes part changes to every player in the part's dimension, sends
 * a full snapshot when a player joins or changes dimension, and turns failures into smoke, sound and
 * (for lithium cells) fire. Installed as {@link ReePartManager}'s listener and registered on the
 * Forge bus at mod init.
 */
public final class PartSync implements ReePartManager.Listener {

    public void install() {
        ReePartManager.INSTANCE.setListener(this);
    }

    // ------------------------------------------------------------------
    // Sync
    // ------------------------------------------------------------------

    @Override
    public void upserted(World world, PartInstance part) {
        ReeNetwork.CHANNEL.sendToDimension(new PartMessages.Upsert(part.writeClientNbt()),
                world.provider.getDimension());
    }

    @Override
    public void removed(World world, int partId) {
        ReeNetwork.CHANNEL.sendToDimension(new PartMessages.Remove(partId), world.provider.getDimension());
    }

    @Override
    public void visuals(World world, Collection<PartInstance> parts) {
        int n = parts.size();
        int[] ids = new int[n];
        float[] temps = new float[n];
        int ch = com.electrifiedded.archaiclib.haev.api.ree.part.PartVisual.GLOW_CHANNELS;
        float[] glows = new float[n * ch];
        int i = 0;
        for (PartInstance p : parts) {
            ids[i] = p.id();
            temps[i] = (float) p.temperatureC();
            for (int c = 0; c < ch; c++) glows[i * ch + c] = (float) p.glow(c);
            i++;
        }
        ReeNetwork.CHANNEL.sendToDimension(new PartMessages.Visuals(ids, temps, glows),
                world.provider.getDimension());
    }

    public static void sendSnapshot(EntityPlayerMP player) {
        NBTTagList list = new NBTTagList();
        for (PartInstance p : ReePartManager.INSTANCE.parts(player.world)) list.appendTag(p.writeClientNbt());
        NBTTagCompound tag = new NBTTagCompound();
        tag.setTag("Parts", list);
        ReeNetwork.CHANNEL.sendTo(new PartMessages.Snapshot(tag), player);
    }

    @SubscribeEvent
    public void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.player instanceof EntityPlayerMP mp) {
            SchematicLoader.sendDefinitions(mp); // definitions first: the snapshot refers to them
            sendSnapshot(mp);
        }
    }

    @SubscribeEvent
    public void onChangeDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.player instanceof EntityPlayerMP mp) sendSnapshot(mp);
    }

    @SubscribeEvent
    public void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.player instanceof EntityPlayerMP mp) sendSnapshot(mp);
    }

    // ------------------------------------------------------------------
    // Effects
    // ------------------------------------------------------------------

    @Override
    public void failed(World world, PartInstance part) {
        if (!(world instanceof WorldServer ws)) return;
        double[] c = part.worldCentre();
        String id = part.def().id();
        switch (id) {
            case "capacitor" -> {
                com.electrifiedded.archaiclib.haev.example.ree.net.ReeFxNetwork.sendFx(ws, com.electrifiedded.archaiclib.haev.example.ree.net.ReeFxNetwork.FX_STEAM, c[0], c[1], c[2], 0.6f, 1.5f);
                com.electrifiedded.archaiclib.haev.example.ree.net.ReeFxNetwork.sendFx(ws, com.electrifiedded.archaiclib.haev.example.ree.net.ReeFxNetwork.FX_FLASH, c[0], c[1], c[2], 0.6f, 0.15f);
                ws.playSound(null, c[0], c[1], c[2], SoundEvents.ENTITY_GENERIC_EXPLODE,
                        SoundCategory.BLOCKS, 0.35f, 1.9f);
            }
            case "battery" -> {
                boolean lithium = (int) part.param(0) == 2;
                com.electrifiedded.archaiclib.haev.example.ree.net.ReeFxNetwork.sendFx(ws, com.electrifiedded.archaiclib.haev.example.ree.net.ReeFxNetwork.FX_SOOT, c[0], c[1], c[2], 1.0f, 6f);
                if (lithium) {
                    com.electrifiedded.archaiclib.haev.example.ree.net.ReeFxNetwork.sendFx(ws, com.electrifiedded.archaiclib.haev.example.ree.net.ReeFxNetwork.FX_FLAME, c[0], c[1], c[2], 1.0f, 4f);
                    ws.playSound(null, c[0], c[1], c[2], SoundEvents.ENTITY_BLAZE_SHOOT,
                            SoundCategory.BLOCKS, 0.8f, 0.7f);
                } else {
                    ws.playSound(null, c[0], c[1], c[2], SoundEvents.BLOCK_FIRE_EXTINGUISH,
                            SoundCategory.BLOCKS, 0.5f, 1.2f);
                }
            }
            case "fuse" -> {
                com.electrifiedded.archaiclib.haev.example.ree.net.ReeFxNetwork.sendFx(ws, com.electrifiedded.archaiclib.haev.example.ree.net.ReeFxNetwork.FX_SMOKE, c[0], c[1], c[2], 0.3f, 2.5f);
                com.electrifiedded.archaiclib.haev.example.ree.net.ReeFxNetwork.sendFx(ws, com.electrifiedded.archaiclib.haev.example.ree.net.ReeFxNetwork.FX_FLASH, c[0], c[1], c[2], 0.4f, 0.12f);
                ws.playSound(null, c[0], c[1], c[2], SoundEvents.BLOCK_GLASS_BREAK,
                        SoundCategory.BLOCKS, 0.25f, 2.0f);
            }
            default -> {
                com.electrifiedded.archaiclib.haev.example.ree.net.ReeFxNetwork.sendFx(ws, com.electrifiedded.archaiclib.haev.example.ree.net.ReeFxNetwork.FX_SMOKE, c[0], c[1], c[2], 0.6f, 4f);
                ws.playSound(null, c[0], c[1], c[2], SoundEvents.BLOCK_FIRE_EXTINGUISH,
                        SoundCategory.BLOCKS, 0.4f, 1.6f);
            }
        }
    }

    @Override
    public void smoking(World world, PartInstance part) {
        if (!(world instanceof WorldServer ws)) return;
        if (world.rand.nextInt(3) != 0) return;
        double[] c = part.worldCentre();
        com.electrifiedded.archaiclib.haev.example.ree.net.ReeFxNetwork.sendFx(ws, com.electrifiedded.archaiclib.haev.example.ree.net.ReeFxNetwork.FX_SMOKE, c[0], c[1] + 0.05, c[2], 0.2f, 1.5f);
    }
}
