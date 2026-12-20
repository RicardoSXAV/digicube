# Airdramon (`airdramon`)

Species notes for Airdramon (champion, vaccine): a winged serpent that never lands, the soaring flying mount, and
Muchomon's Champion. Read this before changing his model, face, flight clips, flight numbers or his ride. How a body
that never lands flies, alone and ridden, is in [flight.md](../flight.md#bodies-that-never-land); the chain his body
trails as is in [animation.md](../animation.md#tails).

## What is placeholder

He has **no attacks** (`attacks` is empty): he does not fight, wild or as a partner, and a tamer who rides him has no
attack tiles. His stats (38 / 15 / 10), his level band and regions in the spawn table, Muchomon's evolution into him
(level 20, in CLASSIC raised by fighting Virus Digimon in the cold) and his party icon (a picture of the model) hold
his place until the attacks are designed.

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
([checks.md](../checks.md)) films him in the game from several cameras.
