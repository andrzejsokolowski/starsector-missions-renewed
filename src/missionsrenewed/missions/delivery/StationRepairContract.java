package missionsrenewed.missions.delivery;

import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.TextPanelAPI;
import com.fs.starfarer.api.campaign.econ.Industry;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.impl.campaign.rulecmd.AddRemoveCommodity;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;

import java.awt.Color;

/**
 * Bring materials to a market whose orbital station is out of action (author, 2026-12-26). The damage is real: the
 * station's own disruption, from a battle in the campaign. Each load is paid and takes its share of the days left off
 * the repair, so the last one puts the station back in service. Never a player market, so nobody can break and repair
 * their own station for money.
 */
public class StationRepairContract extends LoadsContract {

    StationRepairContract(int tier, PersonAPI client, MarketAPI origin, MarketAPI destination, String commodityId, int units,
                          int payPerUnit, int hasslePerUnit, int penalty, float durationDays) {
        super(tier, client, origin, destination, commodityId, units, payPerUnit, hasslePerUnit, penalty, durationDays);
    }

    /** The market's station when it is out of action, otherwise null. */
    static Industry damagedStation(MarketAPI market) {
        if (market == null) return null;
        Industry station = Misc.getStationIndustry(market);
        return station != null && station.isDisrupted() ? station : null;
    }

    private int daysLeft() {
        Industry station = damagedStation(destination);
        return station == null ? 0 : (int) Math.ceil(station.getDisruptedDays());
    }

    @Override
    protected boolean suppliedByClient() {
        return false;
    }

    @Override
    protected String oneUnit() {
        return "unit of " + getCommodity().getLowerCaseName();
    }

    /** The board keeps an offer for weeks: by then the station may be nearly done, or the player's. */
    @Override
    public boolean offerStillValid() {
        return destination != null && !destination.isPlayerOwned() && daysLeft() >= 15;
    }

    @Override
    protected boolean shouldCancel() {
        return super.shouldCancel() || destination.isPlayerOwned() || Misc.getStationIndustry(destination) == null;
    }

    @Override
    protected void advanceImpl(float amount) {
        super.advanceImpl(amount);
        // The station's own crews finished first.
        if (isActive() && damagedStation(destination) == null) end(moved > 0 ? State.COMPLETED : State.CANCELLED, null);
    }

    /** Signed where the station is: what is aboard already goes to it now, without docking again. */
    @Override
    protected void onAccepted(TextPanelAPI text) {
        if (origin == destination && carried() > 0) deliver(text);
    }

    @Override
    public void playerDockedAt(MarketAPI market, InteractionDialogAPI dialog) {
        if (isActive() && market == destination) deliver(dialog == null ? null : dialog.getTextPanel());
    }

    private void deliver(TextPanelAPI text) {
        Industry station = damagedStation(destination);
        if (station == null) return;
        int wanted = units - moved;
        int load = Math.min(wanted, carried());
        if (load <= 0) {
            say("The repair crews at " + destination.getName() + " are still waiting for " + Misc.getWithDGS(wanted) + " "
                    + goodsPhrase() + ".", Misc.getNegativeHighlightColor(), text);
            return;
        }
        playerCargo().removeCommodity(commodityId, load);
        float left = station.getDisruptedDays() * (1f - load / (float) wanted);
        station.setDisrupted(load >= wanted ? 0f : left);
        say("The repair crews at " + destination.getName() + " take the " + getCommodity().getLowerCaseName() + " straight to the station. "
                + (load >= wanted ? "It is back in service." : "It will be back in service in " + days((int) Math.ceil(left)) + "."), null, text);
        if (text != null) AddRemoveCommodity.addCommodityLossText(commodityId, load, text);
        payLoad(load, text);
        if (moved >= units) end(State.COMPLETED, text);
    }

    private static String days(int count) {
        return count + (count == 1 ? " day" : " days");
    }

    @Override
    protected void testComplete() {
        Industry station = damagedStation(destination);
        if (station != null) station.setDisrupted(0f);
        moved = units;
        end(State.COMPLETED, null);
    }

    // ----- offer -----

    @Override
    public void addOfferText(TextPanelAPI text) {
        text.addPara("\"The station at " + destination.getName() + " took a beating, and it won't fire a shot until it's fixed. "
                + "Everyone with a grudge knows it.\"");
        text.addPara("\"The crews need " + Misc.getWithDGS(units) + " units of " + getCommodity().getLowerCaseName()
                + ". Bring it all at once or a little at a time. Every load gets that station working sooner, and I pay for every load.\"");
    }

    @Override
    public void addOfferTerms(TooltipMakerAPI info) {
        Color h = Misc.getHighlightColor();
        info.addPara("Wanted: up to %s units of " + getCommodity().getLowerCaseName() + ", which you must find yourself", 0f, h,
                Misc.getWithDGS(units));
        if (origin == destination) {
            info.addPara("Destination: %s, right here", 0f, h, destination.getName());
        } else {
            info.addPara("Destination: %s, %s", 0f, h, destination.getName(),
                    missionsrenewed.missions.Places.howFar(origin.getPrimaryEntity(), destination.getPrimaryEntity()));
        }
        info.addPara("The station repairs itself in %s without help", 0f, h, days(daysLeft()));
        info.addPara("Deadline: %s days", 0f, h, "" + Math.round(durationDays));
        addTerms(info, 10f);
    }

    @Override
    public String signText() {
        return "You sign. " + client.getNameString() + " sends you a parts list that keeps scrolling.";
    }

    @Override
    protected String deliveredText() {
        return "";
    }

    // ----- intel screen -----

    @Override
    protected String getJobName() {
        return "Station Repair";
    }

    @Override
    protected void addJobBullets(TooltipMakerAPI info, Color tc, float pad) {
        Color h = Misc.getHighlightColor();
        info.addPara("%s of %s " + goodsPhrase() + " brought to %s", pad, tc, h, Misc.getWithDGS(moved), Misc.getWithDGS(units),
                destination.getName()).setHighlightColors(h, h, destination.getFaction().getBaseUIColor());
        info.addPara("Station back in service in %s", 0f, tc, h, days(daysLeft()));
    }

    @Override
    protected String descriptionText() {
        return client.getNameString() + " of " + origin.getName() + " wants the station at " + where(destination)
                + " repaired. Dock there with " + getCommodity().getLowerCaseName() + ": each load is paid and speeds up the repair.";
    }

    @Override
    protected String endText() {
        switch (state) {
            case COMPLETED: return "The station at " + destination.getName() + " is being looked after. You brought "
                    + Misc.getWithDGS(moved) + " of " + Misc.getWithDGS(units) + " " + goodsPhrase() + ".";
            case CANCELLED: return "The contract is void: the station no longer needs you.";
            default: return super.endText();
        }
    }
}
