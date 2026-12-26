package missionsrenewed.missions.delivery;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.econ.Industry;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.impl.campaign.ids.Commodities;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.ids.Ranks;
import com.fs.starfarer.api.util.WeightedRandomPicker;
import missionsrenewed.Settings;
import missionsrenewed.missions.Hassle;
import missionsrenewed.missions.MissionFamily;
import missionsrenewed.missions.Places;
import missionsrenewed.tiers.Tier;

import java.util.Random;

/** Builds the two jobs paid by the load: evacuations and station repairs (1.6.0). */
public final class LoadsContracts {

    /** An evacuation has this many fleets' worth of people waiting, for a fleet of its tier. */
    private static final int EVACUATION_TRIPS = 3;
    /** As crew transport: a third of the tier's reward for each fleet's worth, plus hassle money. */
    private static final float EVACUATION_PAY_SHARE = 1f / 3f;
    private static final float EVACUATION_MAX_LY = 8f;
    /** What a failed job costs, as a share of one fleet's worth of people, or of all the materials. */
    private static final float PENALTY_SHARE = 0.3f;

    /** Never supplies or fuel: docking takes what is aboard, and that would strand the fleet. */
    private static final String[] REPAIR_GOODS = {Commodities.METALS, Commodities.HEAVY_MACHINERY, Commodities.RARE_METALS};
    /** A repair pays this many times the materials' base value, like a contribution. */
    private static final float REPAIR_MARKUP = 2f;

    private LoadsContracts() {}

    // ----- evacuation -----

    public static boolean canEvacuate(MarketAPI origin) {
        return origin != null && !origin.isPlayerOwned() && !Factions.PLAYER.equals(origin.getFactionId()) && origin.getSize() >= 4;
    }

    public static EvacuationContract evacuation(MarketAPI origin, Tier tier, Random random) {
        if (!canEvacuate(origin)) return null;
        int perTrip = Places.roundTo(tier.rollCrew(random), 10);
        int people = perTrip * EVACUATION_TRIPS;
        if (people > Math.pow(10, origin.getSize())) return null;

        WeightedRandomPicker<MarketAPI> sameSystem = new WeightedRandomPicker<>(random);
        WeightedRandomPicker<MarketAPI> elsewhere = new WeightedRandomPicker<>(random);
        float maxLY = Math.min(EVACUATION_MAX_LY, DeliveryContracts.maxLY(tier.level));
        for (MarketAPI market : Global.getSector().getEconomy().getMarketsCopy()) {
            if (!DeliveryContracts.isDestination(origin, market, origin.getFaction())) continue;
            float ly = Places.lightYears(origin.getPrimaryEntity(), market.getPrimaryEntity());
            if (ly > maxLY) continue;
            boolean inSystem = origin.getStarSystem() != null && origin.getStarSystem() == market.getStarSystem();
            (inSystem ? sameSystem : elsewhere).add(market, market.getSize());
        }
        MarketAPI shelter = tier.level <= 1 && !sameSystem.isEmpty() ? sameSystem.pick()
                : !elsewhere.isEmpty() ? elsewhere.pick() : sameSystem.pick();
        if (shelter == null) return null;

        float ly = Places.lightYears(origin.getPrimaryEntity(), shelter.getPrimaryEntity());
        float base = tier.rollReward(random) * Settings.rewardMult() * EVACUATION_PAY_SHARE * Settings.payMult(MissionFamily.EVACUATION);
        int hassle = Math.round(Hassle.pay(tier, ly, Hassle.Room.BERTHS, perTrip, MissionFamily.EVACUATION) / (float) perTrip);
        int pay = Math.max(1, Math.round(base / perTrip) + hassle);
        int penalty = Places.roundTo(pay * perTrip * PENALTY_SHARE, 500);

        // There and back for every trip but the last, with little to spare (a burn of about 12), plus time inside the systems at both ends.
        float oneWay = Places.tripDays(origin.getPrimaryEntity().getLocationInHyperspace(), shelter.getPrimaryEntity().getLocationInHyperspace());
        int legs = EVACUATION_TRIPS * 2 - 1;
        float days = (float) Math.ceil(legs * (oneWay * 0.65f + 2f) + 5f);

        PersonAPI client = DeliveryContracts.client(origin, Ranks.POST_ADMINISTRATOR, random);
        return new EvacuationContract(tier.level, client, origin, shelter, people, pay, hassle, penalty, days, random.nextInt(3));
    }

    // ----- station repair -----

    /** Whether a station this bar's clients would pay to repair is out of action within reach of a tier's jobs. */
    public static boolean canRepair(MarketAPI origin, int tier) {
        return !damaged(origin, tier, new Random(0)).isEmpty();
    }

    private static WeightedRandomPicker<MarketAPI> damaged(MarketAPI origin, int tier, Random random) {
        WeightedRandomPicker<MarketAPI> result = new WeightedRandomPicker<>(random);
        if (origin == null || origin.getPrimaryEntity() == null) return result;
        float maxLY = DeliveryContracts.maxLY(tier);
        for (MarketAPI market : Global.getSector().getEconomy().getMarketsCopy()) {
            Industry station = StationRepairContract.damagedStation(market);
            if (station == null || market.isPlayerOwned() || Factions.PLAYER.equals(market.getFactionId())) continue;
            if (market != origin && !DeliveryContracts.isDestination(origin, market, origin.getFaction())) continue;
            if (Places.lightYears(origin.getPrimaryEntity(), market.getPrimaryEntity()) > maxLY) continue;
            float trip = Places.tripDays(origin.getPrimaryEntity().getLocationInHyperspace(), market.getPrimaryEntity().getLocationInHyperspace());
            // Time to buy the materials and get there while it still matters.
            if (station.getDisruptedDays() < Math.max(20f, trip + 15f)) continue;
            result.add(market, market == origin ? 3f : 1f);
        }
        return result;
    }

    public static StationRepairContract repair(MarketAPI origin, Tier tier, Random random) {
        MarketAPI target = damaged(origin, tier.level, random).pick();
        if (target == null) return null;
        float reward = tier.rollReward(random) * Settings.rewardMult();

        WeightedRandomPicker<String> goods = new WeightedRandomPicker<>(random);
        for (String good : REPAIR_GOODS) {
            if (target.isIllegal(good)) continue;
            int units = repairUnits(good, reward);
            if (units >= 10 && units <= tier.cargoMax) goods.add(good);
        }
        String good = goods.pick();
        if (good == null) return null;
        int units = repairUnits(good, reward);
        float ly = Places.lightYears(origin.getPrimaryEntity(), target.getPrimaryEntity());
        int hassle = Math.round(Hassle.pay(tier, ly, Hassle.Room.CARGO, units, MissionFamily.STATION_REPAIR) / (float) units);
        int pay = Math.max(1, Math.round(reward * Settings.payMult(MissionFamily.STATION_REPAIR) / units) + hassle);
        int penalty = Places.roundTo(pay * units * PENALTY_SHARE, 500);
        float days = (float) Math.floor(Math.min(StationRepairContract.damagedStation(target).getDisruptedDays(),
                DeliveryContracts.deadlineDays(origin, target) + 30f));
        return new StationRepairContract(tier.level, DeliveryContracts.client(origin, Ranks.POST_STATION_COMMANDER, random), origin, target,
                good, units, pay, hassle, penalty, days);
    }

    private static int repairUnits(String good, float reward) {
        float price = Global.getSettings().getCommoditySpec(good).getBasePrice();
        return Math.max(10, Math.round(reward / (price * REPAIR_MARKUP) / 10f) * 10);
    }
}
