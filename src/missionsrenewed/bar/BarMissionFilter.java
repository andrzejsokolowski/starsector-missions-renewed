package missionsrenewed.bar;

import com.fs.starfarer.api.EveryFrameScript;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.impl.campaign.intel.bar.PortsideBarData;
import com.fs.starfarer.api.impl.campaign.intel.bar.PortsideBarEvent;
import com.fs.starfarer.api.impl.campaign.intel.bar.events.BarEventManager;
import com.fs.starfarer.api.impl.campaign.intel.bar.events.BarEventManager.GenericBarEventCreator;
import com.fs.starfarer.api.util.IntervalUtil;
import com.fs.starfarer.api.util.TimeoutTracker;
import lunalib.lunaSettings.LunaSettingsListener;
import missionsrenewed.Settings;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Keeps the bar missions the player switched off (BarMissions) out of bars.
 *
 * The game picks bar missions from a pool of creators and skips those on a cooldown. A type that is switched off is
 * held on a short cooldown, renewed several times a day, and its open offers are removed. The pool itself stays as it
 * is: some mods fill it only once per save, so a type taken out could never come back. Switched on again, or with
 * this mod gone, a type is back in the pool within HOLD_DAYS. Accepted missions and contacts are never touched.
 *
 * Transient, added on every load.
 */
public class BarMissionFilter implements EveryFrameScript {

    private static final float HOLD_DAYS = 2f;
    private static final String SHOWN_KEY = "$BarCMD_shownEvents";

    private final IntervalUtil interval = new IntervalUtil(0.15f, 0.25f);

    @Override
    public boolean isDone() {
        return false;
    }

    @Override
    public boolean runWhilePaused() {
        return false;
    }

    @Override
    public void advance(float amount) {
        interval.advance(Global.getSector().getClock().convertToDays(amount));
        if (!interval.intervalElapsed()) return;
        BarMissions.learn();
        apply();
    }

    public static void apply() {
        BarEventManager manager = BarEventManager.getInstance();
        PortsideBarData bar = PortsideBarData.getInstance();
        if (manager == null || bar == null) return;

        Set<String> blocked = new HashSet<>();
        TimeoutTracker<GenericBarEventCreator> cooldown = manager.getTimeout();
        for (GenericBarEventCreator creator : manager.getCreators()) {
            if (creator == null || !BarMissions.blocked(BarMissions.typeOf(creator))) continue;
            blocked.add(BarMissions.typeOf(creator));
            // Never shorten one: a finished one-time mission sits on an endless cooldown.
            cooldown.set(creator, Math.max(HOLD_DAYS, cooldown.getRemaining(creator)));
        }
        if (blocked.isEmpty()) return;

        Set<String> removed = new HashSet<>();
        for (PortsideBarEvent event : new ArrayList<>(bar.getEvents())) {
            GenericBarEventCreator creator = manager.getCreatorFor(event);
            // An offer can have another id than its creator (DeliveryBarEvent).
            String id = creator != null ? BarMissions.typeOf(creator) : event.getBarEventId();
            if (!blocked.contains(id)) continue;
            bar.removeEvent(event);
            if (event.getBarEventId() != null) removed.add(event.getBarEventId());
        }
        if (!removed.isEmpty()) forgetShown(removed);
    }

    /** A bar shows only what it showed last time for 20 to 40 days. Let bars that lost an offer pick again. */
    private static void forgetShown(Set<String> removed) {
        for (MarketAPI market : Global.getSector().getEconomy().getMarketsCopy()) {
            MemoryAPI memory = market.getMemoryWithoutUpdate();
            Object shown = memory.get(SHOWN_KEY);
            if (!(shown instanceof List)) continue;
            for (Object id : (List<?>) shown) {
                if (id instanceof String && removed.contains(id)) {
                    memory.unset(SHOWN_KEY);
                    break;
                }
            }
        }
    }

    /** Settings saved in the middle of a campaign count at once. */
    public static class SettingsChanged implements LunaSettingsListener {
        @Override
        public void settingsChanged(String modId) {
            if (!Settings.MOD_ID.equals(modId) || Global.getCurrentState() != com.fs.starfarer.api.GameState.CAMPAIGN) return;
            // With a bar open its offers are in use; docking and the daily pass catch up.
            if (Global.getSector().getCampaignUI().isShowingDialog()) return;
            apply();
        }
    }
}
