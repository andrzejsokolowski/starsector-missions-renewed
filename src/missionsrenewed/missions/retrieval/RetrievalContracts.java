package missionsrenewed.missions.retrieval;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.SpecialItemSpecAPI;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.impl.campaign.ids.Commodities;
import com.fs.starfarer.api.impl.campaign.ids.Entities;
import com.fs.starfarer.api.impl.campaign.ids.Ranks;
import com.fs.starfarer.api.util.WeightedRandomPicker;
import missionsrenewed.Settings;
import missionsrenewed.missions.MissionFamily;
import missionsrenewed.missions.Places;
import missionsrenewed.missions.combat.EnemyFleets;
import missionsrenewed.tiers.Tier;

import java.util.LinkedHashMap;
import java.util.Random;

/**
 * Builds retrieval contracts (MSR-32). By tier: the items (author, 2026-12-07: beta cores at tiers 1 and 2, alpha
 * cores at 3 and 4, colony items at 5, rarely an Omega core at 7), the site holding them, where it is and who guards it.
 */
public final class RetrievalContracts {

    /** Chance that a tier 7 retrieval is an Omega core, paid OMEGA_PAY times the tier's reward. */
    private static final float OMEGA_CHANCE = 0.15f;
    private static final float OMEGA_PAY = 1.5f;
    /** Advance on signing and the penalty on top of it, as shares of the pay. */
    private static final float ADVANCE_SHARE = 0.10f, PENALTY_SHARE = 0.40f;
    /** The pay is at least this many times the colony items' base value. */
    private static final float MIN_PAY_PER_ITEM_VALUE = 1.2f;

    private RetrievalContracts() {}

    public static RetrievalContract build(MarketAPI origin, Tier tier, Random random) {
        int level = tier.level;
        StarSystemAPI system = pickSystem(origin, level, random);
        if (system == null) return null;
        SectorEntityToken anchor = pickQuietPlanet(system, random);
        if (anchor == null) return null;

        float pay = tier.rollReward(random) * Settings.rewardMult() * Settings.payMult(MissionFamily.RETRIEVAL);
        LinkedHashMap<String, Integer> items = new LinkedHashMap<>();
        float itemValue = pickItems(level, pay, items, random);
        if (items.isEmpty()) return null;
        if (items.containsKey(RetrievalContract.COMMODITY + Commodities.OMEGA_CORE)) pay *= OMEGA_PAY;
        pay = Math.max(pay, itemValue * MIN_PAY_PER_ITEM_VALUE);

        int total = Places.roundTo(pay, 500);
        int advance = Places.roundTo(total * ADVANCE_SHARE, 500);
        int penalty = Places.roundTo(advance + total * PENALTY_SHARE, 500);
        // Keeping the salvaged items costs the advance plus what they are worth, never less than failing.
        int keepPenalty = Places.roundTo(Math.max(penalty, advance + worth(items)), 500);

        // Guards by tier: the higher the tier, the likelier and stronger (author, MSR-32: "the higher the tier, the harder").
        float strength = tier.rollDeployment(random) * Settings.strengthMult();
        float roll = random.nextFloat();
        int guards;
        float low = 0f, high = 0f;
        if (level == 0) {
            guards = RetrievalContract.GUARDS_NONE;
        } else if (level == 1) {
            guards = roll < 0.5f ? RetrievalContract.GUARDS_NONE : RetrievalContract.GUARDS_SCAVENGERS;
        } else if (level == 2) {
            guards = roll < 0.25f ? RetrievalContract.GUARDS_NONE
                    : roll < 0.65f ? RetrievalContract.GUARDS_SCAVENGERS : RetrievalContract.GUARDS_FLEET;
            low = 0.4f;
            high = 0.8f;
        } else if (level <= 4) {
            guards = roll < 0.3f ? RetrievalContract.GUARDS_SCAVENGERS : RetrievalContract.GUARDS_FLEET;
            low = 0.5f;
            high = 1.0f;
        } else {
            guards = RetrievalContract.GUARDS_FLEET;
            low = 0.6f;
            high = 1.1f;
        }
        String guardKey = null;
        int guardDeployment = 0;
        if (guards == RetrievalContract.GUARDS_FLEET) {
            // The same anonymous enemies as combat jobs: pirates or Pathers low, elite war fleets of the client's enemies
            // (rarely the strange ones) from tier 5. Nobody hostile to the client: scavengers instead.
            guardKey = EnemyFleets.pickEnemy(level, origin.getFaction(), random);
            if (guardKey == null) guards = RetrievalContract.GUARDS_SCAVENGERS;
            else guardDeployment = Math.max(6, Math.round(strength * (low + (high - low) * random.nextFloat())));
        }
        if (guards == RetrievalContract.GUARDS_SCAVENGERS) guardDeployment = Math.max(6, Math.round(strength * 0.25f));

        float days = (float) Math.ceil(Places.tripDays(origin.getPrimaryEntity().getLocationInHyperspace(),
                system.getLocation()) * 2f + 60f);

        PersonAPI client = origin.getFaction().createRandomPerson(random);
        client.setRankId(Ranks.CITIZEN);
        client.setPostId(level >= 5 ? Ranks.POST_SCIENTIST : level >= 3 ? Ranks.POST_SPACER : Ranks.POST_SMUGGLER);
        return new RetrievalContract(level, client, origin, anchor, siteType(level), items, guards, guardKey, guardDeployment,
                random.nextLong(), advance, total - advance, penalty, keepPenalty, Math.max(60f, days));
    }

