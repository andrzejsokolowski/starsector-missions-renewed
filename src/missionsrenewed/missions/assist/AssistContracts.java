package missionsrenewed.missions.assist;

import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.ids.Ranks;
import missionsrenewed.Settings;
import missionsrenewed.missions.Hassle;
import missionsrenewed.missions.MissionFamily;
import missionsrenewed.missions.Places;
import missionsrenewed.missions.combat.CombatContracts;
import missionsrenewed.missions.combat.EnemyFleets;
import missionsrenewed.tiers.Tier;

import java.util.Random;

/**
 * Builds assist offers (1.4.0): fight alongside a fleet of the client's faction, attacking an enemy fleet or holding
 * against one. Mostly in the client's own system (author, 2026-12-12: "You can spawn some fleets in-system as to not
 * make every mission based on travelling").
 */
public final class AssistContracts {

    /** Share of assist jobs set in the client's own system when it can hold one. */
    private static final float HOME_CHANCE = 0.8f;
    private static final float ADVANCE_SHARE = 0.1f;
    private static final float PENALTY_SHARE = 0.25f;

    private AssistContracts() {}

    /** Not at the player's own colonies, and only for a faction that has ships of its own. */
    public static boolean canOffer(MarketAPI market) {
        if (market == null || market.isPlayerOwned()) return false;
        FactionAPI faction = market.getFaction();
        return faction != null && !Factions.PLAYER.equals(faction.getId())
                && faction.getKnownShips() != null && !faction.getKnownShips().isEmpty();
    }

    public static AssistContract build(MarketAPI origin, Tier tier, Random random) {
        if (!canOffer(origin)) return null;
        // The enemy must be at war with the client, or the two fleets would not fight.
        String enemy = EnemyFleets.pickEnemy(tier.level, origin.getFaction(), true, random);
        if (enemy == null) return null;
        StarSystemAPI system = Places.rollHomeSystem(origin, HOME_CHANCE, random);
        if (system == null) system = Places.pickSystem(origin, 2f, 6f + 3f * tier.level, false, random);
        if (system == null) return null;
        SectorEntityToken anchor = Places.pickQuietPlanet(system, random);
        if (anchor == null) return null;

        int kind = random.nextBoolean() ? AssistContract.ATTACK : AssistContract.DEFEND;
        // The enemy is bigger than a combat target (110 to 140 percent of the tier's DP), the client's fleet 40 to 70
        // percent of the enemy: together with a fleet of the tier the player's side has the edge, without it the
        // client's fleet loses.
        float strength = tier.rollDeployment(random) * Settings.strengthMult();
        int enemyDeployment = Math.max(6, Math.round(strength * (1.1f + 0.3f * random.nextFloat())));
        int friendlyDeployment = Math.max(6, Math.round(enemyDeployment * (0.4f + 0.3f * random.nextFloat())));

        int hassle = Hassle.pay(tier, Places.lightYears(origin.getPrimaryEntity(), anchor), MissionFamily.ASSIST);
        int pay = Places.roundTo(tier.rollReward(random) * CombatContracts.payShare(tier.level) * Settings.rewardMult()
                * Settings.payMult(MissionFamily.ASSIST), 500);
        int advance = Places.roundTo(pay * ADVANCE_SHARE, 500);
        pay += hassle;
        int penalty = Places.roundTo(pay * PENALTY_SHARE, 500);
        float days = (float) Math.ceil(Math.max(30f, Places.tripDays(origin.getPrimaryEntity().getLocationInHyperspace(),
                system.getLocation()) * 2f + 30f));

        PersonAPI client = origin.getFaction().createRandomPerson(random);
        client.setRankId(Ranks.CITIZEN);
        client.setPostId(Ranks.POST_FLEET_COMMANDER);
        AssistContract contract = new AssistContract(tier.level, client, origin, anchor, kind, enemy, enemyDeployment,
                friendlyDeployment, random.nextLong(), advance, pay - advance, penalty, days);
        contract.withHassle(hassle);
        return contract;
    }
}
