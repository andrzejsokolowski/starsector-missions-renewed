package missionsrenewed.missions.retrieval;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.SpecialItemSpecAPI;
import com.fs.starfarer.api.impl.campaign.procgen.SalvageEntityGenDataSpec;
import com.fs.starfarer.api.impl.campaign.procgen.themes.SalvageEntityGeneratorOld;
import org.apache.log4j.Logger;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * data/config/missions_renewed/retrieval.json, merged across mods by the game (MSR-32): what AI cores are worth, how
 * much worth each tier asks back, the item pool and the site pool. Entries naming a mod are used only while that mod
 * is on; sites whose entity does not exist are skipped when picked.
 */
public final class RetrievalTable {

    public static final String PATH = "data/config/missions_renewed/retrieval.json";
    private static final Logger LOG = Global.getLogger(RetrievalTable.class);

    /** One entry of the item pool. */
    static final class ItemEntry {
        /** "commodity", "special" or "colony". */
        final String type;
        final String id;
        /** Worth from the entry, or -1 to use the worth table (commodities) or the base price (specials). */
        final float worth;
        final int minTier, maxTier;
        final float weight;
        final String mod;

        ItemEntry(String type, String id, float worth, int minTier, int maxTier, float weight, String mod) {
            this.type = type;
            this.id = id;
            this.worth = worth;
            this.minTier = minTier;
            this.maxTier = maxTier;
            this.weight = weight;
            this.mod = mod;
        }

        boolean usableAt(int tier) {
            return tier >= minTier && tier <= maxTier && weight > 0f && modOn(mod);
        }
    }

    /** One entry of the site pool. */
    static final class SiteEntry {
        final String id, kind, faction;
        final int minTier, maxTier;
        final float weight;
        final String mod;

        SiteEntry(String id, String kind, String faction, int minTier, int maxTier, float weight, String mod) {
            this.id = id;
            this.kind = kind;
            this.faction = faction;
            this.minTier = minTier;
            this.maxTier = maxTier;
            this.weight = weight;
            this.mod = mod;
        }

        boolean usableAt(int tier) {
            return tier >= minTier && tier <= maxTier && weight > 0f && modOn(mod) && entityExists(id);
        }
    }

    private static Map<String, Float> worth = Collections.emptyMap();
    private static float[][] itemValue = new float[0][];
    private static int[] maxItems = new int[0];
    private static float mainItemShare = 0.25f;
    private static float moddedColonyShare = 0.15f;
    private static float mainItemFloorCap = 200000f;
    private static float omegaChance = 0.15f;
    private static float omegaPayMult = 1.5f;
    private static List<ItemEntry> items = Collections.emptyList();
    private static List<SiteEntry> sites = Collections.emptyList();

    private RetrievalTable() {}

