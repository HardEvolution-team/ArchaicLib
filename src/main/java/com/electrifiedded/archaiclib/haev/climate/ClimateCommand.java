package com.electrifiedded.archaiclib.haev.climate;

import com.electrifiedded.archaiclib.haev.api.climate.BodyModel;
import com.electrifiedded.archaiclib.haev.api.climate.ClimateConfig;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentString;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** {@code /climate get [player] | set <player> <coreC> | air | room <°C> | reload}. */
public final class ClimateCommand extends CommandBase {

    @Override public String getName() { return "climate"; }

    @Override public int getRequiredPermissionLevel() { return 2; }

    @Override
    public String getUsage(ICommandSender s) {
        return "/climate get [player] | set <player> <coreC> | air | room <C> | reload";
    }

    @Override
    public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        if (args.length == 0) throw new WrongUsageException(getUsage(sender));
        switch (args[0]) {
            case "reload" -> {
                ClimateSystem.refresh();
                msg(sender, "Climate config reloaded, active=" + ClimateSystem.isActive());
                return;
            }
            default -> {}
        }
        if (!ClimateSystem.isActive()) { msg(sender, "Climate system is disabled"); return; }
        switch (args[0]) {
            case "get" -> {
                EntityPlayerMP p = args.length > 1 ? getPlayer(server, sender, args[1]) : getCommandSenderAsPlayer(sender);
                BodyHandler.Entry e = BodyHandler.INSTANCE.entry(p);
                msg(sender, String.format(Locale.ROOT, "%s: core %.2f°C, skin %.2f°C, wet %.0f%%, stage %s, air %.1f°C, felt %.1f°C",
                        p.getName(), e.state.coreC, e.state.skinC, e.state.wetness * 100, e.stage, e.airC, e.feltC));
            }
            case "set" -> {
                if (args.length < 3) throw new WrongUsageException(getUsage(sender));
                EntityPlayerMP p = getPlayer(server, sender, args[1]);
                double c = parseDouble(args[2], 20, 45);
                BodyHandler.INSTANCE.setCore(p, c);
                msg(sender, p.getName() + " core = " + c + " (" + BodyModel.stageOf(c, ClimateConfig.body) + ")");
            }
            case "air" -> {
                BlockPos pos = sender.getPosition();
                ClimateService.Sample s = ClimateService.INSTANCE.sample(sender.getEntityWorld(), pos);
                msg(sender, String.format(Locale.ROOT, "air %.1f°C (outside %.1f, base %.1f, room %s)",
                        s.air(), s.outsideAir(), s.baseAir(), s.inRoom()));
            }
            case "room" -> {
                if (args.length < 2) throw new WrongUsageException(getUsage(sender));
                boolean ok = RoomTracker.INSTANCE.setRoomTemperature(sender.getEntityWorld(), sender.getPosition(),
                        parseDouble(args[1], -100, 300));
                msg(sender, ok ? "room temperature set" : "not inside a tracked room");
            }
            default -> throw new WrongUsageException(getUsage(sender));
        }
    }

    private static void msg(ICommandSender s, String t) { s.sendMessage(new TextComponentString(t)); }

    @Override
    public List<String> getTabCompletions(MinecraftServer server, ICommandSender sender, String[] args,
                                          @Nullable BlockPos pos) {
        if (args.length == 1) return getListOfStringsMatchingLastWord(args, "get", "set", "air", "room", "reload");
        if (args.length == 2 && (args[0].equals("get") || args[0].equals("set"))) {
            return getListOfStringsMatchingLastWord(args, server.getOnlinePlayerNames());
        }
        return Collections.emptyList();
    }
}
