# Checks: the index of every named scenario and regression task

Read this to find the check that covers a feature, or to add a row when a new one is named: every
`DIGICUBE_SCENARIO` name, what it stages and the guide that describes it, and the regression tasks `./gradlew build`
runs. How a scenario is staged and read is in [testing.md](testing.md).

## Index of checks

Every named scenario runs the same way: set `DIGICUBE_SCENARIO`, start `:fabric:runServer` and read the
verdict in `fabric/runs/server/logs/latest.log`. The dispatch in `CombatScenario` is the full list of names.

| Scenario | What it stages | Described in |
|---|---|---|
| `<caster>_vs_<prey>[@terrain][+duel][+behind]`, `combat` | one caster against one prey | [Headless scenarios](testing.md#headless-scenarios-the-ai-tests-gameplay-in-the-real-game) |
| `balance:<a>_vs_<b>`, `balance` | rounds to the death | [Balance runs](testing.md#balance-runs) |
| `gait_checks[:<species>]` | paces against strides | [Gait checks](testing.md#gait-checks) |
| `fledgling_checks` | Spiral Twister, both wing charges, collision, orders and landing | [Biyomon](species/piyomon.md#checks) |
| `party_glide_checks` | short catch-up flight, descent and release from each party slot | [Biyomon](species/piyomon.md#checks) |
| `locomotion_checks[:<species>,...\|:all]` | a body moving on its own AI, wild, following and fighting, as a client sees it | [Locomotion checks](testing.md#locomotion-checks) |
| `rider_checks` | rider attacks cast by a stand-in rider | [mounts.md](mounts.md#rider-attacks) |
| `sea_mount_checks` | sea mounts driven by a stand-in rider | [mounts.md](mounts.md#sea-mounts) |
| `thrower_checks` | the returning bone and the icicle | [species/mojyamon.md](species/mojyamon.md) |
| `agumon_checks` | Pepper Breath and the leaping claw | [species/agumon.md](species/agumon.md) |
| `agility_checks[:<species>]` | a body's own leaps, crouch and roll, the AI's duck, roll and leap clear, a shot's falloff and launch | [agility.md](agility.md#checks) |
| `gesomon_checks` | the AI's whip | [species/gesomon.md](species/gesomon.md#checks) |
| `darktyrannomon_checks` | DarkTyrannomon ridden: turning on the spot no faster than its pivot, eased, and faster at a walk | [species/darktyrannomon.md](species/darktyrannomon.md#checks) |
| `monochromon_checks` | Monochromon ridden (paces, Guardy Tusk's held rush, Volcano Strike) and wild (a rush, the ball) | [species/monochromon.md](species/monochromon.md#checks) |
| `greymon_checks` | Greymon ridden (paces, turning, a leap, Great Antler, Mega Flame) and wild (a charge, the fireball) | [species/greymon.md](species/greymon.md#checks) |
| `leomon_checks` | Leomon on his own AI and orders: Lion Sword's stance, slashes, stabs, Beast King Fist and its gauge, the shot; `DIGICUBE_LEOMON_ONLY=<prefix>` runs the checks named so | [species/leomon.md](species/leomon.md#checks) |
| `shellmon_checks` | Shellmon ridden (paces, turning, the swim, Hydro Pressure, Drill Shell) and wild (the jet's aim, both moves); `DIGICUBE_SHELLMON_ONLY=<prefix>` runs the steps named so | [species/shellmon.md](species/shellmon.md#checks) |
| `meramon_checks` | Meramon on its own AI: Fire Fist dashed from afar and up close, Heat Wave ahead, aside, at moving prey (no twitching) and over snow and ice, standing in a fire | [species/meramon.md](species/meramon.md#checks) |
| `garurumon_checks` | Garurumon ridden (pace, ice, bends, turning, leaps, pounces, breath, frost on the world) and wild (turning, hunting) | [species/garurumon.md](species/garurumon.md#checks) |
| `seadramon_checks` | Seadramon wild and ridden: swimming, land, ledges, walls, a pit, out of the water, carving, Ice Blast on the move, floes | [species/seadramon.md](species/seadramon.md#checks) |
| `wrap_checks` | a serpent's wrap: wild, prey of every size it goes round, one too big, a wall, the water; ridden, presses with and without prey (`DIGICUBE_WRAP_ONLY=<words>` runs the checks named so) | [combat.md](combat.md#wraps) |
| `battle_checks` | battle testing teams | [dev-panel.md](dev-panel.md#battle-testing) |
| `clip_viewer_checks` | preview commands and clip timing | [dev-panel.md](dev-panel.md#looking-at-a-body-before-it-is-in-the-game) |
| `body_light_checks` | falloff, cover, flight step size, CPU timings, overlap and removal. `DIGICUBE_CLIENT_SCENARIO=body_light_checks` checks all three terrain layers and removal in the scenes level | [effects.md](effects.md#bodies-of-fire) |
| `birdramon_combat_checks` | spread, expiry, cover, ownership, directed strokes, dive, combo and manual play | [species/birdramon.md](species/birdramon.md#checks) |
| `birdramon_checks` | mounted sprint, running launch, climb, roll, dive, landing and walk | [species/birdramon.md](species/birdramon.md#checks) |
| `analyzer_checks` | the Analyzer record: witnessing, marks, reveal and forget | [screens.md](screens.md#the-digivice-screen) |
| `order_checks` | universal control: moves on manual never cast, orders cast, walk in, lapse and wait out a cooldown, the crosshair's enemy, saving | [command-wheel.md](command-wheel.md#checks) |
| `digivice_checks`, `digivice_checks_reload` | the Digivice item's custody | [digivice-item.md](digivice-item.md) |
| `recall_checks`, `recall_checks_reload` | the recall chip | [digivice-item.md](digivice-item.md#the-recall-chip) |
| `betamon_checks` | Betamon's dash and discharge, case by case | [species/betamon.md](species/betamon.md#checks) |
| `elecmon_checks` | Elecmon's discharge and whirl, case by case | [species/elecmon.md](species/elecmon.md#checks) |
| `muchomon_checks` | Muchomon's Tropical Beak, Rhythm and Counter Slap, his fighting mind in whole fights (Digimon, vanilla mobs, a player, a ledge, a pool's bank), and the flower he borrows as a tamer sees it; `DIGICUBE_MUCHOMON_ONLY=<words>` runs the checks named so | [species/muchomon.md](species/muchomon.md#checks) |
| `pyocomon_checks` | Yokomon's Petal Slam and Bubbles, case by case, then its steps and hops | [species/pyocomon.md](species/pyocomon.md#checks) |
| `tentomon_checks` | Tentomon's two claws on the ground, on the wing and swooping low, Petit Thunder refused on the ground, the fight he flies from takeoff to landing | [species/tentomon.md](species/tentomon.md#checks) |
| `wind_checks`, `wind_ai_checks` | Airdramon's shots, drawn path, graded hits, shove, recovery, air duels, flight against charges, shots and streams, terrain, allies and manual orders | [species/airdramon.md](species/airdramon.md#flight-combat) |
| `airdramon_checks` | Airdramon, who never lands: flying alone (hover, a path, a turn about, a wall, following a tamer) and soaring under a stand-in rider (coast, flare, boost and wind, zoom, dive, low hover, roll) | [species/airdramon.md](species/airdramon.md#checks) |
| `kabuterimon_checks` | Kabuterimon flown by a stand-in rider (takeoff to landing) and his moves (Beet Horn, Mega Blaster, stacked shots, the reserve they cost) | [species/kabuterimon.md](species/kabuterimon.md#checks) |
| `mode_checks` | the world's DigiCube Mode: adoption, saved data and payload, the saved file as the world list reads it, the lock, the join line | [game-modes.md](game-modes.md#checks) |
| `classic_checks` | CLASSIC's raising: growth by itself after a fight, the raising's Champion bound, the record of a defeat | [game-modes.md](game-modes.md#checks) |
| `evolution_checks` | digivolution in CLASSIC: the choice and its binding, news, DigiSoul, recall and reload, every Rookie route long, short and back; a Baby II's growth; then TAMER's free picks | [domain.md](domain.md#species-and-individuals) |
| `scan_checks` | the scan with two stand-in tamers: the first sighting, a defeat, one shared by damage, the full bar, CONVERT into the inventory (and refused with no free slot), the Digitama used from the hand (and refused with no Digivice), the hatch; CLASSIC's pace | [domain.md](domain.md#the-scan-and-the-digitama) |
| `spawn_checks` | wild spawning in real biomes near the world spawn: species per region, levels in band, room for big bodies | [domain.md](domain.md#wild-spawning) |
| `dump` | everything DigiCube registers and loads, as one canonical JSON and its hash (client too) | [Registry dump](testing.md#registry-dump) |
| `scenes` (`DIGICUBE_CLIENT_SCENARIO`, `:fabric:runClient`) | fixed images of the game | [Client scenes](testing.md#client-scenes) |
| `marks` (`DIGICUBE_CLIENT_SCENARIO`, `:fabric:runClient`) | combat marks as a client reads them, frame by frame: a Burn ends with its fire, emblems show and clear | [Client marks](#client-marks) |
| `carnival` (`DIGICUBE_CLIENT_SCENARIO`, `:fabric:runClient`) | Muchomon's footwork, attacks, Rhythm and both counters from three cameras | [species/muchomon.md](species/muchomon.md#checks) |
| `flower` (`DIGICUBE_CLIENT_SCENARIO`, `:fabric:runClient`) | Muchomon's borrowed flower drawn tick by tick from six cameras: shown once on every frame, no jump at the hand-offs, as bright in his claws as in the ground | [species/muchomon.md](species/muchomon.md#checks) |
| `flight_film` (`DIGICUBE_CLIENT_SCENARIO`, `:fabric:runClient`) | a flyer filmed in the game, alone, as a partner and under the client's player (keys held as a player holds them), a frame a tick from several cameras into `digicube_film/<shot>/<camera>` of the run folder: the body drawn on every frame, the rider on it; `DIGICUBE_FILM_SPECIES` (Airdramon without), `DIGICUBE_FILM_SHOTS=<regex>` (whole names), `DIGICUBE_FILM_TRACE` (place and speed in the log) | [species/airdramon.md](species/airdramon.md#checks) |
| `render_data` (`DIGICUBE_CLIENT_SCENARIO`, `:neoforge:runClient`) | NeoForge only: what DigiCube puts on render states is there when they are drawn | [Render data](build-and-run.md#render-data-on-neoforge) |
| `mark_tracker_checks` | real tracker packets for a moving, turning cow: unmarked, Inked and Exposed, preserving movement cadence without forcing velocity | [Client marks](#client-marks) |
| `tamer_checks` | a stand-in tamer's side against wild Digimon: partners fought before the tamer, a fallen partner's share forgotten, its thirty-second rest and return to its slot, mending over time, food and its bite spacing (in a fight, calm again once it ends, kept through a recall), the Digivice's party kept, wild Digimon lingering, the spawner's crowd rule, Digimeat dropped by stage | [domain.md](domain.md#progression-and-healing) |
| `leave_checks` | tamers leaving with partners out, over a real connection: a line lost in the middle of a tick (five in turn: the game's own threads queue tasks too, so one that adds none is the proof), a kick, riders on the ground, in the air and at sea, a stopping server, a partner that cannot go in, many at random moments (`DIGICUBE_LEAVE_ROUNDS=<n>`: from there, at full speed), then a real stop under twelve tamers within 30 s | [architecture.md](architecture.md#what-goes-where) |
| `centalmon_checks`, `ikkakumon_checks`, `mochimon_checks` | not described yet | their classes: `KineticScenario`, `IkkakumonScenario`, `MochimonScenario` |

With client `scenes`, `DIGICUBE_SCENES_CAPTURE_BURST=true` draws three immediate frames before
`world_base/hud_shown`, exercising fenced lightmap buffers without advancing a tick between draws. Each capture
submits its completed draw and readback before another can reuse those buffers. All saved images stay identical;
`DIGICUBE_SCENES_GC=true` can collect before each saved capture in the same run.

With client `scenes`, `DIGICUBE_HOOK_DIAGNOSTICS=1` observes loaded Camera, Hud and first-person hand hooks
once, after the last in-world capture. It adds no images, ticks, input or sounds: private collectors observe
nonzero camera inputs, recalled-name suppression/replay and actual recall/egg/grip submissions beside nonzero
opposite-hand, third-person and foreign-player controls (26 cases), then restore fixture fields, references and
the camera option before `[client-hook-diagnostics] PASS`. The ordinary scene verdict remains required.
This does not test natural recall arrival, audio, mounted camera distance or other loaders' outer render events.
The detached foreign-player fixture allocates a random seed normally; shared seed allocation is not rolled back.

With client `scenes`, `DIGICUBE_SCREEN_FIRE_DIAGNOSTICS=1` observes transformed screen effects after the last image.
Disposable collectors record fire, block, water and item submissions; local presentation state and the shader-light
reference are restored even on injected failure. `[client-screen-fire] PASS` precedes the ordinary scene verdict.

With client `scenes`, `DIGICUBE_SUBMIT_ROUTING_DIAGNOSTICS=1` observes transformed submit routing after the
last image. Disposable collectors check target identity, all geometry branches, captured poses, explicit orders
and native drain cleanup; no GPU drawing or extra capture occurs. `[client-submit-routing] PASS` precedes the
ordinary scene verdict. These observations do not establish water, ice or GUI pixel identity.

With client `scenes`, `DIGICUBE_CUBE_HOOK_DIAGNOSTICS=1` runs 19 CPU observations of `Cube.compile` after the
last image. `CubeHookDiagnostics` records ordinary and native paths, vertex arguments, repeated marking, fresh
unmarked cubes and consumer failures on disposable cubes, checking that poses and geometry stay unchanged.
`[client-cube-hook] PASS` precedes the ordinary scene verdict; rendered images and the transformed injection
structure remain separate checks.

`./gradlew build` runs every regression task hooked into `check` (the `tasks.named('check')` lines in
`common/build.gradle` and `fabric/build.gradle`, and the task table in `neoforge/build.gradle`);
`./gradlew :<module>:<task>` runs one alone. The compiled client models are checked without a window by
`:fabric:native<Name>Test` tasks, each described where its subject is: a species' in its
guide (`nativeLeomonTest`: [species/leomon.md](species/leomon.md#checks)), `nativeStanceTest` in
[compound-attacks.md](compound-attacks.md#checks), `nativeGlowPartsTest` in [effects.md](effects.md#bodies-of-fire),
`nativeFledglingTest` in [species/piyomon.md](species/piyomon.md#checks), `nativeLayeredBreathTest` in [effects.md](effects.md#breaths-and-pounces).

NeoForge's client tests and render data check are in [build-and-run.md](build-and-run.md#the-client-tests-on-neoforge).

`:neoforge:clientModCheckTest` (`neoforge/src/nativeTest`) checks which clients a NeoForge server refuses for lacking
DigiCube (`ClientModCheck`) and that the message reads in English on a client without its translation.

## Client marks

**Client marks** (`MarksScenario`, run from `MixinMinecraft`): `DIGICUBE_CLIENT_SCENARIO=marks` on `:fabric:runClient`
makes the scenes world (`SceneWorld`, not frozen), sets bodies alight as a Digimon's fire does (`DigimonEntity.scorch`)
and reads every frame on the client at the start of `Minecraft.renderFrame`: a cow whose fire runs out, one doused by
water, one put out as a dousing shot does, the tamer itself (its view's fire), and a cow Inked and Exposed whose
emblems show and clear. A Burned body must never have a frame on fire with no Burn (vanilla's fire would show) nor a
Burn with no fire. Last, `pairing`: a cow Inked in a forced chunk out of the tamer's tracking range comes back beside
it three times; each time the client must lose it, then have it back Inked, and no warning or error naming an
attachment may be logged (a readout sent before the spawn packet reaches a client that does not know the body). Each
case logs `[client-marks] PASS|FAIL <case>` with its counts; the run quits with
`[client-scenario] PASS|FAIL marks cases=6 failed=<n>`.

`DIGICUBE_SCENARIO=mark_tracker_checks` (`MarkTrackerScenario`) records a real vanilla `ServerEntity` tracker's
movement, head and velocity packets for a moving, turning cow outside the level's entity list. The unmarked control
updates at its three-tick interval; draining Inked and Exposed readouts each keep intermediate movement updates.
Velocity tracking is disabled in the probe: changing a mark must not force velocity packets. Each case logs its
packet ticks and payloads, followed by `[scenario] PASS|FAIL mark_tracker_checks`. A fourth case changes both packed
words and returns them to zero between sends: pairing must leave that pending update intact, and an ordinary send
must consume it so subsequent ticks return to the unmarked interval.
