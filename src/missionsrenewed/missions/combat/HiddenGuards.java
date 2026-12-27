package missionsrenewed.missions.combat;

import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.impl.campaign.rulecmd.salvage.FleetAdvanceScript;
import com.fs.starfarer.api.util.Misc;

/**
 * Guards that hide in a mission site (retrieval sites, famous derelicts, the debris field of a salvage lead) until the
 * player explores it (rulecmd/MRSiteGuards). They are never a fleet on the map: the patrols of a colonised system beat
 * them before the player came (author, 2026-12-27). Kept in the site's memory, not in the contract, because a salvage
 * lead is over once the field is found, and the game opens a debris field's dialog on a stand-in entity that only
 * shares the field's memory.
 */
public class HiddenGuards {

    /** Set on a site while guards hide in it; rules.csv (mr_siteGuardsMeet) reads it. */
    private static final String FLAG = "$missions_renewed_guards";
    private static final String DATA = "$missions_renewed_guardsData";

    private final SectorEntityToken site;
    /** EnemyFleets key of an anonymous fleet, or null for scavengers. */
    private final String enemyKey;
    private final int tier;
    private final int deployment;
    private final long seed;
    /** Built when the player first meets them. */
    private CampaignFleetAPI fleet;

    private HiddenGuards(SectorEntityToken site, String enemyKey, int tier, int deployment, long seed) {
        this.site = site;
        this.enemyKey = enemyKey;
        this.tier = tier;
        this.deployment = deployment;
        this.seed = seed;
    }

    /** Hides scavengers (enemyKey null) or an anonymous fleet in the site. */
    public static void hide(SectorEntityToken site, String enemyKey, int tier, int deployment, long seed) {
        site.getMemoryWithoutUpdate().set(DATA, new HiddenGuards(site, enemyKey, tier, deployment, seed));
        site.getMemoryWithoutUpdate().set(FLAG, true);
    }

    /** The guards hiding in this site, or null. */
    public static HiddenGuards at(SectorEntityToken site) {
        Object data = site == null ? null : site.getMemoryWithoutUpdate().get(DATA);
        return data instanceof HiddenGuards ? (HiddenGuards) data : null;
    }

    /** Whether the site is marked as guarded, also by a contract signed in 1.7.1, which kept the guards itself. */
    public static boolean waiting(SectorEntityToken site) {
        return site != null && site.getMemoryWithoutUpdate().getBoolean(FLAG);
    }

    /** No guards here any more: beaten, or the job is over. */
    public static void clear(SectorEntityToken site) {
        HiddenGuards guards = at(site);
        // The dialog's entity can be a stand-in; the script sits on the real one.
        if (guards != null) guards.site.removeScriptsOfClass(FleetAdvanceScript.class);
        site.getMemoryWithoutUpdate().unset(DATA);
        site.getMemoryWithoutUpdate().unset(FLAG);
    }

    /** The guards, ready to meet the player at the site. Null when they cannot be built. */
    public CampaignFleetAPI meet() {
        if (fleet == null) {
            fleet = enemyKey == null ? EnemyFleets.buildScavengers(tier, deployment, site, Misc.getRandom(seed, 5))
                    : EnemyFleets.build(enemyKey, tier, deployment, site, EnemyFleets.ANONYMOUS_NAME, Misc.getRandom(seed, 5));
            if (fleet == null) return null;
            fleet.clearAbilities();
        }
        fleet.setLocation(site.getLocation().x, site.getLocation().y);
        return fleet;
    }

    /** The player left them standing. After a fight they repair as days pass, as the game does with a site's own defenses. */
    public void remain(boolean fought) {
        if (fleet == null) return;
        fleet.clearAssignments();
        if (fought && !site.hasScriptOfClass(FleetAdvanceScript.class)) {
            fleet.setDoNotAdvanceAI(true);
            fleet.setContainingLocation(site.getContainingLocation());
            site.addScript(new FleetAdvanceScript(fleet));
        }
        // Far from any terrain; meet() brings them back to the site.
        fleet.setLocation(1000000f, 1000000f);
    }
}
