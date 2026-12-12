package missionsrenewed.missions.assist;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.BattleAPI;
import com.fs.starfarer.api.campaign.CampaignEventListener.FleetDespawnReason;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.FleetAssignment;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.TextPanelAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.listeners.FleetEventListener;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.ui.SectorMapAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import missionsrenewed.missions.ContractIntel;
import missionsrenewed.missions.Places;
import missionsrenewed.missions.combat.EnemyFleets;
import missionsrenewed.missions.combat.FleetPreview;

import java.awt.Color;
import java.util.Random;

/**
 * Fight alongside a fleet of the client's faction (author, 2026-12-12). Two kinds:
 * <ul>
 * <li>Attack: an enemy fleet sits near a planet; the client's fleet waits a little way off for the player. When the
 * player joins it, it moves on the enemy and the fight starts.</li>
 * <li>Defend: the client's fleet holds near a planet with an enemy fleet circling out of range. When the player
 * reaches the client's fleet, the enemy attacks.</li>
 * </ul>
 * Both fleets spawn on signing and keep out of everyone else's way until then (EnemyFleets.holdQuiet), so patrols
 * in a colonised system do not fight them first. Done when the player has fought the enemy and it is destroyed or down
 * to a quarter of its DP. The client's fleet destroyed while the enemy still stands, or the deadline: failed. The
 * enemy beaten without the player, or gone for another reason: void.
 */
public class AssistContract extends ContractIntel implements FleetEventListener {

    public static final int ATTACK = 0, DEFEND = 1;

    private static final String IMPORTANT_REASON = "missions_renewed_assist";
    private static final float BEATEN_SHARE = 0.25f;
    /** How close the player comes to the client's fleet (or the enemy) before the fight starts. */
    private static final float START_RANGE = 1600f;
    /** How far the client's fleet waits from the enemy in an attack, and the enemy circles from it in a defense. */
    private static final float STANDOFF = 2600f;

    private final MarketAPI origin;
    private final SectorEntityToken anchor;
    private final int kind;
    private final String enemyKey;
    private final int enemyDeployment;
    private final int friendlyDeployment;
    private final long seed;

    private CampaignFleetAPI enemy;
    private CampaignFleetAPI friendly;
    private float startEnemyDeployment;
    private boolean started;
    private boolean playerFought;
    private boolean spawnFailed;
    private boolean friendlyLost;
    /** The enemy fleet built for the offer, not yet in space. Rebuilt from the seed after a reload. */
    private transient CampaignFleetAPI prepared;

    AssistContract(int tier, PersonAPI client, MarketAPI origin, SectorEntityToken anchor, int kind, String enemyKey,
                   int enemyDeployment, int friendlyDeployment, long seed, int advance, int onSuccess, int penalty,
                   float durationDays) {
        super(tier, client, advance, onSuccess, penalty, durationDays);
        this.origin = origin;
        this.anchor = anchor;
        this.kind = kind;
        this.enemyKey = enemyKey;
        this.enemyDeployment = enemyDeployment;
        this.friendlyDeployment = friendlyDeployment;
        this.seed = seed;
    }

    private String place() {
        return anchor.getName() + " in the " + Places.systemName(anchor);
    }

    private String side() {
        return getClientFaction().getDisplayName();
    }

    private CampaignFleetAPI prepared() {
        if (prepared == null) {
            prepared = EnemyFleets.build(enemyKey, tier, enemyDeployment, anchor, EnemyFleets.ANONYMOUS_NAME, new Random(seed));
        }
        return prepared;
    }

    @Override
    protected MarketAPI clientMarket() {
        return origin;
    }

    @Override
    protected String contactType() {
        return Tags.CONTACT_MILITARY;
    }

    // ----- running -----

