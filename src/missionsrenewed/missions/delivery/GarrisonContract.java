package missionsrenewed.missions.delivery;

import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.TextPanelAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.impl.campaign.ids.Commodities;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import missionsrenewed.missions.marines.HeavyArms;

import java.awt.Color;

/**
 * Garrison duty (design answer 14 on MSR-1): bring your own marines to a market of the client's faction,
 * where they sign on to the garrison for good, with heavy armaments where those are legal (1.6.0). The pay covers
 * their worth about twice over.
 */
public class GarrisonContract extends DeliveryContract {

    /** Heavy armaments to bring along, 0 where they are illegal and on contracts from before 1.6.0. */
    private final int arms;

    public GarrisonContract(int tier, PersonAPI client, MarketAPI origin, MarketAPI destination, int units, int arms,
                            int advance, int onSuccess, int penalty, float durationDays) {
        super(tier, client, origin, destination, Commodities.MARINES, units, advance, onSuccess, penalty, durationDays);
        this.arms = arms;
    }

    @Override
    public void playerDockedAt(MarketAPI market, InteractionDialogAPI dialog) {
        if (isActive() && market == destination && carried() >= units && HeavyArms.carried() < arms) {
            LoadsContract.say("The garrison commander at " + destination.getName() + " counts " + HeavyArms.carried() + " of " + arms
                    + " heavy armaments and sends you back for the rest.", Misc.getNegativeHighlightColor(),
                    dialog == null ? null : dialog.getTextPanel());
            return;
        }
        super.playerDockedAt(market, dialog);
    }

    @Override
    protected void removeDelivered(TextPanelAPI text) {
        super.removeDelivered(text);
        HeavyArms.take(Math.min(arms, HeavyArms.carried()), text);
    }

    private String andArms() {
        return arms > 0 ? " and " + Misc.getWithDGS(arms) + " heavy armaments" : "";
    }

    @Override
    protected void addJobBullets(TooltipMakerAPI info, Color tc, float pad) {
        super.addJobBullets(info, tc, pad);
        if (arms > 0) info.addPara("%s heavy armaments with them", 0f, tc, Misc.getHighlightColor(), Misc.getWithDGS(arms));
    }

    @Override
    protected String contactType() {
        return com.fs.starfarer.api.impl.campaign.ids.Tags.CONTACT_MILITARY;
    }

    @Override
    protected boolean suppliedByClient() {
        return false;
    }

    @Override
    protected String goodsPhrase() {
        return "marines";
    }

    @Override
    protected String getJobName() {
        return "Garrison Contract";
    }

    @Override
    public void addOfferText(TextPanelAPI text) {
        text.addPara("\"" + destination.getName() + " needs a garrison, and we're short of anyone who can hold a rifle. "
                + "I hear you have marines.\"");
        text.addPara("\"Bring me " + Misc.getWithDGS(units) + " of them at " + destination.getName() + " within "
                + Math.round(durationDays) + " days. They'll sign on with us for good, and we pay well for soldiers "
                + "who already know which end of the gun to point.\"");
        if (arms > 0) text.addPara("\"And " + Misc.getWithDGS(arms) + " heavy armaments. Ours are older than I am.\"");
    }

    @Override
    public void addOfferTerms(TooltipMakerAPI info) {
        if (arms > 0) info.addPara("Wanted: %s heavy armaments, which you must find yourself", 0f, Misc.getHighlightColor(), Misc.getWithDGS(arms));
        addDeliveryTerms(info, "Wanted: %s of your own marines, to stay with the garrison");
    }

    @Override
    public String signText() {
        return "You sign. " + client.getNameString() + " salutes, a little stiffly, and wires the advance.";
    }

    @Override
    protected String shortText(int have) {
        return "The garrison commander at " + destination.getName() + " counts " + Misc.getWithDGS(have) + " of "
                + Misc.getWithDGS(units) + " marines and sends you back for the rest.";
    }

    @Override
    protected String deliveredText() {
        return "Your marines march down the ramp at " + destination.getName() + " and into the garrison's barracks.";
    }

    @Override
    protected String descriptionText() {
        return client.getNameString() + " of " + origin.getName() + " wants " + Misc.getWithDGS(units)
                + " of your marines" + andArms() + " for the garrison at " + where(destination) + ".";
    }
}
