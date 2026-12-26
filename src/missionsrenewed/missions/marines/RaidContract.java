package missionsrenewed.missions.marines;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.TextPanelAPI;
import com.fs.starfarer.api.campaign.econ.Industry;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.impl.campaign.ids.Industries;
import com.fs.starfarer.api.ui.SectorMapAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import missionsrenewed.missions.ContractIntel;
import missionsrenewed.missions.delivery.DeliveryContract;

import java.awt.Color;
import java.util.List;

/**
 * A marine raid (design answer 14 on MSR-1): disrupt one named industry at a market hostile to the client.
 * The target is picked so its ground defence fits the tier, and only among industries the raid screen lists.
 * RaidListener reports the game's own raid and bombardment results. Peace between the two factions, or the
 * target market dying, voids the contract.
 */
public class RaidContract extends ContractIntel {

    private final MarketAPI origin;
    private final MarketAPI target;
    private final String industryId;
    private final String industryName;
    private final int defence;
    /** Heavy armaments the raid uses up, 0 on contracts from before 1.6.0. */
    private final int arms;

    RaidContract(int tier, PersonAPI client, MarketAPI origin, MarketAPI target, Industry industry, int defence, int arms,
                 int advance, int onSuccess, int penalty, float durationDays) {
        super(tier, client, advance, onSuccess, penalty, durationDays);
        this.origin = origin;
        this.target = target;
        this.industryId = industry.getId();
        this.industryName = industry.getCurrentName();
        this.defence = defence;
        this.arms = arms;
    }

    @Override
    protected MarketAPI clientMarket() {
        return origin;
    }

    @Override
    protected String contactType() {
        return com.fs.starfarer.api.impl.campaign.ids.Tags.CONTACT_MILITARY;
    }

    @Override
    protected void onAccepted(TextPanelAPI text) {}

    @Override
    protected boolean shouldCancel() {
        return target == null || !target.isInEconomy() || target.getPrimaryEntity() == null
                || !target.getFaction().isHostileTo(factionId);
    }

    /** From RaidListener: a raid to disrupt finished at market. */
    void raided(MarketAPI market, Industry industry, InteractionDialogAPI dialog) {
        if (!isActive() || market != target) return;
        boolean named = industry != null && industryId.equals(industry.getId());
        boolean namedIsGone = target.getIndustry(industryId) == null;
        if (!named && !namedIsGone) return;
        TextPanelAPI text = dialog == null ? null : dialog.getTextPanel();
        if (HeavyArms.carried() < arms) {
            String line = "Your marines shut the " + industryName + " down, but it takes " + Misc.getWithDGS(arms)
                    + " heavy armaments to wreck it the way the client wants, and you have " + HeavyArms.carried()
                    + ". Raid it again with enough aboard.";
            if (text != null) text.addPara(line, Misc.getNegativeHighlightColor());
            else Global.getSector().getCampaignUI().addMessage(line, Misc.getNegativeHighlightColor());
            return;
        }
        HeavyArms.take(arms, text);
        complete(dialog);
    }

    /**
     * From RaidListener: a tactical or saturation bombardment finished at market, knocking out hit. It counts when
     * it hit the named industry (or anything, once that industry is gone): the client wants it out of action.
     */
    void bombarded(MarketAPI market, List<Industry> hit, InteractionDialogAPI dialog) {
        if (!isActive() || market != target || hit == null) return;
        Industry named = target.getIndustry(industryId);
        if (named == null ? hit.isEmpty() : !hit.contains(named)) return;
        complete(dialog);
    }

    private void complete(InteractionDialogAPI dialog) {
        TextPanelAPI text = dialog == null ? null : dialog.getTextPanel();
        if (text != null) text.addPara("Somewhere at " + origin.getName() + ", " + client.getNameString() + " reads the damage report and smiles.");
        end(State.COMPLETED, text);
    }

