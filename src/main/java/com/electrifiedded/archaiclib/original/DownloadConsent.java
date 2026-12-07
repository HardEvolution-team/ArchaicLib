package com.electrifiedded.archaiclib.original;

import com.electrifiedded.archaiclib.ExampleMod;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import javax.swing.*;
import java.awt.*;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Asks the player before ArchaicLib downloads anything: a window lists every missing file with each of its
 * links as a checkbox, then "Yes" / "No". Unticked links are skipped (and remembered in
 * {@code config/archaiclib/originals_consent.json}); "No" downloads nothing this start.
 * "Remember" stores the answer so the window is not shown again.
 */
final class DownloadConsent {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    /** Persisted answer. */
    static final class State {
        /** null = ask, true = always download, false = never download */
        Boolean remembered;
        Set<String> disabledLinks = new LinkedHashSet<>();
    }

    private DownloadConsent() {}

    static State load(File f) {
        if (f.isFile()) {
            try (Reader r = new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8)) {
                State s = GSON.fromJson(r, State.class);
                if (s != null) {
                    if (s.disabledLinks == null) s.disabledLinks = new LinkedHashSet<>();
                    return s;
                }
            } catch (Exception ex) {
                ExampleMod.LOGGER.warn("Cannot read {}: {}", f, ex.toString());
            }
        }
        return new State();
    }

    static void save(File f, State s) {
        try (Writer w = Files.newBufferedWriter(f.toPath(), StandardCharsets.UTF_8)) {
            GSON.toJson(s, w);
        } catch (Exception ex) {
            ExampleMod.LOGGER.warn("Cannot write {}: {}", f, ex.toString());
        }
    }

    static boolean canShowWindow() {
        try {
            return !GraphicsEnvironment.isHeadless()
                    && net.minecraftforge.fml.common.FMLCommonHandler.instance().getSide().isClient();
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean russian(File gameDir) {
        try {
            for (String line : Files.readAllLines(new File(gameDir, "options.txt").toPath(), StandardCharsets.UTF_8)) {
                if (line.startsWith("lang:")) return line.substring(5).trim().toLowerCase(Locale.ROOT).startsWith("ru");
            }
        } catch (Exception ignored) {
        }
        return Locale.getDefault().getLanguage().equals("ru");
    }

    /**
     * Shows the window (blocking). Updates {@code state.disabledLinks} from the checkboxes.
     * @return true if the player pressed Yes
     */
    static boolean ask(File gameDir, List<OriginalDownloader.Entry> todo, State state) {
        boolean ru = russian(gameDir);
        final boolean[] result = {false};
        try {
            EventQueue.invokeAndWait(() -> result[0] = showDialog(ru, todo, state));
        } catch (Throwable t) {
            ExampleMod.LOGGER.warn("Cannot show the download confirmation window ({}); nothing is downloaded", t.toString());
            return false;
        }
        return result[0];
    }

    private static boolean showDialog(boolean ru, List<OriginalDownloader.Entry> todo, State state) {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) {
        }
        JPanel list = new JPanel();
        list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
        Map<JCheckBox, String> boxes = new LinkedHashMap<>();
        for (OriginalDownloader.Entry e : todo) {
            JLabel head = new JLabel("<html><b>[" + esc(e.port) + "] " + esc(e.name != null ? e.name : e.file) + "</b>"
                    + (e.size > 0 ? String.format(Locale.ROOT, " &nbsp;(%.1f MB)", e.size / 1048576.0) : "") + "</html>");
            head.setBorder(BorderFactory.createEmptyBorder(8, 0, 2, 0));
            list.add(head);
            List<String> links = new ArrayList<>();
            if (e.mirrors != null) links.addAll(e.mirrors);
            if (e.alternatives != null) for (OriginalDownloader.Entry a : e.alternatives) if (a.mirrors != null) links.addAll(a.mirrors);
            if (links.isEmpty()) {
                JLabel none = new JLabel(ru ? "    нет ссылок, только ручная загрузка: " + e.page : "    no links, manual download only: " + e.page);
                list.add(none);
            }
            for (String link : links) {
                if (boxes.containsValue(link)) continue;
                JCheckBox cb = new JCheckBox(shortLink(link), !state.disabledLinks.contains(link));
                cb.setToolTipText(link);
                cb.setBorder(BorderFactory.createEmptyBorder(0, 16, 0, 0));
                list.add(cb);
                boxes.put(cb, link);
            }
        }
        JScrollPane scroll = new JScrollPane(list);
        scroll.setPreferredSize(new Dimension(720, Math.min(460, 90 + todo.size() * 70)));
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        JCheckBox remember = new JCheckBox(ru ? "Запомнить ответ (изменить: config/archaiclib/originals_consent.json)"
                : "Remember my answer (change it in config/archaiclib/originals_consent.json)");
        JPanel root = new JPanel(new BorderLayout(0, 8));
        root.add(new JLabel("<html><div style='width:540px'>" + (ru
                ? "Порты из этой сборки используют текстуры, звуки и данные оригинальных модов, которые нельзя распространять в самом порте.<br><br><b>Вы подтверждаете, что ArchaicLib скачает эти файлы?</b> Снимите галочку со ссылки, чтобы её не использовать."
                : "Ports in this pack use textures, sounds and data of the original mods, which cannot be shipped inside the ports.<br><br><b>Do you confirm that ArchaicLib downloads these files?</b> Untick a link to skip it.")
                + "</div></html>"), BorderLayout.NORTH);
        root.add(scroll, BorderLayout.CENTER);
        root.add(remember, BorderLayout.SOUTH);
        String yes = ru ? "Да" : "Yes";
        String no = ru ? "Нет" : "No";
        JFrame owner = new JFrame("ArchaicLib");
        owner.setUndecorated(true);
        owner.setLocationRelativeTo(null);
        owner.setVisible(true);
        owner.setAlwaysOnTop(true);
        int r;
        try {
            r = JOptionPane.showOptionDialog(owner, root, ru ? "ArchaicLib — загрузка оригинальных файлов" : "ArchaicLib — download original files",
                    JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE, null, new Object[]{yes, no}, yes);
        } finally {
            owner.dispose();
        }
        boolean ok = r == 0;
        for (Map.Entry<JCheckBox, String> b : boxes.entrySet()) {
            if (b.getKey().isSelected()) state.disabledLinks.remove(b.getValue());
            else state.disabledLinks.add(b.getValue());
        }
        if (remember.isSelected()) state.remembered = ok;
        return ok;
    }

    private static String shortLink(String link) {
        String s = link.startsWith("scrape:") ? link.substring(7).trim().split(" ")[0] : link;
        return s.length() > 110 ? s.substring(0, 107) + "..." : s;
    }

    private static String esc(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
