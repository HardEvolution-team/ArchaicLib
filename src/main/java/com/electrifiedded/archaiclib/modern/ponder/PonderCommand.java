package com.electrifiedded.archaiclib.modern.ponder;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.command.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.*;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import javax.annotation.Nullable;
import java.util.*;

/** On the client: /ponder, /ponder &lt;block or item&gt; [scene] [tick], /ponder check */
final class PonderCommand extends CommandBase {
    @Override public String getName() { return "ponder"; }
    @Override public String getUsage(ICommandSender s) { return "/ponder [<id> [scene] [tick | part%] | check]"; }
    @Override public int getRequiredPermissionLevel() { return 0; }
    @Override public boolean checkPermission(MinecraftServer m, ICommandSender s) { return true; }

    @Override
    public void execute(MinecraftServer m, ICommandSender s, String[] a) throws CommandException {
        if (a.length == 0) { later(new PonderScreen.Index(null)); return; }
        if (a[0].equals("check")) {
            List<String> l = PonderIndex.check();
            for (String x : l) PonderWorld.LOG.info("== {}", x);
            s.sendMessage(new TextComponentString(l.get(0) + (l.size() > 1 ? ", " + (l.size() - 1) + " with trouble, see the log" : "")));
            return;
        }
        String id = a[0].indexOf(':') < 0 ? "create:" + a[0] : a[0];
        GuiPonder g = GuiPonder.of(new ResourceLocation(id), null);
        if (g == null) throw new CommandException(id + "?");
        later(g);
        if (a.length > 1) g.show(parseInt(a[1], 0), a.length > 2 ? a[2].endsWith("%") ? -parseInt(a[2].substring(0, a[2].length() - 1), 0, 100) : parseInt(a[2], 0) : 0);
    }
    @Override
    public List<String> getTabCompletions(MinecraftServer m, ICommandSender s, String[] a, @Nullable BlockPos p) {
        if (a.length != 1) return Collections.emptyList();
        List<String> l = new ArrayList<>(Collections.singletonList("check"));
        for (ResourceLocation r : PonderIndex.subjects()) l.add(r.toString());
        return getListOfStringsMatchingLastWord(a, l);
    }

    /** the chat closes after the command */
    private static void later(GuiScreen g) {
        MinecraftForge.EVENT_BUS.register(new Object() {
            @SubscribeEvent
            public void tick(TickEvent.ClientTickEvent e) { if (e.phase != TickEvent.Phase.END) return; MinecraftForge.EVENT_BUS.unregister(this); Minecraft.getMinecraft().displayGuiScreen(g); }
        });
    }
}
