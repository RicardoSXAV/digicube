# Testing: headless scenarios, balance runs and gait checks

Read this before verifying a change whose outcome shows up in world state, entity state or the log (step 2 of
the definition of done in [AGENTS.md](../AGENTS.md)): the scenario runner and its names, balance runs, gait
and locomotion checks, the registry dumps and the client scenes. The index of every named check is in
[checks.md](checks.md).

## Headless scenarios: the AI tests gameplay in the real game

Gameplay logic is verified in the actual game, without a player, on the dedicated dev
server. The principle is general: a scenario is a name, a setup step that builds the
situation, and a verdict rule that reads the outcome from the world or the log. Today
the runner stages fights; add setup steps and verdict rules for spawns, levelling,
timers or anything else server-side as bugs arrive, the same way regression tests
accumulate. Player-driven features (taming, the Digivice, riding) are staged with
stand-in players: a bare `ServerPlayer`, or where packets are sent to it the loader's
fake player, `Services.PLATFORM.standInPlayer` (common code imports no loader).

`sea_mount_checks` builds its pool, then waits for all 24 forced chunks to report loaded, ticking entities before
spawning the first mount or advancing a case. Setup fails separately after 30 seconds; case inputs, measurement
windows and assertions are unchanged. `DIGICUBE_SEA_TRACE=true` includes entity ticks and pool readiness.

`common/.../dev/CombatScenario` (hooked from `DigiCubeFabric`) reads the
`DIGICUBE_SCENARIO` environment variable, builds a platform at y=300, spawns the two
Digimon eight blocks apart, heals both every tick (the caster is invulnerable), sets
mutual targets after two seconds, logs each phase as `[scenario] ...`, and halts the
server with a `[scenario] PASS ...` or `[scenario] FAIL ...` verdict (90-second timeout).
One run takes about 40 seconds:

```powershell
$env:DIGICUBE_SCENARIO='seadramon_vs_golemon@steps'; .\gradlew.bat :fabric:runServer --console=plain
```

- Name: `<caster>_vs_<prey>[@flat|@steps|@ledge|@water][+duel][+behind]`, species by id
  path. `flat` is a bare stone platform, `steps` adds a one-block ledge, a step down and
  scattered single blocks, `ledge` raises the prey's whole half by one block so the
  caster must climb, `water` is a five-deep pool with both Digimon swimming. The prey
  is passive by default so the caster is measured alone; `+duel` lets it fight back,
  `+behind` turns its back (and any long body) toward the caster. The arena is walled,
  evicted of leftovers from earlier runs on start, and purged of natural spawns every
  two seconds, so a run only ever contains the two fighters.
- Verdict: a caster with a wrap move passes when its prey is captured and released,
  reporting when the prey turned Cold or frozen (its opening) and the ticks from that
  opening to the capture; any other caster passes after
  three landed hits, reporting the tick of the first one. Compare the numbers before
  and after a change, not just PASS.
- Read `fabric/runs/server/logs/latest.log`. Chill-loop casters also log a
  `[wrap-trace]` line every second (distance, level, status flags, fuel, the wrap's chase
  or its backoff, and the exact gate refusing a strike from the current position).
  The trace turns "it hesitates sometimes" into the name of a gate; fix the gate, rerun.
- Add a terrain to `CombatScenario.build` when a bug needs new geometry, and add a
  verdict rule when a new kind of move needs its own success criterion. Keep scenarios
  deterministic: fixed positions, healed combatants, no wild spawns nearby.
- The server EULA under `fabric/runs/server/eula.txt` is accepted; it is a run
  directory and stays git-ignored.

`rider_checks` waits for its four forced arena chunks to report loaded, ticking entities before it starts the
sprint or the first case. Setup has its own 30-second bound; every attack input, case timeout and assertion stays
the same on a fresh world and a repeat. `DIGICUBE_RIDER_TRACE=true` logs fixture readiness and entity/case ticks.

## Balance runs

