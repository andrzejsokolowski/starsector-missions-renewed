package missionsrenewed.missions.delivery;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.campaign.SpecialItemSpecAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.impl.campaign.ids.Commodities;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.ids.Ranks;
import com.fs.starfarer.api.util.Misc;
import com.fs.starfarer.api.util.WeightedRandomPicker;
import missionsrenewed.Settings;
import missionsrenewed.missions.Hassle;
import missionsrenewed.missions.MissionFamily;
import missionsrenewed.missions.Places;
import missionsrenewed.missions.PlainItems;
import missionsrenewed.missions.hauling.HaulingContract;
import missionsrenewed.missions.marines.HeavyArms;
import missionsrenewed.tiers.Tier;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Builds hauling, fuel run, crew transport and contribution offers from a tier. */
public final class DeliveryContracts {

    /**
     * Goods a hauling client hands over. No supplies or fuel (the fleet would burn them) and nothing
     * commonly illegal. A destination must allow the good anyway.
     */
    private static final String[] HAULING_GOODS = {
            Commodities.ORE, Commodities.FOOD, Commodities.ORGANICS, Commodities.METALS,
            Commodities.DOMESTIC_GOODS, Commodities.RARE_ORE, Commodities.HEAVY_MACHINERY,
            Commodities.RARE_METALS, Commodities.VOLATILES
    };
    /** Goods a construction project asks for. The player finds them, so supplies are fine here. */
    private static final String[] CONTRIBUTION_GOODS = {
            Commodities.METALS, Commodities.HEAVY_MACHINERY, Commodities.RARE_METALS, Commodities.SUPPLIES,
            Commodities.VOLATILES, Commodities.ORGANICS, Commodities.FOOD, Commodities.DOMESTIC_GOODS,
            Commodities.HAND_WEAPONS
    };
    /** Handed-over goods stay under this share of the total pay, so running off with them never pays (design answer 6). */
    private static final float MAX_GOODS_VALUE_SHARE = 0.6f;
    /**
     * Hauling, fuel runs and crew transport rarely go wrong, so they pay a third of the tier's reward, plus the
     * hassle money for distance and capacity (Hassle). Cargo amounts still come from the full reward, and the penalty still covers the goods, so running off
     * with them never pays.
     */
    private static final float EASY_PAY_SHARE = 1f / 3f;
    /** A contribution pays this many times the goods' base value. */
    private static final float CONTRIBUTION_MARKUP = 2f;
    /** Garrison duty spends this share of its value on heavy armaments where they are legal, the rest on marines. */
    private static final float GARRISON_ARMS_SHARE = 0.2f;
    /** Colony items are asked for at these tiers, when one is priced between a sixth and two thirds of the pay. */
    private static final int ITEM_MIN_TIER = 4, ITEM_MAX_TIER = 6;
    private static final float ITEM_CHANCE = 0.35f;
    private static final float ADVANCE_SHARE = 0.2f;
    private static final float CONTRIBUTION_ADVANCE_SHARE = 0.1f;
    private static final float MIN_PENALTY_SHARE = 0.5f;
    private static final float CONTRIBUTION_PENALTY_SHARE = 0.3f;
    /** From tier 3, destinations at least this far away. */
    private static final float MIN_DISTANCE_LY = 3f;
    /**
     * Tiers that stay inside the client's own star system when a destination there fits (author, 2026-12-12: low tier
     * runs between planets of one system, because hyperspace costs fuel). Otherwise the nearest systems.
     */
    private static final int SAME_SYSTEM_MAX_TIER = 1;
    /** Deadlines assume a loaded fleet at this burn, then double the trip and add slack. */
    private static final float PLANNING_BURN = 8f;

    private DeliveryContracts() {}

