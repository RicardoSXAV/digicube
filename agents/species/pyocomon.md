# Yokomon (`pyocomon`)

Species notes for Yokomon: its rig of folding petals and rooted feet, its steps and hops, Petal Slam (a travelling
sweep with the flower) and its Bubbles. Shared mechanics: travelling sweeps in
[authored-attacks.md](../authored-attacks.md#travelling-sweeps-and-leaps), gaits in [locomotion.md](../locomotion.md).

## Body and rig

The species id is `pyocomon`; players read Yokomon, and commands take either. Native model at `model_scale` 0.375
(1 px = 0.023 blocks): 0.99 blocks tall with the flower, 0.64 wide; the hitbox, 0.7 wide and 0.8 tall, leaves the
curl out. Two branches hang from `body`:

- `bulb` (the whole face and body, one rigid piece) > `neck` > `calyx` > `corolla`, which carries `petal_1` to
  `petal_5` (1 in front, over the brow), the `filaments` with the curl and the `anthers`. Each petal is a chain of four
  folds (`petal_N`, `_2`, `_3`, `_4`) bent about x: + lifts it toward the bud, - lets it droop. A petal's sheets are
  split a hair apart and neighbours sit at their own heights, so a flower opened flat never flickers. The bulb's tiers
  are crossed boxes that share their tops and bottoms: where two overlap, one face covers each spot, on one plane with
  no step between them (a step shows as a thin line).
- `fan` > `stock` and the eight roots, `<side>_root_1` to `_4` (front to back), each ending in `<side>_tip_N`, the
  sole. The `stock` is the ankle: rooted in the pad, aimed at the bulb and long enough (11 px, most of it inside the
  bulb at rest) that a lifted body shows more ankle and never comes off its roots. All of them keep level, unturned
  frames: a root facing sideways, framed along its own length, would sit at the dead point of the Euler angles and spin
  between keys.

The eyes and mouth are painted: `pyocomon_blink` shuts the eyes in windows of the idle and `pyocomon_bubbles` shuts them
over a round mouth as it blows (`expressions`). The head look turns the whole bulb over the roots.

## Gaits and idle

`stroll_pace` 0.04 stays under `run_from` (0.06), so wandering it **steps** on its roots; travelling, at Motimon's pace
(0.178 blocks a tick), it **hops**. `run_from` / `run_until` change between them at once.

- The walk (`cycle_ticks` 8, `stride` 0.69 units) steps two alternating sets of roots, each sole planted and level, the
  bulb rocking over them; backwards, sideways and on-the-spot turns have their own lattices.
- The hop is the run lattice (`run_stride` 3.81 units over 8 ticks, columns at 0.5, 0.75 and 1): the bulb squashes,
  the roots push off together and hang gathered, the petals flare on the way down like a parachute, and the soles meet
  the floor only while the body passes over them.
- `idle` (160 ticks) breathes and sways with the petals a beat behind; `jump` (22 ticks) is the hop drawn out.

## Petal Slam

A BOX_SWEEP of 18 ticks with `root_travel` and an `impact_tick` (8.6), so a dash: it leans back with the flower shut in
a bud, hops up to half a block ahead and brings the flower over onto the target, the petals bursting open as they
land. One box round the flower strikes from 7.6 to 10, once, `aimed` up or down at the target; power 1.1, cooldown 18,
`knockback` 0.7, no mark. `petal_slam_fx` always sheds four petals and some pollen; the gold star, the ring and the
thrown petals are `contact_parts`, which a miss never shows. Its sounds are vanilla's leaves and spore blossom.

## Bubbles

The shared `bubble_blow`, its own motion (`pyocomon_bubbles`): it draws back with the petals lifting, then leans in and
blows from a round mouth at tick 10. The motion's mouth marker is where the bubbles leave.

## Tactics

`prefer_close`, `fight_speed` 1.5 and `close_in` 28: after a blow of bubbles it holds the next for 28 ticks and runs in
for the slam, then blows again if it never got there. Without `close_in` two shooters trade bubbles from 8 blocks and
the slam is never cast. At level 20 over 300 rounds it wins 51 % against Motimon, 50 % against Koromon and 51 % against
Tsunomon, in 11 to 13 s. The slam's cooldown weighs mostly on Motimon, who stays close and punches back; `close_in`
weighs on the two who only shoot.

## Family

Its Rookie is not in the catalog, so `evolutions` is empty: a family of one, with its own Digitama and scan bar, met
in the wild and never offered as a starter. Past level 10 it stays as it is, in CLASSIC too.

## Checks

`DIGICUBE_SCENARIO=pyocomon_checks` casts both attacks at three sizes of target from eight headings, standing and
drifting, with the refusals (invulnerable, interrupted, lost, out of range), measures the hop, then checks that a
stroll steps and a follow hops inside the gait's cadence. `gait_checks:pyocomon` and `locomotion_checks:pyocomon` cover
its travel, and `:fabric:nativePyocomonTest` pins the mouth, the striking flower and the ankle's two joints to the drawn body.