**Balance runs** (`common/.../dev/BalanceScenario`) answer a different question: not "does the move work" but
"who wins, and how fast". `DIGICUBE_SCENARIO=balance:<a>_vs_<b>` fights real rounds to the death, no healing,
both at `DIGICUBE_BALANCE_LEVEL` (20), `DIGICUBE_BALANCE_ROUNDS` (20) of them in one server start with the
game sprinting (100 rounds in about 20 seconds). Sides alternate and each round opens from a random distance
(6–10 blocks), lateral offset and facing, because a duel that always starts from the same spots is decided by
whole hit counts and its "win chance" flips between 0 and 1 on a rounding. `DIGICUBE_NEUTRAL=true` drops the
attribute triangle; `DIGICUBE_TRIANGLE_UP` / `DIGICUBE_TRIANGLE_DOWN` override its multipliers for a sweep.
Read the `[balance] RESULT` line (win shares, duration mean/median/min/max, retargets) and the two per-side
lines (casts by move, crits and dodges per round, damage taken per round, health kept when winning, the
tactics in force). A side whose tactics call for a skill (`dash_*`, `shoot_moving`) also gets a
`[balance] SKILLS PASS|FAIL` line: uses per round from `DigimonEntity.countSkill`, and FAIL when one it should
use never happened. The target for a same-level neutral pair: about 50 % each (55–59 % is fine) and a
15-second mean. Tune from the per-side lines: damage taken per round shows who is short of a kill, casts show
which move carries the fight. Use **300 rounds** (about 30 s) for a decision: 100-round runs of one build have
ranged 38–50 % for the same side. `DIGICUBE_BALANCE_TRACE=true` logs both fighters every five ticks (distance,
attack and tick, moving/still, target, effects); read one traced round before touching a number, it is where
"waits beside a Cold prey for a wrap that is 160 ticks away" was found.

## Gait checks

**Gait checks** (`common/.../dev/GaitScenario`): `DIGICUBE_SCENARIO=gait_checks[:<species>]` walks a wild one
down the flat arena with vanilla navigation at the walk, wild panic and run modifiers and logs
`[gait] PASS|FAIL` per pace: the measured pace, the amount and run share the client will play, and the cadence
travel / stride asks for against `max_playback_rate` (above it the feet slide), and how far the body faces off
its travel (0 walking ahead, about 90 for a side-on scuttle, see `travel_facing`). A gait without a run stride
of its own passes the run pace on its walk clips. So does a species whose AI run modifier is its walk
(`run_speed` <= `walk_speed`, DarkTyrannomon): its run clip belongs to a rider's sprint and a panic. Run it after setting a new species' `base_speed` or strides;
vanilla's ground pace is about k x (base_speed x modifier)^2 blocks a tick with k near 2.1-2.2, so measure
rather than trust k.

## Locomotion checks