    /** A contract of this family offered at origin, or null when nothing fits. */
    public static DeliveryContract build(MissionFamily family, MarketAPI origin, Tier tier, Random random) {
        FactionAPI clientFaction = origin.getFaction();
        int reward = roundTo(tier.rollReward(random) * Settings.rewardMult(), 500);

        // Tiers 0 and 1 try the client's own system first, then the nearest systems; tier 2 anything up to 8 LY; from
        // tier 3 as before, 3 to 10 + 4 x tier LY.
        WeightedRandomPicker<MarketAPI> sameSystem = new WeightedRandomPicker<>(random);
        WeightedRandomPicker<MarketAPI> elsewhere = new WeightedRandomPicker<>(random);
        float minLY = minLY(tier.level), maxLY = maxLY(tier.level);
        for (MarketAPI market : Global.getSector().getEconomy().getMarketsCopy()) {
            if (!isDestination(origin, market, clientFaction)) continue;
            float ly = Places.lightYears(origin.getPrimaryEntity(), market.getPrimaryEntity());
            boolean inSystem = origin.getStarSystem() != null && origin.getStarSystem() == market.getStarSystem();
            if (inSystem && tier.level <= SAME_SYSTEM_MAX_TIER) {
                sameSystem.add(market, market.getSize());
                continue;
            }
            if (ly < minLY || ly > maxLY) continue;
            elsewhere.add(market, market.getSize());
        }

        for (WeightedRandomPicker<MarketAPI> destinations : java.util.Arrays.asList(sameSystem, elsewhere)) {
            while (!destinations.isEmpty()) {
                MarketAPI destination = destinations.pickAndRemove();
                float ly = Places.lightYears(origin.getPrimaryEntity(), destination.getPrimaryEntity());
                DeliveryContract contract = null;
                switch (family) {
                    case HAULING: contract = hauling(origin, destination, tier, reward, ly, random); break;
                    case FUEL_RUN: contract = suppliedRun(family, origin, destination, Commodities.FUEL, tier.rollFuel(random), tier, reward, ly, random); break;
                    case CREW_TRANSPORT: contract = suppliedRun(family, origin, destination, Commodities.CREW, tier.rollCrew(random), tier, reward, ly, random); break;
                    case CONTRIBUTION: contract = contribution(origin, destination, tier, reward, ly, random); break;
                    case MARINES: contract = garrison(origin, destination, tier, reward, ly, random); break;
                    default: return null;
                }
                if (contract != null) return contract;
            }
        }
        return null;
    }

    /** Nearest destination outside the client's system: none at tiers 0 to 2, 3 LY from tier 3. */
    static float minLY(int level) {
        return level <= 2 ? 0f : MIN_DISTANCE_LY;
    }

    /** Farthest destination: 6 LY at tiers 0 and 1, 8 at tier 2, 10 + 4 x tier from tier 3. */
    static float maxLY(int level) {
        if (level <= SAME_SYSTEM_MAX_TIER) return 6f;
        if (level == 2) return 8f;
        return 10f + 4f * level;
    }

    private static HaulingContract hauling(MarketAPI origin, MarketAPI destination, Tier tier, int reward, float ly, Random random) {
        int units = roundTo(tier.rollCargo(random), 10);
        String good = pickHaulingGood(origin, destination, units, reward, random);
        if (good == null) return null;
        int base = roundTo(reward * EASY_PAY_SHARE * Settings.payMult(MissionFamily.HAULING), 500);
        int hassle = Hassle.pay(tier, ly, Hassle.Room.CARGO, units, MissionFamily.HAULING);
        int pay = base + hassle;
        int advance = roundTo(base * ADVANCE_SHARE, 500);
        HaulingContract contract = new HaulingContract(tier.level, client(origin, Ranks.POST_MERCHANT, random), origin, destination, good, units,
                advance, pay - advance, handedOverPenalty(pay, advance, good, units), deadlineDays(origin, destination));
        contract.withHassle(hassle);
        return contract;
    }

