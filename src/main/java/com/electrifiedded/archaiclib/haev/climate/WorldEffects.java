package com.electrifiedded.archaiclib.haev.climate;

import com.electrifiedded.archaiclib.haev.api.climate.ClimateConfig;
import net.minecraft.block.Block;
import net.minecraft.block.BlockLiquid;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.event.world.BlockEvent;
import net.minecraftforge.fml.common.eventhandler.Event;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import java.util.Random;

/**
 * Temperature acting on the world, sampled sparsely: a few random positions around each player per
 * tick melt ice/snow when warm and freeze still water when cold; crops grow faster in their optimum
 * band and stall outside it ({@link BlockEvent.CropGrowEvent.Pre}).
 */
public final class WorldEffects {

    public static final WorldEffects INSTANCE = new WorldEffects();
    private final Random rnd = new Random();

    private WorldEffects() {}

    @SubscribeEvent
    public void onCrop(BlockEvent.CropGrowEvent.Pre e) {
        if (!ClimateConfig.modules.worldEffects || !ClimateConfig.world.crops || e.getWorld().isRemote) return;
        World world = e.getWorld();
        double f = com.electrifiedded.archaiclib.haev.api.climate.ClimateModel.cropFactor(ClimateService.INSTANCE.airTemperature(world, e.getPos()), ClimateConfig.world);
        // f = 1 vanilla; f < 1 deny a share of attempts; f > 1 extra allowed growth (DEFAULT → vanilla roll).
        if (f < 1) {
            if (rnd.nextDouble() >= f) e.setResult(Event.Result.DENY);
        } else if (rnd.nextDouble() < f - 1) {
            e.setResult(Event.Result.ALLOW);
        }
    }

    @SubscribeEvent
    public void onWorldTick(TickEvent.WorldTickEvent e) {
        if (e.phase != TickEvent.Phase.END || e.world.isRemote) return;
        if (!ClimateConfig.modules.worldEffects) return;
        ClimateConfig.WorldFx c = ClimateConfig.world;
        if (!c.melting && !c.freezing) return;
        World w = e.world;
        int r = c.sampleRadius;
        for (EntityPlayer p : w.playerEntities) {
            for (int i = 0; i < c.samplesPerPlayer; i++) {
                int x = (int) p.posX + rnd.nextInt(2 * r + 1) - r;
                int z = (int) p.posZ + rnd.nextInt(2 * r + 1) - r;
                int y = Math.max(1, Math.min(254, (int) p.posY + rnd.nextInt(17) - 8));
                BlockPos pos = new BlockPos(x, y, z);
                if (!w.isBlockLoaded(pos)) continue;
                IBlockState st = w.getBlockState(pos);
                Block b = st.getBlock();
                Material m = st.getMaterial();
                if (m == Material.AIR) continue;
                if (c.melting && (b == Blocks.ICE || b == Blocks.SNOW_LAYER || b == Blocks.SNOW)) {
                    double t = ClimateService.INSTANCE.airTemperature(w, pos.up());
                    if (t > c.meltAbove && rnd.nextDouble() < Math.min(1, (t - c.meltAbove) / 10)) {
                        if (b == Blocks.ICE) w.setBlockState(pos, Blocks.WATER.getDefaultState());
                        else w.setBlockToAir(pos);
                    }
                } else if (c.freezing && b == Blocks.WATER && st.getValue(BlockLiquid.LEVEL) == 0) {
                    BlockPos up = pos.up();
                    if (!w.isAirBlock(up)) continue;
                    double t = ClimateService.INSTANCE.airTemperature(w, up);
                    if (t < c.freezeBelow && rnd.nextDouble() < Math.min(1, (c.freezeBelow - t) / 10)) {
                        w.setBlockState(pos, Blocks.ICE.getDefaultState());
                    }
                }
            }
        }
    }
}
