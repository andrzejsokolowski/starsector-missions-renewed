package missionsrenewed.missions.delivery;

import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.TextPanelAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.impl.campaign.ids.Commodities;
import com.fs.starfarer.api.impl.campaign.rulecmd.AddRemoveCommodity;
import com.fs.starfarer.api.ui.SectorMapAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;

import java.awt.Color;

/**
 * Get people off a colony in trouble before the deadline, in as many trips as it takes, paid per person (author,
 * 2026-12-26). They ride as crew, like contract workers. Docking at the colony takes aboard as many as there is room
 * for, docking at the shelter lets them off. The danger is a story: the market itself is never harmed.
 */
public class EvacuationContract extends LoadsContract {

    /** Which danger the client talks about. */
    private final int danger;
    /** People taken off the colony so far, and how many of them are aboard now. */
    private int boarded = 0;
    private int aboard = 0;

    EvacuationContract(int tier, PersonAPI client, MarketAPI origin, MarketAPI destination, int people, int payPerUnit,
                       int hasslePerUnit, int penalty, float durationDays, int danger) {
        super(tier, client, origin, destination, Commodities.CREW, people, payPerUnit, hasslePerUnit, penalty, durationDays);
        this.danger = danger;
    }

    private String dangerLine() {
        switch (danger % 3) {
            case 0: return "The main reactor is failing, and the engineers have stopped saying \"if\".";
            case 1: return "The air plant is dying. We can keep some of the sections breathing. Not all of them.";
            default: return "The coolant lines are going one after another. When the last one goes, so does the lower ring.";
        }
    }

    @Override
    protected boolean suppliedByClient() {
        return true;
    }

    @Override
    protected float roomLeft() {
        return playerCargo().getMaxPersonnel() - playerCargo().getTotalPersonnel();
    }

    @Override
    protected String goodsPhrase() {
        return "people";
    }

    @Override
    protected String oneUnit() {
        return "person";
    }

    /** Any room at all will do: the rest wait for the next trip. */
    @Override
    public String cannotSignReason() {
        return roomLeft() >= 10 ? null : "You need room for at least 10 people in your crew quarters.";
    }

    @Override
    protected void onAccepted(TextPanelAPI text) {
        board(text);
    }

    private int waiting() {
        return Math.max(0, units - boarded);
    }

    private void board(TextPanelAPI text) {
        int count = (int) Math.min(waiting(), Math.max(0f, roomLeft()));
        if (count <= 0) {
            if (waiting() > 0) {
                say(Misc.getWithDGS(waiting()) + " people are still waiting at " + origin.getName()
                        + ", and your crew quarters are full.", Misc.getNegativeHighlightColor(), text);
            }
            return;
        }
        playerCargo().addCommodity(commodityId, count);
        boarded += count;
        aboard += count;
        say(Misc.getWithDGS(count) + " people come aboard with whatever they could carry. "
                + (waiting() > 0 ? Misc.getWithDGS(waiting()) + " are still waiting." : "They are the last ones."), null, text);
        if (text != null) AddRemoveCommodity.addCommodityGainText(commodityId, count, text);
    }

    /** Lets the evacuees off. Those who died on the way are not paid for. */
    private void unload(TextPanelAPI text) {
        int safe = Math.min(aboard, carried());
        int lost = aboard - safe;
        aboard = 0;
        if (safe > 0) {
            playerCargo().removeCommodity(commodityId, safe);
            say(Misc.getWithDGS(safe) + " people walk off the ramp at " + destination.getName() + ".", null, text);
            if (text != null) AddRemoveCommodity.addCommodityLossText(commodityId, safe, text);
            payLoad(safe, text);
        }
        if (lost > 0) {
            say(Misc.getWithDGS(lost) + " of the people who came aboard did not survive the trip.", Misc.getNegativeHighlightColor(), text);
        }
    }

    @Override
    public void playerDockedAt(MarketAPI market, InteractionDialogAPI dialog) {
        if (!isActive()) return;
        TextPanelAPI text = dialog == null ? null : dialog.getTextPanel();
        if (market == destination && aboard > 0) {
            unload(text);
            if (waiting() == 0) end(State.COMPLETED, text);
        } else if (market == origin && waiting() > 0) {
            board(text);
        }
    }

    @Override
    protected boolean shouldCancel() {
        return super.shouldCancel() || (waiting() > 0 && (origin == null || !origin.isInEconomy() || origin.getPrimaryEntity() == null));
    }

    /** Evacuees still aboard at the end leave the fleet, so they are never free crew. The ships keep the crew they need. */
    @Override
    protected void onEnded(State result) {
        super.onEnded(result);
        int minCrew = (int) Math.ceil(com.fs.starfarer.api.Global.getSector().getPlayerFleet().getFleetData().getMinCrew());
        int leaving = Math.min(aboard, Math.max(0, carried() - minCrew));
        aboard = 0;
        if (leaving > 0) playerCargo().removeCommodity(commodityId, leaving);
    }

    @Override
    protected void testComplete() {
        unload(null);
        moved = Math.max(moved, enough());
        end(State.COMPLETED, null);
    }

    // ----- offer -----

    @Override
    public void addOfferText(TextPanelAPI text) {
        text.addPara("\"" + dangerLine() + " There are " + Misc.getWithDGS(units) + " people in the sections we can't save, and "
                + destination.getName() + " has agreed to take them.\"");
        text.addPara("\"We have maybe " + Math.round(durationDays) + " days. Take as many as you can hold, drop them off, and come back "
                + "for more. You get paid for everyone who walks off your ramp alive.\"");
    }

    @Override
    public void addOfferTerms(TooltipMakerAPI info) {
        addDeliveryTerms(info, "Waiting here: %s people. Take them in as many trips as you like");
    }

    @Override
    public String signText() {
        return "You sign. The dock gates open before the ink is dry, and the crowd starts moving.";
    }

    @Override
    protected String deliveredText() {
        return "";
    }

    // ----- intel screen -----

    @Override
    protected String getJobName() {
        return "Evacuation";
    }

    /** The shelter while people are aboard (and in the offer), the colony while others wait. */
    @Override
    public SectorEntityToken getMapLocation(SectorMapAPI map) {
        MarketAPI next = aboard > 0 || boarded == 0 || waiting() == 0 ? destination : origin;
        return next == null ? null : next.getPrimaryEntity();
    }

    @Override
    protected void addJobBullets(TooltipMakerAPI info, Color tc, float pad) {
        Color h = Misc.getHighlightColor();
        info.addPara("%s of %s people brought to %s", pad, tc, h, Misc.getWithDGS(moved), Misc.getWithDGS(units), destination.getName())
                .setHighlightColors(h, h, destination.getFaction().getBaseUIColor());
        if (aboard > 0) info.addPara("%s aboard now", 0f, tc, h, Misc.getWithDGS(aboard));
        if (waiting() > 0) info.addPara("%s waiting at " + origin.getName(), 0f, tc, h, Misc.getWithDGS(waiting()));
    }

    @Override
    protected String descriptionText() {
        return client.getNameString() + " is getting people off " + where(origin) + " before it is too late. Dock there to take them "
                + "aboard and dock at " + where(destination) + " to let them off.";
    }

    @Override
    protected String endText() {
        String count = Misc.getWithDGS(moved) + " of " + Misc.getWithDGS(units) + " people";
        switch (state) {
            case COMPLETED: return "You brought " + count + " to safety.";
            case FAILED: return "Time ran out. You brought " + count + " to safety.";
            default: return super.endText();
        }
    }
}
