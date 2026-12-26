package missionsrenewed.missions.delivery;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.TextPanelAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.impl.campaign.rulecmd.AddRemoveCommodity;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;

import java.awt.Color;

/**
 * A delivery paid by the load (1.6.0): bring as much as you like, as often as you like, and each load pays at once.
 * units is all the client has or wants. Nothing is advanced and nothing waits for the end. At the deadline the job
 * counts as done when at least a quarter was moved, otherwise it fails.
 */
public abstract class LoadsContract extends DeliveryContract {

    private static final float ENOUGH_SHARE = 0.25f;

    /** Credits for each unit, the hassle money included. */
    protected final int payPerUnit;
    /** The hassle money in payPerUnit. */
    protected final int hasslePerUnit;
    /** Units delivered and paid so far. */
    protected int moved = 0;
    protected int earned = 0;

    protected LoadsContract(int tier, PersonAPI client, MarketAPI origin, MarketAPI destination, String commodityId, int units,
                            int payPerUnit, int hasslePerUnit, int penalty, float durationDays) {
        super(tier, client, origin, destination, commodityId, units, 0, 0, penalty, durationDays);
        this.payPerUnit = payPerUnit;
        this.hasslePerUnit = hasslePerUnit;
    }

    public int getMoved() {
        return moved;
    }

    protected int enough() {
        return (int) Math.ceil(units * ENOUGH_SHARE);
    }

    /** Pays for a load. The dialog shows it when there is one, otherwise a campaign message does. */
    protected void payLoad(int count, TextPanelAPI text) {
        int credits = count * payPerUnit;
        moved += count;
        earned += credits;
        Global.getSector().getPlayerFleet().getCargo().getCredits().add(credits);
        if (text != null) {
            AddRemoveCommodity.addCreditsGainText(credits, text);
        } else {
            Global.getSector().getCampaignUI().addMessage("Received " + Misc.getDGSCredits(credits) + ".", Misc.getPositiveHighlightColor());
        }
    }

    protected static void say(String line, Color color, TextPanelAPI text) {
        if (text != null) {
            if (color == null) text.addPara(line);
            else text.addPara(line, color);
        } else {
            Global.getSector().getCampaignUI().addMessage(line, color == null ? Misc.getTextColor() : color);
        }
    }

    @Override
    protected void onDeadline() {
        end(moved >= enough() ? State.COMPLETED : State.FAILED, null);
    }

    /** The loads were paid when they arrived. */
    @Override
    protected void onEnded(State result) {
        if (result == State.COMPLETED || result == State.CANCELLED) settledCredits = earned;
    }

    @Override
    protected float successRep() {
        return super.successRep() * Math.max(0.25f, Math.min(1f, moved / (float) Math.max(1, units)));
    }

    @Override
    protected boolean countsAsProof() {
        return moved >= enough();
    }

    // ----- text -----

    /** "person", "unit of metals". */
    protected abstract String oneUnit();

    @Override
    public void addTerms(TooltipMakerAPI info, float pad) {
        Color h = Misc.getHighlightColor();
        info.addPara("Payment for each " + oneUnit() + ": %s", pad, h, Misc.getDGSCredits(payPerUnit - hasslePerUnit));
        if (hasslePerUnit > 0) {
            info.addPara("Additional money for hassle level: %s each", 0f, h, Misc.getDGSCredits(hasslePerUnit));
        }
        info.addPara("All of it together: %s", 0f, h, Misc.getDGSCredits(payPerUnit * units));
        info.addPara("Contract failed (fewer than %s by the deadline): %s", 0f, Misc.getNegativeHighlightColor(),
                Misc.getWithDGS(enough()), Misc.getDGSCredits(penalty));
    }

    @Override
    protected void addPayBullet(TooltipMakerAPI info, Color tc) {
        info.addPara("%s for each " + oneUnit(), 0f, tc, Misc.getHighlightColor(), Misc.getDGSCredits(payPerUnit));
        if (earned > 0) info.addPara("%s earned so far", 0f, tc, Misc.getHighlightColor(), Misc.getDGSCredits(earned));
    }
}
