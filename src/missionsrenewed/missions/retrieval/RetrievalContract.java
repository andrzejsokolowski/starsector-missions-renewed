package missionsrenewed.missions.retrieval;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignEventListener.FleetDespawnReason;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.CargoAPI;
import com.fs.starfarer.api.campaign.CargoAPI.CargoItemType;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.SpecialItemData;
import com.fs.starfarer.api.campaign.SpecialItemSpecAPI;
import com.fs.starfarer.api.campaign.TextPanelAPI;
import com.fs.starfarer.api.campaign.comm.IntelInfoPlugin;
import com.fs.starfarer.api.campaign.econ.CommoditySpecAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.listeners.ExtraSalvageShownListener;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.impl.campaign.procgen.SalvageEntityGenDataSpec;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.impl.campaign.procgen.themes.BaseThemeGenerator;
import com.fs.starfarer.api.impl.campaign.rulecmd.salvage.FleetAdvanceScript;
import com.fs.starfarer.api.impl.campaign.rulecmd.salvage.special.BaseSalvageSpecial;
import com.fs.starfarer.api.ui.SectorMapAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import missionsrenewed.missions.ContractIntel;
import missionsrenewed.missions.Places;
import missionsrenewed.missions.combat.EnemyFleets;

import java.awt.Color;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Retrieval (MSR-32): the client wants items back (AI cores, colony items, rarely an Omega core) that sit in the
 * salvage of a cache or a derelict station near a planet. Signing puts the site in place with the items as extra
 * salvage, plus the site's own normal salvage, which the player keeps either way. Guards: none, scavengers or an
 * anonymous fleet, by tier. They hide in the site until the player explores it (MRSiteGuards), never a fleet on the map:
 * patrols of a colonised system beat one before the player came (author, 2026-12-27).
 *
 * Salvaging the site shows the items in the loot screen (ExtraSalvageShownListener). From then the client's mission
 * board has a "Hand over" line (RetrievalHandOverBarEvent), which pays. Docking alone never hands anything over, so
 * keeping the items stays the player's choice: the intel's "Keep" button, or letting the deadline pass, costs the
 * penalty and standing with the client, and the items stay in the player's cargo.
 */
public class RetrievalContract extends ContractIntel implements ExtraSalvageShownListener {

    private static final String IMPORTANT_REASON = "missions_renewed_retrieval";
    private static final Object UPDATE_RETRIEVED = new String("mr_retrieved");

    /** Set on a site while guards hide in it; rules.csv (mr_siteGuardsMeet) reads it. */
    public static final String GUARDS_KEY = "$missions_renewed_guards";

    static final int GUARDS_NONE = 1, GUARDS_SCAVENGERS = 2, GUARDS_FLEET = 3;

    /** Item keys: "commodity:<id>" or "special:<id>". */
    static final String COMMODITY = "commodity:", SPECIAL = "special:";

    /** Extra drop rolls on top of the site's own salvage, per tier: {drop group, chances}. */
    private static final Object[][][] EXTRA_DROPS = {
            {}, {}, {}, {},
            {{"rare_tech_low", 1}},
            {{"ai_cores3", 2}, {"rare_tech", 1}},
            {{"ai_cores3", 3}, {"rare_tech", 2}, {"blueprints", 1}},
            {{"ai_cores3", 4}, {"rare_tech", 3}, {"blueprints", 2}, {"high_weapons2", 1}},
    };

    private final MarketAPI origin;
    private final SectorEntityToken anchor;
    /** Salvage entity id of the site (retrieval.json's site pool). */
    private final String siteType;
    /** What the client says about it: cache, probe, ship, mining, habitat, research, mothership. */
    private final String siteKind;
    private final String siteFaction;
    /** What the client wants back, in order: item key to count. */
    private final LinkedHashMap<String, Integer> items;
    private final int guards;
    /** EnemyFleets key of a guard fleet, or null. */
    private final String guardKey;
    private final int guardDeployment;
    private final long seed;
    /**
     * What breaking the contract costs once the items are out (kept, or not handed over by the deadline): the advance
     * plus what the items are worth, so keeping them is a real price. Never retrieved costs the normal penalty.
     */
    private final int keepPenalty;

