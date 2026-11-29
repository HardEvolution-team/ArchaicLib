package com.electrifiedded.archaiclib.debug;

import net.minecraft.block.state.IBlockState;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.world.WorldServer;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.common.DimensionManager;

import java.util.HashMap;
import java.util.Map;

/**
 * Test aid (only with {@code -Darchaiclib.testCommands=true}): {@code /archaicgen <dim> <chunkX> <chunkZ> <radius>}
 * loads the dimension without a player, generates + populates the square of chunks and reports time, the top
 * block counts and biomes, so a ported dimension generator can be checked over RCON.
 */
public class GenTestCommand extends CommandBase {

    @Override
    public String getName() { return "archaicgen"; }

    @Override
    public String getUsage(ICommandSender sender) { return "/archaicgen <dim> <chunkX> <chunkZ> <radius>"; }

    @Override
    public int getRequiredPermissionLevel() { return 2; }

    @Override
    public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        if (args.length < 4) throw new CommandException(getUsage(sender));
        int dim = parseInt(args[0]), cx = parseInt(args[1]), cz = parseInt(args[2]), r = parseInt(args[3], 0, 32);
        if (!DimensionManager.isDimensionRegistered(dim)) throw new CommandException("dimension " + dim + " not registered");
        WorldServer w = DimensionManager.getWorld(dim);
        if (w == null) {
            DimensionManager.initDimension(dim);
            w = DimensionManager.getWorld(dim);
        }
        if (w == null) throw new CommandException("could not load dimension " + dim);
        long t0 = System.nanoTime();
        // generate a ring wider so the inner square gets populated
        for (int x = cx - r - 1; x <= cx + r + 1; x++)
            for (int z = cz - r - 1; z <= cz + r + 1; z++) w.getChunkProvider().provideChunk(x, z);
        long ms = (System.nanoTime() - t0) / 1_000_000L;
        Map<String, Integer> tops = new HashMap<>(), biomes = new HashMap<>();
        int minY = 256, maxY = 0;
        for (int x = cx - r; x <= cx + r; x++)
            for (int z = cz - r; z <= cz + r; z++) {
                Chunk c = w.getChunk(x, z);
                for (int i = 0; i < 16; i += 4)
                    for (int k = 0; k < 16; k += 4) {
                        int h = c.getHeightValue(i, k);
                        minY = Math.min(minY, h);
                        maxY = Math.max(maxY, h);
                        IBlockState s = c.getBlockState(i, Math.max(0, h - 1), k);
                        ResourceLocation id = s.getBlock().getRegistryName();
                        tops.merge(String.valueOf(id), 1, Integer::sum);
                        biomes.merge(String.valueOf(w.getBiome(new BlockPos(x * 16 + i, 64, z * 16 + k)).getRegistryName()), 1, Integer::sum);
                    }
            }
        String msg = "archaicgen dim " + dim + " (" + w.provider.getClass().getSimpleName() + "): " + ((2 * r + 3) * (2 * r + 3))
            + " chunks in " + ms + " ms, height " + minY + ".." + maxY + ", top " + tops + ", biomes " + biomes;
        com.electrifiedded.archaiclib.ExampleMod.LOGGER.info(msg);
        sender.sendMessage(new TextComponentString(msg));
    }
}
