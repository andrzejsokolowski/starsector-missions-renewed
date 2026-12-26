package missionsrenewed.tiers;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.CargoAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import missionsrenewed.Settings;
import missionsrenewed.missions.MissionFamily;

import java.util.List;
import java.util.function.ToDoubleFunction;

/**
 * Where the player stands on the tier table, so the bar roll can lean toward jobs that fit.
 *
 * Since 1.5.0 each job type is measured by what it needs (author, 2026-12-25; see forJob): investments by credits,
 * hauling by cargo space, fuel runs by tanks, crew transport by berths, marine operations by marines, fights by
 * warships. The rest (ship leads and deals, salvage leads, retrievals) use the blend below.
 *
 * The blend has three measures: the fleet's total deployment points (not mothballed) against deploymentPoints min, colony
 * income per month against reward min, credits on hand against stake min. Each is placed smoothly on the table
 * (400k income sits a quarter of the way from tier 5's 300k to tier 6's 700k: 5.25) and the three are blended by
 * weight, fleet 50, income 30, credits 20 by default (LunaLib mr_tierWeight*, Andrzej 2026-11-15: fleet strength
 * matters most, but a rich administrator who just lost half his fleet still won't take a 50k job). Before 0.9.0
 * the highest of the three won.
 */
public final class PlayerTier {

    private PlayerTier() {}

    /** The player's tier for this job type, or -1 when there is no sector or no table (title screen, broken file). */
    public static int estimate(MissionFamily family) {
        float value = forJob(family);
        return value < 0f ? -1 : Math.round(value);
    }

    /** Where the player stands for this job type, from 0 to 7, or -1 when there is no sector or no table. */
    public static float forJob(MissionFamily family) {
        if (Global.getSector() == null || TierTable.all().isEmpty()) return -1f;
        switch (family) {
            case INVESTMENT: return 0.8f * credits() + 0.2f * income();
            case HAULING: return cargoSpace();
            case FUEL_RUN: return fuelTanks();
            case CREW_TRANSPORT:
            case EVACUATION: return berths();
            case MARINES: return marines();
            // The player buys the goods, then carries them.
            case STATION_REPAIR:
            case CONTRIBUTION: return 0.5f * cargoSpace() + 0.5f * credits();
            // Carries cargo past a possible ambush.
            case EXPEDITION: return 0.7f * cargoSpace() + 0.3f * warships();
            case COMBAT:
            case DEFENSE:
            case ASSIST:
            case CONQUEST: return 0.9f * warships() + 0.05f * income() + 0.05f * credits();
            default: return blended();
        }
    }

    private static CargoAPI cargo() {
        CampaignFleetAPI fleet = Global.getSector().getPlayerFleet();
        return fleet == null ? null : fleet.getCargo();
    }

    /** Places a value on the table by one column's minimums. */
    private static float place(float value, ToDoubleFunction<Tier> min) {
        List<Tier> tiers = TierTable.all();
        float[] mins = new float[tiers.size()];
        for (int i = 0; i < mins.length; i++) mins[i] = (float) min.applyAsDouble(tiers.get(i));
        return smooth(value, mins);
    }

    /** DP of the warships only (1.4.2): freighters, tankers and other civilian hulls do not fight. */
    private static float warships() {
        float deployment = 0f;
        CampaignFleetAPI fleet = Global.getSector().getPlayerFleet();
        if (fleet != null) {
            for (FleetMemberAPI member : fleet.getFleetData().getMembersListCopy()) {
                if (!member.isMothballed() && !member.isCivilian()) deployment += member.getHullSpec().getSuppliesToRecover();
            }
        }
        return place(deployment, tier -> tier.deploymentMin);
    }

    private static float income() {
        float income = 0f;
        for (MarketAPI market : Global.getSector().getEconomy().getMarketsCopy()) {
            if (market.isPlayerOwned()) income += market.getNetIncome();
        }
        return place(income, tier -> tier.rewardMin);
    }

    private static float credits() {
        CargoAPI cargo = cargo();
        return place(cargo == null ? 0f : cargo.getCredits().get(), tier -> tier.stakeMin);
    }