    @Override
    protected void onAccepted(TextPanelAPI text) {
        CampaignFleetAPI builtEnemy = prepared();
        prepared = null;
        CampaignFleetAPI builtFriend = EnemyFleets.buildFriendly(factionId, tier, friendlyDeployment, anchor, new Random(seed + 2));
        if (builtEnemy == null || builtFriend == null) {
            spawnFailed = true;
            return;
        }
        Random random = new Random(seed + 1);
        LocationAPI where = anchor.getContainingLocation();
        float hold = durationDays + 30f;

        float orbit = anchor.getRadius() + 300f;
        float angle = random.nextFloat() * 360f;
        float sx = anchor.getLocation().x + (float) Math.cos(Math.toRadians(angle)) * orbit;
        float sy = anchor.getLocation().y + (float) Math.sin(Math.toRadians(angle)) * orbit;
        // The other fleet waits STANDOFF further out on the same line, on the side facing the client's market when it
        // is in this system, so the player meets it first.
        float facing = angle;
        if (origin.getPrimaryEntity() != null && origin.getPrimaryEntity().getContainingLocation() == where) {
            facing = Misc.getAngleInDegrees(anchor.getLocation(), origin.getPrimaryEntity().getLocation());
        }
        float ox = sx + (float) Math.cos(Math.toRadians(facing)) * STANDOFF;
        float oy = sy + (float) Math.sin(Math.toRadians(facing)) * STANDOFF;

        CampaignFleetAPI atPlanet = kind == ATTACK ? builtEnemy : builtFriend;
        CampaignFleetAPI outside = kind == ATTACK ? builtFriend : builtEnemy;
        where.addEntity(atPlanet);
        atPlanet.setLocation(sx, sy);
        atPlanet.addAssignment(kind == ATTACK ? FleetAssignment.ORBIT_AGGRESSIVE : FleetAssignment.ORBIT_PASSIVE, anchor, hold,
                kind == ATTACK ? "lying in wait" : "holding position");
        where.addEntity(outside);
        outside.setLocation(ox, oy);
        outside.addAssignment(FleetAssignment.HOLD, where.createToken(ox, oy), hold,
                kind == ATTACK ? "waiting for you" : "circling out of range");
        for (CampaignFleetAPI fleet : new CampaignFleetAPI[] {builtEnemy, builtFriend}) {
            EnemyFleets.holdQuiet(fleet);
            fleet.addAssignment(FleetAssignment.GO_TO_LOCATION_AND_DESPAWN, anchor, 30f);
            fleet.addEventListener(this);
        }
        enemy = builtEnemy;
        friendly = builtFriend;
        startEnemyDeployment = Math.max(1f, EnemyFleets.deployment(enemy));
        Misc.makeImportant(friendly, IMPORTANT_REASON);
    }

    @Override
    protected boolean shouldCancel() {
        return spawnFailed;
    }

    @Override
    protected void advanceImpl(float amount) {
        super.advanceImpl(amount);
        if (!isActive()) return;
        if (friendlyLost) {
            end(State.FAILED, null);
            return;
        }
        if (started || enemy == null || friendly == null || enemy.getContainingLocation() == null) return;
        CampaignFleetAPI player = Global.getSector().getPlayerFleet();
        if (player == null || player.getContainingLocation() != enemy.getContainingLocation()) return;
        boolean near = Misc.getDistance(player.getLocation(), friendly.getLocation()) <= START_RANGE
                || Misc.getDistance(player.getLocation(), enemy.getLocation()) <= START_RANGE;
        if (near) startFight();
    }

    /** Wakes both fleets and sends the attacker at the other. */
    private void startFight() {
        started = true;
        float days = Math.max(5f, durationDays - elapsedDays);
        EnemyFleets.wake(enemy);
        EnemyFleets.wake(friendly);
        Misc.makeUnimportant(friendly, IMPORTANT_REASON);
        Misc.makeImportant(enemy, IMPORTANT_REASON);
        CampaignFleetAPI attacker = kind == ATTACK ? friendly : enemy;
        CampaignFleetAPI target = kind == ATTACK ? enemy : friendly;
        attacker.clearAssignments();
        attacker.addAssignment(FleetAssignment.INTERCEPT, target, days, "attacking");
        attacker.addAssignment(FleetAssignment.GO_TO_LOCATION_AND_DESPAWN, anchor, 30f);
        Global.getSector().getCampaignUI().addMessage(kind == ATTACK
                        ? "The " + side() + " fleet near " + anchor.getName() + " is moving on the enemy."
                        : "The enemy fleet near " + anchor.getName() + " is moving to attack.",
                Misc.getNegativeHighlightColor());
    }

    private boolean enemyBeaten() {
        return enemy == null || enemy.isEmpty() || EnemyFleets.deployment(enemy) <= startEnemyDeployment * BEATEN_SHARE;
    }

    @Override
    public void reportBattleOccurred(CampaignFleetAPI f, CampaignFleetAPI primaryWinner, BattleAPI battle) {
        if (!isActive()) return;
        if (f == enemy) {
            if (battle.isPlayerInvolved()) playerFought = true;
            if (!started) startFight();
            if (enemyBeaten()) end(playerFought ? State.COMPLETED : State.CANCELLED, null);
        } else if (f == friendly) {
            if (!started) startFight();
            if (f.isEmpty() && !enemyBeaten()) friendlyLost = true;
        }
    }

    @Override
    public void reportFleetDespawnedToListener(CampaignFleetAPI f, FleetDespawnReason reason, Object param) {
        if (!isActive()) return;
        if (f == enemy) {
            if (reason == FleetDespawnReason.DESTROYED_BY_BATTLE && playerFought) end(State.COMPLETED, null);
            else end(State.CANCELLED, null);
        } else if (f == friendly) {
            // Wiped out while the enemy still stands: failed on the next update, unless this same battle beat the enemy.
            if (reason == FleetDespawnReason.DESTROYED_BY_BATTLE) friendlyLost = true;
            else if (!started) end(State.CANCELLED, null);
        }
    }

