package com.electrifiedded.archaiclib.modern.data;

import com.electrifiedded.archaiclib.original.OriginalModAssets;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;

import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Answers 1.12 requests for lang/xx_yy.lang from the 1.13+ lang/xx_yy.json of an original jar, converted in memory:
 * block.mod.name -> tile.mod.name.name, item.mod.name -> item.mod.name.name, other keys as they are.
 * Call in the mod constructor, before the first resource load.
 */
public final class ModernLang {
    private ModernLang() {}
    private static final Set<String> DOMAINS = ConcurrentHashMap.newKeySet();
    private static final String[] CODES = ("af_za ar_sa be_by bg_bg ca_es cs_cz cy_gb da_dk de_de el_gr en_gb en_us eo_uy es_es es_mx et_ee eu_es fa_ir "
            + "fi_fi fr_ca fr_fr he_il hr_hr hu_hu hy_am id_id is_is it_it ja_jp kk_kz ko_kr lol_us lt_lt lv_lv nl_nl no_no pl_pl pt_br pt_pt ro_ro "
            + "ru_ru sv_se th_th tr_tr uk_ua vi_vn zh_cn zh_tw").split(" ");

    public static synchronized void install(String domain) {
        if (DOMAINS.isEmpty()) OriginalModAssets.addTransformer(ModernLang::apply);
        if (!DOMAINS.add(domain)) return;
        for (String c : CODES) OriginalModAssets.alias(domain, "lang/" + c + ".lang", "lang/" + c + ".json");
    }

    private static byte[] apply(String path, byte[] data) {
        String p = path.toLowerCase(Locale.ROOT);
        if (!p.endsWith(".lang")) return data;
        int slash = p.indexOf('/', 7);
        if (slash < 0 || !DOMAINS.contains(p.substring(7, slash))) return data;
        return convert(new String(data, StandardCharsets.UTF_8)).getBytes(StandardCharsets.UTF_8);
    }

    static String convert(String json) {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, JsonElement> e : new JsonParser().parse(json).getAsJsonObject().entrySet()) {
            if (!e.getValue().isJsonPrimitive()) continue;
            String k = e.getKey();
            // only the name itself, not block.mod.name.tooltip.summary
            boolean name = k.split("\\.").length == 3;
            if (name && k.startsWith("block.")) k = "tile." + k.substring(6) + ".name";
            else if (name && k.startsWith("item.")) k += ".name";
            b.append(k).append('=').append(e.getValue().getAsString().replace("\n", "\\n")).append('\n');
        }
        return b.toString();
    }
}
