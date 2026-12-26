package missionsrenewed.missions.marines;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.TextPanelAPI;
import com.fs.starfarer.api.impl.campaign.ids.Commodities;
import com.fs.starfarer.api.impl.campaign.rulecmd.AddRemoveCommodity;

/**
 * Heavy armaments for marine operations (author, 2026-12-26). The game's own raids no longer use them, so the
 * contracts count and take them.
 */
public final class HeavyArms {

    private static final int STEP = 5;
    /** One for every 20 points of ground defense a raid faces. */
    private static final float PER_DEFENCE = 1f / 20f;

    private HeavyArms() {}

    public static float price() {
        return Global.getSettings().getCommoditySpec(Commodities.HAND_WEAPONS).getBasePrice();
    }

    public static int carried() {
        return (int) Global.getSector().getPlayerFleet().getCargo().getCommodityQuantity(Commodities.HAND_WEAPONS);
    }

    public static void take(int count, TextPanelAPI text) {
        if (count <= 0) return;
        Global.getSector().getPlayerFleet().getCargo().removeCommodity(Commodities.HAND_WEAPONS, count);
        if (text != null) AddRemoveCommodity.addCommodityLossText(Commodities.HAND_WEAPONS, count, text);
    }

    static int forRaid(int defence) {
        return rounded(defence * PER_DEFENCE);
    }

    public static int rounded(float count) {
        return Math.max(STEP, Math.round(count / STEP) * STEP);
    }
}
