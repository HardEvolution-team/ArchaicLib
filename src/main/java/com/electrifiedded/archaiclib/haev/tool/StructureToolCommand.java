package com.electrifiedded.archaiclib.haev.tool;

import com.electrifiedded.archaiclib.haev.api.multiblock.Pattern;
import com.electrifiedded.archaiclib.haev.api.multiblock.io.CapturedStructure;
import com.electrifiedded.archaiclib.haev.api.multiblock.io.StructureJson;
import com.electrifiedded.archaiclib.haev.api.multiblock.io.StructureLoader;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.TextFormatting;

import javax.annotation.Nullable;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * {@code /structuretool select|mark|export|test} (requirement §2.1–2.3). Operates on the
 * Structure Wand the player is holding; runs server-side. All world reads (capture, test)
 * happen here on the main thread; results are written back into the wand NBT so the client
 * overlay reflects them without any custom packet.
 */
public class StructureToolCommand extends CommandBase {

    @Override public String getName() { return "structuretool"; }

    @Override public String getUsage(ICommandSender sender) {
        return "/structuretool <select|mark|export|test> ...";
    }

    @Override public int getRequiredPermissionLevel() { return 2; }

    @Override
    public List<String> getTabCompletions(MinecraftServer server, ICommandSender sender,
                                           String[] args, @Nullable BlockPos pos) {
        if (args.length == 1) {
            return getListOfStringsMatchingLastWord(args, "select", "mark", "export", "test");
        }
        if (args.length == 2 && args[0].equals("select")) {
            return getListOfStringsMatchingLastWord(args, "clear", "undo", "redo", "strictair");
        }
        if (args.length == 2 && args[0].equals("mark")) {
            return getListOfStringsMatchingLastWord(args,
                    "item_input", "item_output", "fluid_input", "fluid_output",
                    "energy_input", "energy_output", "maintenance");
        }
        return Collections.emptyList();
    }

    @Override
    public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        if (!(sender instanceof EntityPlayerMP)) throw new CommandException("players only");
        EntityPlayerMP player = (EntityPlayerMP) sender;
        ItemStack wand = heldWand(player);
        if (wand == null) throw new CommandException("hold the Structure Wand");
        if (args.length == 0) { reply(player, getUsage(sender)); return; }