    /**
     * What the items are worth for the "kept" penalty. AI cores have no list price in commodities.csv, so they use
     * Claude's own figures (MSR-32 prototype, to tune): gamma 20,000, beta 60,000, alpha 200,000, Omega 2,000,000.
     * Colony items use their base price.
     */
    private static float worth(LinkedHashMap<String, Integer> items) {
        float total = 0f;
        for (java.util.Map.Entry<String, Integer> item : items.entrySet()) {
            String key = item.getKey();
            float each;
            if (key.startsWith(RetrievalContract.SPECIAL)) {
                SpecialItemSpecAPI spec = null;
                try {
                    spec = Global.getSettings().getSpecialItemSpec(key.substring(RetrievalContract.SPECIAL.length()));
                } catch (RuntimeException ignored) {
                    // The item's mod is gone: worth nothing.
                }
                each = spec == null ? 0f : spec.getBasePrice();
            } else {
                String id = key.substring(RetrievalContract.COMMODITY.length());
                if (Commodities.GAMMA_CORE.equals(id)) each = 20000f;
                else if (Commodities.BETA_CORE.equals(id)) each = 60000f;
                else if (Commodities.ALPHA_CORE.equals(id)) each = 200000f;
                else if (Commodities.OMEGA_CORE.equals(id)) each = 2000000f;
                else each = 0f;
            }
            total += each * item.getValue();
        }
        return total;
    }

    /** A small equipment cache, an equipment cache, a derelict mining station, a derelict research station. */
    private static String siteType(int level) {
        if (level <= 1) return Entities.EQUIPMENT_CACHE_SMALL;
        if (level == 2) return Entities.EQUIPMENT_CACHE;
        if (level <= 4) return Entities.STATION_MINING;
        return Entities.STATION_RESEARCH;
    }

    /**
     * Tiers 0 and 1: the client's own star system when it can hold a contract, else one close by. Tier 2 and up:
     * another system further out, uncolonised when possible; tier 5 and up lean toward dangerous systems.
     */
    private static StarSystemAPI pickSystem(MarketAPI origin, int level, Random random) {
        StarSystemAPI own = origin.getStarSystem();
        if (level <= 1 && own != null && Places.usable(own) && Places.contractSafe(own) && pickQuietPlanet(own, new Random(0)) != null) {
            return own;
        }
        float danger = level >= 5 ? 3f : 1f;
        float minLY = level <= 1 ? 0f : 4f;
        float maxLY = level <= 1 ? 6f : 8f + 3f * level;
        StarSystemAPI system = Places.pickSystem(origin, minLY, maxLY, false, danger, random);
        if (system == null) system = Places.pickSystem(origin, 0f, 80f, false, danger, random);
        return system;
    }

