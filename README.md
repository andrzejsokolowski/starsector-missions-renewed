# Missions - Renewed

A Starsector 0.98.5a mod by Oddisz. Bar missions sorted into tiers 0 to 7, from pocket money to jobs worth
millions, so contracts stay worth taking once your colonies earn a fortune.

Requires LunaLib.

## How it works

- Every bar has a chance (50 percent by default) to have a mission board. "Open the mission board" lists
  1 to 5 contracts by market size, each with its own tier and job type, for example "Tier 5 hauling":
  1 or 2 at size 4 and 5, 2 or 3 at size 6, 3 or 4 at size 7, 4 or 5 at size 8, always 5 at size 9 and up.
  Size 3 markets rarely have a board, with 1 contract. Smaller markets have none. Ship hand-overs are on the board too.
- Tiers are random, but keep to the tier that fits you, and each job type looks at what it needs (see "Your tier").
- Each contract pays an advance when you sign and the rest on completion. Missing the deadline or
  abandoning the contract charges a penalty, even if that leaves you in debt, and costs reputation with
  the client's faction.
- An offer for a job somewhere else shows a small map of the place under the client, as vanilla bar missions
  do. Its "Show intel" button opens the intel screen at that place, where you can lay in a course. Famous ship
  leads show the ship and have a "Look at the map" option.
- You can hold 3 contracts at once (a setting, 1 to 20). Investments do not count. Open contracts are in the intel screen under Missions, with an
  Abandon button.

## Job types

- **Hauling**: the client hands you the cargo. Deliver all of it to the named market before the
  deadline. Docking there completes the job. Running off with the cargo costs more than it is worth.
- **Fuel run**: the client fills your fuel tanks. Arrive with the full amount: every jump on the way
  burns into the delivery unless you bring spare fuel. Needs free fuel tank space.
- **Crew transport**: contract workers ride in your crew quarters. Crew lost in battle count against the
  delivery. Needs free crew quarters.
- **Contribution**: bring goods you find or buy yourself to a construction project at another market.
  The pay covers the goods about twice over. At tiers 4 to 6 the project may ask for a base-game colony item.
- **Investment**: put up a stake, get it back with profit after 5 to 12 months. No pulling out. The client
  calls the venture guaranteed, safe or risky: safe ones rarely fail and return half the stake when they
  do, risky ones pay much more but can lose all of it. Pirates and the Luddic Path do not offer them.
- **Combat**: someone was attacked near a planet in a nearby system and got away. Find the fleet that did
  it and destroy it. The job is done when it is destroyed or left with a quarter of its strength. The offer
  shows a glimpse of the fleet.
- **Marine operation**: a raid on a market hostile to the client to knock out a named industry (raiding
  costs standing with its owner), or garrison duty: bring your own marines to a market of the client's
  faction. Both need heavy armaments: a raid uses up one per 20 points of ground defense and the pay covers their
  price; a garrison wants some with the marines, except where they are illegal.
- **Expedition**: haul supplies to a camp at a planet in an uncolonised system. Fly close to the planet to
  deliver. Something may be waiting there; the terms say who is taking an interest in the route and how much
  ("Pirate interest: Severe").
- **Defense**: a fleet is gathering outside a market of the client's faction that has a station. It attacks when
  you come near the market. Destroy it, or leave it with a quarter of its strength. The station fights with you;
  patrols and other fleets stay out of it.
  The offer shows a glimpse of the fleet.
- **Famous ship lead**: pay for the location of one named warship. Every warship in the game is sorted by price
  into 8 equal groups, tier 0 the cheapest and tier 7 the most expensive, and the ship is drawn from its tier's
  group. It is a pristine derelict you can recover (unguarded, or with scavengers or a fleet hiding at it;
  high tier derelicts usually lie in dangerous systems), or the flagship of a hostile fleet, always recoverable
  once beaten. Always S-modded: 1 at tiers 0 to 2, 2 at 3 to 5, 3 at 6 and 7. The lead costs 40 percent of the
  ship's value plus 5 percent per S-mod.
- **Ship deal**: a client wants one ship from your fleet (never the flagship) and pays well over its value on
  the spot, more for a ship Starship Legends rates as well known; or a client sells you a ship (S-mods from
  tier 3) below its value, usually used with a few D-mods and cheaper for it, rarely pristine. The tier goes by
  the money: what the client pays, or the price you pay, on the Pay column of the tier table below. The offer
  shows the ship.