    private SectorEntityToken site;
    /** Contracts signed before 1.7.1: guards flying at the site. */
    private CampaignFleetAPI guardFleet;
    /** The guards hidden in the site, built when the player first meets them. */
    private CampaignFleetAPI hidden;
    /** The items were shown in the site's loot screen: from now on the client waits for them. */
    private boolean retrieved;

    RetrievalContract(int tier, PersonAPI client, MarketAPI origin, SectorEntityToken anchor, String siteType,
                      String siteKind, String siteFaction, LinkedHashMap<String, Integer> items, int guards,
                      String guardKey, int guardDeployment, long seed, int advance, int onSuccess, int penalty,
                      int keepPenalty, float durationDays) {
        super(tier, client, advance, onSuccess, penalty, durationDays);
        this.keepPenalty = keepPenalty;
        this.origin = origin;
        this.anchor = anchor;
        this.siteType = siteType;
        this.siteKind = siteKind == null ? "cache" : siteKind;
        this.siteFaction = siteFaction == null ? Factions.NEUTRAL : siteFaction;
        this.items = items;
        this.guards = guards;
        this.guardKey = guardKey;
        this.guardDeployment = guardDeployment;
        this.seed = seed;
    }

    public MarketAPI getOrigin() {
        return origin;
    }

    public boolean isRetrieved() {
        return retrieved;
    }

    // ----- the items -----

    private static boolean isSpecial(String key) {
        return key.startsWith(SPECIAL);
    }

    private static String itemId(String key) {
        return key.substring(key.indexOf(':') + 1);
    }