    /** A planet without a colony, or any planet when every one is settled. Never a star. */
    private static SectorEntityToken pickQuietPlanet(StarSystemAPI system, Random random) {
        WeightedRandomPicker<SectorEntityToken> quiet = new WeightedRandomPicker<>(random);
        for (PlanetAPI planet : system.getPlanets()) {
            if (planet.isStar()) continue;
            MarketAPI market = planet.getMarket();
            if (market == null || !market.isInEconomy()) quiet.add(planet);
        }
        if (!quiet.isEmpty()) return quiet.pick();
        return Places.pickPlanet(system, random);
    }

    /**
     * Fills items for the tier and returns the base value of the colony items in it (AI cores have no list price).
     * Tier 0 a gamma core, 1 a beta core, 2 two beta cores, 3 an alpha core, 4 two alpha cores, 5 one colony item,
     * 6 one colony item and an alpha core, 7 two colony items and an alpha core, or (OMEGA_CHANCE) an Omega core.
     */
    private static float pickItems(int level, float pay, LinkedHashMap<String, Integer> items, Random random) {
        String c = RetrievalContract.COMMODITY;
        switch (level) {
            case 0: items.put(c + Commodities.GAMMA_CORE, 1); return 0f;
            case 1: items.put(c + Commodities.BETA_CORE, 1); return 0f;
            case 2: items.put(c + Commodities.BETA_CORE, 2); return 0f;
            case 3: items.put(c + Commodities.ALPHA_CORE, 1); return 0f;
            case 4: items.put(c + Commodities.ALPHA_CORE, 2); return 0f;
            default: break;
        }
        if (level >= 7 && random.nextFloat() < OMEGA_CHANCE && commodityExists(Commodities.OMEGA_CORE)) {
            items.put(c + Commodities.OMEGA_CORE, 1);
            return 0f;
        }
        int colonyItems = level >= 7 ? 2 : 1;
        float value = 0f;
        for (int i = 0; i < colonyItems; i++) {
            // Tier 5 keeps to items worth up to 60 percent of the pay; higher tiers take any.
            SpecialItemSpecAPI item = pickColonyItem(level == 5 ? pay * 0.6f : Float.MAX_VALUE, items, random);
            if (item == null) break;
            items.put(RetrievalContract.SPECIAL + item.getId(), 1);
            value += item.getBasePrice();
        }
        if (level >= 6 || items.isEmpty()) {
            Integer had = items.get(c + Commodities.ALPHA_CORE);
            items.put(c + Commodities.ALPHA_CORE, (had == null ? 0 : had) + (items.isEmpty() ? level - 3 : 1));
        }
        return value;
    }

    /** A colony item (any mod's) worth up to maxValue that is not in items yet, or null. */
    private static SpecialItemSpecAPI pickColonyItem(float maxValue, LinkedHashMap<String, Integer> items, Random random) {
        WeightedRandomPicker<SpecialItemSpecAPI> picker = new WeightedRandomPicker<>(random);
        for (SpecialItemSpecAPI spec : Global.getSettings().getAllSpecialItemSpecs()) {
            if (!spec.hasTag("colony_item") || spec.getBasePrice() <= 0f || spec.getBasePrice() > maxValue) continue;
            if (items.containsKey(RetrievalContract.SPECIAL + spec.getId())) continue;
            picker.add(spec);
        }
        return picker.pick();
    }

    private static boolean commodityExists(String id) {
        try {
            return Global.getSettings().getCommoditySpec(id) != null;
        } catch (RuntimeException e) {
            return false;
        }
    }
}
