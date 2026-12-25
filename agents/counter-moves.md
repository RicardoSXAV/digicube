# Counter moves: a stance that answers a blow

Read this before adding or changing a move that waits for a blow and strikes back (`counter_attacks.json`,
`CounterAttacks`, kind `COUNTER`), the AI that takes the stance (`DancerBrain`, `counter_chance`), or the blows a counter
answers. Muchomon's Counter Slap is the example ([species/muchomon.md](species/muchomon.md)).

## The catalog

A species sheet names a counter as any move. `data/digicube/counter_attacks.json`, by move id: `range` (how near the foe
must be for the AI or an order to take the stance), `cooldown`, `duration` (the stance, the length of the clip named as the
move), `window` (its first and last open tick), `reach` (blocks between the two boxes within which a blow is answered),
`turn` (degrees a tick the stance turns after its foe), `answer` (an authored attack no sheet names) and `stumble` (`clip`,
`ticks`, `exposed`: what a window that closed on nothing plays, and how long it leaves the body itself Exposed).

## The stance

`DigimonEntity` runs it (its counter section). While the window is open the first close body blow from a foe in reach does
nothing at all: no damage, no mark, no push. The foe's attack is broken off (`staggered`) and it starts none until the answer
has thrown it and a little longer (`REEL_TICKS`); the body turns to it and the answer plays at once. One foe a cast; with
nobody to answer the stance ends in the stumble. The answer and the stumble start from the pose the stance is in.

`CounterAttacks.answers` says which attacks are body blows: claws, horns, fists, pounces, rushes, spins, whips and authored
sweeps and bursts struck with the body. Shots, breaths, streams, discharges, waves, summoned strikes, wraps and falls go
through the stance and hurt. A player's hand or weapon and a vanilla monster's blow count; an arrow does not.
`CounterAttacksRegressionTest` lists every attack of the catalogs on one side or the other, so a new attack fails the build
until it is put on one.

An order casts the stance at once with the foe inside `range` and walks in first from farther
([command-wheel.md](command-wheel.md)).

## The mind behind it

`DancerBrain` fights for every body with a counter, ahead of the combat goal's ordinary footwork and only between attacks.

- **The stance** is taken for a blow really coming. A Digimon's wind-up counts after `reaction_ticks`, if the counter answers
  it, it reaches, and it lands while the window is open; a pounce counts from as far as it leaps. Blows quicker than
  reaction and window together are met ahead: a brawler facing this body with such a blow about to come off cooldown counts,
  less if it also has something no stance answers. A foe still getting over its own move does not. Players and vanilla
  monsters are never read: their beat is learnt from the swings seen close by, and one that keeps no beat is left alone.
  `counter_chance` in `tactics` is rolled for each; a no holds for 24 ticks.
- **A gauge's spending form** ([compound-attacks.md](compound-attacks.md#open-gauges)) is kept for a foe that is Exposed,
  impaired, tripping or deep in a move of its own, to finish one, or before the gauge runs out; never under a blow that is
  coming. A form is only cast from where its first blow lands (`AuthoredVolumeAttack.firstReach`).
- **The feet** circle in the tactics' band on the side that keeps the other foes behind the one it fights, go in from the
  flank, close in on a foe that only shoots from side to side, wait at a distance for a flyer to come down, and keep to dry
  floor level with their own or a block higher; only the straight way in to the foe may lead a block down. A foe more than .6
  above or below the floor this body stands on, or jumped from, is left to the combat goal, which goes up or down to it. A
  foe thrown out of reach is not run after. Past a step or two aside the body walks its circle facing its way, its head on
  the foe ([locomotion.md](locomotion.md#facing-walks)).

`DIGICUBE_COMBAT_TRACE=true` logs what it does every five ticks (`[dancer-trace]`).
