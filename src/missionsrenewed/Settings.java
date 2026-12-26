package missionsrenewed;

import lunalib.lunaSettings.LunaSettings;

/** LunaLib values, read live. A missing value falls back to the default in LunaSettings.csv. */
public final class Settings {

    public static final String MOD_ID = "missions_renewed";

    private Settings() {}

    /** Chance from 0 to 1 that a bar has a tiered mission on offer. */
    public static float barChance() {
        return integer("mr_barChance", 50) / 100f;
    }

    /**
     * How fast the tier roll's chance drops beyond one tier from the player's (PlayerTier.pull of the LunaLib "Focus on
     * your tier" setting, 0 to 10, default 7). A new key in 1.4.1, so the default reaches players who had saved the old
     * "Lean toward your strength" (mr_playerLean).
     */
    public static float tierPull() {
        return missionsrenewed.tiers.PlayerTier.pull(integer("mr_tierFocus", 7));
    }

    /** Weights of fleet DP, colony income and credits in the player's tier (PlayerTier). */
    public static float tierWeightFleet() {
        return Math.max(0, integer("mr_tierWeightFleet", 50));
    }

    public static float tierWeightIncome() {
        return Math.max(0, integer("mr_tierWeightIncome", 30));
    }

    public static float tierWeightCredits() {
        return Math.max(0, integer("mr_tierWeightCredits", 20));
    }

    public static float rewardMult() {
        return decimal("mr_rewardMult", 1f);
    }

    /**
     * Pay multiplier for one job type (LunaLib mr_pay_<type>), on top of rewardMult. It scales the money only
     * (pay, advance, penalty, investment profit), never the cargo, fuel, workers or marines a job asks for.
     */
    public static float payMult(missionsrenewed.missions.MissionFamily family) {
        return Math.max(0f, decimal("mr_pay_" + family.name().toLowerCase(java.util.Locale.ROOT), 1f));
    }

    /** Multiplies the size of every enemy fleet. */
    public static float strengthMult() {
        return decimal("mr_strengthMult", 1f);
    }

    /** Whether bars offer this job type (LunaLib mr_job_<type>, on by default). */
    public static boolean jobEnabled(missionsrenewed.missions.MissionFamily family) {
        return bool("mr_job_" + family.name().toLowerCase(java.util.Locale.ROOT), true);
    }

    /** Lowest tier bars offer. Swapped with the highest when set above it. */
    public static int minTier() {
        return Math.min(integer("mr_minTier", 0), integer("mr_maxTier", 7));
    }

    /** Highest tier bars offer. */
    public static int maxTier() {
        return Math.max(integer("mr_minTier", 0), integer("mr_maxTier", 7));
    }

    /** Proving yourself: higher tiers open only after enough contracts of the tier below. */
    public static boolean proving() {
        return bool("mr_proving", true);
    }

    /** Contracts of a tier (or higher) that open the next tiers. */
    public static int provingCount() {
        return Math.max(1, integer("mr_provingCount", 3));
    }

    /** How many tiers Proving yourself opens at once: 2 opens 0-1, then 2-3, 4-5, 6-7. */
    public static int provingStep() {
        return Math.max(1, Math.min(7, integer("mr_provingStep", 2)));
    }

    /** Most contracts open at once (design answer 12: 3). Investments don't count (1.5.1). */
    public static int maxOpen() {
        return Math.max(1, integer("mr_maxOpen", 3));
    }

    /** Test mode: every bar offers any contract on request, and the intel screen can finish or fail one at once. */
    public static boolean testMode() {
        return bool("mr_testMode", false);
    }

    /** Take every repeatable base game mission out of bars (BarMissions). */
    public static boolean removeVanillaBarMissions() {
        return bool("mr_bar_removeVanilla", false);
    }

    /** Whether bars may offer the mission type behind this switch. */
    public static boolean barMission(String key) {
        return bool(key, true);
    }

    private static boolean bool(String key, boolean fallback) {
        try {
            Boolean value = LunaSettings.getBoolean(MOD_ID, key);
            return value == null ? fallback : value;
        } catch (Throwable t) {
            return fallback;
        }
    }

    private static int integer(String key, int fallback) {
        try {
            Integer value = LunaSettings.getInt(MOD_ID, key);
            return value == null ? fallback : value;
        } catch (Throwable t) {
            return fallback;
        }
    }

    private static float decimal(String key, float fallback) {
        try {
            Double value = LunaSettings.getDouble(MOD_ID, key);
            return value == null ? fallback : value.floatValue();
        } catch (Throwable t) {
            return fallback;
        }
    }
}