        switch (args[0]) {
            case "select": select(player, wand, args); break;
            case "mark":   mark(player, wand, args); break;
            case "export": export(player, wand, args); break;
            case "test":   test(player, wand, args); break;
            default: reply(player, getUsage(sender));
        }
    }

    private void select(EntityPlayerMP player, ItemStack wand, String[] args) throws CommandException {
        String sub = args.length > 1 ? args[1] : "";
        switch (sub) {
            case "clear": WandData.clear(wand); WandData.clearTest(wand); reply(player, "selection cleared"); break;
            case "undo":  reply(player, WandData.undo(wand) ? "undo" : "nothing to undo"); break;
            case "redo":  reply(player, WandData.redo(wand) ? "redo" : "nothing to redo"); break;
            case "strictair":
                boolean v = args.length > 2 && Boolean.parseBoolean(args[2]);
                WandData.setStrictAir(wand, v);
                reply(player, "strict air = " + v);
                break;
            default: reply(player, "/structuretool select <clear|undo|redo|strictair true|false>");
        }
    }

    private void mark(EntityPlayerMP player, ItemStack wand, String[] args) throws CommandException {
        if (args.length < 2) throw new CommandException("usage: /structuretool mark <role>");
        BlockPos looking = lookedAtBlock(player);
        if (looking == null) throw new CommandException("look at a block to mark it as a port");
        WandData.addPort(wand, looking, args[1].toLowerCase());
        reply(player, "marked port '" + args[1] + "' at " + fmt(looking));
    }

    private void export(EntityPlayerMP player, ItemStack wand, String[] args) throws CommandException {
        if (args.length < 2) throw new CommandException("usage: /structuretool export <name> [java|json|both]");
        if (!WandData.hasBox(wand)) throw new CommandException("set both corners first (right-click two blocks)");
        BlockPos ctrl = WandData.getController(wand);
        if (ctrl == null) throw new CommandException("mark the controller first (sneak + right-click)");

        String name = args[1];
        StructureExport.Format fmt = args.length > 2
                ? StructureExport.Format.valueOf(args[2].toUpperCase()) : StructureExport.Format.BOTH;

        EnumFacing facing = player.getHorizontalFacing().getOpposite(); // controller "front" faces the player
        Set<String> ignored = new HashSet<>(Arrays.asList("facing")); // default; editable per config later
        CapturedStructure captured = StructureCapture.capture(player.world,
                WandData.getA(wand), WandData.getB(wand), ctrl, facing,
                WandData.isStrictAir(wand), ignored, WandData.getPorts(wand));

        for (String w : captured.warnings) {
            player.sendMessage(new TextComponentString(TextFormatting.YELLOW + "[warn] " + w));
        }
        try {
            List<String> files = StructureExport.export(name, fmt, captured);
            reply(player, TextFormatting.GREEN + "exported:");
            for (String f : files) reply(player, "  " + f);
        } catch (Exception e) {
            throw new CommandException("export failed: " + e.getMessage());
        }
    }

    private void test(EntityPlayerMP player, ItemStack wand, String[] args) throws CommandException {
        if (args.length < 2) throw new CommandException("usage: /structuretool test <name>");
        BlockPos ctrl = WandData.getController(wand);
        if (ctrl == null) throw new CommandException("mark the controller anchor first (sneak + right-click)");

        File file = new File(ToolConfig.get().jsonDir, args[1] + ".json");
        if (!file.exists()) throw new CommandException("no JSON structure named '" + args[1] + "'");

        CapturedStructure loaded;
        Pattern pattern;
        try {
            String json = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
            loaded = StructureJson.read(json);
            pattern = StructureLoader.toPattern(loaded, null);
        } catch (Exception e) {
            throw new CommandException("failed to load '" + args[1] + "': " + e.getMessage());
        }

        EnumFacing facing = player.getHorizontalFacing().getOpposite();
        List<StructureTester.Mismatch> bad = StructureTester.test(player.world, ctrl, facing, pattern);

        java.util.List<BlockPos> badPos = new java.util.ArrayList<>();
        for (StructureTester.Mismatch m : bad) badPos.add(m.pos);
        WandData.setTestMismatches(wand, badPos);

        if (bad.isEmpty()) {
            reply(player, TextFormatting.GREEN + "structure matches '" + args[1] + "' (OK)");
        } else {
            reply(player, TextFormatting.RED + "" + bad.size() + " cell(s) wrong (boxed red):");
            int shown = 0;
            for (StructureTester.Mismatch m : bad) {
                if (shown++ >= 8) { reply(player, "  ... and " + (bad.size() - 8) + " more"); break; }
                reply(player, "  " + fmt(m.pos) + " expected " + m.expected);
            }
        }
    }

    // --- helpers ---

    @Nullable
    private static ItemStack heldWand(EntityPlayerMP player) {
        ItemStack main = player.getHeldItemMainhand();
        if (main.getItem() instanceof ItemStructureWand) return main;
        ItemStack off = player.getHeldItemOffhand();
        if (off.getItem() instanceof ItemStructureWand) return off;
        return null;
    }

    @Nullable
    private static BlockPos lookedAtBlock(EntityPlayerMP player) {
        RayTraceResult r = player.rayTrace(64.0, 1.0F);
        return (r != null && r.typeOfHit == RayTraceResult.Type.BLOCK) ? r.getBlockPos() : null;
    }

    private static void reply(EntityPlayerMP player, String msg) {
        player.sendMessage(new TextComponentString(msg));
    }

    private static String fmt(BlockPos p) {
        return "(" + p.getX() + ", " + p.getY() + ", " + p.getZ() + ")";
    }
}
