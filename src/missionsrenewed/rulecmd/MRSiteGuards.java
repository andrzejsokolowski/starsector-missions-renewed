package missionsrenewed.rulecmd;

import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.CargoAPI;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.InteractionDialogPlugin;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.combat.BattleCreationContext;
import com.fs.starfarer.api.impl.campaign.FleetEncounterContext;
import com.fs.starfarer.api.impl.campaign.FleetInteractionDialogPluginImpl;
import com.fs.starfarer.api.impl.campaign.FleetInteractionDialogPluginImpl.FIDConfig;
import com.fs.starfarer.api.impl.campaign.FleetInteractionDialogPluginImpl.FIDConfigGen;
import com.fs.starfarer.api.impl.campaign.FleetInteractionDialogPluginImpl.FIDDelegate;
import com.fs.starfarer.api.impl.campaign.ids.MemFlags;
import com.fs.starfarer.api.impl.campaign.rulecmd.BaseCommandPlugin;
import com.fs.starfarer.api.impl.campaign.rulecmd.FireBest;
import com.fs.starfarer.api.util.Misc;
import missionsrenewed.missions.retrieval.RetrievalContract;

import java.util.List;
import java.util.Map;

/**
 * The player starts exploring a retrieval site that has guards (rules.csv, mr_siteGuardsMeet): they come out of hiding
 * and the game's own fleet encounter opens. They are never a fleet on the map, so patrols cannot beat them first
 * (author, 2026-12-27). Modelled on the game's SalvageDefenderInteraction. Beaten: back to the site's Explore and
 * Leave options, where the site's own automated defenses may still wait. Not beaten: the dialog closes and the guards
 * stay, with their losses, repairing as days pass.
 */
public class MRSiteGuards extends BaseCommandPlugin {

    @Override
    public boolean execute(String ruleId, InteractionDialogAPI dialog, List<Misc.Token> params, Map<String, MemoryAPI> memoryMap) {
        if (dialog == null) return false;
        SectorEntityToken site = dialog.getInteractionTarget();
        RetrievalContract contract = RetrievalContract.at(site);
        CampaignFleetAPI guards = contract == null ? null : contract.hiddenGuards();
        if (guards == null) {
            // The contract is over or the fleet cannot be built: the site opens as any other.
            site.getMemoryWithoutUpdate().unset(RetrievalContract.GUARDS_KEY);
            FireBest.fire(null, dialog, memoryMap, "DialogOptionSelected");
            return true;
        }
        dialog.getTextPanel().addPara("Ships power up all around you as your fleet moves in. "
                + "They were waiting for someone to come for what's inside.");

        // Threat fleets bring their own battle and loot rules.
        Object special = guards.getMemoryWithoutUpdate().get(MemFlags.FLEET_INTERACTION_DIALOG_CONFIG_OVERRIDE_GEN);
        FIDConfig config = special instanceof FIDConfigGen ? ((FIDConfigGen) special).createConfig() : new FIDConfig();
        config.leaveAlwaysAvailable = true;
        config.showCommLinkOption = false;
        config.showEngageText = false;
        config.showFleetAttitude = false;
        config.showTransponderStatus = false;
        config.showWarningDialogWhenNotHostile = false;
        config.alwaysAttackVsAttack = true;
        config.impactsEnemyReputation = false;
        // Nobody else joins, on either side.
        config.pullInAllies = false;
        config.pullInEnemies = false;
        config.pullInStations = false;
        config.firstTimeEngageOptionText = "Engage the guards";
        config.afterFirstTimeEngageOptionText = "Re-engage the guards";
        config.noSalvageLeaveOptionText = "Continue";
        config.dismissOnLeave = false;
        config.printXPToDialog = true;
        config.salvageRandom = Misc.getRandom(Misc.getSalvageSeed(site), 76);

        InteractionDialogPlugin sitePlugin = dialog.getPlugin();
        FIDDelegate own = config.delegate;
        FleetInteractionDialogPluginImpl plugin = new FleetInteractionDialogPluginImpl(config);
        config.delegate = new FIDDelegate() {
            @Override
            public void postPlayerSalvageGeneration(InteractionDialogAPI d, FleetEncounterContext context, CargoAPI salvage) {
                if (own != null) own.postPlayerSalvageGeneration(d, context, salvage);
            }

            @Override
            public void battleContextCreated(InteractionDialogAPI d, BattleCreationContext bcc) {
                bcc.aiRetreatAllowed = false;
                if (own != null) own.battleContextCreated(d, bcc);
            }

            @Override
            public void notifyLeave(InteractionDialogAPI d) {
                if (own != null) own.notifyLeave(d);
                d.setPlugin(sitePlugin);
                d.setInteractionTarget(site);
                FleetEncounterContext context = plugin.getContext() instanceof FleetEncounterContext
                        ? (FleetEncounterContext) plugin.getContext() : null;
                if (guards.isEmpty() || (context != null && context.didPlayerWinEncounterOutright())) {
                    contract.guardsBeaten();
                    d.setPromptText("You decide to...");
                    FireBest.fire(null, d, memoryMap, "MRSiteGuardsBeaten");
                } else {
                    contract.guardsRemain(context != null && context.isEngagedInHostilities());
                    d.dismiss();
                }
            }
        };

        dialog.setInteractionTarget(guards);
        dialog.setPlugin(plugin);
        plugin.init(dialog);
        return true;
    }
}