- **Conquest**: capture a market of a faction hostile to the client. Tier 5 and up, and only with
  Nexerelin, which adds invasions. Size 3 at tier 5, size 4 at tier 6, size 5 at tier 7. Story markets are
  never targets.
- **Salvage lead**: pay for the location of a debris field. Its loot grows with the tier, with colony items,
  AI cores and blueprints at high tiers. A few battered scavenger
  ships hide in it and come out when you assess it.
- **Retrieval**: salvage the client's items from a site and bring them back. The site is drawn at random by
  tier: caches, Domain-era probes and survey ships, mining stations, orbital habitats, research stations and
  Domain-era motherships, each with its own salvage on top, and some with their own automated defenses. The
  items are a random mix by tier: gamma and beta cores low, alpha cores at tiers 3 and 4, colony items (other
  mods' too) from tier 5, rarely an Omega core at tier 7. Higher tiers send you further, with stronger guards.
  Guards hide at the site and come out when you explore it, so no patrol can beat them for you.
  Hand the items over at the client's mission board for the pay, or keep them and pay their worth as the
  penalty. Sites, items and AI core worth are in data/config/missions_renewed/retrieval.json.
- **Assist**: fight alongside a fleet of the client's faction. Either the client's fleet waits for you near a
  planet and attacks an enemy fleet the moment you join it, or it holds near a planet while an enemy fleet circles
  out of range and strikes when you arrive. Beat the enemy with them. If the client's fleet is destroyed while the
  enemy still stands, the contract fails. Mostly in the system you are in. The offer shows the enemy fleet and the
  size of your side.
- **Evacuation**: take people off the client's colony before the deadline and bring them to another market, in as
  many trips as you like. About three trips' worth of people wait, for a fleet of that tier. Docking takes them
  aboard and lets them off, and each person who arrives is paid at once. Fewer than a quarter by the deadline fails.
- **Station repair**: bring materials to a market whose station is out of action. Bring them all at once or in parts:
  each load is paid and shortens the repair. Only offered while such a station is in reach, and never for player colonies.
- **VIP sightseeing**: tiers 0 to 2. Fly a passenger close to the planets they want to see, in any order, then dock
  back home. Tier 0 stays in the system, tier 1 goes to a planet in another system, tier 2 to two systems.
- Clients you satisfy may offer to become contacts, more often at higher tiers.
- Fights and finds the mod places itself often happen in the system you are in: combat, defense, salvage leads,
  retrievals and, at tiers 0 to 2, famous ship derelicts. 70 percent of the time at tiers 0 and 1, 50 at 2 and 3,
  35 at 4 and 5, 25 at 6 and 7, when the system can hold the job. Fleets waiting in a colonised system keep out
  of the patrols' way until you come close.
- Defense contracts are only for markets with a station. The attackers move when you come near the market.

## Your tier

| Job | Your tier comes from |
| --- | --- |
| Hauling | Cargo space |
| Fuel run | Fuel tanks |
| Crew transport, evacuation | Crew quarters beyond the crew your ships need |
| Marine operation | Marines aboard, and half of the room for more |
| Investment | Credits 80%, colony income 20% |
| Contribution, station repair | Cargo space 50%, credits 50% |
| Expedition | Cargo space 70%, warships 30% |
| Combat, defense, assist, conquest | Warships 90%, colony income 5%, credits 5% |
| Ship leads, ship deals, salvage leads, retrievals, VIP sightseeing | Warships 50%, colony income 30%, credits 20% (LunaLib) |

Space is the total, not what is free right now. Warships count by DP; civilian and mothballed ships do not.

## Tiers

| Tier | Pay | Hauling cargo | Enemy fleet | Fuel | Workers | Investment stake |
| --- | --- | --- | --- | --- | --- | --- |
| 0 | 5k to 20k | 100 to 300 units | about 10 DP | 100 to 300 | 50 to 150 | 5k to 15k |
| 1 | 20k to 45k | 300 to 800 | about 25 DP | 300 to 600 | 150 to 300 | 15k to 35k |
| 2 | 45k to 80k | 800 to 1,500 | about 45 DP | 600 to 1,000 | 300 to 600 | 35k to 60k |
| 3 | 80k to 150k | 1,500 to 3,500 | about 90 DP | 1,000 to 1,800 | 600 to 1,000 | 60k to 120k |
| 4 | 150k to 300k | 3,500 to 7,000 | about 180 DP | 1,800 to 3,000 | 1,000 to 1,600 | 120k to 250k |
| 5 | 300k to 600k | 7,000 to 13,000 | about 300 DP | 3,000 to 4,500 | 1,600 to 2,500 | 250k to 500k |
| 6 | 700k to 1.5M | 13,000 to 24,000 | about 400 DP | 4,500 to 6,500 | 2,500 to 3,500 | 500k to 1.2M |
| 7 | 3M to 4M | 24,000 to 40,000 | about 500 DP | 6,500 to 10,000 | 3,500 to 5,000 | 2M to 3M |

| Tier | Hassle money per light year |
| --- | --- |
| 0 / 1 / 2 | 500 / 1,000 / 1,500 |
| 3 / 4 / 5 | 3,000 / 5,000 / 8,000 |
| 6 / 7 | 10,000 / 15,000 |

Hassle is the distance you travel and the capacity a job needs. The bigger the hassle, the bigger the payout, on
top of the job's own pay ("Additional money for hassle level" in the terms).

- Distance: the table above, by the light years from the client to the job, the way back included. Nothing inside
  the client's own star system. Salvage leads put it into the field as extra salvage.
- Capacity: 30 credits per unit of cargo, 50 per unit of fuel, 90 per worker or marine, whatever the goods are
  worth. Loads above 7,000 cargo, 3,000 fuel or 1,600 people get a lower rate per unit, down to half; a bigger load never pays
  less.

At tiers 0 and 1, hauling, fuel runs, crew transport, contributions and garrison duty go to another market in
the client's star system when one takes the job, otherwise to the nearest within 6 light years; tier 2 goes up
to 8. Salvage leads and retrievals at tiers 0 and 1 also stay in the client's system when they can, and
expeditions at tiers 0 to 2 stay closer than higher tiers.

Up to tier 2, every enemy, guard and scavenger fleet uses only base-game ships from its faction's list, so a
modded ship that is far stronger than its DP (a mod can add its ships to the pirates' or scavengers' list)
never shows up in a low tier job. From tier 3, modded ships the faction knows appear again.

Hauling, fuel runs and crew transport pay a third of the tier's pay plus the hassle money: they rarely go wrong. LunaLib has a pay
multiplier for each job type, on top of the reward multiplier. It changes the money only, not the cargo or
marines a job asks for. Combat pays the
full amount up to tier 3, then 75 percent at tier 4, 60 at tier 5, 50 at tier 6 and 40 at tier 7 (1.2M to 1.6M).

Enemy fleets are measured in deployment points (DP), as in the refit screen. Raid targets are picked by ground defence: up to 150 at tier 0, 4,000 and more at tier 7.

Fuel and workers are capped so they are worth less than the pay, so low tiers often ask for less than
the table says.

## Settings (LunaLib)

- Chance of a mission board per bar.
- Focus on your tier: how closely boards keep to the tier that fits you. Your tier and the tiers one above and
  below are always equally likely; at the default (7) tiers two away come about a third as often and three or more
  away almost never. 0 makes the tier roll fully random.
- Your strength: how much warship DP, colony income and credits each count toward the tier of ship leads, ship
  deals, salvage leads and retrievals.
- Lowest and highest tier: bars only offer contracts in this range.
- Proving yourself (on by default): tiers open two at a time (a setting). Tiers 0 and 1 are open from the
  start; 3 contracts (a setting) of tier 0 or higher open 2 and 3, 3 of tier 2 or higher open 4 and 5, 3 of
  tier 4 or higher open 6 and 7. Ship purchases and sales and investments do not count.
- Open contracts at once: 1 to 20, 3 by default. Investments do not count.
- Job types: turn each one on or off.
- Reward multiplier and enemy strength multiplier.
- Debug: test mode, off by default. Every bar gets a mission board with an option to spawn any job type at any tier (ignoring
  the job type and tier settings), and open contracts get buttons to complete or fail them at once. For
  testing, not for normal play.

## Removing the mod

Contracts and the bar offer are stored in your save. Removing the mod from a game in progress breaks
that save.
