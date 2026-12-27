# Missions - Renewed

These instructions apply to this repository, including when it is opened without the parent mod workspace.
The workspace `AGENTS.md` one folder up still governs releases, packaging, Git identity and communication.

## Venolio

Tasks, history, test lists and the design Q and A: the **Missions - Renewed board** in the author's
Venolio app (space Local files, page Starsector mods), database
`2ecfbb61-2f72-40f1-8135-4fbd77ad35b8`. Ticket ids start with MSR. Working rules and game API notes:
**Claude Information** (database `403b0ef6-5c01-4432-a3d3-5e6384ec98c2`), starting with "Start here:
working on Starsector mods through Venolio". Update the board during the work. Venolio shows no
ticket numbers yet, so find a ticket by its title. Read the board with `query_database` on the
database id above, and open a ticket with `fetch` or `get_page`. Notion is no longer used (since
2026-12-08). The Venolio tools (`mcp__venolio__*`) are deferred: load them with ToolSearch first.

## Build

`./gradlew releaseZip` compiles against the game and LunaLib (`gradle.properties` names the game folder),
runs the checks and writes `MissionsRenewed.zip` in this folder. Mod id `missions_renewed`, package
`missionsrenewed`, staging folder `MissionsRenewed`. Plain Java 17, no Kotlin.

## Layout

- `data/config/missions_renewed/tiers.json` - tiers 0 to 7: credit reward, hostile fleet size in deployment points (`deploymentPoints`; fleets the game generates by fleet points are trimmed to it), cargo
  units, fuel units, crew and investment stake as [min, max], plus a pick weight. `TierTable` reads it with
  `getMergedJSON`, so other mods can add to it. The build checks 0 to 7 are present and every range is sane.
- `src/missionsrenewed/bar/MissionBoardBarEvent` - the one bar event, the mission board (0.7.0, MSR-24). One
  instance lives in `PortsideBarData` for good (`isAlwaysShow`, never pinned by `wasShownAtMarket`). The bar
  shows one option, "Open the mission board". Each market rolls `$missions_renewed_offer` in its memory for
  20 to 40 days: "none", or 1 to 5 lines joined by ';' (`lineCount` by market size, Andrzej's table on MSR-24: size 3 rarely 1, 4: 1-2, 5: 1-2 mostly 2, 6: 2-3, 7: 3-4, 8: 4-5, 9+: 5, size 2 and below none), each "<tier>|<FAMILY>"
  with its own tier roll, or "-" once signed. A pre-0.7.0 single line reads as a board of one. Seeded by
  `BarEventManager.getSeed` so a reload does not re-roll. BarCMD caps the events per visit but does not
  count always-show ones, which is why this is not a normal bar event creator.
- `MissionsRenewedModPlugin` - loads the tier table at startup, keeps exactly one board event per save,
  and on the first load of an existing save clears every market's roll and `$BarCMD_shownEvents` (BarCMD
  ignores events missing from that list until it expires, up to 40 days).
