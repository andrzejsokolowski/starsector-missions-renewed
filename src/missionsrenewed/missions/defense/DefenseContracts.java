package missionsrenewed.missions.defense;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.impl.campaign.ids.Ranks;
import com.fs.starfarer.api.util.Misc;
import com.fs.starfarer.api.util.WeightedRandomPicker;
import missionsrenewed.Settings;
import missionsrenewed.missions.Hassle;
import missionsrenewed.missions.MissionFamily;
import missionsrenewed.missions.Places;
import missionsrenewed.missions.combat.CombatContracts;
import missionsrenewed.missions.combat.EnemyFleets;
import missionsrenewed.tiers.Tier;

import java.util.Random;

/** Builds defense offers: a market of the client's faction near the bar, an attack on a known day. */
public final class DefenseContracts {

    private static final float ADVANCE_SHARE = 0.1f;
    private static final float PENALTY_SHARE = 0.25f;
    /** Days on top of the round trip before the contract runs out. */
    private static final float SPARE_DAYS = 30f;

    private DefenseContracts() {}

    public static DefenseContract build(MarketAPI origin, Tier tier, Random random) {
        // Only markets with a station (author, 2026-12-12, as More Military Missions does). Often one in the client's
        // own system (1.4.0, Places.homeChance); otherwise any within 12 + 3 x tier LY.
        WeightedRandomPicker<MarketAPI> home = new WeightedRandomPicker<>(random);
        WeightedRandomPicker<MarketAPI> targets = new WeightedRandomPicker<>(random);
        float maxLY = 12f + 3f * tier.level;
        for (MarketAPI market : Global.getSector().getEconomy().getMarketsCopy()) {
            if (market.isHidden() || !market.isInEconomy() || market.isPlayerOwned() || market.getPrimaryEntity() == null) continue;
            if (market.getFaction() != origin.getFaction() || market.getSize() < 3) continue;
            if (Misc.getStationIndustry(market) == null) continue;
            if (Misc.getDistanceLY(origin.getPrimaryEntity(), market.getPrimaryEntity()) > maxLY) continue;
            targets.add(market, market.getSize());
            if (origin.getStarSystem() != null && market.getStarSystem() == origin.getStarSystem()) home.add(market, market.getSize());
        }
        boolean stayHome = random.nextFloat() < Places.homeChance(tier.level);
        MarketAPI target = stayHome && !home.isEmpty() ? home.pick() : targets.pick();
        if (target == null) return null;

        String enemy = EnemyFleets.pickEnemy(tier.level, origin.getFaction(), true, random);
        if (enemy == null) return null;
        int deployment = Math.max(6, Math.round(tier.rollDeployment(random) * Settings.strengthMult()));

        int hassle = Hassle.pay(tier, Places.lightYears(origin.getPrimaryEntity(), target.getPrimaryEntity()), MissionFamily.DEFENSE);
        int reward = Places.roundTo(tier.rollReward(random) * CombatContracts.payShare(tier.level) * Settings.rewardMult()
                * Settings.payMult(MissionFamily.DEFENSE), 500);
        int advance = Places.roundTo(reward * ADVANCE_SHARE, 500);
        reward += hassle;
        int penalty = Places.roundTo(reward * PENALTY_SHARE, 500);
        float trip = Places.tripDays(origin.getPrimaryEntity().getLocationInHyperspace(),
                target.getPrimaryEntity().getLocationInHyperspace());
        float days = (float) Math.ceil(Math.max(30f, trip * 2f + SPARE_DAYS));

        PersonAPI client = origin.getFaction().createRandomPerson(random);
        client.setRankId(Ranks.CITIZEN);
        client.setPostId(Ranks.POST_STATION_COMMANDER);
        DefenseContract contract = new DefenseContract(tier.level, client, origin, target, enemy, deployment, random.nextLong(), 0f,
                advance, reward - advance, penalty, days);
        contract.withHassle(hassle);
        return contract;
    }
}
