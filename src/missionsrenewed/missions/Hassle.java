package missionsrenewed.missions;

import missionsrenewed.Settings;
import missionsrenewed.tiers.Tier;

/**
 * Hassle: the distance travelled and the capacity a job needs (author, 2026-12-25: "The bigger the hassle, the bigger
 * the payout", and "the primary limiter for logistic jobs is the capacity - not the thing being transported"). It is
 * paid on top of the job's own pay and shown on its own terms line, so 2,000 units of ore pay as much hassle money as
 * 2,000 units of rare metals.
 *
 * Distance: the tier's tripPay per light year, the way back included, nothing inside one star system. Capacity:
 * credits per unit of room. The author's figure: 2,000 cargo over 8 light years pays about 120,000 in all.
 */
public final class Hassle {

    /** What a job fills, with the credits per unit and the units paid at the full rate (the top of tier 4). */
    public enum Room {
        CARGO(30f, 7000f),
        FUEL(50f, 3000f),
        /** Crew quarters: workers and marines. */
        BERTHS(90f, 1600f);

        final float perUnit;
        final float fullUnits;

        Room(float perUnit, float fullUnits) {
            this.perUnit = perUnit;
            this.fullUnits = fullUnits;
        }
    }

    private Hassle() {}

    /** Hassle money for a job that only asks for the trip. */
    public static int pay(Tier tier, float lightYears, MissionFamily family) {
        return pay(tier, lightYears, Room.CARGO, 0, family);
    }

    /** Hassle money for the trip and the room the job takes, scaled by the money settings. */
    public static int pay(Tier tier, float lightYears, Room room, int units, MissionFamily family) {
        float distance = lightYears < 0.5f ? 0f : lightYears * tier.tripPayPerLY;
        float value = (distance + capacity(room, units)) * Settings.rewardMult() * Settings.payMult(family);
        return value < 250f ? 0 : Places.roundTo(value, 500);
    }

    /**
     * The full rate up to fullUnits, half the rate for the whole load once that is more. In between it stays level, so
     * a bigger load never pays less.
     */
    static float capacity(Room room, int units) {
        return room.perUnit * Math.max(Math.min(units, room.fullUnits), units / 2f);
    }
}
