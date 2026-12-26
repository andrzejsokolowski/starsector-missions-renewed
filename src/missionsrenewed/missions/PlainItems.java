package missionsrenewed.missions;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CargoAPI;
import com.fs.starfarer.api.campaign.CargoStackAPI;
import com.fs.starfarer.api.campaign.SpecialItemData;
import com.fs.starfarer.api.campaign.SpecialItemPlugin;
import com.fs.starfarer.api.campaign.impl.items.GenericSpecialItemPlugin;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/**
 * Tells special items that are complete with their id alone (a nanoforge) from those that carry data of their own (a
 * blueprint's ship, the goods of an Industrial Evolution VPC). Contracts name an item by id only, so they may only
 * ask for the first kind (1.4.3): the second kind would be created blank and never match the real thing.
 */
public final class PlainItems {

    /** Per item id. Item specs do not change while the game runs. */
    private static final Map<String, Boolean> KNOWN = new HashMap<>();

    /**
     * The base game's colony items. Told apart by id, not by SpecialItemSpecAPI.getSourceMod: a mod that re-registers
     * them (Animated Items does, for its icons) would make them look modded.
     */
    private static final java.util.Set<String> BASE_GAME_COLONY_ITEMS = new java.util.HashSet<>(java.util.Arrays.asList(
            "corrupted_nanoforge", "pristine_nanoforge", "synchrotron", "orbital_fusion_lamp", "coronal_portal",
            "mantle_bore", "catalytic_core", "soil_nanites", "biofactory_embryo", "fullerene_spool", "plasma_dynamo",
            "cryoarithmetic_engine", "drone_replicator", "dealmaker_holosuite"));

    private PlainItems() {}

    public static boolean isBaseGameColonyItem(String id) {
        return BASE_GAME_COLONY_ITEMS.contains(id);
    }

    public static boolean isPlain(String id) {
        Boolean known = KNOWN.get(id);
        if (known == null) {
            known = check(id);
            KNOWN.put(id, known);
            if (!known) Global.getLogger(PlainItems.class).info("Contracts skip " + id + ": the item carries its own data");
        }
        return known;
    }

    private static boolean check(String id) {
        try {
            // A real stack, because some mods' item plugins read it when they start.
            CargoAPI cargo = Global.getFactory().createCargo(true);
            cargo.addSpecial(new SpecialItemData(id, null), 1);
            for (CargoStackAPI stack : cargo.getStacksCopy()) {
                SpecialItemPlugin plugin = stack.getPlugin();
                // Colony items use the generic plugin or extend it; blueprints and the like do not.
                if (!(plugin instanceof GenericSpecialItemPlugin)) return false;
                // What the game asks an item for when it drops as loot: a plain item answers with nothing.
                String data = plugin.resolveDropParamsToSpecificItemData("", new Random(0));
                return data == null || data.isEmpty();
            }
            return false;
        } catch (Exception e) {
            // It cannot even be made without data.
            return false;
        }
    }
}
