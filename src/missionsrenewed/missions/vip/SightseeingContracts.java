package missionsrenewed.missions.vip;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.ids.Ranks;
import com.fs.starfarer.api.util.Misc;
import com.fs.starfarer.api.util.WeightedRandomPicker;
import missionsrenewed.Settings;
import missionsrenewed.missions.Hassle;
import missionsrenewed.missions.MissionFamily;
import missionsrenewed.missions.Places;
import missionsrenewed.tiers.Tier;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Builds VIP sightseeing offers, tiers 0 to 2. */
public final class SightseeingContracts {

    /** No fight and no cargo, so half the tier's reward, plus hassle money for the route. */
    private static final float PAY_SHARE = 0.5f;
    private static final float ADVANCE_SHARE = 0.2f;
    private static final float PENALTY_SHARE = 0.5f;
    private static final float TIER_1_MAX_LY = 6f, TIER_2_MAX_LY = 10f;

    private SightseeingContracts() {}

    public static SightseeingContract build(MarketAPI origin, Tier tier, Random random) {
        SectorEntityToken home = origin.getPrimaryEntity();
        List<SectorEntityToken> stops = new ArrayList<>();
        if (tier.level == 0) {
            if (origin.getStarSystem() == null) return null;
            addPlanets(stops, origin, origin.getStarSystem(), 2, random);
        } else {
            WeightedRandomPicker<StarSystemAPI> systems = new WeightedRandomPicker<>(random);
            float maxLY = tier.level == 1 ? TIER_1_MAX_LY : TIER_2_MAX_LY;
            for (StarSystemAPI system : Global.getSector().getStarSystems()) {
                if (system == origin.getStarSystem() || !quiet(system)) continue;
                if (Misc.getDistanceLY(home.getLocationInHyperspace(), system.getLocation()) > maxLY) continue;
                systems.add(system);
            }
            int wanted = tier.level == 1 ? 1 : 2;
            while (stops.size() < wanted && !systems.isEmpty()) addPlanets(stops, origin, systems.pickAndRemove(), 1, random);
            // Tier 2 is a tour of systems, not one.
            if (stops.size() < wanted) return null;
        }
        if (stops.isEmpty()) return null;

        // The whole route, home included.
        float ly = 0f, days = 0f;
        SectorEntityToken at = home;
        List<SectorEntityToken> route = new ArrayList<>(stops);
        route.add(home);
        for (SectorEntityToken stop : route) {
            ly += Places.lightYears(at, stop);
            days += Places.tripDays(at.getLocationInHyperspace(), stop.getLocationInHyperspace());
            at = stop;
        }
        int base = Places.roundTo(tier.rollReward(random) * PAY_SHARE * Settings.rewardMult() * Settings.payMult(MissionFamily.SIGHTSEEING), 500);
        // The rate per light year already counts the way back.
        int hassle = Hassle.pay(tier, ly / 2f, MissionFamily.SIGHTSEEING);
        int advance = Places.roundTo(base * ADVANCE_SHARE, 500);
        int pay = Math.max(advance, base + hassle);

        PersonAPI client = origin.getFaction().createRandomPerson(random);
        client.setRankId(Ranks.CITIZEN);
        client.setPostId(Ranks.POST_CITIZEN);
        SightseeingContract contract = new SightseeingContract(tier.level, client, origin, stops, advance, pay - advance,
                Places.roundTo(Math.max(pay * PENALTY_SHARE, advance), 500), (float) Math.ceil(days * 1.5f + 15f + 5f * stops.size()));
        contract.withHassle(hassle);
        return contract;
    }

    /** A system fit for a tourist: no story, nothing dangerous, no black hole or pulsar, nobody who shoots on sight. */
    private static boolean quiet(StarSystemAPI system) {
        if (!Places.usable(system) || !Places.contractSafe(system) || Places.dangerous(system)) return false;
        if (system.hasBlackHole() || system.hasPulsar()) return false;
        for (MarketAPI market : Global.getSector().getEconomy().getMarkets(system)) {
            if (market.getFaction().isHostileTo(Factions.PLAYER)) return false;
        }
        return true;
    }

    /** Up to count planets of the system that are not the client's own market. */
    private static void addPlanets(List<SectorEntityToken> stops, MarketAPI origin, StarSystemAPI system, int count, Random random) {
        WeightedRandomPicker<SectorEntityToken> planets = new WeightedRandomPicker<>(random);
        for (PlanetAPI planet : system.getPlanets()) {
            if (planet.isStar() || planet.getMarket() == origin || origin.getConnectedEntities().contains(planet)) continue;
            MarketAPI market = planet.getMarket();
            if (market != null && market.isInEconomy() && market.getFaction().isHostileTo(Factions.PLAYER)) continue;
            planets.add(planet, planet.isGasGiant() ? 2f : 1f);
        }
        for (int i = 0; i < count && !planets.isEmpty(); i++) stops.add(planets.pickAndRemove());
    }
}
