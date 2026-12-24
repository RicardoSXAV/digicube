# Muchomon (`muchomon`)

Species notes for Muchomon: his body and moving face, his samba gaits and sways, the Rhythm and Tropical Beak, Counter
Slap, his effects, his tactics, and his habit of borrowing flowers (`BorrowedFlowers`, `FlowerHabits`). Shared mechanics:
open gauges in [compound-attacks.md](../compound-attacks.md#open-gauges), counters and their AI in
[counter-moves.md](../counter-moves.md), travelling sweeps in
[authored-attacks.md](../authored-attacks.md#travelling-sweeps-and-leaps).

## Body, face and gaits

- Native model at `model_scale` 0.375 (1 px = 0.023 blocks): 1.1 blocks to the crown, the antennae above; box 0.85 wide and
  1.15 tall. `root` > `hips` > `chest` > `neck` > `head`; the wings are `<side>_shoulder` > `_elbow` > `_hand`, the legs
  `_thigh` > `_shin` > `_foot` > `_toes`.
- The face moves: each eye has its pupil, glint and two lids as parts of their own, the beak opens through `jaw` and
  `tongue`, and the clips key them (twelve expressions). `muchomon_blink` shuts the eyes in windows of the idle.
- Every clip leads with the hips and lets the chest, head and antennae follow late. `walk` and `run` are lattices (the run
  from 0.067 blocks a tick). In `walk_back` and `strafe_*` each foot plants for half the cycle. The wings counter the
  hips, keeping a quarter of the fighting sway over a full step back or aside. `pivot_*` takes small steps on the spot.
- `sway_0` to `sway_3` are his fighting stance for no beat to three (`sway` in `ground_models.json`), from a small bounce to the
  whole body dancing; he moves up to 1.2 times as fast with the Rhythm full (`tempo`).

## The Rhythm and Tropical Beak

An open gauge of three beats. Each peck that lands is a beat, and a Counter Slap that lands is all three. Five seconds without
landing anything lose it all (`lapse` 100); a miss adds nothing. It is drawn as the gauge of the party card.

| Form | Beats | Ticks | Power | What it does |
|---|---|---|---|---|
| `tropical_beak_jab` | 0 | 16 | 0.85 | a dash: a low skip of up to 2.2 blocks, stopped at the foe's body, and a peck as he lands |
| `tropical_beak_samba` | 1 or 2 | 26 | 0.7 a peck | a peck, a hop, a peck from the other side; left and right in turn (`alternate`) |
| `tropical_beak_drop` | 3, spent | 44 | 0.55, 0.55, 1.5 | two pecks, then the whole body falls behind the beak and throws the foe |

All three travel with the body's hops and have `knockback` 0, so they stop at the foe instead of running through it. Between
two there is a rest of 14 ticks, counted down on the move's tile.

## Counter Slap

A stance of 33 ticks, open from tick 5 to the end, answering a blow from within 2 blocks; cooldown 140. The answer
(`counter_slap_hit`, 20 ticks, power 1.0) throws the foe about three and a half blocks, fills the Rhythm and leaves it Exposed
for 60 ticks, his only mark. Unanswered, he trips for 26 ticks and is Exposed himself for 30.

## Effects

The three notes above the crown read the synced Rhythm. Gold is one beat, green is the second and red the third. Each
12-pixel note springs up on a hit. The drop pulls the three into the dive. `carnival_fx` uses the [gauge clips](../effects.md#sprites-in-their-own-colours)
alongside the caster clips. Each hit window gates a hollow flash and a few feathers (`strike0`, `strike1`, `strike2` in
`contact_parts`). The turn, slap arc, four guard chevrons and stumble stars play even on a miss.

## Tactics

Base stats 20/6/4, Agumon's line. `tactics`: `fight_speed` 1.3, `dodge_chance` 0.4, `reaction_ticks` 4, `counter_chance` 0.75,
`strafe`, `footwork` and `press_impaired`. `DancerBrain` (the counter guide's AI) drives him: it dances for a Digimon's blow it
can read and for the learnt beat of a player or a mob, never for one who only shoots; it closes on shooters and sidesteps their
shots; it saves the drop for a foe it lands on, circles for openings, leads a foe that backs off, keeps to the bank of water
it cannot swim and climbs out of it first. His matchups are judged with `balance:muchomon_vs_<rookie>` and
`DIGICUBE_NEUTRAL=true` ([testing.md](../testing.md#balance-runs)).

## The flower habit

A partner Muchomon now and then borrows a small flower: picks it, smells it, is happy and plants it back on the very spot
(`FlowerGoal`, `flower_habits.json`).

- **When.** Calm, on dry ground, his tamer within 10 blocks, not ridden, leashed, holding, ordered or evolving. A blow, an
  enemy, an order, a recall, his death or the tamer walking off ends it at once, easing out of the clip over 6 ticks.
- **How often.** A wait of 12000 to 30000 ticks out in the world (`wait`), saved as `FlowerWait`; the first is shorter. Then,
  each 1200 ticks (`ask`) with a flower within 6 blocks, one time in three (`chance`). One flower serves one Digimon at a time
  (`DigimonEntity.flowerAt`). In a development run, `/muchomon flower` has the player's partners near it want the next one now.
- **The clip** is `flower` (140 ticks): `bed` is where the flower stands off the feet, as far as his wing reaches, so he creeps
  onto the very spot. From `pick` (20) to `plant` (121) the game draws the flower on the clip's `flower` part
  (`HeldFlowerLayer`, `flower` in `ground_models.json`, `from` and `until`): in his claws, its stem giving as his wing moves,
  until `press` (114), then standing on its own and swaying still. At `lower` (100) he starts to bring it down. The state and
  its start are synced, so every client plays it from the same tick. A few crumbs of the ground fly at `pick` and `press`.
- **Drawn as in the ground.** `HeldFlowerLayer` turns the block about its stem so its leaves cross as the ground's do, and
  lights it as the ground lights a flower (no shading by facing), so it leaves the ground and goes back with no turn and no
  change of shade.

**Borrowed, never taken.** The block in the world never changes, so any small flower will do, whoever planted it. At `pick` the
server sends the players who see him the spot as air (`DigimonEntity.borrowFlower`); one who comes into sight meanwhile gets it
once the flower's chunk has reached them (`BorrowedFlowers.hide`). At `plant`, and whenever the habit ends otherwise (the goal's
`stop`, the body's `remove`, a player leaving its sight), the spot is sent as it really is (`returnFlower`, `BorrowedFlowers.show`).
If the spot no longer holds the flower at `lower`, it is not planted: the one in his wing falls to petals. Pots and two-block
flowers are no small flowers, and the wither rose is left out.

## Family and spawns

Yokomon grows into him at level 10; in CLASSIC raised by fighting Vaccine Digimon in forests. He digivolves into
[Airdramon](airdramon.md) at level 20 (in CLASSIC raised by fighting Virus Digimon in the cold). Wild in
jungles and on beaches by day, levels 3 to 11, alone or in pairs.

## Checks

- `muchomon_checks`: each form at its beats, three sizes of foe and eight headings; a beat a landed peck and none for a
  miss; the Rhythm lost, spent and saved; each Rookie's blow, a zombie's and a spider's turned away (theirs on the beat,
  right after a first one; the spider's in 18 of 20 rounds, since it may only leap about him) and each kind of shot not; a
  miss stumbles; no dance for a shooter; a zombie's beat learnt, and a player's, with the monsters that a player draws into
  the dark arena cleared every tick; the ledge; whole fights against three zombies (100 rounds, 80 to win: he wins about 90,
  and about 72 without his Counter Slap or at level 16 instead of 20), a skeleton, two Agumon and a Golemon (40 rounds each,
  36 to win: he loses one in some two hundred, and one in six if only two dances in three paid) and a Gomamon in its pool
  (100 rounds, 85 to win: he loses three to five, 9 with a fifth less damage and 26 with two fifths less); a chicken against
  a wall, a cow and a chicken hunted on flat and rough ground and a step up, by himself and on his tamer's orders (pecks
  that miss, waits beside the prey, `[muchomon] missed` lines); the flower borrowed and planted back as a stand-in tamer
  sees it, the server's block unchanged throughout, every way the borrowing can end early (after a flower given up on the
  way he starts over; `gave up` counts them), a flower broken or built over in his hand, a player arriving halfway, two
  Muchomon and one flower, and the waits. Each check has a sprint of its own: one that outlives it ends the run as failed.
  `DIGICUBE_MUCHOMON_ONLY=<words>` runs the checks named so.
- `carnival` (`DIGICUBE_CLIENT_SCENARIO=carnival` on `:fabric:runClient`): a retreat and both sidesteps, the jab, two
  alternating sambas, the drop and both counters against Agumon. Each tick is in `digicube_carnival/<take>/<view>/<frame>.png` in the game directory.
  Set `DIGICUBE_CARNIVAL_FPS=60` for three renders per tick in `digicube_carnival_60`, with the same checks.
  `[client-carnival]` checks the step directions, clips, gauge steps, note outlines in side-view pixels, strikes, exposure and travel. The run ends with
  `[client-scenario] PASS|FAIL carnival`.
- `flower` (`DIGICUBE_CLIENT_SCENARIO=flower` on `:fabric:runClient`, `FlowerScenario`, window hidden): the habit drawn by
  the game in the scenes world, the level frozen and stepped a tick at a time, every tick from six cameras around him
  (`digicube_flower/<view>/<frame>.png` in the game directory); while he holds the flower each view is drawn again with his
  hand shown empty (`DigimonEntity.previewEmptyHand`), and the pixels that differ are the flower's. `once`: the flower shows
  in the ground or in his claws on every frame, never both or neither; `pick` and `plant`: across each hand-off at most a
  fifth of the flower's pixels change; `light`: in his claws it keeps at least 88 % of the brightness it had in the ground;
  `whole`: the clip runs to its end. Each logs `[client-flower] PASS|FAIL <check>`, the run `[client-scenario] PASS|FAIL
  flower`.
- `:fabric:nativeMuchomonTest`: the striking parts inside the server's volumes on every tick, planted soles in retreat and each sidestep,
  the eight notes rising from the bill during the idle song, the lids, the sways and the flower's place in the wing and on the ground.
- `CounterAttacksRegressionTest` (in `speciesTest`): the blows a counter answers.
