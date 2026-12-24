# Birdramon (`birdramon`)

Read this for Birdramon's model, face, gait, feathered flight, seat, speed strokes and two wing casts.
Birdramon is a Vaccine Champion at scale 0.4. It digivolves from [Biyomon](piyomon.md) at level 20.
Wild Birdramon appear alone on land by day in savannas and badlands at levels 12–22.
In creative, with a Digivice and a free party slot, use `/digicube give birdramon`, aim at the partner
within six blocks, open the command wheel with middle mouse and choose Ride.

## Face

The head turns through `neck`, `nape` and `head`. The jaw carries the tongue and lower teeth. Each `crest_l`
or `crest_r` carries a longer plume that follows the turn a little later. The wings stay folded and the feet
stay planted throughout.

Each temple has one visible eye at a time. `eye_l_open` and `eye_r_open` are visible by default. The other
eye parts are membranes with the same footprint. Each expression keys all eyes with `visibility`.
`air_blink` keeps the idle eye clock running independently of the step or wingbeat.

## Living fire

The body has `glow` and [block light](../effects.md#bodies-of-fire) at level 15. Only the client lights
nearby surfaces. Its position follows the body between ticks. Recalling the bird removes the light.

The [surface cycle](../effects.md#animated-surfaces) runs through 28 frames at one tick each.
Warm accents travel up the breast, along the crests and out through the wings and tail. The two
sides start a few frames apart. Only the outer flame sheets change contour. The face and feet
stay on the static rows. Fire keeps running during the expression tour and flight transitions.
The native check alternates two bodies across a full cycle and verifies the painted regions,
UVs, unchanged vertex positions and return to the initial frame.

## Ground

The 20-tick [gait](../locomotion.md) mixes forward, backward and both lateral walks and two pivots.
The walk plants each foot for 59% of the stride. The run shortens support to 37%. Both move the head
in two short thrusts a stride. The pivot turns the toes around the body on a wider stance. The stride
of each clip is the sheet's stride times the model scale. `paws` follows the toes for step sounds.
The rider sits on `root/waist/chest`, with the visual seat following the moving chest.
At rest on the ground it braces against a passing tamer, taking 40% of the usual partner nudge.
Within two blocks of the tamer it waits for mounting instead of starting a random stroll.
A free bird also leaves two blocks around bystanders when choosing a stroll.

## Flight

A press of Space opens the wings. The feet push off at tick 6 and the first downstroke carries a running
start into the air. W powers flight in the direction of the view, sprint adds thrust, A/D slip sideways,
Space climbs and C descends. Release W to glide, or press S to brake. Dive by looking down with W and
pull up to turn the extra speed into height. Double-tap Space for one roll, with A/D to choose the side.
Slow down and descend near the ground to land. Space cancels an approach while the reserve permits it.

`FeatherFlight` limits curvature by airspeed, converts height to speed along the descent, and rounds
out above terrain or water. Only solid ground supports a landing. The roll flies a lateral arc over 16
ticks. The rider and chest turn together about the flight path. Without a rider the same launch and
bounded acceleration follow the navigation waypoints.

`FeatherPose` blends the complete launch and landing poses with postures on a 20-tick wing clock.
`wings_beat`, `wings_power`, `wings_coast`, `wings_clear` and `wings_fold` include the shoulders and arms.
Near terrain the wrist stays raised. A dive or roll sweeps the primaries back.
`FlightLook` times the stroke sound, bank and pitch from actual motion. `FlightStrokes` sweeps tapered
quads past the body by distance travelled. Their count, length and opacity grow from 70% of cruise speed.

## Wing casts

Both moves work on foot and in flight. Use R and G respectively, or attack and use with an empty hand
or a Digivice. Each has a separate cooldown. Aim at the floor just beyond an enemy to leave a field.

* Meteor Wing releases eight feathers on tick 10. The two halves of the fan alternate in elevation.
  Each `FireFeatherEntity` flies its own arc, sweeps against blocks and hit parts, bursts on first enemy
  contact or falls down a wall. The spread rewards short range. A feather on solid support lives 110
  ticks, shrinking over the last 16. Water, lost support or a lost caster ends it. Cooldown 64 ticks.
* Fire Flap picks a `WingStroke` at the press. Aim ahead or up to send the heat forward and recoil.
  Look down about 55 degrees or more for a vertical stroke. It gives a short hop on foot and lift
  under a hover. A downstroke within 1.3 blocks of support spreads along the floor.
  For propulsion, first dive with W and a downward view or W and C. The server uses measured travel
  (at least 0.48 blocks per tick, descending at least 0.30 and at least 48% of the speed).
  `FeatherStrike` holds the folded pose and jets during the descent, then pulls up over the floor.
  The server drives the cast. The front starts on clip tick 11 and reaches 7.5 blocks in ten ticks. It deals
  modest damage once per opponent and ignites the caster's planted feathers in turn. Each explosion
  reaches 2.55 blocks. Cover blocks both hits and ignition. No blocks burn or break. Cooldown 78 ticks.
* Both families use volley damage. Each additional feather on the same body contributes less. A new
  wave counts its explosion hits separately. Allies and the rider are excluded.
* The AI takes off where it has room. It follows a moving foe into range, commits its lead three ticks
  before release and checks the predicted position against live feathers before spending the wave.
  With a wave coming ready, it uses the recovery after release to close on a clear approach.
  It can aim down over a nearby field or flap to escape. Orders and AUTO still belong to the command wheel.

The forward throw uses `fire_flap_forward` and `fire_flap_forward_air`. Down uses `fire_flap` on foot,
`fire_flap_down_air` in a hover and `fire_flap_air` for a dive. `FeatherPose` tips about the seat.
The directional front uses the same spread and obstruction rays on the server and in the renderer.
`FireFeatherRenderer` samples four joints per side for the wind-up and uses the six rows of
`textures/entity/projectile/fire_feather.png` for flight, planting, impact, the front, sparks and dive jets.

## Checks

In the [development viewer](../dev-panel.md#looking-at-a-body-before-it-is-in-the-game), `/birdramon show`
cycles through `idle` (160 ticks) and eleven 64-tick loops. To repeat one use `/birdramon face_call`.
The other suffixes are `blink`, `curious`, `alert`, `focus`, `glare`, `warning`, `guard`, `pain`, `spent` and `content`.
`:fabric:nativeBirdramonTest` samples expressions and motion at quarter ticks, checking eyes, jaw, planted
toes, wing clearance, attack clocks, release poses, rider motion through a roll and the speed curve. `:common:flightTest` covers
steering, energy, recovery, hover and roll symmetry. `gait_checks:birdramon` and
`locomotion_checks:birdramon` measure pace and free movement. `birdramon_checks` takes a partner out
in creative, mounts through the Ride order, sprints, launches, climbs, rolls, dives and lands in one ride.
It then takes off again and checks the bird lands under its own control after a dismount.
`birdramon_combat_checks` covers the spread, evasion, cover, expiry, allied bodies, ownership,
mounted strokes on foot and aloft, upward aim, rear exclusion, pullout from altitude, moving prey and manual orders.
