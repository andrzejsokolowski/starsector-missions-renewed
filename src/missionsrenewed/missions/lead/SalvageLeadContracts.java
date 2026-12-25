package missionsrenewed.missions.lead;

import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.impl.campaign.ids.Ranks;
import missionsrenewed.Settings;
import missionsrenewed.missions.Hassle;
import missionsrenewed.missions.MissionFamily;
import missionsrenewed.missions.Places;
import missionsrenewed.tiers.Tier;

import java.util.Random;

/** Builds salvage leads: a debris field in a far system, preferably uncolonised, loot by tier. */
public final class SalvageLeadContracts {

    /** Common goods in the field are worth this share of the tier's reward (times the LunaLib loot setting). */
    private static final float LOOT_SHARE = 0.5f;
    /** The lead costs this share of the tier's reward. */
    private static final float FEE_SHARE = 0.2f;

    private SalvageLeadContracts() {}

    public static SalvageLeadContract build(MarketAPI origin, Tier tier, Random random) {
        StarSystemAPI system = pickSystem(origin, tier.level, random);
        if (system == null) return null;
        SectorEntityToken anchor = Places.pickPlanet(system, random);
        if (anchor == null) return null;

        float reward = tier.rollReward(random) * Settings.rewardMult();
        // A far field holds more salvage: the hassle money of other jobs goes into the loot.
        int loot = Math.round(reward * LOOT_SHARE * Settings.payMult(MissionFamily.SALVAGE_LEAD))
                + Hassle.pay(tier, Places.lightYears(origin.getPrimaryEntity(), anchor), MissionFamily.SALVAGE_LEAD);
        int fee = Places.roundTo(reward * FEE_SHARE, 500);
        float radius = 250f + 50f * tier.level;
        float days = (float) Math.ceil(Places.tripDays(origin.getPrimaryEntity().getLocationInHyperspace(),
                system.getLocation()) * 2f + 45f);

        PersonAPI client = origin.getFaction().createRandomPerson(random);
        client.setRankId(Ranks.CITIZEN);
        client.setPostId(Ranks.POST_SPACER);
        int scavengers = Math.max(6, Math.round(tier.rollDeployment(random) * 0.25f * Settings.strengthMult()));
        return new SalvageLeadContract(tier.level, client, origin, anchor, loot, radius, random.nextLong(), fee, scavengers,
                Math.max(45f, days));
    }

    /**
     * Where the field lies (2026-12-12, closer at low tiers): tiers 0 and 1 the client's own system when it can hold a
     * contract, else up to 6 LY; tier 2 4 to 12 LY; from tier 3 6 to 12 + 4 x tier LY. Uncolonised systems first.
     */
    private static StarSystemAPI pickSystem(MarketAPI origin, int level, Random random) {
        StarSystemAPI own = origin.getStarSystem();
        if (level <= 1 && own != null && Places.usable(own) && Places.contractSafe(own)
                && Places.pickPlanet(own, new Random(0)) != null) {
            return own;
        }
        // From tier 2 the client's own system too, now and then (1.4.0).
        StarSystemAPI home = Places.rollHomeSystem(origin, Places.homeChance(level), random);
        if (home != null) return home;
        float minLY = level <= 1 ? 0f : level == 2 ? 4f : 6f;
        float maxLY = level <= 1 ? 6f : level == 2 ? 12f : 12f + 4f * level;
        StarSystemAPI system = Places.pickSystem(origin, minLY, maxLY, true, random);
        if (system == null) system = Places.pickSystem(origin, minLY, maxLY, false, random);
        if (system == null) system = Places.pickSystem(origin, 0f, 80f, false, random);
        return system;
    }
}