**Locomotion checks** (`common/.../dev/LocomotionScenario`): `DIGICUBE_SCENARIO=locomotion_checks[:<species>]` (Agumon
by default) lets a body move on its own AI on a walled arena with a few blocks about, in three stretches: wild alone,
wild with a stand-in player standing near, and a partner following a stand-in tamer who stands, walks, sprints, walks
through it and circles. Each tick it sees the body as a client does (the position, facing and head packets as the server
sends them, eased in as a client eases them, and `GaitDriver`'s gait from them) and counts what reads as unnatural:
sidesteps with no enemy about (`crab`), legs kept stepping while the body neither moves
nor turns (`treadmill`), small quick steps kept up (`shuffle`), turns on the spot under 15 degrees, the drawn head past 11 degrees a tick or changing speed by
more than 6 in a tick, a wild stroll at a run, and the partner's distance from its tamer. Logs `[locomotion] PASS|FAIL
<stretch> ...` with the first few faults and what the body was doing, then `[scenario] PASS|FAIL locomotion_checks`, and
writes every tick to `locomotion_trace.csv` in the server's directory.

## Registry dump

**The registry dumps** hold what two loaders must agree on. `DIGICUBE_SCENARIO=dump` (`DumpScenario`) writes
`digicube_dump.json` in the server's directory and halts with `[scenario] PASS dump <sha256>`: each DigiCube registry
entry with its properties, the tags naming or holding one, Creative tabs, command trees, payload types (`DCPayloads`),
recipes, advancements and every `data/digicube` table (species, attacks, spawn tables). `DIGICUBE_CLIENT_SCENARIO=dump`
on `:fabric:runClient` (`ClientDumpScenario`) writes `digicube_client_dump.json` at the title screen and quits with
`[client-scenario] PASS dump <sha256>`: key mappings, entity renderers, model layers (geometry hashed), particle
providers, render pipelines, HUD placements (`HudPlacements`). `DumpJson` sorts keys and hashes long lists, so a
build gives the same files every run. Diff two dumps; a hash that changed unmeant is a finding.

## Client scenes

**Client scenes** (`ClientScenes`, run from `MixinMinecraft`): `DIGICUBE_CLIENT_SCENARIO=scenes` on `:fabric:runClient`
writes fixed images to `fabric/runs/client/digicube_scenes/<group>/<scene>.png`, logs `[client-scenario] scene
<group>/<scene> <sha256 of the pixels>` for each, and quits with `[client-scenario] PASS scenes <count> <sha256 of those
lines>` or `FAIL scenes <scene> <reason>`. Held fixed (`SceneFrame`, `SceneWorld`): an 854x480 framebuffer at GUI scale
2; the options that shape a frame (FANCY, view distance 8; clouds, bobbing, chat, vignette, section fade-in and glint
motion off; en_us); a flat world made anew (fixed seed, noon, clear, peaceful, no spawning, TAMER, the tamer on one spot
and facing, the Partner Link closed with its Esc), frozen once drawn; each capture drawn by the runner with
`DeltaTracker.ONE`, the pointer parked and the title panorama behind a screen with no world at one turn. A group is a
class of `Scene.title` or `Scene.world` entries (stage, settle ticks, capture) added to `SceneGroups`; a stage may queue
server work (`SceneContext.onServer`), step the frozen level (`step`), wait on the client (`until`), move the pointer,
keep a GUI rectangle of the frame (`crop`: the image and its hash), fail on what it finds in the written image
(`check`) or undo what it opened once captured (`afterCapture`). It may also hold the game clock for its frame
(`holdClock`: `Util.getMillis` at `SceneFrame.CLOCK_MILLIS`, for text cursors and
pictures timed by the real clock) and give input through the window's own callbacks (`SceneInput`: keys, typed text,
clicks), so loader hooks on the keyboard and mouse run. Two runs of one build on the same graphics device and driver
give the same hashes; a group pins or records the noise it meets (block-light flicker). The runner logs `scenes graphics`
with the backend, vendor, device and driver before staging: compare these fingerprints before attributing changed
pixels to code, since shader rounding can differ between GPUs. Repeat the reference and changed build on the same
fingerprint; a hardware change does not establish an image tolerance. Group `mode` is in
[game-modes.md](game-modes.md#checks).

Group `world` (`WorldScenes`), run right after `world_base`: every species as a wild Digimon of level 10 (no AI, UUID
and network id fixed by its scene) straight ahead of the camera, as far off as its size needs, never ticked, the HUD
and its wild nameplate shown (`world/<id>.png`); then a still pool three deep dug in front of the camera
(`world/water.png`) where each swimmer stands on the floor side on (`world/water_<id>.png`: spawned under vanilla's
invisibility, stepped 20 ticks together once on the client, the step's particles cleared and the animated sprites held
on their first frame by `AnimatedSprites`, then shown one at a time). A stationary serpent starts a fresh cached
presentation through `DigimonRenderer.resetSerpentPresentation` once the client renderer reports frozen partial tick
1: its first view uses the fixed age 21, independent of the frames drawn during the water transition. This resets the
whole serpent state, including its wave and easing history, through the normal next extraction. Bodies of fire
(`glow` in the model catalog) stand on an island, never ticked; last `world/restored.png` fills the pool in, matching
`world_base/hud_shown`. Its stages wait on the client with `SceneContext.until`. A Digimon from outside the group fails
it, so a group that puts a tamer's partners out runs later; a shown body leaves the tamer's sight before the Analyzer
would record it, and a changed Analyzer record fails the run. `DIGICUBE_SCENES_GC=true` collects the garbage before
each of its captures, with the same images: the renderer keeps chained parts in maps weakly keyed by the entity, whose
equality is its id, and no id of the group is reused in a run.

Before the pool, `world/owned_<id>.png` shows each owned body with the ordinary crosshair outline. The server's load
hooks enroll it in a real party and the normal snapshot reaches the client; `Minecraft.shouldEntityAppearGlowing`
must confirm the aim before capture. Creative permits direct Champions. `SceneContext.camera` holds a fixed heading
toward the body's centre; a 192x180 GUI crop keeps its body and shadow while excluding the animated party strip,
hotbar and hand, which remain active for normal aim. Model culling margins keep long snouts and tails inside the crop.
Temporary party, Digivice, Analyzer and scan registries preserve the
originals. `world/owned_restored` restores them, survival and the empty inventory before the pool and later tamer;
the connection's snapshot baseline is reset so the empty party is sent again, and the hand's original view
interpolation is restored after aiming. Both restored world images are checked
pixel for pixel against `world_base/hud_shown` and fail on any difference.

Groups: `world_base` (`WorldBaseScenes`), the empty world with the HUD hidden and shown; `species`
(`SpeciesStillScenes`), every registered species through `DigimonPreview` from the front, three-quarter, side and back
(yaw 0, 45, 90, 180) at idle ticks 0 and 20, on a flat grey backdrop cropped to a 420x200 GUI viewport with the feet
at 0.92 of its height (`species/<id>_<view>_<tick>.png`, 840x400); a body reaching the crop's edge fails its scene.
Each image is a fresh preview drawn at partial tick 0 on every frame, with an entity id of its own from its name
(`previewId`): the renderer keeps cloth, ropes and tails by entity and entities are equal by id, so a shared id would
hand an image an earlier one's chains until a garbage collection. Its chains start anew and stay put; the id also
seeds its mouth.

The ticks between two captures vary (each waits for its readback), so a screen that animates is opened in the scene
that captures it and timed from the tick a wait first sees it; a wait queued behind `onServer` work can see a screen
the server opens a tick late. A client wait may act immediately through a key, a click or an item used.
`beforeScreenTick` waits independently just before vanilla `Gui.tick`, so input reaches a newly opened screen before
its first tick regardless of loader end-of-tick hook order; exceptions still fail the scene at tick end.

Group `tamer` (`TamerScenes`, HUD hidden from here on) reaches screens as a player does, by their titles, server
payloads and vanilla input: the Partner Link offered as `/digicube starter` offers it, the first starter picked with a
click on its tile before its first screen tick (`starter`, captured at screen age 20; put off with Esc afterwards,
since a link would make a partner with a new UUID), then
the Digivice used from the hand, four ticks into its boot (`digivice_boot`) and, opened again, forty ticks in on the
Analyzer (`digivice_analyzer`). Between them it stages `StagedTamer`, which later groups find in place: the Digivice in
the first hotbar slot, a party of three on fixed marks facing the camera (Ember under the crosshair), a reserve of three
and a Digitama in the Digivice, an Analyzer record with marks and a bar in every family, every Digimon with a fixed
UUID, species, level and name, nothing announced. The level stays frozen; the server still ticks, so the Digitama's
hatch countdown runs on.

Every client scenario (dump and scenes) runs unattended (`ClientScenarioRun`: a
development run with `DIGICUBE_CLIENT_SCENARIO` set): `MixinMinecraft` skips the game's `glfwShowWindow`,
`MixinLibrary` sets the OpenAL listener's gain to zero and `MixinFramerateLimitTracker` caps the frame rate at 30 (one
frame or more per tick), so a run never takes the focus, the mouse or the speakers and leaves the GPU to other games,
while frames still render off screen and every sound still plays inside the engine.