    /** Reads the file. Called from the mod plugin's onApplicationLoad, so a broken file stops the game at startup. */
    public static void load() throws Exception {
        JSONObject root = Global.getSettings().getMergedJSON(PATH);

        Map<String, Float> loadedWorth = new HashMap<>();
        JSONObject worthJson = root.getJSONObject("worth");
        Iterator<?> keys = worthJson.keys();
        while (keys.hasNext()) {
            String key = (String) keys.next();
            loadedWorth.put(key, (float) worthJson.getDouble(key));
        }

        JSONArray values = root.getJSONArray("itemValue");
        float[][] loadedValues = new float[values.length()][];
        for (int i = 0; i < values.length(); i++) {
            JSONArray pair = values.getJSONArray(i);
            loadedValues[i] = new float[]{(float) pair.getDouble(0), (float) pair.getDouble(1)};
        }
        JSONArray counts = root.getJSONArray("maxItems");
        int[] loadedCounts = new int[counts.length()];
        for (int i = 0; i < counts.length(); i++) loadedCounts[i] = Math.max(1, counts.getInt(i));

        List<ItemEntry> loadedItems = new ArrayList<>();
        JSONArray itemRows = root.getJSONArray("items");
        for (int i = 0; i < itemRows.length(); i++) {
            JSONObject row = itemRows.getJSONObject(i);
            String type, id;
            if (row.optBoolean("colonyItems", false)) {
                type = "colony";
                id = null;
            } else if (row.has("commodity") && !row.isNull("commodity")) {
                type = "commodity";
                id = row.getString("commodity");
            } else if (row.has("special") && !row.isNull("special")) {
                type = "special";
                id = row.getString("special");
            } else {
                LOG.warn("Missions - Renewed: retrieval item entry " + i + " names no item, skipped");
                continue;
            }
            loadedItems.add(new ItemEntry(type, id, (float) row.optDouble("worth", -1), row.getInt("minTier"),
                    row.getInt("maxTier"), (float) row.optDouble("weight", 10), modOf(row)));
        }

        List<SiteEntry> loadedSites = new ArrayList<>();
        JSONArray siteRows = root.getJSONArray("sites");
        for (int i = 0; i < siteRows.length(); i++) {
            JSONObject row = siteRows.getJSONObject(i);
            loadedSites.add(new SiteEntry(row.getString("id"), row.optString("kind", "cache"),
                    row.optString("faction", "neutral"), row.getInt("minTier"), row.getInt("maxTier"),
                    (float) row.optDouble("weight", 10), modOf(row)));
        }

        worth = loadedWorth;
        itemValue = loadedValues;
        maxItems = loadedCounts;
        mainItemShare = (float) root.optDouble("mainItemShare", 0.25);
        mainItemFloorCap = (float) root.optDouble("mainItemFloorCap", 200000);
        moddedColonyShare = Math.max(0f, Math.min(1f, (float) root.optDouble("moddedColonyShare", 0.15)));
        omegaChance = (float) root.optDouble("omegaChance", 0.15);
        omegaPayMult = (float) root.optDouble("omegaPayMult", 1.5);
        items = Collections.unmodifiableList(loadedItems);
        sites = Collections.unmodifiableList(loadedSites);
        LOG.info("Missions - Renewed: loaded " + items.size() + " retrieval item entries and " + sites.size() + " sites");
    }

    /** The entry's "mod", or null. A JSON null counts as none (org.json's optString would give the text "null"). */
    private static String modOf(JSONObject row) {
        if (!row.has("mod") || row.isNull("mod")) return null;
        String mod = row.optString("mod", "").trim();
        return mod.isEmpty() ? null : mod;
    }

    static boolean modOn(String mod) {
        return mod == null || Global.getSettings().getModManager().isModEnabled(mod);
    }

    /** True when the game knows both the custom entity and its salvage data. */
    static boolean entityExists(String id) {
        try {
            if (Global.getSettings().getCustomEntitySpec(id) == null) return false;
            return salvageSpec(id) != null;
        } catch (RuntimeException e) {
            return false;
        }
    }

    static SalvageEntityGenDataSpec salvageSpec(String id) {
        try {
            return SalvageEntityGeneratorOld.getSalvageSpec(id);
        } catch (RuntimeException e) {
            return null;
        }
    }

    static List<ItemEntry> items() {
        return items;
    }

    static List<SiteEntry> sites() {
        return sites;
    }

    /** [min, max] worth asked back at this tier (the last row for tiers past the list). */
    static float[] itemValue(int tier) {
        if (itemValue.length == 0) return new float[]{10000f, 20000f};
        return itemValue[Math.max(0, Math.min(itemValue.length - 1, tier))];
    }

    static int maxItems(int tier) {
        if (maxItems.length == 0) return 3;
        return maxItems[Math.max(0, Math.min(maxItems.length - 1, tier))];
    }

    static float mainItemShare() {
        return mainItemShare;
    }

    static float mainItemFloorCap() {
        return mainItemFloorCap;
    }

    static float moddedColonyShare() {
        return moddedColonyShare;
    }

    static float omegaChance() {
        return omegaChance;
    }

    static float omegaPayMult() {
        return omegaPayMult;
    }

    /** Worth of one commodity from the table, or 0 when it has none. */
    static float commodityWorth(String id) {
        Float value = worth.get(id);
        return value == null ? 0f : value;
    }

    /** Worth of one special item: its base price, or 0 when the item is gone. */
    static float specialWorth(String id) {
        try {
            SpecialItemSpecAPI spec = Global.getSettings().getSpecialItemSpec(id);
            return spec == null ? 0f : spec.getBasePrice();
        } catch (RuntimeException e) {
            return 0f;
        }
    }
}
