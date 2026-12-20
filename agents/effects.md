# Effects: glows, particles and sounds

Read this before adding a glow, a particle, a texture expression, an attack sound or a species voice.

## Glows over water

Glows over water: 26.2 draws translucent entity models and custom geometry *before* translucent terrain, so a
glow that writes no depth (vanilla `entityTranslucentEmissive`, any additive pipeline) gets water and ice
painted over it and looks sunk below the surface. Use `AfterWaterEffects.glow(texture)` instead of
`entityTranslucentEmissive`, and give a custom glow pipeline's `RenderSetup` `AfterWaterEffects.TARGET`
(`EvolutionRenderType` does for its additive types): `MixinSubmitNodeCollection` moves those into vanilla's
after-terrain phase (where translucent particles go), and with improved transparency they draw into the water
layer. Like vanilla particles, a glow under a water surface is then hidden from above it. Depth-writing
`entityTranslucent` effects are left before the water on purpose, so submerged fish and bubbles still show
through it.

## Sprites in their own colours

An `attack_effects` model is drawn translucent and full-bright, yet a face turned down or away from the light still goes
dark: a petal or a feather that tumbles turns brown. `"unshaded": true` beside its `effect` draws it in the texture's own
colours (`TectonicWaveRenderer`, vanilla's `breezeWind` type), so any depth comes from darker pixels on its edges.
`"face_camera": ["note"]` turns every part whose name starts so to the camera about the vertical, so a flat picture never
shows its edge. Such a part lies in the plane across x with its front at +x; its clip may rock it (`xRot`), never turn it.

For the partner under the crosshair, `IdleSprites` also draws the idle's opaque sprite pixels into the filtered blue
outline with the world's depth test. The main pass ends before that filter runs. `MixinIdleSprites` waits for the
world's prepared frame to close, while its depth is still intact. The extra draw runs only during the sprites'
visibility windows, so the idle's pauses cost no second pass.

The optional `flower.attack_effects` overrides the body's `attack_effects` for the flower clip alone,
with the same keys and the flower's clock.

A body with `sway` may also map `gauge_N` and `gauge_M_N` in `attack_effects.clips`. The former shows step N of the
synced gauge, the latter plays once on a change from M to N before the loop resumes. Missing clips draw nothing.
This layer faces the camera at the caster's feet and keeps playing through attacks, independently of the eased sway.

## Shader packs

A shader pack (Iris) draws the level with a program of its own for each of vanilla's pipelines and skips a pipeline
it has none for. `ShaderPacks` reaches Iris's public API by reflection, so Iris stays optional: `drawAsEmissive`
hands a mod pipeline to the pack's program for glowing entity layers (its shadow pass too). Iris picks that
program's variant by vertex format or an `ALPHA_CUTOUT` define, so a mod pipeline on vanilla's entity format
declares the define (`SolidGlow` has it as its cutout). The pack's program cannot run the mod's own fragment
shaders (`shaders/core/evolution_*`, `digivice_beacon`, `recall_chip`), so each `EvolutionRenderType` has a twin
on vanilla's entity shader over `textures/effect/shader_pack/<name>.png`, and `EvolutionRenderType.submit` sends
the geometry there while a pack is in use. Those textures hold each shape's strength as grey, premultiplied (a
pack's alpha test drops alpha under a tenth), in tiles 128 texels wide with 2 empty at either side; a shape's UVs
(the unit square at u = 0, 2, 4...) are moved onto its tile. The data body's grid repeats one cell a texture.
Without a pack, the shape shaders draw as before.

## Shot styles

A kinetic shot may have a `shot_style` (`ShotStyle`, `cannon` for the Hunting Cannon): the report and the
burst are server-sent sounds and particles, the trail is strewn by each client along the stretch the bolt
flew. The particles are `DCParticles`, flat pixel planes that tumble in 3D, drawn by
`common/src/client/.../render/PixelPlaneParticle` (two quads, since particles cull back faces); the sounds are
original cues in `DCSounds`. The `water` style (Crabmon's Water Shot) is in
[species/ganimon.md](species/ganimon.md), the `magma` style (Monochromon's Volcano Strike) in
[species/monochromon.md](species/monochromon.md#volcano-strike), the `fire` style (Greymon's Mega Flame, which bursts in a
blast) in [species/greymon.md](species/greymon.md#mega-flame), the `electric` style (Kabuterimon's Mega Blaster: its
shocks are `ArcRenderer` bolts in its own colours, a bolt's `State` carrying its `core`, `edge` and `fork`; the ball's own
lightning is `ShockBall`, a shocked body's crackle `ShockCrackle` (which bodies: `ShockedBodies`), its hum `ShotAudio`,
all on the client) in
[species/kabuterimon.md](species/kabuterimon.md#mega-blaster). The `static` style (Tentomon's Petit Thunder) is a lighter
crack and crackle drawn with the same `ShockBall` in its own white and gold (`ShockBall.State`'s `core`, `edge`, `spark`
and `fork`, set by `KineticProjectileRenderer`): [species/tentomon.md](species/tentomon.md#petit-thunder).

## Breaths and pounces

A breath drawn as `shards` (Ice Blast) is `common/src/client/.../render/IceShardBreathRenderer`: its effect model's
ice shard, breath sheet and snow cube (`FX_ice_00`, `FX_breath_00`, `FX_snow_00`) at the art's own pixel (1/16 block), in the same
`SolidGlow` blocks with a shade by face: shards along each puff's flight back to the next puff, each turned a little its
own way about the jet, a sheet round the jet now and then, snow drifting off and sinking, and a puff that struck a
surface lying on it as a flattened shard with snow heaped round it, so a drift builds where the jet plays. The rest of
this section is the `flame` art.

A breath of puffs ([combat.md](combat.md#attacks-as-data)) is drawn by `common/src/client/.../render/FrostBreathRenderer`
as a stream of solid glowing blocks: each puff carries boxes of its effect model (`howling_blaster_fx`, `heat_wave_fx`:
cross-sections with their cores and tongues, tips, edge sheets, embers, under one prefix such as `hb_` or `hw_`), whole
and rigid at the sheet's `pixel` (0.025 blocks a model pixel by default), each dying puff tinted toward its `cooling`. A puff's
section is the one for how far out along the flame it is (narrow throat, broad middle, thin end, now and then a
neighbour's), laid again every 8 pixels back along the puff's own flight for as far as the next puff is behind it
along that flight: a steady stream's trails meet into one body, while a swept one opens into separate streaks, each on
its own puff's way, never a band bent between puffs. Blocks turn along the flow (`FrostBreath.Puff.look*`: the aim
without the scatter, so a steady stream stays straight) with the art's top up, or lie flat on the surface the puff
struck (`Puff.surface*`); puffs toward the end carry the tips, and the oldest all of them ahead of it. A slow wave runs
along the flame and each puff jostles its trail by its own, while each block of a trail keeps its own lane (steps no
multiple of the art's quarter pixel, so no two faces of a trail share a plane and flicker); embers drift off some puffs;
blocks shrink as their puffs die; the head tapers, and so does the tail of a flame that has left the mouth. A client
flies its puffs before shedding the tick's new ones, and the blocks nearest the mouth start at it, so the stream's base
never stands off the mouth between ticks. Nothing is
ever stretched: a stretched piece reads as a bar across the stream. Faces carry a shade by direction in their vertex colour and draw full-bright,
opaque and depth-written (`SolidGlow`, registered at client start so the resource reload compiles it). Each client strews vanilla
particles from the puffs it flies (`breathParticles`: snowflakes and cold smoke on the flame's skin, never inside its
solid blocks, snow and ice where one strikes), and the jaws of a pounce under way stream frost behind them
(`pounceTrail`); a pounce's bite bursts its `impact` effect model where the jaws met. A fire breath (`mark` `burn`) strews
fire instead (`fireParticles`: flames on its skin, smoke off its end, flames, smoke and embers where it strikes). The flame is pinned by
`:fabric:nativeGarurumonTest` ([species/garurumon.md](species/garurumon.md#checks)). A breath's sounds are its sheet's
`sounds` (start, loop, end), played by each client from the breaths it flies (`common/src/client/.../render/BreathAudio`): the
start as the mouth begins shedding, the loop from the mouth while it sheds (fading in under the start between ticks 2
and 9), and the end as it stops, the loop fading out under it over three ticks.

A breath drawn as `water` (Hydro Pressure) is `common/src/client/.../render/WaterJetRenderer`: one translucent tube
through its puffs, sorted back to front; the faces it strikes stay wet for a while on every client (`WetSurfaces`, the sheet's
`wet`). Both are described in [species/shellmon.md](species/shellmon.md#hydro-pressure).

A breath played over the gait (`upper_body`: the AI's breath from a body that breathes on its legs, a rider's on the
move) leaves the parts above the upper body to the gait, while the server sheds its water from the motion table, measured
on the whole clip. So its clip turns nothing above the upper body, and the table's `head` is the aim part's pivot. Drawn,
the aim part keeps the clip's turn in the model's frame whatever the gait does above it (`NativeGroundModel.holdAim`):
the mouth faces the aim. It stays in its socket, and each client sheds its water from the table's mouth moved by how far
the gait carried that pivot (`breathDrift`, handed to `DigimonEntity.drawnBreathDrift` as the renderer draws the body),
so the water leaves the drawn mouth; the server's keeps the table's. `:fabric:nativeLayeredBreathTest` holds the clip
and the table to this on every such breath (Shellmon's, Garurumon's).

## Bodies of fire

`glow` in `ground_models.json` draws a body full-bright (`DigimonRenderer` sets its light), so a creature made of fire
(Meramon) is its own light at night and in caves, and so are the flames its clips show as membranes. `glow_parts` (part
names, each with all it carries) lights those alone: the renderer's layer draws them full-bright in a pass of their own
with the body's render type (opaque, depth-written: water keeps off them) and the body's pass leaves them out
(`NativeGroundModel.submitGlow`; Leomon's fist aura and sword streaks; `:fabric:nativeGlowPartsTest`).

## Burning bodies

`BurnedVisuals`, `InkedVisuals` and `ShockedBodies` are shared client code. `FabricBodyVisuals` initializes their
render data before registering their end-tick and screen callbacks at the original entry points. Shared
`EntityRenderHooks` extracts body state, submits flames/crackles and applies tint. Its delegating entity,
living-renderer and dispatcher mixins are shared client code, registered only in `digicube.mixins.json`'s client list.

A Burned body ([combat.md](combat.md#combat-marks)) never shows vanilla's sheet of fire, which hides it
(`MixinEntityRenderer` turns `displayFireAnimation` off while the mark lasts; fire from anything else keeps it).
`common/src/client/.../render/BurnedVisuals` draws its own, from the synced mark: the model's tint warms toward amber and
flickers (`MixinLivingEntityRenderer`, with the ink's stain); it burns in separate tongues of fire drawn with the body
(`BurningFlames`, submitted by `MixinEntityRenderDispatcher` where vanilla's sheet would go): eight 8 x 12 pixel frames
(`textures/entity/burn_flame.png`), upright, facing the camera and full-bright, half on its top and half round its upper
sides with their feet at its edge, so they stand out of its silhouette and the body shows between them, their phases
spread so several are always in full lick, fewer as the fire burns down; embers rise off it swaying, and smoke more as
the fire burns down (`BurnParticle`: `burn_ember`, `burn_smoke`, `burn_steam`, strewn just outside its box); catching
fire throws a burst of embers, and going out leaves a puff of smoke, or steam in water or rain. A body that dies
Burned burns on in this look through its fall (the server clears marks on death; the client keeps the Burn it last had
alive while it is still alight). A Burned player sees a low band of flames along the bottom of the
view (`textures/gui/burn_band.png`, four frames) instead of vanilla's wall of fire (`MixinScreenEffectRenderer`).
`:fabric:burnVisualsTest` pins the sprites, the flame's frames and layout (always several in full lick, one over the
top), the band and the glow.

## Discharges

A discharge's bolts ([authored-attacks.md](authored-attacks.md#discharges)) are drawn by each client from the strike
synced on the caster (`common/src/client/.../render/ArcRenderer`), as `GlowRods` (the glowing rods every electric effect
is made of, `SolidGlow` like a breath's flame): a zigzag of square rods
from the fin's tip (or a struck body, or the caster's body) to each body struck, following it as it moves, a pale core
with a thinner amber strand winding about it and short forks off the main bolt, a cube at every bend, dealt again about
every two thirds of a tick so it flickers, thinning over its last two ticks; a star of rods bursts where each bolt
lands, the fin's tip flares, and a bolt through water is icy white. The texture is one white texel
(`electric_arc.png`): the colours are the vertices'. `ArcDischarge.clientTick` crackles sparks off the fin through the
charge and off the struck bodies while the bolts live.

## Strike particle styles

Authored moves name a `"particles"` style (`StrikeParticles`) for their trail, release, contact and landing
effects and sounds; see [authored-attacks.md](authored-attacks.md#strike-particle-styles).

## Expressions

`expressions` in `ground_models.json` swaps a body's texture for a window of a clip's ticks (`clip`, `from`, `until`,
`texture`, a name under `textures/entity/digimon`): an attack's clip on the attack's clock (Bukamon's cheeks as it blows
bubbles), or `idle` on the idle's own clock while no attack plays, even under the gait (a blink painted on a second
atlas; `NativeGroundModel.texture`). A body with eyelid parts blinks in its clips instead
([species/elecmon.md](species/elecmon.md#body-and-rig)).

## Mouths

`mouth` in `ground_models.json` opens and shuts a jaw in a body's own time (`NativeGroundModel.mouth`): `part` (the jaw,
resting open) turns `shut` radians about x to close, in spells of `spell` [from, to] ticks, a share `open` of them open
(wide or ajar, breathing a little) and the rest shut, moving between them over `move` ticks. The spells fall on a grid
of their mean length with each boundary jittered by a hash of the entity's id (`DigimonRenderState.seed`), so no two
bodies are in step and nothing is kept between frames. It is added over the clips (their own jaw keys still play) and
let go while an attack plays. `folds` (optional) are parts hidden whenever the jaw, by any clip or layer, is more than
half shut (cheek skin fixed to the head would hang out under a closed jaw). Shellmon's:
[species/shellmon.md](species/shellmon.md#body-shell-and-seat).

## Voices

A species' own voice (ambient, hurt, death, pitch) is `data/digicube/voices.json` (`DigimonVoices`); without
an entry a Digimon keeps vanilla's. Its `cry` is called as each of its moves starts (`DigimonEntity.battleCry`), in
place of the ravager growl an authored move opens with (a pounce without one opens with a shake of the body, which its
sheet's `shake: false` leaves out, as Beet Horn's does, and every pounce with a whoosh); a move style with a wind-up of its own
(`StrikeParticles.windUp`) keeps that, and a move's own `wind_up` sound cue
([authored-attacks.md](authored-attacks.md#sound-cues)) replaces both. Sounds of the mod's own are registered in `DCSounds` and defined in
`assets/digicube/sounds.json`. An event may reuse another's files at its own `pitch` and `volume`: Ikkakumon's three
hums are `ikkakumon_call` at volume 0.5, and `_hurt` (pitch 1.12), `_death` (0.82) and `_bellow` (0.9) replay them.
The game still varies a voice's pitch by up to 0.2 either way (`LivingEntity.getVoicePitch`) on top of an entry's.
