package com.electrifiedded.archaiclib.haev.example.ree.part;

import com.electrifiedded.archaiclib.haev.api.ree.part.PartDefinition;
import com.electrifiedded.archaiclib.haev.api.ree.part.PartRegistry;
import com.electrifiedded.archaiclib.haev.api.ree.schematic.SchematicLibrary;
import com.electrifiedded.archaiclib.haev.api.ree.schematic.SchematicPart;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.TextFormatting;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.List;

/**
 * {@code /ree schematics reload | list | errors | give <id> [count]} — author JSON schematics
 * without restarting: edit the file, {@code reload}, and every placed module picks up the change.
 */
public final class SchematicCommand extends CommandBase {

    @Override public String getName() { return "ree"; }

    @Override public String getUsage(ICommandSender sender) {
        return "/ree schematics <reload|list|errors|give <id> [count]>";
    }

    @Override public int getRequiredPermissionLevel() { return 2; }

    @Override
    public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        if (args.length < 2 || !args[0].equals("schematics")) throw new WrongUsageException(getUsage(sender));
        switch (args[1]) {
            case "reload" -> {
                SchematicLibrary.LoadResult r = SchematicLoader.reload(server);
                msg(sender, TextFormatting.GREEN + "Loaded " + r.parts().size() + " schematic(s) from "
                        + r.files() + " file(s)" + (SchematicLoader.lastParked() > 0
                        ? TextFormatting.YELLOW + ", " + SchematicLoader.lastParked() + " placed module(s) parked" : ""));
                showErrors(sender);
            }
            case "list" -> {
                msg(sender, TextFormatting.AQUA + "Folder: " + SchematicLoader.dir());
                for (SchematicPart p : SchematicLibrary.current()) {
                    msg(sender, " " + TextFormatting.WHITE + p.id().substring(SchematicPart.ID_PREFIX.length())
                            + TextFormatting.GRAY + " — " + p.displayName() + " (" + p.components().size()
                            + " components, " + SchematicLoader.placedCount(server, p.id()) + " placed)");
                }
                if (!SchematicLoader.lastErrors().isEmpty()) {
                    msg(sender, TextFormatting.RED + "" + SchematicLoader.lastErrors().size() + " error(s): /ree schematics errors");
                }
            }
            case "errors" -> {
                if (SchematicLoader.lastErrors().isEmpty()) msg(sender, TextFormatting.GREEN + "No schematic errors.");
                showErrors(sender);
            }
            case "give" -> {
                if (args.length < 3) throw new WrongUsageException("/ree schematics give <id> [count]");
                PartDefinition def = PartRegistry.get(SchematicPart.ID_PREFIX + args[2]);
                if (!(def instanceof SchematicPart sp)) throw new CommandException("No schematic \"" + args[2] + "\"");
                EntityPlayerMP player = getCommandSenderAsPlayer(sender);
                ItemStack stack = ItemSchematicPart.stackFor(sp);
                stack.setCount(args.length > 3 ? parseInt(args[3], 1, 64) : 1);
                if (!player.inventory.addItemStackToInventory(stack)) player.dropItem(stack, false);
                msg(sender, TextFormatting.GREEN + "Given " + sp.displayName());
            }
            default -> throw new WrongUsageException(getUsage(sender));
        }
    }

    private static void showErrors(ICommandSender sender) {
        for (String e : SchematicLoader.lastErrors()) msg(sender, TextFormatting.RED + e);
    }

    private static void msg(ICommandSender s, String text) {
        s.sendMessage(new TextComponentString(text));
    }

    @Override
    public List<String> getTabCompletions(MinecraftServer server, ICommandSender sender, String[] args,
                                          @Nullable BlockPos pos) {
        if (args.length == 1) return getListOfStringsMatchingLastWord(args, "schematics");
        if (args.length == 2) return getListOfStringsMatchingLastWord(args, "reload", "list", "errors", "give");
        if (args.length == 3 && args[1].equals("give")) return getListOfStringsMatchingLastWord(args, SchematicLoader.ids());
        return Collections.emptyList();
    }
}