- `src/missionsrenewed/tiers/PlayerTier` - places the player on the table (0.9.1, MSR-29): fleet DP vs
  deploymentPoints min, colony income per month vs reward min and credits vs stake min, each placed smoothly
  (`smooth`: tier reached plus the fraction toward the next minimum), blended by LunaLib weights
  `mr_tierWeightFleet` 50 / `mr_tierWeightIncome` 30 / `mr_tierWeightCredits` 20, rounded. The fleet measure counts
  warships only since 1.4.2 (`FleetMemberAPI.isCivilian` left out). The roll multiplies each tier's weight by
  `PlayerTier.leanMult` (1.4.2, author 2026-12-12: "Equal chances for Your tier +/- 1, smaller chance for your tier
  +/- 2 and basically no chance for +/- 3"): 1 within one tier, then e ^ -(pull x (distance - 1)^2), pull = 0.15 x
  LunaLib `mr_tierFocus` (0 to 10, default 7: two away 0.35, three away 0.015). Player at 3, all open: about 27
  percent each for 2, 3, 4; 9 each for 1 and 5. History: 1.4.1 used 1 + 0.4 x focus^2 x 0.25 ^ distance (half at the
  player's tier, "overcorrected"); before that `mr_playerLean` (1 + lean, 1 + lean/2 next to it), which left tiers
  5-7 at about 30 percent together for a tier 1 player.
- `src/missionsrenewed/missions/MissionFamily` - combat, hauling, fuel run, crew transport, marines,
  investment, contribution, expedition. The bar option shows "(tier N, family)". Only families with
  `playable` true are rolled (hauling, fuel run, crew transport, contribution, investment). `Contracts`
  maps a type to its builder and says whether a market can offer it. The design answers that govern
  missions are on ticket MSR-1.
- `src/missionsrenewed/missions/ContractIntel` - base for every signed contract: advance on signing,
  payment on success, penalty on failure or abandon (taken even into debt), reputation with the client's
  faction, deadline, at most `Settings.maxOpen` at once (LunaLib `mr_maxOpen`, 1 to 20,
  default 3; investments return false from `countsTowardLimit`, 1.5.1), Abandon button in the intel screen. Each type also
  writes its own bar offer (`addOfferText`, `addOfferTerms`, `cannotSignReason`), shown by `bar/OfferScreen`.
- `src/missionsrenewed/missions/delivery/` - `DeliveryContract` (bring N units to a destination; docking
  there with all of it completes the job) and its types: `hauling/HaulingContract` (kept in the old
  package and with the old field names, because 0.1.0 saves hold it), `FuelRunContract` (fuel tanks),
  `CrewTransportContract` (crew quarters) and `ContributionContract` (the player finds the goods, or one
  colony item at tiers 4 to 6). `DeliveryContracts.build` picks a destination (size 3+, not hostile to the
  player or the client, 3 to 10 + 4 x tier light years). Hauling, fuel runs and crew transport pay a third of the rolled reward (`EASY_PAY_SHARE`);
  the cargo cap still uses the full reward. Handed-over goods stay under 60 percent of the
  pay, and the penalty is at least advance + goods value. Deadline: twice the trip at burn 8 plus 20 days.
  `DeliveryListener` (transient, added every load) completes jobs on docking.
- `src/missionsrenewed/missions/investment/` - stake on signing (negative advance), payout after 5 to 12
  months, stake refunded if the market dies. No pirates or Pathers. Since 0.8.0 (MSR-7) no withdrawal
  (`canAbandon` false) and a hidden `failChance` by risk: guaranteed 0, safe 5-15 percent (fails return half
  the stake), risky 30-50 percent (fails lose all); profit x0.6 / x1 / x2.2. The client says the risk in words.
- `src/missionsrenewed/missions/combat/` - `CombatContract` (a fleet spawned on signing near a planet,
  preferably in an uncolonised system; done when the player fights it and it is destroyed or down to a
  quarter of its fleet points; void if someone else kills it). `EnemyFleets` picks and builds enemies:
  tiers 0 to 4 pirates or Pathers from FleetFactoryV3 (Tahlan's `tahlan_legioinfernalis` counts as pirates, 0.8.2). Tiers 5 to 7 (0.8.1, Andrzej: the strange enemies
  "pretty much never attack anything"): an elite FleetFactoryV3 war fleet of a faction hostile to the client
  (`warFleetFactions`: shown in the intel tab, has ships, not pirates, Pathers, Omega, Threat, Dwellers,
  Remnants, derelicts or a group's faction; pirates and Pathers only when no other faction is hostile), sharing
  `HOSTILE_FACTION_WEIGHT` 60 against the groups' own weights in
  `data/config/missions_renewed/enemy_fleets.json` (Threat and Dwellers 1.5, Omega 1 and tier 7 only with at
  most one Tesseract and half the DP via `limits` and `strength`, modded groups 5). Groups are hand-built from variants with no inflater, AI cores on
  automated ships only where `aiCores` is true, plus the game's ThreatFIDConfig or Dweller drop groups as
  its own fleets have them; or generated from a modded faction, `aiCores` then sets FleetParamsV3.aiCores;
  groups whose faction is missing are skipped). Every contract fleet ends with GO_TO_LOCATION_AND_DESPAWN.
- Both bar events reset BaseBarEvent's transient `done` and `noContinue` in init: the board is one instance
  for the whole session, and BarEventDialogPlugin ends the event right after init when `done` is still set.
  Offers are built through `Contracts.safeBuild`, so a builder that throws gives no offer instead of a crash.
- `src/missionsrenewed/missions/marines/` - `RaidContract` (disrupt a named industry at a market hostile to
  the client, picked by `MarketCMD.getDefenderStr` inside the tier's `marines` range; `RaidListener`,
  transient, reports raids and tactical/saturation bombardments, which count when they hit the named industry)
  and `RaidContracts` (raid or `delivery/GarrisonContract`, the player's marines to a same-faction market).
  The target is never tagged `unraidable` (Patrol HQ, Military Base, High Command, ground defenses, stations:
  the raid screen never lists them; MSR-10, 1.1.1). Contracts signed before 1.1.1 on such a target complete
  once it is disrupted, and kept unsigned offers that name one fail `offerStillValid`, so the board rebuilds them.
- `Places.pickSystem` (combat, expedition, salvage and famous ship leads) only takes systems that pass
  `Places.contractSafe` (0.8.4): no theme_special / pk_system / system_already_used_for_story /
  not_random_mission_target. Dangerous systems are allowed (Andrzej, 2026-11-15); `Places.dangerous`
  (theme_unsafe, Remnant main/resurgent, DME theme_breakers*) gets `dangerWeight`: famous ship derelicts 2 at
  tiers 3-4 and 8 from tier 5.
- The bar only offers "Open the mission board" when `shownLines` or a hand-over has something (1.0.1; the bar
  caches its event list, so `shouldShowAtMarket` alone can be stale). Test mode always offers it.
- The board builds every live line when it is counted or shown (`shownLines`, 0.8.7) and closes lines whose
  builder returns null, so nothing listed says "no longer on offer". Famous ship holders (flagship escorts and
  derelict guard fleets, 0.8.8) come from `EnemyFleets.pickFamousShipHolder`: pirates and Path always (weight 3),
  any other intel-tab faction with ships at player rep 10 or lower (weight 1, Legio included, never the
  commission faction or a group's); no holder = derelict; no system in
  range = retry out to 80 LY.
- No check for replaced systems (0.8.4 had one, removed in 0.8.5): Andrzej, 2026-11-15, mods replace systems
  only at sector generation, before any contract exists.
- Famous ship lead guards (0.8.5, `ShipLeadContract.guards`; 0 on older saves = guarded exactly when escortKey is
  set): derelicts 30 percent unguarded, 30 percent scavengers (`EnemyFleets.buildScavengers`, a quarter of the tier's
  DP), 40 percent a `pickEnemy` fleet of 30 to 100 percent of the tier's DP; a flagship's escort is 60 to 130
  percent minus the ship's DP. Fee = hull value x (0.40 + 0.05 x S-mods), no tier cap (Andrzej: tie it to value; 0.40 since 0.8.6).
- `src/missionsrenewed/missions/expedition/` - cargo to a planet in an uncolonised system (`Places`), delivered
  by flying within 300 units. The ambush is rolled at offer time from a shown chance and spawned when the
  player enters the system.
- `delivery/SmugglingContract` - dropped in 0.4.6 (MSR-12): `MissionFamily.SMUGGLING` is not playable and nothing
  builds one. The class and the enum value stay so saves with an open contract or a rolled offer still load.
- Combat pay: `CombatContracts.PAY_SHARE` per tier (1, 1, 1, 1, 0.75, 0.6, 0.5, 0.4) of the tier reward.
- Combat targets and ambushes are anonymous (`EnemyFleets.ANONYMOUS_NAME`, offers say only where someone was
  attacked): Andrzej wants the enemy to be a surprise. Never name Omega, Threat, Dwellers or modded enemies in
  offers, intel, LunaLib text, README or the forum post.
- 0.6.0 job types:
  - `defense/` - `DefenseContract` (0.8.0): the fleet spawns on signing 2500 units out from a same-faction market
    (`EnemyFleets.placeGathering`: HOLD, ignored by and ignoring other fleets) and attacks (`startAttack`,
    ATTACK_LOCATION) when the player enters the system. Beaten with the player in the fight = done, beaten
    without the player = void, still there at the deadline (round trip + 30 days) = failed. `pickEnemy(...,
    mustBeHostile)` keeps the attackers hostile to the market so its station fights.
  - `lead/ShipLeadContract`: negative advance (the price of the lead), no pay or penalty. A pristine derelict
    (`BaseThemeGenerator.addSalvageEntity` WRECK + `ShipRecoverySpecialData`, guards from tier 3) or a pirate or
    Pather flagship tagged `Tags.VARIANT_ALWAYS_RECOVERABLE`. The famous ship comes from `Hulls.pickFamous`
    (0.8.2, Andrzej's percentile rule): every usable warship base hull (no freighter, tanker, liner or transport
    hints) sorted by base value, cut into 8 equal slices, the tier's slice drawn evenly. `Hulls.famousSMods`:
    1 / 2 / 3 S-mods at tiers 0-2 / 3-5 / 6-7. The lead fee is capped at half the tier's `rewardMax`.
    `ships/Hulls` picks stock variants by a hull test
    (`pickVariant`), skipping stations, modules, unboardable, hidden, civilian, automated and D-hulls.
  - `ships/ShipWantedContract` (0.8.0: a client wants one named ship from the player's fleet whose pay fits the tier,
    never the flagship; pays hull value x (1.3 + 0.05 x tier) x Starship Legends fame on signing) and
    `ShipSaleContract` (client sells the player a ship; completes on signing; since 0.8.1 pristine only 15
    percent of the time, otherwise 1 to 4 D-mods from `conditionSeed` and 7 percent of hull value off per D-mod). `ShipDealContracts` picks
    one of the two. Tier by money (1.5.2, author 2026-12-26; was the ship's DP): the pay or the sale price, before the
    LunaLib multipliers, from the tier's reward min up to the next tier's (`TierTable.moneyFits`). The board skips a
    ship deal tier with no ship at all (`ShipDealContracts.possible`): no base-game ship is worth tier 7. `ShipOrderContract` + `bar/HandOverBarEvent` (0.6.0 hull orders) stay only for old saves.
  - `compat/Legends` reads Starship Legends fame (`RepRecord.getTier().ordinal()`, 0 to 5) through
    `LegendsBridge`, the only class that names its types, compiled against its jar (`compileOnly`) and only
    called when the mod is enabled.
  - Offers that are about one ship show it on the right (`ContractIntel.showOfferVisual`, the game's
    `VisualPanelAPI.showFleetMemberInfo(member, true)` as vanilla's SurplusShipHull does). Combat and defense
    offers build their fleet from the seed at offer time and show a glimpse (`combat/FleetPreview`,
    `addShipList` like PersonBountyIntel); signing spawns that same fleet.
  - Offer map (1.1.0, MSR-31): `OfferScreen` shows `ContractIntel.showOfferMap` (client portrait + vanilla
    `VisualPanelAPI.showMapMarker`, as DeliveryBarEvent does) when `offerMapTarget` (the intel's `getMapLocation(null)`,
    null when it is the market the player stands in) has a place. The game's small map has a "Show intel" button that
    opens the intel tab at the marker, where the player lays in a course. `showMapMarker` only sits under a person
    panel; on any other visual it replaces it, so offers with `hasOwnOfferPicture` (ship leads) keep the ship and get
    a "Look at the map" / "Look at the ship" option (`OfferScreen.SWAP_PICTURE`, handled before anything else in
    both bar events). The board keeps the picture up after signing (`showBoard(true)`). `ContractIntel.foundOr`:
    derelicts and debris fields are the map location only once found (vanilla `getMapLocationFor`), the anchor before.
  - `conquest/` - Nexerelin only (`ConquestContracts.canOffer`), `MissionFamily.minTier` 5; market size 3 / 4 / 5
    at tier 5 / 6 / 7 (MSR-22). Never story markets (`isStoryMarket`: a list of core ids, `Misc.isStoryCritical`,
    `Tags.NOT_RANDOM_MISSION_TARGET`). Done when the market passes to the client's faction, the player's faction
    or the player's commission faction.
  - `lead/SalvageLeadContract`: `Misc.addDebrisField` with BASIC loot worth half the tier reward and extra
    drop-group rolls by tier (`EXTRA_DROPS`, raised in 0.8.0); reaching the field completes the lead, the loot is
    the game's own salvage screen. Scavengers hide in it (`EnemyFleets.buildScavengers`: scavenger faction,
    quality 0, no officers, a quarter of the tier's DP).
  - `retrieval/` (1.2.0, MSR-32, released 2026-12-07 after the author approved the prototype). Data:
    `data/config/missions_renewed/retrieval.json` (`RetrievalTable`, merged across mods, loaded in onApplicationLoad,
    checked by the build): AI core worth (gamma 10k, beta 40k, alpha 300k, Omega 1.5M, the author's figures; AI cores
    have no list price in commodities.csv), item value per tier, max items, the item pool and the site pool.
    `RetrievalContract` puts the drawn site near a planet on signing (`BaseThemeGenerator.addSalvageEntity`; vanilla
    caches, Domain-era probe, survey ship and mothership, the derelict mining/research stations and orbital habitat,
    whose `Entities.STATION_*` constants end in `_remnant`). The site keeps its own salvage and its own automated
    defenses (shown as likely/certain from its salvage spec; DEX makes them stronger). The client's items go in as
    extra salvage (`BaseSalvageSpecial.addExtraSalvage`), plus a few extra drop rolls from tier 4. Items: a main piece
    worth at least min(25 percent of the rolled value, 200k) first, then random fill up to maxItems; other mods' colony
    items share 15 percent of a colony entry's weight (base game items told apart by id, because Animated Items
    re-registers them). Items that carry their own data (IndEvo's VPCs: which goods they make) are never asked for,
    here or in contributions (`missions/PlainItems`, 1.4.3): a contract names an item by id only. Tier 7 is an Omega core alone 15 percent of the time at 1.5x pay. No modded sites ship: every
    salvage site in the author's mod list belongs to its mod's own story or setup (Ship Mastery concealed stations,
    Jaydee's siphon station, Trails' strange station, Unthemed Weapons caches; RAT relics are not salvage at all).
    The contract is an `ExtraSalvageShownListener`: the game reports when the loot screen shows the items, then
    `retrieved` is set (backup: the site left the map). From then the client's board lists "Hand over ..."
    (`bar/RetrievalHandOverBarEvent`); docking hands nothing over, so keeping stays a choice. Penalties: never
    retrieved = advance + 40 percent of the pay; retrieved and kept (intel button or deadline) = advance + the
    items' worth. Tiers 0-1 use the client's own system when it can hold a contract. Guards hide in the site since 1.7.1,
    those of derelict ship leads and salvage leads since 1.7.2
    (author, 2026-12-27: a system's patrols beat the scavengers before the player came): the site's memory has
    `$missions_renewed_guards`, `data/campaign/rules.csv` sends "Explore" to `rulecmd/MRSiteGuards`, which opens the
    encounter with the site's `combat/HiddenGuards` (kept in the site's memory, built then, from the seed); the site's own automated defenses
    come after. Guards by tier from none to an
    anonymous `pickEnemy` fleet at 60-110 percent of the tier's DP.
  - `MissionFamily.minTier` + `Contracts.canOffer(family, market, tier)`: the bar draws the type first and skips it when the
    tier drawn for it is below its minimum (1.5.0). Test mode greys out tiers below a type's minimum.
- 1.6.0 (author, 2026-12-26):
  - `delivery/LoadsContract`: paid by the load on docking, no advance; done at a quarter or more by the deadline.
    `EvacuationContract` (origin is the colony in trouble, a story only, the market is never harmed; three fleets' worth
    of people as crew; onboard ones leave when it ends) and `StationRepairContract` (a REAL disrupted station industry,
    `Misc.getStationIndustry(...).isDisrupted()`; a load takes its share of the days left; never player markets: "so the
    player can't disrupt and repair it's own station for money"). `LoadsContracts` builds both. The board draws station
    repair three times as often while a damaged station is in reach, because that is rare.
  - `vip/`: sightseeing, `MissionFamily.maxTier` 2. No dangerous, story, black hole, pulsar or hostile systems.
  - `marines/HeavyArms`: raids take defense / 20 armaments (pay raised by their base price; bombardments need none),
    garrisons spend 20 percent of the value on them unless illegal at the destination. 0 on older contracts.
  - Contributions ask for the 14 base-game colony items only (`PlainItems.isBaseGameColonyItem`). Retrievals still
    draw other mods' items 15 percent of the time.
  - Rejected: monthly supply contracts (would compete with Theory of Toolbox).
- Completed contracts offer the client as a potential contact (`ContactIntel.addPotentialContact`).
- Proving yourself (LunaLib `mr_proving`, default on, `mr_provingCount` default 3, `mr_provingStep` default 2,
  MSR-25): `tiers/Proving` counts completed contracts per tier in sector memory (`$missions_renewed_done_tier_<n>`).
  Tiers open in steps (0.8.2): with step 2, 0-1 open; provingCount completions at tier 0+ open 2-3, at 2+ open
  4-5, at 4+ open 6-7. `countsAsProof` is false for ship sales,
  wanted ships and investments. Test mode ignores it.
- Offer text is the client talking, in character (Andrzej, 2026-11-12): no narrator lines that explain the
  rules ("the breach clause applies"), no exact odds the client could not know. The terms box under it stays
  plain.
- LunaLib `mr_job_<type>` (lower-case enum name) switches each type, `mr_minTier` / `mr_maxTier` bound the
  roll (swapped when crossed). `liveOffer` hides rolled offers that no longer fit, the roll skips them.
- Test mode (LunaLib `mr_testMode`, in the Debug section, ignores the job and tier settings): the board adds an option that runs a fresh
  `TestContractBarEvent` as a sub-screen (the board forwards `optionSelected` to it and shows the board again
  when it sets `done`; `HandOverBarEvent` runs the same way, so neither is ever registered).
  It builds any type and tier on the spot and ignores the open contract limit. Intel gets Complete now and
  Fail now buttons.
- `DeliveryListener` also puts the board event on `$BarCMD_shownEvents` when a market is opened: BarCMD
  ignores events missing from that list until it expires, which hid new offers and the test option.
- The bar keeps each line's unsigned contract in market memory (`$missions_renewed_contract` for line 0,
  that key + the line number for the others) for the rest of the board's time, so looking twice shows the same
  terms. Signing marks only that line taken.
- Hassle money (1.5.0, author 2026-12-25: "The bigger the hassle, the bigger the payout ... Hassle is defined as
  distance travelled, capacity needed"; replaces the 1.3.0 trip money). `missions/Hassle.pay(tier, ly, room, units,
  family)`: `tiers.json` `tripPay` per light year (0 inside one system; build checks it never drops) plus credits per
  unit of room: cargo 30, fuel 50, berths 90 (workers, marines), never the goods' worth. His figure: 2,000 cargo over
  8 LY pays about 120k. Full rate up to the top of tier 4 (7,000 / 3,000 / 1,600 units), then level until half the
  rate for the whole load is more. Times rewardMult and the type's payMult. Capacity counts for hauling, fuel runs,
  crew transport, contributions (not colony items), garrison and expeditions; distance for those and raids, combat,
  defense, assist and retrievals; salvage leads add the distance part to the loot. Ship leads, ship deals, investments and
  conquest get none. The advance is a share of the base pay only; hassle money is part of `onSuccess`, stored with
  `ContractIntel.withHassle` (field still `tripPay`, saves hold it) and shown as "Additional money for hassle level"
  under a payment line without it. Penalties use the total.
- Tier per job type (1.5.0, author 2026-12-25): `PlayerTier.forJob`. The board draws the type first, then the tier
  around `estimate(family)`. Holds, tanks and berths are totals, not free room; berths leave out the ships' minimum
  crew. The `mr_tierWeight*` blend below serves ship leads, ship deals, salvage leads and retrievals only.
- Low tier distances (1.3.0): `DeliveryContracts` tiers 0-1 try markets in the client's own system first
  (`SAME_SYSTEM_MAX_TIER`), else 0 to 6 LY; tier 2 0 to 8 LY; from tier 3 3 to 10 + 4 x tier. Expeditions tiers 0-2:
  4 + 2t to 10 + 4t LY. Salvage leads tiers 0-1 own system (else up to 6 LY), tier 2 4 to 12 LY, all with an 80 LY
  fallback. `Places.howFar` writes "in this star system" or "N light years away" in every terms box.
- Base-game ships at tiers 0-2 (1.3.0, the author's choice 2026-12-12; Lost Sector puts its Verity, Malediction,
  Stalwart, Reverie and Borealis on the scavengers' own list): `EnemyFleets.createFleet` takes every hull whose
  `ShipHullSpecAPI.getSourceMod()` is not null off the faction's known ships while FleetFactoryV3 builds, then
  restores them (priority and timestamps too). The source mod comes from the ship_data.csv row, so a base-game hull
  a mod rewrites (Onslaught, Paragon, Doom in the author's list) counts as modded; none is a low tier ship. `pickEnemy` and
  `pickFamousShipHolder(tier, ...)` skip factions with fewer than 3 base-game hulls at tiers 0-2 (Legio Infernalis).
- In-system jobs (1.4.0, author 2026-12-12: "I really like those that don't make you travel"): `Places.homeChance`
  by tier (0.7, 0.7, 0.5, 0.5, 0.35, 0.35, 0.25, 0.25) and `Places.rollHomeSystem` (the bar's system when usable,
  contractSafe and with a planet) are tried first by combat, defense (a same-system market with a station),
  salvage leads and retrievals from tier 2 (tiers 0-1 already stay home), famous ship derelicts at tiers 0-2 only
  (higher tiers keep the dangerous-system rule; flagship leads never), and assist (0.8). Hauling, contributions,
  expeditions, raids and conquest are travel jobs by design. Combat targets in a colonised system get
  `EnemyFleets.holdQuiet` (ignore / ignored by other fleets, still see the player) until the player is within
  3000 units, so patrols do not void the contract. `Places.pickQuietPlanet` (moved from RetrievalContracts) prefers
  planets without a colony.
- Defense (1.4.0): only markets with `Misc.getStationIndustry` (author, as More Military Missions); the attack starts
  when the player is within 3000 units of the market or the attackers (was: entering the system, which started an
  in-system defense while the player was still docked). Since 1.5.3 the attackers keep `holdQuiet` during the attack
  too and INTERCEPT the station fleet (author, 2026-12-26: patrols swarmed them while the player watched; More Military
  Missions keeps its attackers ignored as well). The flags do not stop a fleet from engaging its own order's target.
- `assist/` (1.4.0, MSR ticket "Mission type: assist"): `AssistContract` ATTACK (enemy orbits a quiet planet, the
  client's fleet holds 2600 units out on the side facing the client's market) or DEFEND (client's fleet orbits, enemy
  holds 2600 out). Both `holdQuiet` until the player is within 1600 units of either, then `wake` and the attacker
  INTERCEPTs the other. Enemy 110-140 percent of the tier's DP from `pickEnemy(..., mustBeHostile)`, client's fleet
  40-70 percent of the enemy from `EnemyFleets.buildFriendly` (generated, no hostility flags). Done: enemy destroyed or
  at a quarter of its DP after the player fought it. Failed: client's fleet wiped out while the enemy stands
  (`friendlyLost`, settled on the next update so a battle that beats both sides completes), or the deadline. Void:
  enemy beaten without the player, or gone. Pay as combat (`CombatContracts.payShare`) plus hassle money; advance 10,
  penalty 25 percent. `AssistContracts.canOffer`: not at player colonies, the faction has ships. 80 percent in the
  bar's system, else 2 to 6 + 3 x tier LY.
- Escape (1.3.0, a player on Discord): `OfferScreen.escapeTo` puts KEY_ESCAPE on Leave and on every Back option of the
  board and its sub-screens.
- `src/missionsrenewed/Settings` - LunaLib reads with defaults. `payMult(family)` (`mr_pay_<type>`) scales the money of
  one job type on top of `rewardMult`; builders keep the rolled reward for cargo, goods and marine amounts and use
  the multiplied pay only for advance, payment and penalty.

- Other bar missions (1.7.0, author 2026-12-27): LunaLib tab "Bar missions". `bar/BarMissions` is the catalog: base game
  types have fixed rows in LunaSettings.csv (REPEATABLE goes with `mr_bar_removeVanilla`, SPECIAL stays), modded ones
  get a switch at startup through `LunaSettings.SettingsCreator`. Types mods add in code exist only in a campaign, so
  they are noted in saves/common `missions_renewed_bar_missions.json` (`learn`). A creator that extends a base game one
  counts as it (`typeOf`: Theory of Toolbox swaps the delivery and AI core scientist creators). Priority missions get
  no switch and are never removed. `bar/BarMissionFilter` (transient) holds switched-off creators on a 2 day cooldown,
  never shortening a longer one, removes their offers and clears `$BarCMD_shownEvents` at bars that lost one. Pirate
  and Luddic Path base rumors have no creator and are left alone.

## Known limits

- The board event and the contracts are classes in the save, so removing the mod mid-game breaks that
  save. The README and forum post say so.
- `forum-post.txt` is the text of the first post of the forum topic https://fractalsoftworks.com/forum/index.php?topic=36287
  (modThreadId 36287 in both metadata files).
