package com.electrifiedded.archaiclib.modern.babaika;

import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.world.WorldServer;

/** Test command: /cave_dweller timer | spawn [player] | noise [player] | list | mode <stalk|show|stare|creep|hunt|search|slip|leave>|roll <chase|stare|flee|stroll> */
public class BabaikaCommand extends CommandBase {
    private final BabaikaSpec spec;

    BabaikaCommand(BabaikaSpec spec) { this.spec = spec; }

    @Override public String getName() { return spec.modid; }
    @Override public String getUsage(ICommandSender s) { return "/" + spec.modid + " timer|spawn [player]|noise [player]|list|mode <stalk|show|stare|creep|hunt|search|slip|leave>|roll <chase|stare|flee|stroll>"; }
    @Override public int getRequiredPermissionLevel() { return 2; }

    @Override
    public void execute(MinecraftServer server, ICommandSender s, String[] a) throws CommandException {
        if (a.length == 0) throw new WrongUsageException(getUsage(s));
        WorldServer w = (WorldServer) s.getEntityWorld();
        switch (a[0]) {
            case "timer":
                s.sendMessage(new TextComponentString("dim " + w.provider.getDimension() + ": " + spec.spawner.timer(w.provider.getDimension())));
                break;
            case "spawn": {
                EntityPlayerMP p = a.length > 1 ? getPlayer(server, s, a[1]) : getCommandSenderAsPlayer(s);
                EntityBabaika e = spec.spawner.trySpawn(p, (WorldServer) p.world, new BlockPos(p), 40, 35, 6);
                if (e != null) { e.setInvisible(true); e.hasSpawned = true; }
                s.sendMessage(new TextComponentString(e == null ? "no valid spawn position" : "spawned at " + new BlockPos(e)));
                break;
            }
            case "noise": {
                EntityPlayerMP p = a.length > 1 ? getPlayer(server, s, a[1]) : getCommandSenderAsPlayer(s);
                spec.spawner.caveSound(p);
                break;
            }
            case "list":
                for (Entity en : w.loadedEntityList)
                    if (en instanceof EntityBabaika && ((EntityBabaika) en).spec == spec) {
                        EntityBabaika c = (EntityBabaika) en;
                        s.sendMessage(new TextComponentString(String.format("#%d %s mode=%s roll=%s inv=%s aggr=%s flee=%s spotted=%s crawl=%s crouch=%s h=%.1f target=%s",
                                c.getEntityId(), new BlockPos(c), c.brain == null ? "-" : c.brain.mode(), c.currentRoll, c.isInvisible(), c.isAggressive(), c.isFleeingSynced(), c.isSpotted(),
                                c.isCrawling(), c.isCrouchingCD(), c.height, c.getAttackTarget() == null ? "-" : c.getAttackTarget().getName())));
                    }
                break;
            case "roll":
                if (a.length < 2) throw new WrongUsageException(getUsage(s));
                Roll r = Roll.valueOf(a[1].toUpperCase(java.util.Locale.ROOT));
                for (Entity en : w.loadedEntityList) if (en instanceof EntityBabaika && ((EntityBabaika) en).spec == spec) ((EntityBabaika) en).currentRoll = r;
                break;
            case "mode":
                if (a.length < 2) throw new WrongUsageException(getUsage(s));
                BabaikaBrain.Mode m = BabaikaBrain.Mode.valueOf(a[1].toUpperCase(java.util.Locale.ROOT));
                for (Entity en : w.loadedEntityList)
                    if (en instanceof EntityBabaika && ((EntityBabaika) en).spec == spec && ((EntityBabaika) en).brain != null && ((EntityBabaika) en).brain.victim() != null)
                        ((EntityBabaika) en).brain.set(m);
                break;
            default:
                throw new WrongUsageException(getUsage(s));
        }
    }
}
