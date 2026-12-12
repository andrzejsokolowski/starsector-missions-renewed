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
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.ids.Ranks;
import com.fs.starfarer.api.util.WeightedRandomPicker;
import missionsrenewed.Settings;
import missionsrenewed.missions.MissionFamily;
import missionsrenewed.missions.Places;
import missionsrenewed.missions.combat.EnemyFleets;
import missionsrenewed.tiers.Tier;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Builds retrieval contracts (MSR-32). Per tier: a site drawn from retrieval.json's site pool, a random mix of items
 * from its item pool worth the tier's itemValue (author, 2026-12-07: beta cores low, alpha cores at 3 and 4, colony
 * items at 5, rarely an Omega core at 7), where the site is and who guards it.
 */
public final class RetrievalContracts {

    /** Advance on signing and the failure penalty on top of it, as shares of the pay. */
    private static final float ADVANCE_SHARE = 0.10f, PENALTY_SHARE = 0.40f;
    /** The item draw stops once less than this share of the rolled worth is left. */
    private static final float CLOSE_ENOUGH = 0.15f;

    private RetrievalContracts() {}

    public static RetrievalContract build(MarketAPI origin, Tier tier, Random random) {
        int level = tier.level;
        StarSystemAPI system = pickSystem(origin, level, random);
        if (system == null) return null;
        SectorEntityToken anchor = pickQuietPlanet(system, random);
        if (anchor == null) return null;
        RetrievalTable.SiteEntry site = pickSite(level, random);

        float pay = tier.rollReward(random) * Settings.rewardMult() * Settings.payMult(MissionFamily.RETRIEVAL);
        LinkedHashMap<String, Integer> items = new LinkedHashMap<>();
        if (level >= 7 && random.nextFloat() < RetrievalTable.omegaChance() && commodityExists(Commodities.OMEGA_CORE)) {
            items.put(RetrievalContract.COMMODITY + Commodities.OMEGA_CORE, 1);
            pay *= RetrievalTable.omegaPayMult();
        } else {
            pickItems(level, items, random);
        }
        if (items.isEmpty()) return null;

        int trip = Places.tripPay(tier, Places.lightYears(origin.getPrimaryEntity(), anchor), MissionFamily.RETRIEVAL);
        int total = Places.roundTo(pay, 500) + trip;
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
        RetrievalContract contract = new RetrievalContract(level, client, origin, anchor, site.id, site.kind, site.faction, items,
                guards, guardKey, guardDeployment, random.nextLong(), advance, total - advance, penalty, keepPenalty,
                Math.max(60f, days));
        contract.withTripPay(trip);
        return contract;
    }

    /** A site from the pool for this tier; a minor equipment cache when the pool has none that exists. */
    private static RetrievalTable.SiteEntry pickSite(int level, Random random) {
        WeightedRandomPicker<RetrievalTable.SiteEntry> picker = new WeightedRandomPicker<>(random);
        for (RetrievalTable.SiteEntry entry : RetrievalTable.sites()) {
            if (entry.usableAt(level)) picker.add(entry, entry.weight);
        }
        RetrievalTable.SiteEntry picked = picker.pick();
        if (picked != null) return picked;
        return new RetrievalTable.SiteEntry(Entities.EQUIPMENT_CACHE_SMALL, "cache", Factions.NEUTRAL, 0, 7, 1f, null);
    }

    /** One drawable item: its key, its worth and its share of the pool's weight. */
    private static final class Candidate {
        final String key;
        final float worth;
        final float weight;

        Candidate(String key, float worth, float weight) {
            this.key = key;
            this.worth = worth;
            this.weight = weight;
        }
    }

    /** Every item the pool offers at this tier, with its worth. A colony item entry shares its weight among the items. */
    private static List<Candidate> candidates(int level) {
        List<Candidate> result = new ArrayList<>();
        for (RetrievalTable.ItemEntry entry : RetrievalTable.items()) {
            if (!entry.usableAt(level)) continue;
            if ("commodity".equals(entry.type)) {
                if (!commodityExists(entry.id)) continue;
                float value = entry.worth >= 0f ? entry.worth : RetrievalTable.commodityWorth(entry.id);
                if (value > 0f) result.add(new Candidate(RetrievalContract.COMMODITY + entry.id, value, entry.weight));
            } else if ("special".equals(entry.type)) {
                float value = entry.worth >= 0f ? entry.worth : RetrievalTable.specialWorth(entry.id);
                if (value > 0f) result.add(new Candidate(RetrievalContract.SPECIAL + entry.id, value, entry.weight));
            } else {
                List<SpecialItemSpecAPI> vanilla = new ArrayList<>();
                List<SpecialItemSpecAPI> modded = new ArrayList<>();
                for (SpecialItemSpecAPI spec : Global.getSettings().getAllSpecialItemSpecs()) {
                    if (!spec.hasTag("colony_item") || spec.hasTag("no_drop") || spec.getBasePrice() <= 0f) continue;
                    (VANILLA_COLONY_ITEMS.contains(spec.getId()) ? vanilla : modded).add(spec);
                }
                // Other mods' colony items share moddedColonyShare of the entry's weight, so a big mod list does not
                // crowd out the game's own (16 modded against 14 in the author's mod list, most of them pricier).
                float share = vanilla.isEmpty() ? 1f : modded.isEmpty() ? 0f : RetrievalTable.moddedColonyShare();
                addColony(result, vanilla, entry.weight * (1f - share));
                addColony(result, modded, entry.weight * share);
            }
        }
        return result;
    }