    private static SpecialItemSpecAPI specialSpec(String key) {
        try {
            return Global.getSettings().getSpecialItemSpec(itemId(key));
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static CommoditySpecAPI commoditySpec(String key) {
        try {
            return Global.getSettings().getCommoditySpec(itemId(key));
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** The item's name, or a stand-in when the mod that added it is gone. */
    static String itemName(String key) {
        if (isSpecial(key)) {
            SpecialItemSpecAPI spec = specialSpec(key);
            return spec == null ? "colony item" : spec.getName();
        }
        CommoditySpecAPI spec = commoditySpec(key);
        return spec == null ? "AI core" : spec.getName();
    }

    private static String itemIcon(String key) {
        if (isSpecial(key)) {
            SpecialItemSpecAPI spec = specialSpec(key);
            return spec == null ? null : spec.getIconName();
        }
        CommoditySpecAPI spec = commoditySpec(key);
        return spec == null ? null : spec.getIconName();
    }

    /** "an Alpha Core", "two Beta Cores and a Pristine Nanoforge". */
    public String itemsPhrase() {
        List<String> parts = new ArrayList<>();
        for (Map.Entry<String, Integer> item : items.entrySet()) {
            String name = itemName(item.getKey());
            int count = item.getValue();
            parts.add(count == 1 ? Misc.getAOrAnFor(name) + " " + name : count + " " + name + "s");
        }
        if (parts.size() == 1) return parts.get(0);
        return String.join(", ", parts.subList(0, parts.size() - 1)) + " and " + parts.get(parts.size() - 1);
    }

    /** "it" or "them". */
    private String itOrThem() {
        return items.size() == 1 && items.values().iterator().next() == 1 ? "it" : "them";
    }

    private boolean hasOmegaCore() {
        return items.containsKey(COMMODITY + "omega_core");
    }

    private static int carried(String key) {
        CargoAPI cargo = Global.getSector().getPlayerFleet().getCargo();
        if (isSpecial(key)) return (int) cargo.getQuantity(CargoItemType.SPECIAL, new SpecialItemData(itemId(key), null));
        return (int) cargo.getCommodityQuantity(itemId(key));
    }

    /** True when the player's cargo holds every item the client wants. */
    public boolean carriesItems() {
        for (Map.Entry<String, Integer> item : items.entrySet()) {
            if (carried(item.getKey()) < item.getValue()) return false;
        }
        return true;
    }

    private void removeItems(TextPanelAPI text) {
        CargoAPI cargo = Global.getSector().getPlayerFleet().getCargo();
        for (Map.Entry<String, Integer> item : items.entrySet()) {
            String key = item.getKey();
            int count = item.getValue();
            if (isSpecial(key)) {
                cargo.removeItems(CargoItemType.SPECIAL, new SpecialItemData(itemId(key), null), count);
            } else {
                cargo.removeCommodity(itemId(key), count);
            }
            if (text != null) {
                text.setFontSmallInsignia();
                text.addParagraph("Lost " + (count == 1 ? "" : count + " x ") + itemName(key), Misc.getNegativeHighlightColor());
                text.setFontInsignia();
            }
        }
    }

    /** The items into a cargo, for the site's extra salvage. */
    private CargoAPI itemsCargo() {
        CargoAPI cargo = Global.getFactory().createCargo(true);
        for (Map.Entry<String, Integer> item : items.entrySet()) {
            if (isSpecial(item.getKey())) {
                cargo.addSpecial(new SpecialItemData(itemId(item.getKey()), null), item.getValue());
            } else {
                cargo.addCommodity(itemId(item.getKey()), item.getValue());
            }
        }
        return cargo;
    }

    // ----- the site -----

    /** "a minor equipment cache", "a Domain-era mothership", "a derelict research station". */
    private String siteName() {
        switch (siteKind) {
            case "probe": return "a Domain-era probe";
            case "ship": return "a Domain-era survey ship";
            case "mining": return "a derelict mining station";
            case "habitat": return "an abandoned orbital habitat";
            case "research": return "a derelict research station";
            case "mothership": return "a Domain-era mothership";
            default: break;
        }
        String name = null;
        try {
            name = Global.getSettings().getCustomEntitySpec(siteType).getNameInText();
        } catch (RuntimeException ignored) {
            // The entity's mod is gone: a plain name.
        }
        if (name == null || name.trim().isEmpty() || "null".equals(name)) name = "cache";
        return Misc.getAOrAnFor(name) + " " + name;
    }

    /**
     * The site's own automated defenses, from its salvage data: "likely" or "certain", or null when it has none. Mods
     * such as DEX can change them; the game decides when the player starts salvaging.
     */
    private String automatedDefenses() {
        SalvageEntityGenDataSpec spec = RetrievalTable.salvageSpec(siteType);
        if (spec == null || spec.getProbDefenders() <= 0f || spec.getMaxStr() <= 0f) return null;
        return spec.getProbDefenders() >= 1f ? "certain" : "likely";
    }

    private String place() {
        return anchor.getName() + " in the " + Places.systemName(anchor);
    }

    @Override
    protected void onAccepted(TextPanelAPI text) {
        Random random = new Random(seed);
        site = BaseThemeGenerator.addSalvageEntity(random, anchor.getContainingLocation(), siteType, siteFaction);
        site.setDiscoverable(true);
        float angle = random.nextFloat() * 360f;
        float radius = anchor.getRadius() + 250f + random.nextFloat() * 250f;
        // Placed before the orbit takes over, so guards spawned this frame start next to it, not at the star.
        site.setLocation(anchor.getLocation().x + (float) Math.cos(Math.toRadians(angle)) * radius,
                anchor.getLocation().y + (float) Math.sin(Math.toRadians(angle)) * radius);
        site.setCircularOrbit(anchor, angle, radius, 40f + random.nextFloat() * 20f);
        BaseSalvageSpecial.addExtraSalvage(site, itemsCargo());
        Object[][] extras = EXTRA_DROPS[Math.max(0, Math.min(EXTRA_DROPS.length - 1, tier))];
        for (Object[] drop : extras) site.addDropRandom((String) drop[0], (Integer) drop[1]);
        Misc.makeImportant(site, IMPORTANT_REASON);
        Global.getSector().getListenerManager().addListener(this);

        if (guards == GUARDS_SCAVENGERS || guards == GUARDS_FLEET) site.getMemoryWithoutUpdate().set(GUARDS_KEY, true);
    }

    // ----- the guards -----

    /** The open contract whose site this is, or null. */
    public static RetrievalContract at(SectorEntityToken entity) {
        for (IntelInfoPlugin intel : Global.getSector().getIntelManager().getIntel(RetrievalContract.class)) {
            RetrievalContract contract = (RetrievalContract) intel;
            if (contract.isActive() && contract.site == entity) return contract;
        }
        return null;
    }

    private boolean guardsWaiting() {
        return site != null && site.getMemoryWithoutUpdate().getBoolean(GUARDS_KEY);
    }

    /** The guards, ready to meet the player at the site. Null when there are none or they cannot be built. */
    public CampaignFleetAPI hiddenGuards() {
        if (!guardsWaiting()) return null;
        if (hidden == null) {
            Random random = Misc.getRandom(seed, 5);
            hidden = guards == GUARDS_SCAVENGERS ? EnemyFleets.buildScavengers(tier, guardDeployment, site, random)
                    : EnemyFleets.build(guardKey, tier, guardDeployment, site, EnemyFleets.ANONYMOUS_NAME, random);
            if (hidden == null) return null;
            hidden.clearAbilities();
        }
        hidden.setLocation(site.getLocation().x, site.getLocation().y);
        return hidden;
    }

    public void guardsBeaten() {
        site.getMemoryWithoutUpdate().unset(GUARDS_KEY);
        site.removeScriptsOfClass(FleetAdvanceScript.class);
        hidden = null;
    }

    /** The player left them standing. After a fight they repair as days pass, as the game does with a site's own defenses. */
    public void guardsRemain(boolean fought) {
        if (hidden == null) return;
        hidden.clearAssignments();
        if (fought && !site.hasScriptOfClass(FleetAdvanceScript.class)) {
            hidden.setDoNotAdvanceAI(true);
            hidden.setContainingLocation(site.getContainingLocation());
            site.addScript(new FleetAdvanceScript(hidden));
        }
        // Far from any terrain; hiddenGuards() brings them back to the site.
        hidden.setLocation(1000000f, 1000000f);
    }

    /** The game shows a site's extra salvage in its loot screen: the items are out, the client waits for them. */
    @Override
    public void reportExtraSalvageShown(SectorEntityToken entity) {
        if (entity == null || entity != site || !isActive() || retrieved) return;
        markRetrieved();
    }

    private void markRetrieved() {
        retrieved = true;
        if (site != null) Misc.makeUnimportant(site, IMPORTANT_REASON);
        if (origin.getPrimaryEntity() != null) Misc.makeImportant(origin.getPrimaryEntity(), IMPORTANT_REASON);
        Global.getSector().getCampaignUI().addMessage("Retrieved " + itemsPhrase() + ". " + client.getNameString()
                + " waits for " + itOrThem() + " at the mission board on " + origin.getName() + ".", Misc.getPositiveHighlightColor());
        sendUpdateIfPlayerHasIntel(UPDATE_RETRIEVED, false);
    }

    @Override
    protected void advanceImpl(float amount) {
        super.advanceImpl(amount);
        if (!isActive() || retrieved || site == null) return;
        // Backup for the listener: the site was salvaged (it leaves the map) without the loot screen reporting it.
        if (!site.isAlive() || site.getContainingLocation() == null) markRetrieved();
    }

    @Override
    protected boolean shouldCancel() {
        return origin == null || !origin.isInEconomy() || origin.getPrimaryEntity() == null;
    }

    /** Hands the items to the client at the mission board (RetrievalHandOverBarEvent). */
    public void handOver(TextPanelAPI text) {
        if (!isActive() || !carriesItems()) return;
        removeItems(text);
        end(State.COMPLETED, text);
    }

    @Override
    protected int creditsOnEnd(State result) {
        if (retrieved && (result == State.FAILED || result == State.ABANDONED)) return -keepPenalty;
        return super.creditsOnEnd(result);
    }

    @Override
    protected void testComplete() {
        if (carriesItems()) removeItems(null);
        end(State.COMPLETED, null);
    }

    @Override
    protected void onEnded(State result) {
        Global.getSector().getListenerManager().removeListener(this);
        if (origin != null && origin.getPrimaryEntity() != null) Misc.makeUnimportant(origin.getPrimaryEntity(), IMPORTANT_REASON);
        if (site != null) {
            guardsBeaten();
            Misc.makeUnimportant(site, IMPORTANT_REASON);
            // Never salvaged: someone else got to it.
            if (!retrieved && site.isAlive()) {
                BaseSalvageSpecial.clearExtraSalvage(site);
                Misc.fadeAndExpire(site);
            }
        }
        if (guardFleet != null && result != State.COMPLETED && !retrieved && guardFleet.getContainingLocation() != null
                && guardFleet.getBattle() == null && !guardFleet.isEmpty()) {
            guardFleet.despawn(FleetDespawnReason.OTHER, null);
        }
    }

    @Override
    protected MarketAPI clientMarket() {
        return origin;
    }

    @Override
    protected String contactType() {
        return tier < 3 ? Tags.CONTACT_UNDERWORLD : Tags.CONTACT_TRADE;
    }

    // ----- offer -----

    @Override
    public void addOfferText(TextPanelAPI text) {
        // An Omega core is never named by the client; the terms box names it.
        String what = hasOmegaCore() ? "something that should not exist" : itemsPhrase();
        String back = hasOmegaCore() ? "it" : itOrThem();
        String near = " near " + place();
        switch (siteKind) {
            case "probe":
                text.addPara("\"I hid " + what + " aboard an old Domain-era probe" + near + ". Nobody looks twice at those. "
                        + "Then a patrol started looking twice at me.\"");
                break;
            case "ship":
                text.addPara("\"My crew moved " + what + " onto a derelict survey ship" + near + " to wait out an "
                        + "inspection. They never came back for " + back + ".\"");
                break;
            case "mining":
                text.addPara("\"Our mining station" + near + " was abandoned last cycle. The crew left in a hurry and "
                        + "left " + what + " in the station's vault. I want " + back + " back.\"");
                break;
            case "habitat":
                text.addPara("\"The orbital habitat" + near + " was evacuated in a hurry. " + Misc.ucFirst(what)
                        + " stayed behind in the administrator's vault.\"");
                break;
            case "research":
                text.addPara("\"One of our research stations" + near + " went dark. Its vault still holds " + what
                        + ", and I want " + back + " back before someone else cracks it open.\"");
                break;
            case "mothership":
                text.addPara("\"There's a Domain-era mothership drifting" + near + ". My last crew got " + what
                        + " aboard before its drones woke up. They didn't make it back.\"");
                break;
            default:
                text.addPara("\"I stashed " + what + " in a cache" + near + " before customs could ask about " + back
                        + ". I can't fly out there myself, not with the patrols watching me.\"");
                break;
        }
        if (hasOmegaCore()) {
            text.addPara("\"I will pay whatever it takes to have it back, and I will not discuss what it is.\"");
        }
        if (automatedDefenses() != null && !"mothership".equals(siteKind)) {
            text.addPara("\"Its old automated defenses may still be awake.\"");
        }
        if (guards == GUARDS_SCAVENGERS) {
            text.addPara("\"Scavengers found the place. You won't see them on approach, but they're there, and they won't share.\"");
        } else if (guards == GUARDS_FLEET) {
            text.addPara("\"Someone hid a fleet there. You won't see it until you go in. Armed, and not friendly.\"");
        } else {
            text.addPara("\"Nobody else knows it's there. Keep it that way.\"");
        }
        text.addPara("\"Bring " + itOrThem() + " to me here and you'll be paid. Keep " + itOrThem()
                + " and I'll make sure you pay for " + itOrThem() + ".\"");
    }

    @Override
    public void addOfferTerms(TooltipMakerAPI info) {
        Color h = Misc.getHighlightColor();
        info.addPara("Retrieve: %s", 0f, h, itemsPhrase());
        if (origin.getStarSystem() != null && origin.getStarSystem() == anchor.getStarSystem()) {
            info.addPara("Site: %s near %s, in this star system", 0f, h, siteName(), anchor.getName());
        } else {
            info.addPara("Site: %s near %s, %s light years away", 0f, h, siteName(), place(),
                    Misc.getRoundedValueMaxOneAfterDecimal(Misc.getDistanceLY(origin.getPrimaryEntity(), anchor)));
        }
        if (guards == GUARDS_SCAVENGERS) {
            info.addPara("Scavengers hiding at the site: about %s DP", 0f, h, roundDp(guardDeployment));
        } else if (guards == GUARDS_FLEET) {
            info.addPara("Armed fleet hiding at the site: about %s DP", 0f, Misc.getNegativeHighlightColor(), roundDp(guardDeployment));
        } else {
            info.addPara("No guards reported", 0f);
        }
        String defenses = automatedDefenses();
        if (defenses != null) info.addPara("Automated defenses aboard: %s", 0f, Misc.getNegativeHighlightColor(), defenses);
        info.addPara("Bring %s back to %s at %s", 0f, h, itOrThem(), client.getNameString(), origin.getName());
        info.addPara("Deadline: %s days", 0f, h, "" + Math.round(durationDays));
        addTerms(info, 10f);
    }

    private static String roundDp(float dp) {
        return "" + Math.max(10, Math.round(dp / 10f) * 10);
    }

    @Override
    public void addTerms(TooltipMakerAPI info, float pad) {
        Color h = Misc.getHighlightColor();
        Color bad = Misc.getNegativeHighlightColor();
        info.addPara("Advance on signing: %s", pad, h, Misc.getDGSCredits(advance));
        info.addPara("Payment on hand-over: %s", 0f, h, Misc.getDGSCredits(paymentWithoutHassle()));
        addHassleLine(info);
        info.addPara("Contract failed: %s", 0f, bad, Misc.getDGSCredits(penalty));
        info.addPara("Salvaged but kept: %s", 0f, bad, Misc.getDGSCredits(keepPenalty));
    }

    @Override
    public String signText() {
        return "You sign. " + client.getNameString() + " sends the coordinates to your flagship.";
    }

    // ----- intel screen -----

    @Override
    protected String getJobName() {
        return "Retrieval";
    }

    @Override
    public String getIcon() {
        String icon = items.isEmpty() ? null : itemIcon(items.keySet().iterator().next());
        return icon != null ? icon : Global.getSettings().getSpriteName("intel", "important_accepted_mission");
    }

    @Override
    public SectorEntityToken getMapLocation(SectorMapAPI map) {
        if (retrieved && origin.getPrimaryEntity() != null) return origin.getPrimaryEntity();
        return foundOr(site, anchor);
    }

    @Override
    protected String offerMapLabel() {
        return "Location";
    }

    @Override
    protected String successLabel() {
        return "on hand-over";
    }

    @Override
    protected void addJobBullets(TooltipMakerAPI info, Color tc, float pad) {
        Color h = Misc.getHighlightColor();
        if (retrieved) {
            info.addPara("Bring %s to %s at %s", pad, tc, h, itemsPhrase(), client.getNameString(), origin.getName());
        } else {
            info.addPara("Retrieve %s near %s", pad, tc, h, itemsPhrase(), anchor.getName());
        }
    }

    @Override
    protected void addDescriptionTop(TooltipMakerAPI info, float width) {
        info.addImages(width, 80f, 10f, 20f, getIcon(), client.getPortraitSprite());
        if (retrieved) {
            info.addPara("You have " + itemsPhrase() + " from " + siteName() + " near " + place() + ". "
                    + client.getNameString() + " waits for " + itOrThem() + " at the mission board on " + origin.getName()
                    + ". Keeping " + itOrThem() + " breaks the contract.", 10f);
        } else {
            info.addPara(client.getNameString() + " of " + origin.getName() + " wants " + itemsPhrase() + " back from "
                    + siteName() + " near " + place() + ".", 10f);
            if (guardsWaiting()) {
                info.addPara((guards == GUARDS_SCAVENGERS ? "Scavengers hide" : "An armed fleet hides")
                        + " at the site: about %s DP.", 10f, Misc.getNegativeHighlightColor(), roundDp(guardDeployment));
            }
        }
    }

    @Override
    protected String abandonLabel() {
        return retrieved ? "Keep " + itOrThem() + " and break the contract" : "Abandon the contract";
    }

    @Override
    protected void addAbandonPrompt(TooltipMakerAPI prompt) {
        if (!retrieved) {
            super.addAbandonPrompt(prompt);
            return;
        }
        prompt.addPara("Keeping " + itemsPhrase() + " costs %s and standing with %s.", 0f, Misc.getNegativeHighlightColor(),
                Misc.getDGSCredits(keepPenalty), getClientFaction().getDisplayNameWithArticle());
    }

    @Override
    protected String abandonedWord() {
        return retrieved ? "Kept" : "Abandoned";
    }

    @Override
    protected String endText() {
        switch (state) {
            case COMPLETED: return "You handed " + itemsPhrase() + " to " + client.getNameString() + ".";
            case FAILED: return retrieved ? "The deadline passed before you handed over " + itemsPhrase() + ". The client has filed the breach."
                    : "The deadline passed. The client has filed the breach.";
            case ABANDONED: return retrieved ? "You kept " + itemsPhrase() + "." : "You walked away from the contract.";
            case CANCELLED: return "The contract is void: " + client.getNameString() + " is gone from " + origin.getName() + ".";
            default: return super.endText();
        }
    }
}
