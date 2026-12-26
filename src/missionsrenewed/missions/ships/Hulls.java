package missionsrenewed.missions.ships;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.ShipHullSpecAPI;
import com.fs.starfarer.api.combat.ShipHullSpecAPI.ShipTypeHints;
import com.fs.starfarer.api.combat.ShipVariantAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.fleet.FleetMemberType;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.loading.VariantSource;
import com.fs.starfarer.api.util.Misc;
import com.fs.starfarer.api.util.WeightedRandomPicker;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Ships for famous ship leads and ship deals, picked by hull value from every installed
 * mod's stock variants. Left out: stations, modules, ships with modules, unboardable and hidden hulls,
 * civilian hulls, automated hulls (they need a skill to fly) and D-hulls.
 */
public final class Hulls {

    private static List<String> usable;
    private static final int TIERS = 8;

    private Hulls() {}

    private static int clamp(int tier) {
        return Math.max(0, Math.min(TIERS - 1, tier));
    }

    /** Deployment points of a hull, as the refit screen shows them. */
    public static float dp(ShipHullSpecAPI hull) {
        return hull.getSuppliesToRecover();
    }

    /** Every usable stock variant, worked out once per game start. */
    private static List<String> usableVariants() {
        if (usable != null) return usable;
        List<String> result = new ArrayList<>();
        for (String id : Global.getSettings().getAllVariantIds()) {
            try {
                if (usable(id)) result.add(id);
            } catch (RuntimeException e) {
                // A broken modded variant: leave it out.
            }
        }
        usable = result;
        return usable;
    }

    private static boolean usable(String id) {
        {
            ShipVariantAPI variant = Global.getSettings().getVariant(id);
            if (variant == null || variant.isFighter() || variant.isEmptyHullVariant() || !variant.isStockVariant()) return false;
            ShipHullSpecAPI hull = variant.getHullSpec();
            if (hull == null || hull.isDHull() || dp(hull) <= 0f) return false;
            Set<ShipTypeHints> hints = hull.getHints();
            if (hints.contains(ShipTypeHints.STATION) || hints.contains(ShipTypeHints.MODULE)
                    || hints.contains(ShipTypeHints.SHIP_WITH_MODULES) || hints.contains(ShipTypeHints.UNBOARDABLE)
                    || hints.contains(ShipTypeHints.HIDE_IN_CODEX) || hints.contains(ShipTypeHints.CIVILIAN)) return false;
            return !Misc.isAutomated(variant);
        }
    }

    /**
     * A stock variant whose hull passes the test, or null. With baseHulls, only those hulls (by base
     * hull id) count. Each hull is equally likely, however many variants it has.
     */
    public static String pickVariant(Predicate<ShipHullSpecAPI> fits, Collection<String> baseHulls, Random random) {
        WeightedRandomPicker<String> picker = new WeightedRandomPicker<>(random);
        java.util.Map<String, Integer> perHull = new java.util.HashMap<>();
        List<String> fitting = new ArrayList<>();
        for (String id : usableVariants()) {
            ShipHullSpecAPI hull = Global.getSettings().getVariant(id).getHullSpec();
            if (!fits.test(hull)) continue;
            if (baseHulls != null && !baseHulls.contains(hull.getBaseHullId())) continue;
            fitting.add(id);
            perHull.merge(hull.getBaseHullId(), 1, Integer::sum);
        }
        for (String id : fitting) {
            picker.add(id, 1f / perHull.get(Global.getSettings().getVariant(id).getHullSpec().getBaseHullId()));
        }
        return picker.pick();
    }

    /** Whether any usable stock variant's hull passes the test. */
    static boolean anyVariant(Predicate<ShipHullSpecAPI> fits) {
        for (String id : usableVariants()) {
            if (fits.test(Global.getSettings().getVariant(id).getHullSpec())) return true;
        }
        return false;
    }