    /** Total holds, not free space, so a full hold does not shrink the offers. The same for tanks and berths. */
    private static float cargoSpace() {
        CargoAPI cargo = cargo();
        return place(cargo == null ? 0f : cargo.getMaxCapacity(), tier -> tier.cargoMin);
    }

    private static float fuelTanks() {
        CargoAPI cargo = cargo();
        return place(cargo == null ? 0f : cargo.getMaxFuel(), tier -> tier.fuelMin);
    }

    /** Crew quarters beyond the crew the ships need to run: only those can ever hold passengers. */
    private static float spareBerths() {
        CargoAPI cargo = cargo();
        if (cargo == null) return 0f;
        float needed = 0f;
        for (FleetMemberAPI member : Global.getSector().getPlayerFleet().getFleetData().getMembersListCopy()) {
            if (!member.isMothballed()) needed += member.getMinCrew();
        }
        return Math.max(0f, cargo.getMaxPersonnel() - needed);
    }

    private static float berths() {
        return place(spareBerths(), tier -> tier.crewMin);
    }

    /** Marines aboard, plus half of the berths that could still take more. */
    private static float marines() {
        CargoAPI cargo = cargo();
        if (cargo == null) return 0f;
        float aboard = cargo.getMarines();
        return place(aboard + 0.5f * Math.max(0f, spareBerths() - aboard), tier -> tier.marinesMin);
    }

    /** The weighted blend from 0 to 7. */
    private static float blended() {
        float wFleet = Settings.tierWeightFleet(), wIncome = Settings.tierWeightIncome(), wCredits = Settings.tierWeightCredits();
        float total = wFleet + wIncome + wCredits;
        if (total <= 0f) {
            wFleet = 1f;
            total = 1f;
        }
        return (wFleet * warships() + wIncome * income() + wCredits * credits()) / total;
    }

    /**
     * Where a value sits on the table: the highest tier whose minimum it reaches, plus how far it is toward the next
     * tier's minimum. 0 below tier 1's minimum, at most the top tier.
     */
    static float smooth(float value, float[] mins) {
        int top = mins.length - 1;
        for (int t = top; t >= 1; t--) {
            if (value < mins[t]) continue;
            if (t == top) return top;
            float span = mins[t + 1] - mins[t];
            float frac = span > 0f ? (value - mins[t]) / span : 0f;
            return t + Math.max(0f, Math.min(1f, frac));
        }
        float span = mins.length > 1 ? mins[1] - mins[0] : 0f;
        if (span <= 0f || value <= mins[0]) return 0f;
        return Math.max(0f, Math.min(1f, (value - mins[0]) / span));
    }

    /**
     * How fast the chance drops beyond one tier away, for the LunaLib "Focus on your tier" setting (0 to 10): 0.15 x
     * focus. The default 7 gives 1.05.
     */
    public static float pull(int focus) {
        int f = Math.max(0, Math.min(10, focus));
        return 0.15f * f;
    }

    /**
     * How likely a tier is for a player at playerTier (1.4.2, author 2026-12-12: "Equal chances for Your tier +/- 1,
     * smaller chance for your tier +/- 2 and basically no chance for +/- 3"): 1 for the player's tier and the tiers one
     * above and below, then e ^ -(pull x (distance - 1)^2). At the default (pull 1.05): two tiers away 0.35, three
     * away 0.015, four away almost nothing. A player at tier 3 with every tier open: about 27 percent each for tiers
     * 2, 3 and 4, 9 percent each for 1 and 5, under half a percent for 0 and 6. Never exactly 0, so a tier range set
     * far from the player still rolls something.
     *
     * 1.4.1 used 1 + pull x 0.25 ^ distance (half the contracts at the player's own tier: "overcorrected"); before
     * that 1 + lean at the player's tier and 1 + lean/2 next to it, which left tiers 5 to 7 at about 30 percent
     * together for a tier 1 player.
     */
    public static float leanMult(int tierLevel, int playerTier, float pull) {
        if (playerTier < 0 || pull <= 0f) return 1f;
        int beyond = Math.abs(tierLevel - playerTier) - 1;
        if (beyond <= 0) return 1f;
        return (float) Math.exp(-pull * beyond * beyond);
    }
}
