# Biyomon (`piyomon`)

Read this for the short flights, planted walk, attacks, idle gestures and the one-arm catch on a falling tamer.

The command name is `biyomon`. [Yokomon](pyocomon.md) can grow into Biyomon at level 10.
Wild Biyomon appear on land by day, alone or in pairs, in meadows and forests (levels 3–11) and savannas (7–15).
At level 20 Biyomon can digivolve into [Birdramon](birdramon.md) and return to Biyomon.
Both routes use Virus and hot regions in CLASSIC. An empty record or a tie favors Muchomon at level 10.
The ground model has a scale of 0.375 and separate
wing, wrist, claw, ankle and toe tracks. Its idle looks around, investigates the ground, preens a wing, shakes
out and tries a short flutter. Walking and running share one phase with planted directional and pivot clips.
The shank follows the planted foot independently of the body and ankle ring. Each forward step rolls off
the ball with the toes planted. The walk and run strides span 19 and 35 model pixels. The two pecks land at ticks 67.25–67.75 and 76.5–77 of the 240-tick idle.
The [look intervals](../animation.md#generic-catalog-keys) protect the pecks, preening and skyward gaze.
The collar and its feather roots follow the chest through each raised wing and dipped head.
Eight eye poses time the closing sweep, hold and slower reopening to each gesture.
The optional `idle_calm` clip shares that clock. `NativeGroundModel` schedules each focus interval in
one of four cycles, offset by individual. Peck opportunities are 36–60 seconds apart. A bird that was
still moving eight ticks before the start of an interval skips the gesture and keeps looking around.

## Short flight and glide

In cruising flight `DigimonFlightMoveControl` calls `steered()` so the ground pivot skips its own turn.
The feet keep their heading during push-off and touchdown. The head can turn independently.
A partner starts following on foot at 4.75 blocks. A nine-block gap, blocked route or change in
elevation can trigger a flight. Lift comes at tick two of six. Cruise aims 1.05 blocks up and descent
starts with at least 88 of 120 ticks left in a normal catch-up.
With `locomotion.flight.quick_landing`, a short clear descent leads toward the tamer over safe footing.
Obstructed approaches use the normal perch search. Turning leaves vertical braking independent.
Touchdown starts the four-tick wing fold immediately and blends back into the current ground stride.
The wing clock continues through the approach. There is no riding seat.

With `locomotion.soft_wingbeats`, `FlightFeel` plays a short parrot wing sound on each downstroke.
The four loaded strokes over 28 ticks have a lower pitch and follow the effort in the glide clip.

`locomotion.party_glide` lets one healthy party member catch a falling tamer holding jump.
From the first downward step of 0.07 block per tick, `PartyGlide` checks for at least 3.25 blocks
of clearance and enough air to reach the wrist. A missing velocity sample falls back to measured
height change. An existing catch tolerates two missing samples while jump remains held. The server ignores short hops,
liquid, slow falling, levitation, climbing, riding, elytra and creative flight. Eggs, storage, defeat,
leashes, passengers, attacks and evolution prevent a rescue.

A partner within 18 blocks flies from its current position. A selected member awaiting deployment starts
beside the tamer. The synchronized catch identifies the live entity, origin, heading, hand and flight time.
It takes 4–13 ticks to reach the moving wrist. Horizontal pursuit accelerates, cruises and slows
before the dive finishes so a distant running target stays within the three-block step limit. A late press shortens the flight when possible. Solid obstacles interrupt the approach.
`GlideVisuals` raises the off arm unless only the main arm clears the ledge. Both feet grip the wrist. The shoulder takes up the weight once.
An empty free arm opens for balance and settles independently of walking and wingbeats. Items and swings
keep their own poses. The legs trail and the glide expression changes with the effort.
Glide eligibility follows the live form through growth, digivolution and return. Only after contact do both sides cap
descent at 0.145 block per tick and clear fall distance. Steering remains free. Landing, releasing jump,
loss of the helper or incompatible movement ends the grip. The bird returns to its own landing approach.

## Spiral Twister and Piyorin Attack

Both moves work on foot and on short flights. A glide has priority. In water, lava or a hold the
cast stops, as it does on freezing. `FledglingCombat` owns a low hop through block collisions and
stops a lunge at the first body. It steers only through the gather. Missing still spends the use.

- **Spiral Twister** predicts travel with `TargetMotion` up to release at tick 9 of 34. One use every
  120 ticks. The 14-tick stream advances 0.52 blocks a tick to six blocks from the bill. Its widening
  interior hits each eligible body once at 2.21 power and gives 42 ticks of Burn. Check both the
  centerline and the path to the contact for cover. An interruption cuts off further emission.
  Fire already in flight finishes even if a new move starts.
- **Piyorin Attack** alternates right and left on use. Two independent 60-tick refills with 12 ticks
  between starts. The 2.75-block reach includes up to two blocks of travel. Each swing checks the
  moving claw at eighth ticks, hits once at 0.775 power, nudges the victim and leaves no mark.
  A 19-tick clip keeps braking after the next use becomes available.

`FledglingBrain` closes obliquely against a wind-up, steps across a shot or out of a discharge and
returns to the fight. The second use waits against an imminent blow or retreating target.
`DigimonFlightGoal` can clear an obstruction, cast once low over the target and come down.
Orders take priority over the autonomous choice. Both use the same range and charge checks.

`FledglingFrame` carries the release axis, world contacts and the wrist trail separately from the
pose. `FledglingPose` blends the prior recovery with the new stroke over the continuing walk or
wingbeat. A cut brakes over three ticks. `SpectralRibbons` wraps a scrolling brush around the open
flame and fades each wind stroke where it was drawn. `BodyLights` follows the growing fire.

## Checks

- `fledgling_checks` covers small targets, allies, Burn, solid cover, low ceilings, a step, a miss,
  interruptions on either side of release, refill during an interrupted swing, manual orders,
  AUTO and an obstacle flight.
- `:fabric:nativeFledglingTest` samples joints, bill and claw contacts, recovery and interruptions at
  eight samples per tick across gaits and flight phases. It also checks the ribbon geometry.
- `flight_film` with `DIGICUBE_FILM_SPECIES=piyomon` records `bird_.*` for the moves, transitions,
  interruption, wall and sidestep, and `duel_.*` for live decisions at gameplay distance.

- `:fabric:nativePartyGlideTest` checks both feet on either wrist with slim and classic arms at quarter ticks, the
  free arm under alternating walk inputs, expression changes, both bill contacts at eighth ticks and the gesture schedule over 32 cycles.
- `gait_checks:piyomon` checks walk, panic and run against the stride.
- `locomotion_checks:piyomon` with `DIGICUBE_LOCOMOTION_ONLY=wild_alone,wild_watched,partner` checks
  strolling, looking and following.
- `party_glide_checks` measures takeoff, descent and the return to running, then checks falls from
  1–8 blocks, running jumps with the partner up to 15 blocks behind, missing movement, a late press, a stationary fall against a ledge, a moving interception,
  steering, fall distance, slot changes, release, landing and storage. Short or late falls, water, obstacles
  and creative flight use the same stand-in player.
- With the Digivice and a free party slot, use `/digicube give biyomon`. Fall from a ledge holding jump in
  third person. Watch the approach, the free arm and both feet through a turn. Release in midair to resume falling.