    /**
     * Up to 1.1.0 a raid could name a building no marine raid can reach (tagged unraidable: Patrol HQ, Military
     * Base, High Command, ground defences, stations). Such a contract counts as done once that building is out of
     * action: it was not when the contract was offered, and a bombardment is the only way the player can do it.
     */
    @Override
    protected void advanceImpl(float amount) {
        super.advanceImpl(amount);
        if (!isActive() || target == null) return;
        Industry named = target.getIndustry(industryId);
        if (named == null || named.getSpec() == null || !named.getSpec().hasTag(Industries.TAG_UNRAIDABLE)) return;
        if (named.isDisrupted()) end(State.COMPLETED, null);
    }

    // ----- offer -----

    @Override
    public void addOfferText(TextPanelAPI text) {
        text.addPara("\"The " + industryName + " at " + target.getName() + " has been a thorn in our side for too long. "
                + "I want it out of action, and I don't want anyone from " + getClientFaction().getDisplayNameWithArticle()
                + " seen doing it.\"");
        text.addPara("\"Put your marines on the ground and break it within " + Math.round(durationDays)
                + " days. Bring plenty of them. That garrison isn't asleep.\"");
        if (arms > 0) {
            text.addPara("\"And bring heavy armaments. Rifles won't put a hole in that place, and I want a hole in it.\"");
        }
    }

    @Override
    public void addOfferTerms(TooltipMakerAPI info) {
        Color h = Misc.getHighlightColor();
        info.addPara("Target: the %s at %s, " + target.getFaction().getDisplayNameWithArticle(), 0f, h, industryName, target.getName());
        info.addPara("Ground defences: about %s", 0f, h, Misc.getWithDGS(defence));
        if (arms > 0) info.addPara("Heavy armaments: %s, used up in the raid, which you must find yourself", 0f, h, Misc.getWithDGS(arms));
        info.addPara("Location: %s, %s", 0f, h, DeliveryContract.where(target),
                missionsrenewed.missions.Places.howFar(origin.getPrimaryEntity(), target.getPrimaryEntity()));
        info.addPara("Deadline: %s days", 0f, h, "" + Math.round(durationDays));
        info.addPara("Raiding costs standing with %s.", 0f, Misc.getNegativeHighlightColor(), target.getFaction().getDisplayNameWithArticle());
        addTerms(info, 10f);
    }

    /** Offers built up to 1.1.0 could name a building the raid screen never lists. */
    @Override
    public boolean offerStillValid() {
        Industry named = target == null ? null : target.getIndustry(industryId);
        return named != null && named.getSpec() != null && !named.getSpec().hasTag(Industries.TAG_UNRAIDABLE);
    }

    @Override
    public String signText() {
        return "You sign. " + client.getNameString() + " slides over a datachip of " + target.getName() + "'s garrison rosters.";
    }

    // ----- intel screen -----

    @Override
    protected String getJobName() {
        return "Raid Contract";
    }

    @Override
    public String getIcon() {
        return Global.getSettings().getCommoditySpec("marines").getIconName();
    }

    @Override
    public SectorEntityToken getMapLocation(SectorMapAPI map) {
        return target == null ? null : target.getPrimaryEntity();
    }

    @Override
    protected void addJobBullets(TooltipMakerAPI info, Color tc, float pad) {
        Color h = Misc.getHighlightColor();
        info.addPara("Disrupt the %s at %s", pad, tc, h, industryName, target.getName())
                .setHighlightColors(h, target.getFaction().getBaseUIColor());
        if (arms > 0) info.addPara("%s heavy armaments aboard for the raid", 0f, tc, h, Misc.getWithDGS(arms));
    }

    @Override
    protected void addDescriptionTop(TooltipMakerAPI info, float width) {
        info.addImages(width, 80f, 10f, 20f, getIcon(), client.getPortraitSprite());
        info.addPara(client.getNameString() + " of " + origin.getName() + " wants the " + industryName + " at "
                + DeliveryContract.where(target) + " disrupted by a marine raid. Its ground defences stand at about "
                + Misc.getWithDGS(defence) + ".", 10f);
    }

    @Override
    protected String endText() {
        switch (state) {
            case COMPLETED: return "The " + industryName + " at " + target.getName() + " is out of action.";
            case CANCELLED: return "The contract is void: " + target.getName() + " is no longer an enemy of the client.";
            default: return super.endText();
        }
    }
}
