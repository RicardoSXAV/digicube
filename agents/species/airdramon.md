# Airdramon (`airdramon`)

Species notes for Airdramon (champion, vaccine): a winged serpent that never lands, the soaring flying mount, and
Muchomon's Champion. Read this before changing his model, face, flight clips, flight numbers, ride or combat. How a body
that never lands flies, alone and ridden, is in [flight.md](../flight.md#bodies-that-never-land); the chain his body
trails as is in [animation.md](../animation.md#tails).

## Flight combat

With a Digivice and a free slot in creative, use `/digicube give airdramon`, aim at the partner within six
blocks and choose Ride on the middle mouse wheel. The two tiles use the usual mount keys. His stats are
38 / 15 / 10. Muchomon evolves into him at level 20, in CLASSIC raised by fighting Virus Digimon in the cold.

**Spinning Needle** (R). The wrists wind up for eight ticks. The two straight shots meet at the aimed
depth (2.2 to 5 blocks) or at 3.5 in open air and dives. Both wind moves allow 0.6 blocks of crosshair
error on visible non-player targets. Speed 0.82 per tick. Power and shove fade from four blocks to zero
at six. Each blade reaches 1.05 blocks beyond a body part. Within 0.24 it hits at full strength, falling
to 30% damage and 27% shove at the edge. The second cut deals 14–27% depending on width. The first
impulse is 0.62 with a small lift on the ground, the second adds 0.10. Push is forward except in a bank
over nine degrees, when it follows the turn. A steep descent commits both shots to its velocity. A floor
strike gives a small horizontal gust with one shared splash per foe. Low hover has a deeper beat and recoil.
The spell costs 9% of the flight reserve and takes 60 ticks to recharge.

**God Tornado** (G). Tap for a short frontal vortex. A short client press has up to five extra ticks of
network tolerance before it becomes a held cast. Hold through the sixth tick to start drawing, then
release or time out at tick 70. The last 28 blocks of the plume's path hang harmlessly in three dimensions.
Eight ticks after the brake and tail whip (four on a tap), the funnel runs from the oldest point to the
newest, consuming the thread at up to 0.70 blocks per tick. The held storm grows continuously up to
18 blocks of trail, reaching six blocks high, five across and 20% extra damage. A held funnel damages
within 2.4 blocks of an exposed part and carries within 1.18. A tap uses 1.55 and 0.86 respectively,
with 78% of base damage. Damage is full within 0.35 and falls to 30% at the rim. An approaching
front waits for the nearest pass before scoring a graze, so the rim cannot consume a centred hit.
The last significant turn sets its spin. Both forms cost 22.5% and share
160 ticks of cooldown. R works during the call and can also catch an opponent on the way out. On the
same victim a simultaneous hit from the other move deals 70% damage, rising to full after seven ticks.

* `WindCombat` owns both clocks. `WindRig` reads the flight and attack samples, joint limits and four ports in
  `data/digicube/wind/airdramon.json`. The server steps the articulated spine with `TrailingChain`, drawing
  the tip down on low passes. `WindPath` interpolates in world space and clips the oldest end by arc length.
  `WindFrame` carries relative points and both clocks only during the cast. `WindPose` gives the firing wrists
  priority over the call. The client commits packets at tick boundaries and mixes adjacent poses over
  the continuous beat. An interrupted channel fades over five ticks. `TailChains` keeps the passive chain
  running under the cast. Bundled rider updates take up to three steps through the server rig.
* `WindCurrent` draws the wrist vortices, mouth ring, cuts, thread and layered funnel using the posed ports
  and the server route. The chase camera eases out up to eight blocks before wall clipping. A surface probe
  locates dust or spray. The saddle view fades the near body looking down. The roar leads into a wind loop
  driven by flight speed, turn and draw. The release cracks, the gale follows the front and a gust ends it.
* `WindVortex` checks cover and vertical overlap on each sweep. It can pull weakly at the rim, then applies
  bounded velocity changes over twelve ticks (six on a tap), a little lift and a tangent exit. Knockback
  resistance reduces the response. It never sets position or facing. One damage ledger per funnel covers
  loops and multipart targets. A Digimon has 32 ticks of grace against another carry, including from another
  caster. Grounded armour above five points deflects up to 42% of the wind damage at nine points.
  A hit costing 16% of max health or 11 points, whichever is less, breaks the call.
* The belly and taper expose fourteen temporary hit parts sharing the parent's damage. Fists and stone
  spikes can reach them. The low shot and a storm release ease into a twenty-tick speed and climb cap and prevent
  an escape roll. Combat slows wind recharge. There is no landing state.
* `WindBrain` scores real trails against projected targets. It can plan a line through a group, bend around a
  moving foe, cover the tail, or tap when pressed. It checks terrain, allies, wind and orders and looks for
  a shot on the pass or at expulsion. It approaches high over ground rushes and pounces where the ceiling
  allows, breaks away between attacks against leapers, rolls across a projectile on release and circles
  a sustained jet near the source. It flies through a ground burst's wind-up, dodges it earlier
  and waits for a flying pursuer to close before dodging a pounce. Opponents can leave the current,
  dodge the gathering wings or punish the exposed body. `BalanceScenario` reports the chosen
  manoeuvres and casts separately.

## Body

Model scale 0.5 (1 px = 0.031 blocks), box 1.6 x 1.6 blocks about the shoulders: 9.5 blocks across the wings and 8.7
long from the shoulders to the plume when he lies out. `root` > `girdle` (the shoulders: the point everything turns
about, and the frame the rider's seat is in) carries `head` (`jaw`, `tongue`, `crest`, `beard`, the two `mane_*`), the
wings (`wing_<side>_1` to `_5`, shoulder to finger tips) and the fifteen links of the spine, `body_01` to `body_15`,
as siblings. He has no legs: no walk, no stance on the ground, no takeoff and no landing.

The spine is a chain (`tails` in `ground_models.json`, `posed`): the clips key the line the eleven bending links
would hold (the hanging curve of a hover, the wave of a cruise) and `TailChains` trails them behind the shoulders
after it, so the body streams out behind him at speed, swings wide in a turn and whips through a roll. The tail's loop
and its plume (`body_12` to `body_15`) ride on the eleventh link (`carried`). `hangs` 1.2 holds him that far over the
ground under him. Its muscles are soft (`stiffness` 0.08 to 0.04): a chain this long whose own swing is near the wing
beat's pace takes each beat up link after link and whips its end two blocks (0.3 to 0.14 did). The postures are drawn
to fit the heights: `fly_hover` and `fly_brake` reach under 3.9 blocks below the shoulders, so at his cruise height
nothing of him is within a block and a half of the ground, and `fly_low` 0.8.

## Face

The bone mask's eye holes are dark sockets with a red eye deep in them; the face moves by the mask. Each side has
sheets of the mask's bone that close the hole down (`<side>_socket_low`, `_half`, `_most`, `_glare`, `_squint`) and a
narrowed pupil (`<side>_pupil_thread`), all hidden at rest and shown by a clip's `visibility`; with the jaw, the crest,
the mane and the beard they make his looks (`face_haughty`, `face_glare`, `face_alert`, `face_snarl`, `face_roar`,
`face_focus`, `face_bristle`, `face_pain`, `face_spent`, `face_content`). He has no eyelids and no soft shapes: a hole
never shuts to a line, never arches into a smile and never pops round. A blink is the holes closed to a slit for two
ticks: `fly_face` (240 ticks, on the body's age, over every flight posture) blinks him in flight and the `idle`
(what a screen shows) blinks on its own.

## Flight clips

Every posture is one wing beat long (16 ticks) and runs on the wing clock (`flight.beat_clock`), so the shoulders
heave, the neck counters and the spine's wave travel in step with the wings however fast they beat.

| Clip | What it is |
|---|---|
| `fly_hover` | upright in the air: the shoulders reared back 40 degrees, the body hanging under them in a slow S, the head level |
| `fly_low` | the low hover beside a tamer: the shoulders nearly level and the body laid out behind them |
| `fly` | the cruise: laid out flat, a wave running down the body from the shoulders |
| `fly_dash` | the boost: stretched thin, the neck out, the wave fast and small |
| `fly_dive` | nose down, the neck and the body in one line |
| `fly_brake` | the flare: reared up against the air, the neck curled back, the body swung forward under him |
| `fly_roll` | the tuck of a barrel roll |
| `wings_beat`, `wings_power` | the easy beat and the deep one of a climb, a boost or setting off |
| `wings_glide` | the wings held out, the tips up and trembling |
| `wings_fold` | the wings swept back for a dive |

`flight.leans` are all zero: the postures carry their own attitude about the shoulders, where the rider sits.

## Flight numbers

`locomotion.flight`: speed 0.55, `aloft` `low` 2.4 and `travel` 3.4, `cruise_height` 5. His wind is 600 ticks
(`costs`: boost 3, climb 2, glide 0.3, a roll 80) and comes back in flight; without it he flies on, without the boost.
`body.mount.flight` (also how he flies alone): cruise 0.55, acceleration 0.035, braking 0.07, climb 0.32, descend 0.4,
6.5 degrees of turn; `agility` boost 1.55, bank 50, a roll of 14 ticks, `soar` coast 0.015, sink 0.07, `turn_in` 6,
flare 0.05, zoom 35, hover 0.3. The rider sits on the nape, behind the crest and between the wings' shoulders (`rider`
in the girdle's frame, leaning at 0.75 / 0.9; `flight.pivot` is the same point, so the body turns about the seat).
The saddle's view, its dive key and the body's reports to the server do not need rider attacks (`RiderControls`).
Hold sprint or press forward twice within seven ticks and hold the second press for the same boost.
`AerialMountClient` clears the double tap on release, braking, a screen, an empty reserve or a mount change.
Above cruise, `FlightLook.slipstream` eases in two white strips and extra field of view. The chase view pulls back
up to 1.35 blocks, yielding to the storm camera. At speed `NativeGroundModel` uses the wind table's
`edges` in two cached reference poses (open and swept) to follow pitch, bank, roll and dive independently
of the live wingbeat. `WindCurrent` keeps the two traces in world space as they spread and fade over 11 ticks.
Only speed drives their intensity. Casts still use the live `fingers`, mouth and plume.

## Checks

`airdramon_checks` (`AirdramonScenario`): alone he is in flight from his first tick, hovers in place, flies a path at
his cruise and arrives slowing down, sets off by tipping into his way, turns about in an arc, flies over a wall,
follows a tamer and hovers low beside them; under a stand-in rider he cruises at the pace he flies alone, coasts with
nothing held, flares, boosts on his wind and flies on without it, gets it back flying easy, zooms, dives and carries
the speed, levels out at his low hover, stops there on the dive key, rolls, and stays in the air when the rider gets
off. He never stands on anything. `:fabric:nativeAirdramonTest`: every posture mix finite with the seat near its
rest, the body turned about the seat by pitch, bank and roll, the blink, and the chain: whole links and no joint past
its bend holding still, setting off, cruising, turning hard, rolling and flaring, the body hung under the shoulders in
a hover and streamed out behind at speed, settled no joint nearer the ground than about `hangs` and never one under
0.8 of it. `flight_film`
([checks.md](../checks.md)) films him in the game from several cameras. Set `DIGICUBE_FILM_SHOTS=wind_.*`
for the cast takes or `ride_double` for cruise, double forward, reserve use, release, sprint and field of view
in three views. `ride_boost` checks speed and sustained wingbeats. The native `WindWakeChecks` verifies
continuous lines through two beats, banking, a second view, expiry and teleporting.
The film checks for unwanted buzz and tests the long trail, moving sound and camera.
The native test checks the wrists and plume against the server rig and samples transitions eight times
per tick, including casts over each other, early releases and interruptions. `wind_checks` exercises mounted input, trajectories, collision,
damage falloff, shove, both combinations, control, protection and recovery. `wind_ai_checks` runs the unpiloted
goal against a launcher, a stream, a rush and a flyer, over varied terrain and with a partner on manual. `rider_checks` exercises both tiles.
