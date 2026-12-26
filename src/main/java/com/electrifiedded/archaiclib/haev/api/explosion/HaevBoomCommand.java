package com.electrifiedded.archaiclib.haev.api.explosion;

import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;

/** Operator-only test charge at the looked-at block (or the end of a 128-block ray). */
public final class HaevBoomCommand extends CommandBase {
    @Override public String getName() { return "haevboom"; }
    @Override public String getUsage(ICommandSender sender) { return "/haevboom <yieldTons>"; }
    @Override public int getRequiredPermissionLevel() { return 2; }
    @Override public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        if (args.length != 1) throw new WrongUsageException(getUsage(sender));
        double yield = parseDouble(args[0], 0.000001, Float.MAX_VALUE);
        EntityPlayerMP player = getCommandSenderAsPlayer(sender);
        Vec3d eye = player.getPositionEyes(1), end = eye.add(player.getLookVec().scale(128));
        RayTraceResult result = player.world.rayTraceBlocks(eye, end, false, true, false);
        Vec3d center = result == null ? end : result.hitVec;
        center = new Vec3d(center.x, Math.max(0, Math.min(255.999, center.y)), center.z);
        ExplosionApi.detonate(player.getServerWorld(), center, new ExplosionSpec(yield, true, false, true, player, 0));
        notifyCommandListener(sender, this, "Explosion queued: %s tons TNT", yield);
    }
}