    /** Fuel runs and crew transport: the client's own fuel or workers, capped so they are worth less than the pay. */
    private static DeliveryContract suppliedRun(MissionFamily family, MarketAPI origin, MarketAPI destination, String good,
                                                float rolled, Tier tier, int reward, float ly, Random random) {
        if (origin.isIllegal(good) || destination.isIllegal(good)) return null;
        float cap = reward * MAX_GOODS_VALUE_SHARE / price(good);
        int units = (int) (Math.min(rolled, cap) / 10f) * 10;
        if (units < 10) return null;
        int base = roundTo(reward * EASY_PAY_SHARE * Settings.payMult(family), 500);
        int hassle = Hassle.pay(tier, ly, family == MissionFamily.FUEL_RUN ? Hassle.Room.FUEL : Hassle.Room.BERTHS, units, family);
        int pay = base + hassle;
        int advance = roundTo(base * ADVANCE_SHARE, 500);
        int penalty = handedOverPenalty(pay, advance, good, units);
        float days = deadlineDays(origin, destination);
        DeliveryContract contract = family == MissionFamily.FUEL_RUN
                ? new FuelRunContract(tier.level, client(origin, Ranks.POST_SUPPLY_OFFICER, random), origin, destination,
                        units, advance, pay - advance, penalty, days)
                : new CrewTransportContract(tier.level, client(origin, Ranks.POST_CREW_BOSS, random), origin, destination,
                        units, advance, pay - advance, penalty, days);
        contract.withHassle(hassle);
        return contract;
    }

    private static ContributionContract contribution(MarketAPI origin, MarketAPI destination, Tier tier, int reward, float ly,
                                                     Random random) {
        // The goods asked for come from the reward, the money from the reward times the LunaLib pay setting.
        int base = roundTo(reward * Settings.payMult(MissionFamily.CONTRIBUTION), 500);
        int advance = roundTo(base * CONTRIBUTION_ADVANCE_SHARE, 500);
        PersonAPI client = client(origin, Ranks.POST_SUPPLY_MANAGER, random);

        if (tier.level >= ITEM_MIN_TIER && tier.level <= ITEM_MAX_TIER && random.nextFloat() < ITEM_CHANCE) {
            String item = pickColonyItem(reward, random);
            if (item != null) {
                // Colony items are found, not bought: a long deadline, the trip still counted.
                float days = Math.max(180f, deadlineDays(origin, destination) + 120f);
                int hassle = Hassle.pay(tier, ly, MissionFamily.CONTRIBUTION);
                ContributionContract contract = new ContributionContract(tier.level, client, origin, destination, null, item, 1,
                        advance, base + hassle - advance, foundGoodsPenalty(base + hassle, advance), days);
                contract.withHassle(hassle);
                return contract;
            }
        }

        WeightedRandomPicker<String> goods = new WeightedRandomPicker<>(random);
        for (String good : CONTRIBUTION_GOODS) {
            if (destination.isIllegal(good)) continue;
            int units = contributionUnits(good, reward);
            if (units >= Math.max(10f, tier.cargoMin * 0.25f) && units <= tier.cargoMax) goods.add(good);
        }
        if (goods.isEmpty()) return null;
        String good = goods.pick();
        // Time to buy the goods as well as to fly them.
        float days = deadlineDays(origin, destination) + 30f;
        int units = contributionUnits(good, reward);
        int hassle = Hassle.pay(tier, ly, Hassle.Room.CARGO, units, MissionFamily.CONTRIBUTION);
        ContributionContract contract = new ContributionContract(tier.level, client, origin, destination, good, null, units,
                advance, base + hassle - advance, foundGoodsPenalty(base + hassle, advance), days);
        contract.withHassle(hassle);
        return contract;
    }

    /** Garrison duty: the player's own marines, to a market of the client's faction. */
    private static GarrisonContract garrison(MarketAPI origin, MarketAPI destination, Tier tier, int reward, float ly, Random random) {
        if (destination.getFaction() != origin.getFaction() || destination.getSize() < 4) return null;
        // Patrols would confiscate armaments on the way to a market that bans them (Hegemony, Sindrian Diktat).
        boolean armed = !destination.isIllegal(Commodities.HAND_WEAPONS);
        int units = contributionUnits(Commodities.MARINES, armed ? Math.round(reward * (1f - GARRISON_ARMS_SHARE)) : reward);
        int arms = armed ? HeavyArms.rounded(reward * GARRISON_ARMS_SHARE / (HeavyArms.price() * CONTRIBUTION_MARKUP)) : 0;
        int base = roundTo(reward * Settings.payMult(MissionFamily.MARINES), 500);
        int hassle = Hassle.pay(tier, ly, Hassle.Room.BERTHS, units, MissionFamily.MARINES);
        int advance = roundTo(base * CONTRIBUTION_ADVANCE_SHARE, 500);
        GarrisonContract contract = new GarrisonContract(tier.level, client(origin, Ranks.POST_MARINE_SQUAD_LEADER, random), origin, destination,
                units, arms, advance, base + hassle - advance, foundGoodsPenalty(base + hassle, advance),
                deadlineDays(origin, destination) + 30f);
        contract.withHassle(hassle);
        return contract;
    }

