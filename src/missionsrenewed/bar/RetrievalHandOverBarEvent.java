package missionsrenewed.bar;

import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.impl.campaign.intel.bar.events.BaseBarEvent;
import com.fs.starfarer.api.util.Misc;
import missionsrenewed.missions.retrieval.RetrievalContract;

import java.util.Map;

/**
 * Hands the retrieved items to the client (MSR-32). Never registered: MissionBoardBarEvent runs a fresh one as a
 * sub-screen of the board at the client's market, and returns to the board when this one is done. Nothing changes
 * hands until the player picks "Hand over", so keeping the items stays a choice.
 */
public class RetrievalHandOverBarEvent extends BaseBarEvent {

    private enum Option { GIVE, LEAVE }

    private final transient RetrievalContract contract;

    public RetrievalHandOverBarEvent(RetrievalContract contract) {
        this.contract = contract;
    }

    @Override
    public String getBarEventId() {
        return "missions_renewed_retrieval_hand_over";
    }

    @Override
    public void init(InteractionDialogAPI dialog, Map<String, MemoryAPI> memoryMap) {
        super.init(dialog, memoryMap);
        done = false;
        noContinue = false;
        options.clearOptions();
        dialog.getVisualPanel().showPersonInfo(contract.getClientPerson(), true);
        String name = contract.getClientPerson().getNameString();
        if (contract.carriesItems()) {
            text.addPara(name + " looks up as you sit down. \"You have " + contract.itemsPhrase() + "?\"");
            options.addOption("Hand over " + contract.itemsPhrase(), Option.GIVE);
        } else {
            text.addPara(name + " looks you over. \"Come back when you have " + contract.itemsPhrase() + " with you.\"");
            text.addPara("Your cargo does not hold " + contract.itemsPhrase() + ".", Misc.getNegativeHighlightColor());
        }
        options.addOption("Back to the board", Option.LEAVE);
        OfferScreen.escapeTo(options, Option.LEAVE);
    }

    @Override
    public void optionSelected(String optionText, Object optionData) {
        if (optionData == Option.GIVE) {
            text.addPara(contract.getClientPerson().getNameString() + " checks every seal twice, then the payment clears.");
            contract.handOver(text);
            options.clearOptions();
            options.addOption("Back to the board", Option.LEAVE);
            OfferScreen.escapeTo(options, Option.LEAVE);
        } else if (optionData == Option.LEAVE) {
            noContinue = true;
            done = true;
        }
    }
}