    /**
     * A famous ship for a lead, by price percentile (Andrzej, 2026-11-13): every warship hull in the game (no
     * freighters, tankers, liners or troop transports) sorted by hull value, cut into 8 equal slices, tier 0 the
     * cheapest eighth and tier 7 the dearest. The hull is drawn evenly from the tier's slice, then one of its
     * variants. A 40 million credit modded hull sits in tier 7 next to 2 million credit ones instead of pushing
     * every tier up. Falls back to pickVariant when no warship is usable.
     */
    public static String pickFamous(int tier, Random random) {
        java.util.Map<String, List<String>> variantsByHull = new java.util.HashMap<>();
        java.util.Map<String, Float> valueByHull = new java.util.HashMap<>();
        for (String id : usableVariants()) {
            ShipHullSpecAPI hull = Global.getSettings().getVariant(id).getHullSpec();
            Set<ShipTypeHints> hints = hull.getHints();
            if (hints.contains(ShipTypeHints.FREIGHTER) || hints.contains(ShipTypeHints.TANKER)
                    || hints.contains(ShipTypeHints.LINER) || hints.contains(ShipTypeHints.TRANSPORT)) continue;
            String base = hull.getBaseHullId();
            variantsByHull.computeIfAbsent(base, k -> new ArrayList<>()).add(id);
            valueByHull.merge(base, hull.getBaseValue(), Math::max);
        }
        if (variantsByHull.isEmpty()) return pickVariant(hull -> true, null, random);
        List<String> hulls = new ArrayList<>(variantsByHull.keySet());
        // Sorted the same way every time, so a seeded board rolls the same ship after a reload.
        hulls.sort((a, b) -> {
            int c = Float.compare(valueByHull.get(a), valueByHull.get(b));
            return c != 0 ? c : a.compareTo(b);
        });
        int n = hulls.size();
        int t = clamp(tier);
        int from = Math.min(n - 1, n * t / TIERS);
        int to = Math.max(from + 1, Math.min(n, n * (t + 1) / TIERS));
        String hull = hulls.get(from + random.nextInt(to - from));
        List<String> variants = variantsByHull.get(hull);
        java.util.Collections.sort(variants);
        return variants.get(random.nextInt(variants.size()));
    }

    /** S-mods a famous ship always carries (Andrzej, 2026-11-13): 1 at tiers 0 to 2, 2 at 3 to 5, 3 at 6 and 7. */
    public static int famousSMods(int tier) {
        if (tier <= 2) return 1;
        if (tier <= 5) return 2;
        return 3;
    }

    /** A copy of the variant the game treats as its own (not the stock one), with up to sMods hull mods made S-mods. */
    public static ShipVariantAPI withSMods(String variantId, int sMods) {
        ShipVariantAPI variant = Global.getSettings().getVariant(variantId).clone();
        variant.setSource(VariantSource.REFIT);
        variant.setHullVariantId(variantId + "_mr_" + Misc.genUID());
        int made = 0;
        for (String mod : new ArrayList<>(variant.getNonBuiltInHullmods())) {
            if (made >= sMods) break;
            if (variant.getSMods().contains(mod)) continue;
            variant.addPermaMod(mod, true);
            made++;
        }
        return variant;
    }

    /** S-mods a famous or sold ship carries at this tier: none up to tier 2, then 1, 1, 2, 2, 3. */
    public static int sModsForTier(int tier) {
        if (tier <= 2) return 0;
        if (tier <= 4) return 1;
        if (tier <= 6) return 2;
        return 3;
    }

    /** A fleet member for the variant, named, at full combat readiness. */
    public static FleetMemberAPI member(ShipVariantAPI variant, String name) {
        FleetMemberAPI member = Global.getFactory().createFleetMember(FleetMemberType.SHIP, variant);
        if (name != null) member.setShipName(name);
        member.getRepairTracker().setCR(member.getRepairTracker().getMaxCR());
        return member;
    }

    /** A ship name in the independent style, from the given random. */
    public static String shipName(Random random) {
        return Global.getSector().getFaction(Factions.INDEPENDENT).pickRandomShipName(random);
    }

    /** "an Onslaught-class battleship", "a Wolf-class frigate". */
    public static String aClassName(ShipHullSpecAPI hull) {
        String name = className(hull);
        return ("AEIOU".indexOf(Character.toUpperCase(name.charAt(0))) >= 0 ? "an " : "a ") + name;
    }

    /** "Eagle-class cruiser". */
    public static String className(ShipHullSpecAPI hull) {
        return hull.getHullNameWithDashClass() + " " + hull.getDesignation().toLowerCase(java.util.Locale.ROOT);
    }
}