    /** Penalty for a job whose goods or marines are the player's own. */
    private static int foundGoodsPenalty(int pay, int advance) {
        return roundTo(Math.max(pay * CONTRIBUTION_PENALTY_SHARE, advance * 2f), 500);
    }

    private static int contributionUnits(String good, int reward) {
        return Math.max(10, Math.round(reward / (price(good) * CONTRIBUTION_MARKUP) / 10f) * 10);
    }

    /** A base-game colony item (author, 2026-12-26: no other mod's) priced between a sixth and two thirds of the pay, or null. */
    private static String pickColonyItem(int reward, Random random) {
        WeightedRandomPicker<String> items = new WeightedRandomPicker<>(random);
        for (SpecialItemSpecAPI spec : Global.getSettings().getAllSpecialItemSpecs()) {
            if (!PlainItems.isBaseGameColonyItem(spec.getId()) || !PlainItems.isPlain(spec.getId())) continue;
            float value = spec.getBasePrice();
            if (value <= 0f || value > reward / 1.5f || value < reward / 6f) continue;
            items.add(spec.getId());
        }
        return items.isEmpty() ? null : items.pick();
    }

    /** Penalty for a job with handed-over goods: at least half the pay, and more than the advance plus the goods. */
    private static int handedOverPenalty(int reward, int advance, String good, int units) {
        return roundTo(Math.max(reward * MIN_PENALTY_SHARE, advance + price(good) * units), 500);
    }

    static PersonAPI client(MarketAPI origin, String post, Random random) {
        PersonAPI client = origin.getFaction().createRandomPerson(random);
        client.setRankId(Ranks.CITIZEN);
        client.setPostId(post);
        return client;
    }

    static boolean isDestination(MarketAPI origin, MarketAPI market, FactionAPI clientFaction) {
        if (market == origin || market.isHidden() || !market.isInEconomy() || market.isPlayerOwned()) return false;
        if (market.getPrimaryEntity() == null || market.getSize() < 3) return false;
        if (market.getFaction().isHostileTo(Factions.PLAYER)) return false;
        return !market.getFaction().isHostileTo(clientFaction);
    }

    /** A hauling good legal at both ends whose value stays under the cap, or the cheapest legal one. */
    private static String pickHaulingGood(MarketAPI origin, MarketAPI destination, int units, int reward, Random random) {
        List<String> legal = new ArrayList<>();
        WeightedRandomPicker<String> fitting = new WeightedRandomPicker<>(random);
        for (String good : HAULING_GOODS) {
            if (origin.isIllegal(good) || destination.isIllegal(good)) continue;
            legal.add(good);
            if (price(good) * units <= reward * MAX_GOODS_VALUE_SHARE) fitting.add(good);
        }
        if (!fitting.isEmpty()) return fitting.pick();
        String cheapest = null;
        for (String good : legal) {
            if (cheapest == null || price(good) < price(cheapest)) cheapest = good;
        }
        return cheapest;
    }

    private static float price(String good) {
        return Global.getSettings().getCommoditySpec(good).getBasePrice();
    }

    /** Twice the trip at a hauler's burn plus 20 days, at least 30 days. */
    static float deadlineDays(MarketAPI origin, MarketAPI destination) {
        float distance = Misc.getDistance(origin.getPrimaryEntity().getLocationInHyperspace(),
                destination.getPrimaryEntity().getLocationInHyperspace());
        float unitsPerDay = Misc.getSpeedForBurnLevel(PLANNING_BURN) * Global.getSector().getClock().getSecondsPerDay();
        float tripDays = distance / Math.max(1f, unitsPerDay);
        return Math.max(30f, (float) Math.ceil(tripDays * 2f + 20f));
    }

    static int roundTo(float value, int step) {
        return Math.max(step, Math.round(value / step) * step);
    }
}
