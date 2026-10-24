# Checks: the index of every named scenario and regression task

Read this to find the check that covers a feature, or to add a row when a new one is named: every
`DIGICUBE_SCENARIO` name, what it stages and the guide that describes it, and the regression tasks `./gradlew build`
runs. How a scenario is staged and read is in [testing.md](testing.md).

## Index of checks

Every named scenario runs the same way: set `DIGICUBE_SCENARIO`, start `:fabric:runServer` and read the
verdict in `fabric/runs/server/logs/latest.log`. The dispatch in `CombatScenario` is the full list of names.

| Scenario | What it stages | Described in |
|---|---|---|
| `<caster>_vs_<prey>[@terrain][+duel][+behind]` | one caster against one prey | [Headless scenarios](testing.md#headless-scenarios-the-ai-tests-gameplay-in-the-real-game) |
| `balance:<a>_vs_<b>` | rounds to the death | [Balance runs](testing.md#balance-runs) |
| `gait_checks[:<species>]` | paces against strides | [Gait checks](testing.md#gait-checks) |
| `locomotion_checks[:<species>]` | a body moving on its own AI, wild and following, as a client sees it | [Locomotion checks](testing.md#locomotion-checks) |
| `rider_checks` | rider attacks cast by a stand-in rider | [mounts.md](mounts.md#rider-attacks) |
| `sea_mount_checks` | sea mounts driven by a stand-in rider | [mounts.md](mounts.md#sea-mounts) |
| `thrower_checks` | the returning bone and the icicle | [species/mojyamon.md](species/mojyamon.md) |
| `agumon_checks` | Pepper Breath and the leaping claw | [species/agumon.md](species/agumon.md) |
| `agility_checks[:<species>]` | a body's own leaps, crouch and roll, the AI's duck, roll and leap clear, a shot's falloff and launch | [agility.md](agility.md#checks) |
| `gesomon_checks` | the AI's whip | [species/gesomon.md](species/gesomon.md#checks) |
| `darktyrannomon_checks` | DarkTyrannomon ridden: turning on the spot no faster than its pivot, eased, and faster at a walk | [species/darktyrannomon.md](species/darktyrannomon.md#checks) |
| `monochromon_checks` | Monochromon ridden (amble, gallop, Guardy Tusk's rush along the view, into a dummy and let go in the brace, Volcano Strike's Burn) and wild (a rush from afar, the ball at prey on a pillar) | [species/monochromon.md](species/monochromon.md#checks) |
| `greymon_checks` | Greymon ridden (walk, run, turning on the spot and as it walks, a leap at the run, Great Antler ahead, aimed up, from the run and from a leap, Mega Flame standing, on the run, from a leap and its burst) and wild (a charge, the fireball) | [species/greymon.md](species/greymon.md#checks) |
| `leomon_checks` | Leomon on his own AI and orders: Lion Sword's stance clock, the slash combo at short and tall prey, the stab from a run, from the air and from a leap at a ledge, Beast King Fist refused until full, the gauge saved, the punch's throw, the shot; `DIGICUBE_LEOMON_ONLY=<prefix>` runs the checks named so | [species/leomon.md](species/leomon.md#checks) |
| `shellmon_checks` | Shellmon ridden (crawl, heave, turning on the spot, the swim, Hydro Pressure's shove and push along the ground and its douse, a Golemon against its face pushed back and not up, Drill Shell tapped and spun up into a dummy, steered weak and full, off a wall) and wild (the jet's aim at range and up a pillar, both moves at prey); `DIGICUBE_SHELLMON_ONLY=<prefix>` runs the steps named so | [species/shellmon.md](species/shellmon.md#checks) |
| `meramon_checks` | Meramon on its own AI: Fire Fist dashed from afar and up close, Heat Wave ahead, aside, at moving prey (no twitching) and over snow and ice, standing in a fire | [species/meramon.md](species/meramon.md#checks) |
| `garurumon_checks` | Garurumon ridden (pace, ice, bends, turning, leaps, pounces, breath, frost on the world) and wild (turning, hunting) | [species/garurumon.md](species/garurumon.md#checks) |
| `seadramon_checks` | Seadramon wild (swimming without spinning, a channel's corner, land and its neck, a ledge, a thin wall, out of the water) and ridden (carving, its land pace, looking back, climbing head on, from a standstill and aslant, a wall of logs from every approach, let go half way and alongside, a thin wall, a high wall, a pit, lowering itself down the face, out of a sea onto a shelf's beach, a beach and a bank, Ice Blast on the move, floes) | [species/seadramon.md](species/seadramon.md#checks) |
| `wrap_checks` | a serpent's wrap: wild, prey of every size it goes round, one too big, a wall, the water; ridden, presses with and without prey (`DIGICUBE_WRAP_ONLY=<words>` runs the checks named so) | [combat.md](combat.md#wraps) |
| `battle_checks` | battle testing teams | [dev-panel.md](dev-panel.md#battle-testing) |
| `analyzer_checks` | the Analyzer record: witnessing, marks, reveal and forget | [screens.md](screens.md#the-digivice-screen) |
| `order_checks` | universal control: moves on manual never cast, orders cast, walk in, lapse and wait out a cooldown, the crosshair's enemy, saving | [command-wheel.md](command-wheel.md#checks) |
| `digivice_checks`, `digivice_checks_reload` | the Digivice item's custody | [digivice-item.md](digivice-item.md) |
| `recall_checks`, `recall_checks_reload` | the recall chip | [digivice-item.md](digivice-item.md#the-recall-chip) |
| `betamon_checks` | Betamon's dash and discharge, case by case | [species/betamon.md](species/betamon.md#checks) |
| `elecmon_checks` | Elecmon's discharge and whirl, case by case | [species/elecmon.md](species/elecmon.md#checks) |
| `tentomon_checks` | Tentomon's two claws on the ground, on the wing and swooping low, Petit Thunder refused on the ground, the fight he flies from takeoff to landing | [species/tentomon.md](species/tentomon.md#checks) |
| `kabuterimon_checks` | Kabuterimon flown by a stand-in rider (takeoff, cruise, boost, dive and carry, skim, hover, roll, slide, landing) and his moves (Beet Horn's gore on the ground and ram from the wing, Mega Blaster's shock and hit, stacked shots, the reserve they cost) | [species/kabuterimon.md](species/kabuterimon.md#checks) |
| `mode_checks` | the world's DigiCube Mode: adoption, saved data and payload, the saved file as the world list reads it, the lock, the join line | [game-modes.md](game-modes.md#checks) |
| `classic_checks` | CLASSIC's raising: growth by itself after a fight, the raising's Champion bound, the record of a defeat | [game-modes.md](game-modes.md#checks) |
| `evolution_checks` | digivolution in CLASSIC: the choice and its binding, news, DigiSoul, recall and reload, every Rookie route long, short and back; a Baby II's growth; then TAMER's free picks | [domain.md](domain.md#species-and-individuals) |
| `scan_checks` | the scan with two stand-in tamers: the first sighting, a defeat, one shared by damage, the full bar, CONVERT into the inventory (and refused with no free slot), the Digitama used from the hand (and refused with no Digivice), the hatch; CLASSIC's pace | [domain.md](domain.md#the-scan-and-the-digitama) |
| `spawn_checks` | wild spawning in real biomes near the world spawn: species per region, levels in band, room for big bodies | [domain.md](domain.md#wild-spawning) |
| `dump` | everything DigiCube registers and loads, as one canonical JSON and its hash (client too) | [Registry dump](testing.md#registry-dump) |
| `tamer_checks` | a stand-in tamer's side against wild Digimon: partners fought before the tamer, a fallen partner's share forgotten, its thirty-second rest and return to its slot, mending over time, food and its bite spacing (in a fight, calm again once it ends, kept through a recall), the Digivice's party kept, wild Digimon lingering, the spawner's crowd rule, Digimeat dropped by stage | [domain.md](domain.md#progression-and-healing) |
| `centalmon_checks`, `ikkakumon_checks`, `mochimon_checks` | not described yet | their classes: `KineticScenario`, `IkkakumonScenario`, `MochimonScenario` |

`./gradlew build` runs every regression task hooked into `check` (the `tasks.named('check')` lines in
`common/build.gradle` and `fabric/build.gradle`); `./gradlew :<module>:<task>` runs one alone. The compiled client models
are checked without a window by `:fabric:native<Name>Test` tasks, each described where its subject is: a species' in its
guide (`nativeLeomonTest`: [species/leomon.md](species/leomon.md#checks)), `nativeStanceTest` in
[compound-attacks.md](compound-attacks.md#checks), `nativeGlowPartsTest` in [effects.md](effects.md#bodies-of-fire),
`nativeLayeredBreathTest` in [effects.md](effects.md#breaths-and-pounces).
