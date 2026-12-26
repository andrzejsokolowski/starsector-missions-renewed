package missionsrenewed.missions.vip;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.TextPanelAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.ui.SectorMapAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import missionsrenewed.missions.ContractIntel;
import missionsrenewed.missions.Places;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;

/**
 * Show a VIP the sights and bring them home (author, 2026-12-26): planets in the same system at tier 0, one planet in
 * another system at tier 1, a couple of systems at tier 2. Flying close to a planet counts as seeing it, in any order.
 * Docking back at the client's market finishes the trip. The client is the passenger.
 */
public class SightseeingContract extends ContractIntel {

    private static final float VIEW_RANGE = 300f;

    private final MarketAPI origin;
    private final List<SectorEntityToken> stops;
    private final List<SectorEntityToken> seen = new ArrayList<>();

    SightseeingContract(int tier, PersonAPI client, MarketAPI origin, List<SectorEntityToken> stops, int advance, int onSuccess,
                        int penalty, float durationDays) {
        super(tier, client, advance, onSuccess, penalty, durationDays);
        this.origin = origin;
        this.stops = new ArrayList<>(stops);
    }

    public List<SectorEntityToken> getStops() {
        return stops;
    }

    private SectorEntityToken next() {
        for (SectorEntityToken stop : stops) {
            if (!seen.contains(stop)) return stop;
        }
        return null;
    }

    @Override
    protected MarketAPI clientMarket() {
        return origin;
    }

    @Override
    protected void onAccepted(TextPanelAPI text) {}

    @Override
    protected boolean shouldCancel() {
        if (origin == null || !origin.isInEconomy() || origin.getPrimaryEntity() == null) return true;
        for (SectorEntityToken stop : stops) {
            if (!seen.contains(stop) && (!stop.isAlive() || stop.getContainingLocation() == null)) return true;
        }
        return false;
    }

    @Override
    protected void advanceImpl(float amount) {
        super.advanceImpl(amount);
        if (!isActive()) return;
        CampaignFleetAPI player = Global.getSector().getPlayerFleet();
        if (player == null || player.isInHyperspace()) return;
        for (SectorEntityToken stop : stops) {
            if (seen.contains(stop) || stop.getContainingLocation() != player.getContainingLocation()) continue;
            if (Misc.getDistance(player.getLocation(), stop.getLocation()) - stop.getRadius() > VIEW_RANGE) continue;
            seen.add(stop);
            Global.getSector().getCampaignUI().addMessage(client.getNameString() + " at the viewport: " + remark(stop)
                    + (next() == null ? " \"I've seen enough. Take me home.\"" : ""), Misc.getHighlightColor());
        }
    }

    /** What the passenger says about a planet, by its kind. */
    private static String remark(SectorEntityToken stop) {
        if (!(stop instanceof PlanetAPI)) return "\"Well. That was worth the trip.\"";
        PlanetAPI planet = (PlanetAPI) stop;
        String type = planet.getTypeId() == null ? "" : planet.getTypeId();
        if (planet.isGasGiant()) return "\"You could drop my whole world into one of those storms and never find it again.\"";
        if (type.contains("lava") || type.contains("volcanic")) return "\"It's still being made. Look at it glow.\"";
        if (type.contains("cryo") || type.contains("frozen") || type.contains("ice") || type.contains("tundra")) {
            return "\"So much ice. It looks like someone polished it.\"";
        }
        if (type.contains("toxic") || type.contains("irradiated")) return "\"Beautiful. And it would kill me in how many seconds?\"";
        if (type.contains("water") || type.contains("terran") || type.contains("jungle")) return "\"Real weather. I'd forgotten clouds could do that.\"";
        if (type.contains("desert") || type.contains("arid")) return "\"All that sand, and not one footprint.\"";
        return "\"Nothing down there but rock. I could look at it for hours.\"";
    }

