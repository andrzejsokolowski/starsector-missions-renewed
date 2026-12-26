package missionsrenewed.missions.ships;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.combat.ShipHullSpecAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.impl.campaign.ids.Ranks;
import com.fs.starfarer.api.util.WeightedRandomPicker;
import missionsrenewed.Settings;
import missionsrenewed.compat.Legends;
import missionsrenewed.missions.ContractIntel;
import missionsrenewed.missions.MissionFamily;
import missionsrenewed.missions.Places;
import missionsrenewed.tiers.Tier;
import missionsrenewed.tiers.TierTable;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;

/**
 * Builds ship deals: half the time a client wants one ship from the player's fleet, half the time sells one.
 * When the player has no ship that fits the tier, the deal is a sale. The tier goes by the money that changes hands
 * (TierTable.moneyFits), before the LunaLib pay multipliers. Until 1.5.1 it went by the ship's deployment points
 * (author, 2026-12-26: "How is this a tier 5 ship deal?", about a 30 DP ship for 61,500).
 */
public final class ShipDealContracts {

    /** A wanted ship pays its hull value times this, plus a little per tier, times its Starship Legends fame. */
    private static final float WANTED_MARKUP = 1.3f;
    /** A sale asks this share of the hull's value for a pristine ship. */
    private static final float SALE_PRICE_SHARE = 0.65f;
    /** Share of sales where the ship is pristine (Andrzej, 2026-11-12: pristine should be rare). */
    private static final float PRISTINE_CHANCE = 0.15f;
    /** Each D-mod takes this share of the hull's value off the price. */
    private static final float DMOD_DISCOUNT = 0.07f;

    private static final int MAX_DMODS = 4;

    private ShipDealContracts() {}

    /** Whether any ship deal exists at this tier: a ship in the player's fleet to buy, or one to sell. */
    public static boolean possible(int tier) {
        for (FleetMemberAPI member : Global.getSector().getPlayerFleet().getFleetData().getMembersListCopy()) {
            if (wantable(member, tier)) return true;
        }
        return Hulls.anyVariant(hull -> {
            for (int dMods = 0; dMods <= MAX_DMODS; dMods++) {
                if (salePriceFits(hull, dMods, tier)) return true;
            }
            return false;
        });
    }

    private static boolean wantable(FleetMemberAPI member, int tier) {
        if (member.isFlagship() || member.isFighterWing() || member.getHullSpec() == null) return false;
        return TierTable.moneyFits(tier, wantedPay(member, tier));
    }

    /** What a client pays for the ship, before the pay multipliers. */
    private static float wantedPay(FleetMemberAPI member, int tier) {
        return member.getHullSpec().getBaseValue() * (WANTED_MARKUP + 0.05f * tier) * Legends.payMult(Legends.fame(member));
    }

    private static int salePrice(ShipHullSpecAPI hull, int dMods) {
        return Places.roundTo(hull.getBaseValue() * (SALE_PRICE_SHARE - DMOD_DISCOUNT * dMods), 500);
    }

    /** Sales keep tier 0's minimum too: a hull priced near nothing is a mod's placeholder. */
    private static boolean salePriceFits(ShipHullSpecAPI hull, int dMods, int tier) {
        int price = salePrice(hull, dMods);
        return price >= TierTable.get(tier).rewardMin && TierTable.moneyFits(tier, price);
    }

    public static ContractIntel build(MarketAPI origin, Tier tier, Random random) {
        boolean wantedFirst = random.nextBoolean();
        ContractIntel first = wantedFirst ? wanted(origin, tier, random) : sale(origin, tier, random);
        if (first != null) return first;
        return wantedFirst ? sale(origin, tier, random) : wanted(origin, tier, random);
    }

    /** A ship from the player's fleet whose pay fits the tier, never the flagship. Better known ships are wanted more. */
    static ShipWantedContract wanted(MarketAPI origin, Tier tier, Random random) {
        WeightedRandomPicker<FleetMemberAPI> picker = new WeightedRandomPicker<>(random);
        for (FleetMemberAPI member : Global.getSector().getPlayerFleet().getFleetData().getMembersListCopy()) {
            if (!wantable(member, tier.level)) continue;
            picker.add(member, 1f + 2f * Legends.fame(member));
        }
        FleetMemberAPI member = picker.pick();
        if (member == null) return null;
        int fame = Legends.fame(member);
        int pay = Places.roundTo(wantedPay(member, tier.level)
                * Settings.rewardMult() * Settings.payMult(MissionFamily.SHIP_DEAL), 500);
        return new ShipWantedContract(tier.level, client(origin, Ranks.POST_TRADER, random), origin, member, fame, pay);
    }

    static ShipSaleContract sale(MarketAPI origin, Tier tier, Random random) {
        Set<String> own = new HashSet<>();
        for (String hullId : origin.getFaction().getKnownShips()) {
            try {
                ShipHullSpecAPI spec = Global.getSettings().getHullSpec(hullId);
                if (spec != null) own.add(spec.getBaseHullId());
            } catch (RuntimeException ignored) {
                // A hull a removed mod left in a faction's list.
            }
        }
        int dMods = 0;
        if (random.nextFloat() >= PRISTINE_CHANCE) {
            WeightedRandomPicker<Integer> count = new WeightedRandomPicker<>(random);
            count.add(1, 4f);
            count.add(2, 3f);
            count.add(3, 2f);
            count.add(MAX_DMODS, 1f);
            dMods = count.pick();
        }
        String variantId = pickForSale(tier.level, dMods, own, random);
        if (variantId == null) variantId = pickForSale(tier.level, dMods, null, random);
        // No ship costs this much in that condition: take the cleanest condition that has one.
        for (int d = 0; variantId == null && d <= MAX_DMODS; d++) {
            dMods = d;
            variantId = pickForSale(tier.level, d, null, random);
        }
        if (variantId == null) return null;
        int price = salePrice(Global.getSettings().getVariant(variantId).getHullSpec(), dMods);
        return new ShipSaleContract(tier.level, client(origin, Ranks.POST_ARMS_DEALER, random), origin, variantId,
                Hulls.sModsForTier(tier.level), dMods, random.nextLong(), Hulls.shipName(random), price);
    }

    private static String pickForSale(int tier, int dMods, Set<String> baseHulls, Random random) {
        return Hulls.pickVariant(hull -> salePriceFits(hull, dMods, tier), baseHulls, random);
    }

    private static PersonAPI client(MarketAPI origin, String post, Random random) {
        PersonAPI client = origin.getFaction().createRandomPerson(random);
        client.setRankId(Ranks.CITIZEN);
        client.setPostId(post);
        return client;
    }
}
