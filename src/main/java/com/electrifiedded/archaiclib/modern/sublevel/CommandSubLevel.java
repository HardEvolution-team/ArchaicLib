package com.electrifiedded.archaiclib.modern.sublevel;

import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.world.WorldServer;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** /sublevel assemble x y z | list | push n x y z [ax ay az] | remove n|all */
public final class CommandSubLevel extends CommandBase {
    private static final int LIMIT = 16384;

    @Override
    public String getName() { return "sublevel"; }

    @Override
    public String getUsage(ICommandSender sender) { return "/sublevel assemble <x> <y> <z> | list | push <n> <x> <y> <z> [<ax> <ay> <az>] | remove <n|all>"; }

    @Override
    public int getRequiredPermissionLevel() { return 2; }

    @Override
    public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        SubLevels levels = SubLevels.get((WorldServer) sender.getEntityWorld());
        if (levels == null) throw new CommandException("The physics library is not available on this system");
        if (args.length == 4 && args[0].equals("assemble")) {
            BlockPos from = parseBlockPos(sender, args, 1, false);
            Set<BlockPos> blocks = SubLevels.gather(sender.getEntityWorld(), from, LIMIT);
            if (blocks == null) throw new CommandException("More than " + LIMIT + " connected blocks");
            SubLevel made = levels.assemble(blocks);
            if (made == null) throw new CommandException("Nothing to assemble there");
            say(sender, "Assembled " + made.blockCount() + " blocks, mass " + number(made.mass()));
        } else if (args.length >= 1 && args[0].equals("list")) {
            int n = 0;
            say(sender, "Sub-levels: " + levels.all().size());
            for (SubLevel s : levels.all())
                say(sender, "#" + n++ + " blocks=" + s.blockCount() + " mass=" + number(s.mass()) + " pos=" + vector(s.position())
                        + " vel=" + vector(s.velocity()) + " up=" + vector(s.rotate(new Vec3d(0, 1, 0)))
                        + " plot=" + vector(s.centreOfMass()) + " sleeping=" + s.isSleeping());
        } else if ((args.length == 5 || args.length == 8) && args[0].equals("push")) {
            SubLevel s = pick(levels, args[1]);
            levels.addVelocity(s, new Vec3d(parseDouble(args[2]), parseDouble(args[3]), parseDouble(args[4])),
                    args.length == 8 ? new Vec3d(parseDouble(args[5]), parseDouble(args[6]), parseDouble(args[7])) : Vec3d.ZERO);
            say(sender, "Pushed");
        } else if (args.length == 2 && args[0].equals("remove")) {
            List<SubLevel> gone = new ArrayList<>(levels.all());
            if (!args[1].equals("all")) { SubLevel one = pick(levels, args[1]); gone.clear(); gone.add(one); }
            gone.forEach(levels::remove);
            say(sender, "Removed " + gone.size());
        } else throw new CommandException(getUsage(sender));
    }

    private static SubLevel pick(SubLevels levels, String index) throws CommandException {
        List<SubLevel> all = new ArrayList<>(levels.all());
        int n = parseInt(index);
        if (n < 0 || n >= all.size()) throw new CommandException("No sub-level " + n);
        return all.get(n);
    }

    private static void say(ICommandSender sender, String text) { sender.sendMessage(new TextComponentString(text + "\n")); }
    private static String number(double v) { return String.format(Locale.ROOT, "%.3f", v); }
    private static String vector(Vec3d v) { return number(v.x) + "," + number(v.y) + "," + number(v.z); }
}
