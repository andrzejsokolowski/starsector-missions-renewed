package missionsrenewed.missions;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.util.Misc;
import com.fs.starfarer.api.util.WeightedRandomPicker;
import org.lwjgl.util.vector.Vector2f;

import java.util.Random;

/** Star systems and planets for jobs that happen away from markets: combat targets and expedition camps. */
public final class Places {

    /** Deadlines assume a loaded fleet at this burn. */
    private static final float PLANNING_BURN = 8f;

    private Places() {}

    /** Systems a mission can use at all: not hidden, not abyssal, not cut off from hyperspace. */
    public static boolean usable(StarSystemAPI system) {
        if (system == null || system.getHyperspaceAnchor() == null) return false;
        return !system.hasTag(Tags.THEME_HIDDEN) && !system.hasTag(Tags.SYSTEM_ABYSSAL)
                && !system.hasTag(Tags.SYSTEM_CUT_OFF_FROM_HYPER);
    }

    public static boolean uncolonised(StarSystemAPI system) {
        return Global.getSector().getEconomy().getMarkets(system).isEmpty();
    }

    /**
     * Whether contracts may send the player into this system. Dangerous systems are fine (Andrzej, 2026-11-15);
     * left out are only systems a story owns: already used for a story, flagged as no target for random missions,
     * the planetkiller system and the game's special-themed systems.
     */
    public static boolean contractSafe(StarSystemAPI system) {
        if (system.hasTag(Tags.THEME_SPECIAL) || system.hasTag(Tags.PK_SYSTEM)) return false;
        return !system.hasTag(Tags.SYSTEM_ALREADY_USED_FOR_STORY) && !system.hasTag(Tags.NOT_RANDOM_MISSION_TARGET);
    }

    /**
     * A system something dangerous lives in: marked unsafe by the game or a mod (Remnant and derelict themes,
     * DME's Blade Breakers), a Remnant stronghold, or a Blade Breaker system.
     */
    public static boolean dangerous(StarSystemAPI system) {
        if (system.hasTag(Tags.THEME_UNSAFE) || system.hasTag(Tags.THEME_REMNANT_MAIN)
                || system.hasTag(Tags.THEME_REMNANT_RESURGENT)) return true;
        for (String tag : system.getTags()) {
            if (tag.startsWith("theme_breakers")) return true;
        }
        return false;
    }

    /**
     * A system between minLY and maxLY from origin, preferring uncolonised ones (no patrols to get in the
     * way). Only systems that pass contractSafe. Null when nothing is in range.
     */
    public static StarSystemAPI pickSystem(MarketAPI origin, float minLY, float maxLY, boolean uncolonisedOnly, Random random) {
        return pickSystem(origin, minLY, maxLY, uncolonisedOnly, 1f, random);
    }

    /** As pickSystem, with dangerous systems weighted dangerWeight against 1 for the others. */
    public static StarSystemAPI pickSystem(MarketAPI origin, float minLY, float maxLY, boolean uncolonisedOnly,
                                           float dangerWeight, Random random) {
        Vector2f from = origin.getPrimaryEntity().getLocationInHyperspace();
        WeightedRandomPicker<StarSystemAPI> empty = new WeightedRandomPicker<>(random);
        WeightedRandomPicker<StarSystemAPI> any = new WeightedRandomPicker<>(random);
        for (StarSystemAPI system : Global.getSector().getStarSystems()) {
            if (!usable(system) || !contractSafe(system) || pickPlanetCount(system) == 0) continue;
            float ly = Misc.getDistanceLY(from, system.getLocation());
            if (ly < minLY || ly > maxLY) continue;
            float weight = dangerous(system) ? dangerWeight : 1f;
            if (uncolonised(system)) empty.add(system, weight); else any.add(system, weight);
        }
        if (!empty.isEmpty()) return empty.pick();
        return uncolonisedOnly ? null : any.pick();
    }

    /**
     * Chance by tier that a fight or a find the mod places itself lies in the bar's own star system (author,
     * 2026-12-12: "I really like those that don't make you travel"): 70 percent at tiers 0-1, 50 at 2-3, 35 at 4-5,
     * 25 at 6-7.
     */
    private static final float[] HOME_CHANCE = {0.7f, 0.7f, 0.5f, 0.5f, 0.35f, 0.35f, 0.25f, 0.25f};

