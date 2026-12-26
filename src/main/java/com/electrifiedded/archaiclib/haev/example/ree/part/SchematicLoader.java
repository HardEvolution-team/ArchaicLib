package com.electrifiedded.archaiclib.haev.example.ree.part;

import com.electrifiedded.archaiclib.haev.api.ree.part.PartInstance;
import com.electrifiedded.archaiclib.haev.api.ree.part.ReePartManager;
import com.electrifiedded.archaiclib.haev.api.ree.schematic.SchematicLibrary;
import com.electrifiedded.archaiclib.haev.api.ree.schematic.SchematicPart;
import com.electrifiedded.archaiclib.haev.example.ree.net.ReeNetwork;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.WorldServer;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Mod glue for JSON schematics: the folder ({@code config/archaiclib/schematics}), startup load,
 * the live reload that re-seats already-placed modules under their new definitions, and syncing the
 * definitions to clients (server files are authoritative; clients just mirror them).
 */
public final class SchematicLoader {

    private static final Logger LOG = LogManager.getLogger("HaEvUtilAPI/Schematics");

    private static Path dir;
    private static List<String> lastErrors = List.of();

    private SchematicLoader() {}

    public static Path dir() { return dir; }

    public static List<String> lastErrors() { return lastErrors; }

    /** Startup: install the examples on first run and load everything (both sides). */
    public static void init(Path configDir) {
        dir = configDir.resolve("archaiclib").resolve("schematics");
        SchematicLibrary.installExamples(dir);
        SchematicLibrary.LoadResult r = SchematicLibrary.loadDirectory(dir);
        SchematicLibrary.apply(r.parts());
        report(r);
    }

    private static void report(SchematicLibrary.LoadResult r) {
        lastErrors = List.copyOf(r.errors());
        LOG.info("Loaded {} schematic(s) from {} file(s) in {}", r.parts().size(), r.files(), dir);
        for (String e : r.errors()) LOG.error("Schematic error: {}", e);
    }

    /**
     * Reload the folder on a running server. Placed modules survive: every world's parts are
     * snapshotted, definitions swapped, then every part re-seated under its new shape (a part whose
     * new shape collides with something is parked, not deleted). Everyone gets the new definitions.
     */
    public static SchematicLibrary.LoadResult reload(MinecraftServer server) {
        SchematicLibrary.LoadResult r = SchematicLibrary.loadDirectory(dir);
        List<NBTTagCompound> snaps = new ArrayList<>();
        for (WorldServer w : server.worlds) snaps.add(ReePartManager.INSTANCE.beginRedefine(w));
        SchematicLibrary.apply(r.parts());
        int parked = 0;
        for (int i = 0; i < server.worlds.length; i++) {
            parked += ReePartManager.INSTANCE.endRedefine(server.worlds[i], snaps.get(i));
        }
        if (parked > 0) LOG.warn("{} placed part(s) are parked (definition missing or new shape collides)", parked);
        report(r);
        for (EntityPlayerMP p : server.getPlayerList().getPlayers()) {
            sendDefinitions(p);
            PartSync.sendSnapshot(p);
        }
        lastParked = parked;
        return r;
    }

    private static int lastParked;

    public static int lastParked() { return lastParked; }

    /** Send the server's schematic sources to a player (before any part snapshot). */
    public static void sendDefinitions(EntityPlayerMP player) {
        ReeNetwork.CHANNEL.sendTo(new PartMessages.Definitions(SchematicLibrary.sources()), player);
    }

    /** Client side: adopt the server's schematics (skipped when identical — e.g. single player). */
    public static void acceptFromServer(java.util.Map<String, String> sources) {
        if (SchematicLibrary.matches(sources)) return;
        List<String> errors = new ArrayList<>();
        List<SchematicPart> parts = SchematicLibrary.parseSources(sources, errors);
        SchematicLibrary.apply(parts);
        for (String e : errors) LOG.error("Server schematic failed to parse on client: {}", e);
    }

    /** Names of loaded schematics (for the command). */
    public static List<String> ids() {
        List<String> out = new ArrayList<>();
        for (SchematicPart p : SchematicLibrary.current()) out.add(p.id().substring(SchematicPart.ID_PREFIX.length()));
        return out;
    }

    static int placedCount(MinecraftServer server, String defId) {
        int n = 0;
        for (WorldServer w : server.worlds) {
            for (PartInstance p : ReePartManager.INSTANCE.parts(w)) if (p.def().id().equals(defId)) n++;
        }
        return n;
    }
}
