# Seadramon (`seadramon`)

Species notes for Seadramon, the sea serpent: its body that lies along the path its head took, how it slithers, climbs
and swims, how it carries a rider through the water, and Ice Blast breathed on the move. Its serpent body is described
below ([Serpent bodies](#serpent-bodies)). Shared mechanics: swimming on a path in
[locomotion.md](../locomotion.md#swimming-on-a-path), the spine, its clips and its shadow in
[animation.md](../animation.md#serpent-spines), sea mounts in [mounts.md](../mounts.md#sea-mounts), the frost stream,
Cold and the wrap in [combat.md](../combat.md#combat-marks) and [combat.md](../combat.md#tactics-dodging-wraps-and-ink),
and its slow travel with a fight pace in [mounts.md](../mounts.md#pace-sprint-and-leaps).

## Body

- A box 0.9 wide and 2.65 tall round the head; nine hit parts reach 9.4 blocks back along its trail.
- `body.serpent`: the hit parts' middles 1.3 blocks up in the water (`swim_height`); it turns no tighter than a circle of
  1.6 blocks on land and 3 in the water at its pace, 4 degrees a tick standing; its head turns at most 70 degrees off its
  body (`neck_turn`); it climbs walls up to half its body high (`climb_share` 0.5 of 9.2 blocks: 4.6); its swimming head
  is 0.42 blocks lower than the land
  pose Ice Blast was measured in (`swim_head_drop`).
- `spine`: `body_00` to `body_25` under `root`/`float`, `tail_leaf` at the tip; the head keeps its own heading over 3
  blocks; a sway 0.55 blocks aside on land and 0.18 / 0.45 / 0.62 swimming at rest / cruising / dashing, 4.5 blocks from
  crest to crest, running back at 1 / 0.7 of the swim.
- Heights above the feet in the clips (the chain straight in plan in all of them):
  - on land (`idle`, `walk`): the neck reared from the ground 2.5 blocks back up to the head at 2.15, the rest on the
    ground; the walk plays the fins and head on the gait's phase (`stride` 24 at its land pace of 0.3 blocks a tick);
  - `swim` (28 ticks) and `swim_dash` (14): level at 1.7, inside the box, the fins sculling;
  - `swim_surface` (28) and `swim_surface_dash` (14), afloat at its float line (0.4 of its height: the surface 1.06
    blocks up): the body at 0.7, its back breaking the surface, the neck rising 3.2 blocks (4.4 surging) to the head at
    1.75, so the seat stays where it is under water;
  - `swim_leap` (20): straight along its arc out of the water, jaws parted;
  - `swim_idle` (100, wild at rest): level at 1.7, the neck reared to the head at 2.5, breathing.
- The rider sits on the neck behind the head at 2.2 blocks on land (`seat`) and 2.05 swimming (`water_seat_offset`
  `[0, -0.15, 0.16]`); the surface clips keep it within 0.1 of that.

## Serpent bodies

A body with `serpent` on its sheet (`DigimonBody.Serpent`; Seadramon) lies along the path its head took (`SerpentTrail`:
the places its feet went through, sampled by distance behind the head), so it goes where its head went and never through
the ground or a wall beside the way. The trail keeps the body's length of the way the head went over the ground (counted
whole, climbs used it up and the body's end ran on off it, swinging). Backing up, the head takes its trail back; a
teleport or a first sight lays it out afresh behind the head, bending round blocks. The server lays the hit parts on its
own trail (their middles at `swim_height` in the water); each client draws the body on its own
([animation.md](../animation.md#serpent-spines)).

It turns only as it goes (`Serpent.turnRate`): no tighter than a circle of `turn_radius` blocks on land, or
`swim_turn_radius` in the water, at its pace, and `standing_turn` degrees a tick with no pace at all, gathering into the
turn and easing out of it (`SteadyBodyControl.ease`). The server turns it and clients draw the facing it is sent
(`turnsSteadily`). Ridden it carves its turn the same way, within the mount's turn rates.

Its head turns no further off the way its body runs up to it (the trail over the last 1.5 blocks,
`SerpentTrail.heading`) than `neck_turn` degrees on land and ridden in the water (`holdNeck`, where the body moves,
after it moved; the AI's path, a look round, an attack's aim and a rider alike): turned on the spot, the head swung
round over its own body and the drawn neck had no way round to take. Not a wild swimmer: its body is free round it, and
held, one gliding slowly round to a node below it circled it. To come further round it goes on: on a path it keeps a
quarter of its pace through any turn (`SLITHER`), its body curling after its head, and a node beside it counts as
reached from 1.5 blocks across (`DigimonAmphibiousNavigation`), so it never circles one inside its turn. Ridden and
standing, a look back turns its head as far as its neck; the keys take it round.

A serpent climbs walls as high as its body lets it (`DigimonEntity.climb`, where the body moves): `climb_share` on its
sheet is the share of its body it holds up a face, the rest on the ground under it, so it climbs that share of its
length (`DigimonBody.climbHeight`, the body behind its feet to its furthest hit part; Seadramon half of 9.2 blocks,
4.6). Pushed at a face with its nose at it (`CLIMB_TOUCH`, 0.1 blocks, less than `CLIMB_ASLANT` (60) degrees off square
to it; flatter it slides along), whose top is higher than its step (afloat or in the air, any higher than its feet:
afloat it steps up nothing, and the lip of a shelf a fifth of a block over its floating feet walled it in) and within
its climb of the ground it set off from (or of the water's surface: out of the water it climbs as on land, and the sea
mounts' haul, `haulsOut`, is left to bodies that do not climb), with room there for its box, it climbs: it rises up the
face at `CLIMB_PACE` (0.2 blocks a tick), held to it, while the push holds, the keys and the rider's view moving it no
other way, until its feet clear the top, however near the top comes; there it is carried on over the edge. A face higher
than its step it comes round square to and goes straight up; over a lower one it keeps its heading. Neither the push
being blocked that tick nor where it last stood decides it: the nose at the face does. A higher wall stops it, and let
go of the push half way up it lowers itself back down the face: it never clings. Off a ledge deeper than its step and no
deeper than its climb it lowers itself down the face at the same pace, its push carrying it no further out from the edge
(the air's own drift only), all the way to the ground, and takes no fall; a step it drops as any body does. Its paths
are planned up such ledges (`maxUpStep` answers the climb while `DigimonAmphibiousNavigation` plans, and the mount's
step otherwise), and on land it never takes a navigation hop (`DigimonJumpControl`). Each climb's start is logged at
debug level (`[climb]`, with where it was and which way it faced), and so is why a push into a face it does not climb.
`seadramon_checks` pins the neck, the curl and the climbs: head on, from a standstill at the foot, aslant, a wall of
logs from every approach, let go half way, alongside a wall, through a pit, and out of a sea onto a beach behind a
shelf, a beach at the waterline and a terraced bank, head on and aslant, never standing still at the shore.

## On land

It goes 0.3 blocks a tick (`walk_speed` and `run_speed` 2 on `base_speed` 0.07: faster than a player walks), and ridden
up to 0.46 sprinting (`sprint` 1.5), turning at most 6 degrees a tick (`turn_rate`).

- Standing, its head turns 70 degrees at most off its body: a rider looking back turns it that far, and going on (W, or
  the strafe keys) it curls round after its head. Wild, it never turns on the spot past that either.
- A wall or a ledge up to 4.6 blocks high (half its body) it climbs, and a bank that high over the water: pushed at it
  with its nose at it (head on, aslant up to 60 degrees, from a standstill at its foot, or turning to it) it comes round
  square to the face and goes straight up it, the view turning it no other way, over the top and on. Let go half way, it
  lowers itself back down; a higher wall stops it. Off a ledge deeper than a step it lowers itself down the face,
  unhurt, its push carrying it no further out; a step it drops. Its body lies on the ground along the way its head went
  (a climb it gave up or a jump stands nothing up), ramps over steps and edges and drapes over a thin wall, bending no
  tighter than 1.25 blocks, never down every riser and never twisted; come down a bush or a ledge, its neck rises from
  the head over the edge to the body still on top (it no longer curls into a ring), a turn tighter than it can follow it
  rounds, and frame by frame nothing shakes. One shadow band lies under it
  ([animation.md](../animation.md#serpent-spines)).

## In the water

A sea mount (`water_turn_rate` 9, `water_sprint` 1.5, `sprint_build` by default): 0.7 blocks a tick, 1.05 on the surge.

- It holds the surface (`surface_dive` 30) with its neck and its rider out; looking down past 30 degrees, or C, dives;
  a surge looking up breaches, the whole body arcing out after the head.
- A and D steer it (`turn_to_travel`), and it carves the turn as a serpent does; afloat and still, a rider looking round
  turns its head 70 degrees at most, as on land.
- Out of the water it climbs up any shore it is pushed at: a beach behind a shelf under the surface (the shelf's lip
  just over its floating feet walled it in), a beach at the waterline, a bank, head on or aslant.
- Ice a cold biome forms round it afloat holds it, choking, till it dives or turns to open water. A wild one whose path is
  sent again while it climbs out of deep water plans from the bottom and may dive back in.
- A double tap of Space rolls it round its length (`water_roll` 0.3), the whole body corkscrewing after the head.
- `swim_wake` (28, 28, 14): a bow wave off the head, a wake off its back along the body at the surface and spray from it
  on a dash, bubbles off its length under water.

## Attacks

- Ice Blast, the first rider slot, held: a breath of puffs marked `cold`, drawn as `shards`
  ([combat.md](../combat.md#attacks-as-data)): four seconds on a tank that refills in six, the jet bending as the aim
  sweeps and trailing as the body swims. `move`, so the body swims (or slithers) on under the rider's keys while the head
  (`upper_body`) turns to the crosshair, up to 70 degrees off the body; the AI's own breath turns the neck too, its body
  curling round after it at its steady turn. It charges Cold, flies on under water, and on the sea it freezes floes.
- Constriction, the second, a press: the strike and the coil ([combat.md](../combat.md#wraps),
  [mounts.md](../mounts.md#the-wrap-as-a-rider-move)); `coil` girth 0.8, neck 1.3, tail 0.7, at most 2.25 loops, so
  prey up to about 1.4 blocks wide. Its clip `constriction` keys only the head, jaw, frills and fins; through the hold
  the neck's first link turns down (the head and the rest turned back by as much) so the neck can drop from the looming
  head to the top loop.

## Checks

- `seadramon_checks`:
  - `wild swims`: 30 s in a pool, never more than 450 degrees one way within 5 blocks of one spot in ten seconds, and
    no turn past its circle at its pace;
  - `wild swims` and both wild climbs out of the water are 200 rounds each, judged by the share won: 129 swims (sound, 155);
    182 climbs, 183 along the rock where the water freezes (sound, 194), 138 and 147 where it stays open (163, 172);
  - `wild round a corner`: through a channel three blocks wide and round its corner, no hit part's core in the rock;
  - `wild on land`: round to a spot behind it, no faster than its circle, its head never further off its body than its
    neck;
  - `ridden on land`: faster than a player walks (above 0.25 blocks a tick), past 0.4 sprinting;
  - `ridden looks back on land`: standing, its head turns no further than its neck and the body stays put; going on, it
    comes round to the view;
  - `wild climbs a ledge` and `ridden climbs a ledge`: four blocks up and onto the top, no hit part in the rock;
    `ridden climbs from a standstill` (its head half a block from the face) and `ridden climbs aslant` (30 degrees off
    the face's normal): up and onto the top; `ridden through a pit`: down into a pit a block deep and up out of it,
    never over half a block off the ground, unhurt; at a wall of logs three high and a block thick, `ridden climbs a log
    wall` head on, `from a standstill`, `turning to it` (its body alongside), `at a gallop`, `looking down` and `looking
    round` (the view swung aside and back): over it and down past it, unhurt, no hit part in the logs; `ridden lets go of
    a log wall half way up`: down to its foot no faster than it climbs; `ridden along a log wall`: pushed 80 degrees off
    square to it, it slides along and does not climb;
    `ridden over a thin wall`, `ridden over a thin wall aslant` and `wild over a thin wall`: over a wall two blocks high
    and one thick; `ridden climbs out of the water` and `wild climbs out of the water`: onto the pool's rock three blocks
    over the water, and `wild climbs out along the rock` from swimming along under it; in a sea basin west of the pool,
    `ridden climbs out over a shelf`, `onto a beach` and `up a bank`, each head on and `aslant`: up out of the water onto
    the shore's first level, never standing still pushing for over half a second, unhurt; `ridden at a high wall`: five
    blocks stop it at the foot; `ridden lowers itself`: down four blocks no faster than it climbs, landing within 1.2
    blocks of the face, unhurt;
  - `ridden carve`: the view swung a quarter round, it comes round within its rates, gathering into the turn;
  - `ice blast swimming`: it swims on (20 blocks) while it breathes, its head turned to prey off its line;
  - `frost on the sea`: the stream on the water ahead freezes floes, none where its body lies;
  - each starts on open water: `thaw` clears the floes and the ice a cold biome freezes in from the shores.
- `:fabric:nativeSeadramonTest`: every link keeps its length round a bend and diving, the body lies along its path within
  its sway, the sway keeps its place on the ground on land and runs back in the water, a dive draws the tail up after
  the head, the seat holds, and a wrap keeps the clips' own pose; a head turned round, a tight turn and a knock aside
  roll no link belly up, bend no joint past 40 degrees and fold nothing; up a ledge and down it no point goes into the
  rock; on a stair, down, off, across and up, it lies along the nosings with no point in a step and no fold; a climb
  given up and a head lowered off a ledge stand nothing up; over a wall of logs no point in it; a dive off a bank stands
  nothing over the bank; no link twists past 8 degrees against the one before it; down a bush three blocks high and
  away the neck turns less than 200 degrees in any nine links (no ring), folds nothing and goes into nothing; frame by
  frame, the head going on while its body comes up a stair, through a pit or down a ledge's face, no joint shakes past
  0.08 blocks; turned slowly round on the spot to 250 degrees, no joint jumps 0.3 blocks between two frames.
- `DIGICUBE_SEADRAMON_ONLY=<words>` runs only the checks whose names hold them, `DIGICUBE_SEADRAMON_TRACE=true` logs the
  body every five ticks.
- `sea_mount_checks`: cruise, surge, dive, the surface at its float line, the keys, a breach, surging along the surface,
  diving from it, steering, the roll, the haul-out, and walking on land and back in.
- `rider_checks`: Ice Blast and the wrap, afloat too; `gait_checks:seadramon`: its land pace on the walk's stride.
- `wrap_checks`: wild, it wraps a chicken, a rabbit hopping off, a cow, a zombie and a spider (each held, squeezed four
  times, let go), leaves a Golemon to Ice Blast, draws a cow off a wall to wrap it, and wraps a squid keeping still in the water;
  ridden, one press takes a rabbit six blocks off (outlined first), and a press with no prey or at a Golemon casts nothing.
- `:fabric:nativeSeadramonWrapTest`: round a chicken, a rabbit, a player, a cow, a spider and an enderman, held, the
  links lie on their loops round the prey's box, none inside it or under the floor, bending no joint past what a joint
  can; winding on and off, no link strays far from its way; at the end the body is back on its trail.