    public static float homeChance(int tier) {
        return HOME_CHANCE[Math.max(0, Math.min(HOME_CHANCE.length - 1, tier))];
    }

    /** Whether the bar's own system can hold a contract: usable, not a story system, with a planet. */
    public static boolean homeUsable(MarketAPI origin) {
        StarSystemAPI own = origin.getStarSystem();
        return own != null && usable(own) && contractSafe(own) && pickPlanetCount(own) > 0;
    }

    /** The bar's own system with the given chance, when it can hold a contract; otherwise null. */
    public static StarSystemAPI rollHomeSystem(MarketAPI origin, float chance, Random random) {
        boolean hit = random.nextFloat() < chance;
        return hit && homeUsable(origin) ? origin.getStarSystem() : null;
    }

    /** A planet without a colony, or any planet when every one is settled. Never a star. Null when there is none. */
    public static SectorEntityToken pickQuietPlanet(StarSystemAPI system, Random random) {
        WeightedRandomPicker<SectorEntityToken> quiet = new WeightedRandomPicker<>(random);
        for (PlanetAPI planet : system.getPlanets()) {
            if (planet.isStar()) continue;
            MarketAPI market = planet.getMarket();
            if (market == null || !market.isInEconomy()) quiet.add(planet);
        }
        if (!quiet.isEmpty()) return quiet.pick();
        return pickPlanet(system, random);
    }

    private static int pickPlanetCount(StarSystemAPI system) {
        int count = 0;
        for (PlanetAPI planet : system.getPlanets()) {
            if (!planet.isStar()) count++;
        }
        return count;
    }

    /** A planet (not a star) in the system, or null. */
    public static SectorEntityToken pickPlanet(StarSystemAPI system, Random random) {
        WeightedRandomPicker<SectorEntityToken> planets = new WeightedRandomPicker<>(random);
        for (PlanetAPI planet : system.getPlanets()) {
            if (!planet.isStar()) planets.add(planet);
        }
        return planets.pick();
    }

    /** Days for a loaded fleet to fly from one hyperspace point to another. */
    public static float tripDays(Vector2f fromHyper, Vector2f toHyper) {
        float unitsPerDay = Misc.getSpeedForBurnLevel(PLANNING_BURN) * Global.getSector().getClock().getSecondsPerDay();
        return Misc.getDistance(fromHyper, toHyper) / Math.max(1f, unitsPerDay);
    }

    /** Light years between two places through hyperspace: 0 when both are in the same star system. */
    public static float lightYears(SectorEntityToken from, SectorEntityToken to) {
        if (from == null || to == null) return 0f;
        if (from.getStarSystem() != null && from.getStarSystem() == to.getStarSystem()) return 0f;
        return Misc.getDistanceLY(from, to);
    }

    /** "in this star system" or "4.2 light years away", for the terms box. */
    public static String howFar(SectorEntityToken from, SectorEntityToken to) {
        if (from != null && to != null && from.getStarSystem() != null && from.getStarSystem() == to.getStarSystem()) {
            return "in this star system";
        }
        return Misc.getRoundedValueMaxOneAfterDecimal(Misc.getDistanceLY(from, to)) + " light years away";
    }

    /**
     * What a job adds to its pay for the trip (author, 2026-12-12: hyperspace costs fuel, and the pay should show it):
     * the tier's tripPay per light year, which covers the way back too, scaled by the money settings. Nothing for a job
     * inside the client's own system.
     */
    public static int tripPay(missionsrenewed.tiers.Tier tier, float lightYears, MissionFamily family) {
        float value = lightYears * tier.tripPayPerLY * missionsrenewed.Settings.rewardMult()
                * missionsrenewed.Settings.payMult(family);
        if (lightYears < 0.5f || value < 250f) return 0;
        return roundTo(value, 500);
    }

    /** "Askonia" for a planet's system, or the entity's own name in hyperspace. */
    public static String systemName(SectorEntityToken entity) {
        if (entity.getStarSystem() == null) return entity.getName();
        return entity.getStarSystem().getNameWithLowercaseType();
    }

    public static int roundTo(float value, int step) {
        return Math.max(step, Math.round(value / step) * step);
    }
}