    /** From DeliveryListener: the player docked. Home with every stop seen finishes the trip. */
    public void playerDockedAt(MarketAPI market, InteractionDialogAPI dialog) {
        if (!isActive() || market != origin) return;
        TextPanelAPI text = dialog == null ? null : dialog.getTextPanel();
        if (next() != null) return;
        if (text != null) {
            text.addPara(client.getNameString() + " shakes every hand on the bridge, twice, and leaves with more pictures than luggage.");
        }
        end(State.COMPLETED, text);
    }

    // ----- offer -----

    private String place(SectorEntityToken stop) {
        return stop.getStarSystem() == origin.getStarSystem() ? stop.getName()
                : stop.getName() + " in the " + Places.systemName(stop);
    }

    private String placeList() {
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < stops.size(); i++) {
            if (i > 0) result.append(i == stops.size() - 1 ? " and " : ", ");
            result.append(place(stops.get(i)));
        }
        return result.toString();
    }

    @Override
    public void addOfferText(TextPanelAPI text) {
        if (tier == 0) {
            text.addPara("\"I've lived here for thirty years and never once seen my own system from the outside. Isn't that absurd?\"");
        } else {
            text.addPara("\"I made my money behind a desk, and I've decided to see something before I die behind it.\"");
        }
        text.addPara("\"I want to see " + placeList() + ". Up close, please, not as a dot on a screen. "
                + "Have me back here within " + Math.round(durationDays) + " days, and do try not to get us shot at.\"");
    }

    @Override
    public void addOfferTerms(TooltipMakerAPI info) {
        Color h = Misc.getHighlightColor();
        info.addPara("Passenger: %s", 0f, h, client.getNameString());
        for (SectorEntityToken stop : stops) {
            info.addPara("Fly close to: %s, %s", 0f, h, place(stop), Places.howFar(origin.getPrimaryEntity(), stop));
        }
        info.addPara("Then return to: %s", 0f, h, origin.getName());
        info.addPara("Deadline: %s days", 0f, h, "" + Math.round(durationDays));
        addTerms(info, 10f);
    }

    @Override
    public String signText() {
        return "You sign. " + client.getNameString() + " is already asking which cabin has the best window.";
    }

    // ----- intel screen -----

    @Override
    protected String getJobName() {
        return "VIP Sightseeing";
    }

    @Override
    public String getIcon() {
        return client.getPortraitSprite();
    }

    @Override
    public SectorEntityToken getMapLocation(SectorMapAPI map) {
        SectorEntityToken next = next();
        if (next != null) return next;
        return origin == null ? null : origin.getPrimaryEntity();
    }

    @Override
    protected String offerMapLabel() {
        return "Destination";
    }

    @Override
    protected void addJobBullets(TooltipMakerAPI info, Color tc, float pad) {
        Color h = Misc.getHighlightColor();
        float p = pad;
        for (SectorEntityToken stop : stops) {
            if (seen.contains(stop)) info.addPara("Seen: " + place(stop), p, Misc.getGrayColor(), h);
            else info.addPara("Fly close to %s", p, tc, h, place(stop));
            p = 0f;
        }
        info.addPara("Return to %s", 0f, tc, h, origin.getName()).setHighlightColors(origin.getFaction().getBaseUIColor());
    }

    @Override
    protected void addDescriptionTop(TooltipMakerAPI info, float width) {
        info.addImage(client.getPortraitSprite(), width, 80f, 10f);
        info.addPara(client.getNameString() + " of " + origin.getName() + " is aboard and wants to see " + placeList()
                + ". Fly close to each planet, in any order, then dock at " + origin.getName() + ".", 10f);
    }

    @Override
    protected String endText() {
        switch (state) {
            case COMPLETED: return client.getNameString() + " is home and telling everyone about it.";
            case FAILED: return "The trip took too long. " + client.getNameString() + " found another way home.";
            case CANCELLED: return "The contract is void: the trip can no longer be made.";
            default: return super.endText();
        }
    }
}