    /**
     * The base game's colony items. Told apart by id, not by SpecialItemSpecAPI.getSourceMod: a mod that re-registers
     * them (Animated Items does, for its icons) would make them look modded.
     */
    private static final java.util.Set<String> VANILLA_COLONY_ITEMS = new java.util.HashSet<>(java.util.Arrays.asList(
            "corrupted_nanoforge", "pristine_nanoforge", "synchrotron", "orbital_fusion_lamp", "coronal_portal",
            "mantle_bore", "catalytic_core", "soil_nanites", "biofactory_embryo", "fullerene_spool", "plasma_dynamo",
            "cryoarithmetic_engine", "drone_replicator", "dealmaker_holosuite"));

    /** Adds the items with weight shared evenly, in id order so a seeded board draws the same items. */
    private static void addColony(List<Candidate> result, List<SpecialItemSpecAPI> specs, float weight) {
        if (specs.isEmpty() || weight <= 0f) return;
        specs.sort((a, b) -> a.getId().compareTo(b.getId()));
        for (SpecialItemSpecAPI spec : specs) {
            result.add(new Candidate(RetrievalContract.SPECIAL + spec.getId(), spec.getBasePrice(), weight / specs.size()));
        }
    }

    /**
     * A random mix worth about the tier's itemValue roll: items are drawn by weight among those that still fit what is
     * left, up to maxItems, until less than CLOSE_ENOUGH of the roll is left. AI cores can repeat; a colony item is
     * drawn at most once. When nothing fits at all, the cheapest item of the tier.
     */
    private static void pickItems(int level, LinkedHashMap<String, Integer> items, Random random) {
        List<Candidate> pool = candidates(level);
        if (pool.isEmpty()) return;
        float[] range = RetrievalTable.itemValue(level);
        float budget = range[0] + (range[1] - range[0]) * random.nextFloat();
        float left = budget;
        int max = RetrievalTable.maxItems(level);
        float mainFloor = Math.min(budget * RetrievalTable.mainItemShare(), RetrievalTable.mainItemFloorCap());
        for (int count = 0; count < max && left > budget * CLOSE_ENOUGH; count++) {
            WeightedRandomPicker<Candidate> picker = new WeightedRandomPicker<>(random);
            WeightedRandomPicker<Candidate> main = new WeightedRandomPicker<>(random);
            for (Candidate candidate : pool) {
                if (candidate.worth > left) continue;
                if (candidate.key.startsWith(RetrievalContract.SPECIAL) && items.containsKey(candidate.key)) continue;
                picker.add(candidate, candidate.weight);
                if (candidate.worth >= mainFloor) main.add(candidate, candidate.weight);
            }
            // The first draw is the main piece (an alpha core at tier 3, a nanoforge at tier 5) when one fits.
            Candidate picked = count == 0 && !main.isEmpty() ? main.pick() : picker.pick();
            if (picked == null) break;
            Integer had = items.get(picked.key);
            items.put(picked.key, had == null ? 1 : had + 1);
            left -= picked.worth;
        }
        if (items.isEmpty()) {
            Candidate cheapest = pool.get(0);
            for (Candidate candidate : pool) {
                if (candidate.worth < cheapest.worth) cheapest = candidate;
            }
            items.put(cheapest.key, 1);
        }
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

    /** What the items are worth for the "kept" penalty: the worth table for commodities, base price for specials. */
    static float worth(Map<String, Integer> items) {
        float total = 0f;
        for (Map.Entry<String, Integer> item : items.entrySet()) {
            String key = item.getKey();
            float each = key.startsWith(RetrievalContract.SPECIAL)
                    ? RetrievalTable.specialWorth(key.substring(RetrievalContract.SPECIAL.length()))
                    : RetrievalTable.commodityWorth(key.substring(RetrievalContract.COMMODITY.length()));
            total += each * item.getValue();
        }
        return total;
    }

    private static boolean commodityExists(String id) {
        try {
            return Global.getSettings().getCommoditySpec(id) != null;
        } catch (RuntimeException e) {
            return false;
        }
    }
}
