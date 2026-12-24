# Fixed gait and attack images

Read this when adding a species' gait or kit to the `client_scenes` image oracle. The runner and its other groups are
described in [testing.md](testing.md); animation rules remain in [animation.md](animation.md).

`SpeciesMotionScenes` appends `poses/<species>_<presentation>_<tick>.png` after the existing groups. Every registered
species is enumerated in identifier order. `PoseClips` reads native clip lengths, looping flags and lattice names,
skipping their tracks; the ordinary model alone evaluates the pose. Gait samples use zero, quarter and half a loop,
or start, midpoint and last tick of a transition. Gallop samples include every stride column. Crouch twins, directional
steps, pivots, swimming and flight postures are selected through their normal channels. Landing samples cover the
height-derived approach above the flat scene floor and the timed clip from touchdown; flight rolls use the mount's
actual roll length. The four legacy models retain their vanilla
walk-clock multipliers. Pukamon's floating walk is its hover locomotion, not an invented flight mode.

Every kit move has start, contact and last-tick samples. Contact comes from the move's hit tick, authored impact or
pounce snap. Compound forms and drawn-weapon stances, mirrored attacks, wing/water/run variants, charged throws and
their catch/pickup stages use their own clocks. The procedural whip has no authored clip: its wind-up, full charge,
mid-lash and recovery are sampled for both arms. A shell spin samples each phase with a fixed charge and travel history.
Its free travel ends at the normal stop-speed or maximum-time boundary. Constriction receives the normal captured-coil
geometry around a player-sized target, including a squeeze sample; the target itself is not spawned.
The detached preview emits no projectile or world particles; body-attached effects still follow normal renderer
extraction, including their visibility and contact gates. The legacy babies' bubble-blow face remains procedural.

`DigimonEntity.preview*` methods require a development client and a GUI preview. They populate only presentation
fields or receive the same synchronized codes and animation events as an ordinary client. They never tick the entity,
run combat, add it to the level, change a model, or select a raw pose. Spin and whip helpers replay only their client
presentation histories. All other preview users keep the original draw scale and behavior.
Both vanilla position histories are initialized together with `setOldPosAndRot`; extraction reads `xOld/yOld/zOld`,
while movement helpers also read `xo/yo/zo`. Kinetic samples receive their normal saved origin/yaw and translated feet,
so the ordinary renderer's root offset and turn remain relative to the same captured movement sample.
For a pounce sampled after contact, one ordinary extraction at its contact clock initializes the renderer's impact
origin; the final extraction then reads its real elapsed age. A final-frame impact is never substituted for that history.

Each image gets a fresh preview with an ID derived from its name in a range disjoint from stationary scenes and normal
screen previews. The three-quarter view, partial tick zero and presentation clocks are fixed on every frame. The gray
420 by 220 GUI-pixel viewport leaves room for limbs and attached effects; a body past it all the same (Airdramon's
wings and tail) is redrawn a tenth smaller at a time until it fits (`FittedSize`, logged as `drawn at`), down to a
quarter. Empty images and non-background edge pixels fail the scene. `DIGICUBE_SCENES_GC=true` collects between pose
preparations, with the current preview still held. Image identity, coverage and duplicate-ID checks fail before capture
rather than silently dropping a pose.

Verify the full build, server/client dump hashes, and all earlier scene images on the same GPU/driver fingerprint.
Preserve the complete image folder before each subsequent run. Compare ordinary and explicit-GC runs at threshold zero,
and inspect the pose sheets for recognizable motion, correct props/effects and unclipped bodies. Different GPU output
is a separate baseline, not permission to increase tolerance. A new clip should add evidence without changing any
earlier scene's identity, ordering or image.