    @Override
    protected void onEnded(State result) {
        for (CampaignFleetAPI fleet : new CampaignFleetAPI[] {enemy, friendly}) {
            if (fleet == null) continue;
            Misc.makeUnimportant(fleet, IMPORTANT_REASON);
            if (fleet.getContainingLocation() == null || fleet.getBattle() != null || fleet.isEmpty()) continue;
            if (fleet == friendly && result == State.COMPLETED) {
                // The client's fleet heads home after a won fight.
                EnemyFleets.wake(fleet);
                fleet.clearAssignments();
                SectorEntityToken home = origin.getPrimaryEntity();
                fleet.addAssignment(FleetAssignment.GO_TO_LOCATION_AND_DESPAWN,
                        home != null && home.getContainingLocation() == fleet.getContainingLocation() ? home : anchor, 30f);
            } else if (result != State.COMPLETED) {
                fleet.despawn(FleetDespawnReason.OTHER, null);
            }
        }
    }

    @Override
    protected void testComplete() {
        for (CampaignFleetAPI fleet : new CampaignFleetAPI[] {enemy, friendly}) {
            if (fleet != null && fleet.getBattle() == null && fleet.getContainingLocation() != null) {
                Misc.makeUnimportant(fleet, IMPORTANT_REASON);
                fleet.despawn(FleetDespawnReason.OTHER, null);
            }
        }
        enemy = null;
        friendly = null;
        end(State.COMPLETED, null);
    }

    // ----- offer -----

    @Override
    public void addOfferText(TextPanelAPI text) {
        if (kind == ATTACK) {
            text.addPara("\"We tracked the fleet that has been hitting our traffic to " + place() + ". I have ships ready to go "
                    + "in, but not enough to be sure of it.\"");
            text.addPara("\"Meet my fleet near " + anchor.getName() + ". The moment you join up, we hit them together. You have "
                    + Math.round(durationDays) + " days.\"");
        } else {
            text.addPara("\"One of our fleets is holding near " + place() + ", and a hostile fleet is circling just out of "
                    + "range, waiting for an opening. Ours won't win that fight alone.\"");
            text.addPara("\"Get out there and stand with them. They'll strike the moment you arrive, so come ready. You have "
                    + Math.round(durationDays) + " days.\"");
        }
    }

    @Override
    public void addOfferTerms(TooltipMakerAPI info) {
        Color h = Misc.getHighlightColor();
        info.addPara(kind == ATTACK ? "Job: attack an enemy fleet with the %s" : "Job: defend the %s against an enemy fleet",
                0f, h, side() + " fleet");
        info.addPara("Location: near %s, %s", 0f, h, place(), Places.howFar(origin.getPrimaryEntity(), anchor));
        info.addPara("Your side: %s, about %s DP", 0f, h, side() + " fleet",
                "" + Math.max(10, Math.round(friendlyDeployment / 10f) * 10));
        info.addPara("Deadline: %s days", 0f, h, "" + Math.round(durationDays));
        FleetPreview.add(info, prepared(), getClientFaction().getBaseUIColor(), 10f);
        addTerms(info, 10f);
    }

    @Override
    public String signText() {
        return "You sign. " + client.getNameString() + " sends the fleet's position to your flagship.";
    }

    // ----- intel screen -----

    @Override
    protected String getJobName() {
        return "Assist Contract";
    }

    @Override
    public String getIcon() {
        return Global.getSettings().getSpriteName("intel", "fleet_log");
    }

    @Override
    public SectorEntityToken getMapLocation(SectorMapAPI map) {
        return anchor;
    }

    @Override
    protected void addJobBullets(TooltipMakerAPI info, Color tc, float pad) {
        Color h = Misc.getHighlightColor();
        if (!started) {
            info.addPara("Join the %s fleet near %s", pad, tc, h, side(), anchor.getName());
        } else {
            info.addPara("Beat the enemy fleet near %s", pad, tc, h, anchor.getName());
        }
    }

    @Override
    protected void addDescriptionTop(TooltipMakerAPI info, float width) {
        info.addImage(client.getPortraitSprite(), width, 80f, 10f);
        info.addPara(client.getNameString() + " of " + origin.getName() + " wants you to "
                + (kind == ATTACK ? "join the attack on an enemy fleet" : "help a " + side() + " fleet hold against an enemy fleet")
                + " near " + place() + ".", 10f);
    }

    @Override
    protected String endText() {
        switch (state) {
            case COMPLETED: return "The enemy fleet near " + anchor.getName() + " is beaten.";
            case FAILED: return friendlyLost ? "The " + side() + " fleet near " + anchor.getName() + " was destroyed."
                    : "You never joined the " + side() + " fleet near " + anchor.getName() + " before the contract ran out.";
            case CANCELLED: return "The fight near " + anchor.getName() + " ended without you. The contract is void.";
            default: return super.endText();
        }
    }
}
