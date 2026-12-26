package missionsrenewed.bar;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.ModSpecAPI;
import com.fs.starfarer.api.SettingsAPI;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.impl.campaign.intel.bar.events.BarEventManager;
import com.fs.starfarer.api.impl.campaign.intel.bar.events.BarEventManager.GenericBarEventCreator;
import com.fs.starfarer.api.loading.BarEventSpec;
import lunalib.lunaSettings.LunaSettings;
import missionsrenewed.Settings;
import org.apache.log4j.Logger;
import org.json.JSONObject;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Every bar mission type the game and the enabled mods have, with a LunaLib switch each ("Bar missions" tab).
 *
 * Base game types have fixed rows in LunaSettings.csv. Types from other mods get their switch at startup: rows of
 * bar_events.csv can be read there, but types a mod adds in code exist only inside a campaign. Those are noted in
 * saves/common on every load, so they have a switch from the first load on, also at the main menu.
 *
 * A type is known by its creator id. A mod that replaces a base game type (Nexerelin's "tabo") keeps the base game id,
 * so the base game switch covers it.
 */
public final class BarMissions {

    private static final Logger LOG = Global.getLogger(BarMissions.class);
    private static final String TAB = "Bar missions";
    /** Creator id to class name of the types mods add in code, seen in any campaign so far. */
    private static final String SEEN_FILE = "missions_renewed_bar_missions.json";

    /** Offered again and again: "Remove repeatable base game missions" takes these out. */
    private static final Set<String> REPEATABLE = new HashSet<>(Arrays.asList(
            "cheapCom",
            "proCom",
            "hmdf",
            "sShip",
            "cpm",
            "cpc",
            "smug",
            "DeliveryBarEventCreator",
            "ddro",
            "ssat",
            "dcom",
            "dhi",
            "dsp",
            "tabo",
            "seco",
            "hijack",
            "jabr",
            "extr",
            "sitm",
            "psb",
            "mcb",
            "ucb",
            "lpt",
            "avipt",
            "motr",
            "LuddicFarmerBarEventCreator",
            "LuddicCraftBarEventCreator",
            "DiktatLobsterBarEventCreator",
            "CorruptPLClerkSuppliesBarEventCreator",
            "QuartermasterCargoSwapBarEventCreator",
            "TriTachLoanBarEventCreator",
            "TriTachMajorLoanBarEventCreator"));

    /** One-time meetings, and the historian: they stay unless their own switch is off. */
    private static final Set<String> SPECIAL = new HashSet<>(Arrays.asList(
            "HistorianBarEventCreator",
            "PlanetaryShieldBarEventCreator",
            "ScientistAICoreBarEventCreator",
            "locrlf"));

    /** Better names for a few whose class name says little. */
    private static final Map<String, String> NAMES = Map.of(
            "aotd_search_for_databanks", "Pre-Collapse facility",
            "SWP_IBBBarEventCreator", "IBB bounties");

    /** Modded types that have a switch, by creator id. */
    private static final Set<String> MODDED = new HashSet<>();

    private BarMissions() {}

    /** Whether the player's settings keep this type out of bars. Never true for a story mission. */
    public static boolean blocked(String id) {
        if (id == null || isStory(id)) return false;
        if (REPEATABLE.contains(id)) return Settings.removeVanillaBarMissions() || !Settings.barMission(key(id));
        if (SPECIAL.contains(id) || MODDED.contains(id)) return !Settings.barMission(key(id));
        return false;
    }

    /**
     * The type a creator counts as: its id, or the base game type it extends (Theory of Toolbox swaps the delivery
     * creator for its own).
     */
    public static String typeOf(GenericBarEventCreator creator) {
        String id = creator.getBarEventId();
        if (id == null || isBaseGame(id)) return id;
        for (Class<?> c = creator.getClass(); c != null; c = c.getSuperclass()) {
            if (isBaseGame(c.getSimpleName())) return c.getSimpleName();
        }
        return id;
    }

    /** At startup: a switch for every type other mods have in bar_events.csv, and for those seen in a campaign. */
    public static void addSwitches() {
        // Makes LunaLib read the csv files first, so these come after the base game's.
        Settings.removeVanillaBarMissions();
        // Sorted by the text shown.
        Map<String, String> switches = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (BarEventSpec spec : Global.getSettings().getAllBarEventSpecs()) {
            String id = spec.getId();
            if (isBaseGame(id) || isStory(id)) continue;
            put(switches, id, name(spec), ownerOf(spec.getPluginClass()));
        }
        JSONObject seen = readSeen();
        for (Iterator<?> ids = seen.keys(); ids.hasNext(); ) {
            String id = (String) ids.next();
            String type = seen.optString(id);
            if (isBaseGame(id) || isStory(id) || switches.containsValue(id) || !classExists(type)) continue;
            put(switches, id, words(type), ownerOf(type));
        }
        register(switches);
    }

    /** In a campaign: switches for types mods added in code since the last look. */
    public static void learn() {
        BarEventManager manager = BarEventManager.getInstance();
        if (manager == null) return;
        Map<String, String> switches = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        JSONObject seen = null;
        for (GenericBarEventCreator creator : manager.getCreators()) {
            if (creator == null || creator.wasAutoAdded()) continue;
            String id = typeOf(creator);
            if (id == null || id.isEmpty() || isBaseGame(id) || MODDED.contains(id) || isStory(id) || creator.isPriority()) continue;
            String type = creator.getClass().getName();
            put(switches, id, words(type), ownerOf(type));
            try {
                if (seen == null) seen = readSeen();
                seen.put(id, type);
            } catch (Exception e) {
                LOG.warn("Could not note the bar mission type " + id, e);
            }
        }
        if (switches.isEmpty()) return;
        register(switches);
        try {
            Global.getSettings().writeTextFileToCommon(SEEN_FILE, seen.toString(2));
        } catch (Exception e) {
            LOG.warn("Could not save the bar mission types found in this campaign", e);
        }
    }

    private static void register(Map<String, String> switches) {
        if (switches.isEmpty()) return;
        LunaSettings.SettingsCreator.addHeader(Settings.MOD_ID, "mr_header_barmodded", "From other mods", TAB);
        for (Map.Entry<String, String> entry : switches.entrySet()) {
            String id = entry.getValue();
            LunaSettings.SettingsCreator.addBoolean(Settings.MOD_ID, key(id), entry.getKey(),
                    "Off: bars no longer offer this mission.", true, TAB);
        }
        LunaSettings.SettingsCreator.refresh(Settings.MOD_ID);
        MODDED.addAll(switches.values());
        LOG.info("Bar mission switches for other mods: " + switches);
    }

    /** LunaLib runs its texts through String.format, so a percent sign in a name would crash the settings screen. */
    private static void put(Map<String, String> switches, String id, String name, String owner) {
        String shown = NAMES.getOrDefault(id, name);
        String label = (owner == null ? shown : owner + ": " + shown).replace("%", "");
        if (switches.containsKey(label)) label += " (" + id.replace("%", "") + ")";
        switches.put(label, id);
    }

    private static boolean isBaseGame(String id) {
        return REPEATABLE.contains(id) || SPECIAL.contains(id);
    }

    /** Missions the game or a mod marks as essential: no switch, never removed. */
    private static boolean isStory(String id) {
        SettingsAPI settings = Global.getSettings();
        for (BarEventSpec spec : settings.getAllBarEventSpecs()) {
            if (id.equals(spec.getId())) return spec.hasTag(Tags.MISSION_PRIORITY);
        }
        return false;
    }

    private static String key(String id) {
        return "mr_bar_" + id.replaceAll("[^A-Za-z0-9]", "_").toLowerCase(Locale.ROOT);
    }

    // ----- names -----

    /** The name the intel screen gives the mission when it has a fixed one, else the class name in words. */
    private static String name(BarEventSpec spec) {
        try {
            if (spec.isMission()) {
                String name = spec.createMission().getBaseName();
                if (name != null && name.trim().contains(" ") && !name.contains("null") && !name.contains("$")
                        && !name.startsWith("Call setName")) return name.trim();
            }
        } catch (Throwable ignored) {
            // The name depends on a mission that is under way.
        }
        return words(spec.getPluginClass());
    }

    /** "a.b.RelicOfThePastBarEvent" reads "Relic Of The Past". */
    private static String words(String className) {
        String simple = className.substring(Math.max(className.lastIndexOf('.'), className.lastIndexOf('$')) + 1);
        String cut = simple.replaceFirst("(BarEventCreator|EventCreator|BarEvent|Creator)$", "");
        if (cut.isEmpty()) cut = simple;
        String spaced = cut.replace('_', ' ').replaceAll("(?<=[a-z0-9])(?=[A-Z])|(?<=[A-Z])(?=[A-Z][a-z])", " ")
                .replaceAll(" +", " ").trim();
        return spaced.isEmpty() ? simple : Character.toUpperCase(spaced.charAt(0)) + spaced.substring(1);
    }

    // ----- whose mission -----

    /** The mod whose folder the class was loaded from. Null when the game does not say. */
    private static String ownerOf(String className) {
        try {
            String jar = plain(loadClass(className).getProtectionDomain().getCodeSource().getLocation().getPath());
            for (ModSpecAPI mod : Global.getSettings().getModManager().getEnabledModsCopy()) {
                String folder = plain(mod.getPath());
                if (jar.contains("/" + folder.substring(folder.lastIndexOf('/') + 1) + "/")) return mod.getName().trim();
            }
        } catch (Throwable unknown) {
            // No name then.
        }
        return null;
    }

    private static String plain(String path) {
        return path.replace('\\', '/').replace("%20", " ").replaceAll("/+$", "").toLowerCase(Locale.ROOT);
    }

    // ----- types seen in campaigns -----

    private static JSONObject readSeen() {
        try {
            if (Global.getSettings().fileExistsInCommon(SEEN_FILE)) {
                return new JSONObject(Global.getSettings().readTextFileFromCommon(SEEN_FILE));
            }
        } catch (Exception e) {
            LOG.warn("Could not read the bar mission types found earlier", e);
        }
        return new JSONObject();
    }

    private static Class<?> loadClass(String className) throws ClassNotFoundException {
        return Global.getSettings().getScriptClassLoader().loadClass(className);
    }

    /** False when the mod it came from is off. */
    private static boolean classExists(String className) {
        try {
            return loadClass(className) != null;
        } catch (Throwable t) {
            return false;
        }
    }
}
