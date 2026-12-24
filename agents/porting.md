# Porting: NeoForge and new Minecraft versions

Read this when working on `neoforge/`, when a change to `fabric/` needs its counterpart there, or when moving to a new
Minecraft drop.

## Adding NeoForge

Fabric is the reference: each hook runs where Fabric runs it, in the same order, and the points below say where
NeoForge's own event would not.

1. `neoforge/` mirrors `fabric/`, and `settings.gradle` includes it.
2. `neoforge/build.gradle` applies `multiloader-loader` plus `net.neoforged.moddev`, with
   `neoForge { version = neoforge_version }`; its client and server runs play in
   `neoforge/runs/client` and `neoforge/runs/server`.
3. `neoforge/src/main/resources/META-INF/neoforge.mods.toml` carries every field of
   `fabric.mod.json` from the same properties. Its `[[mixins]]` name the shared `digicube.mixins.json` and then
   `digicube.neoforge.mixins.json`, which lists the NeoForge-only mixins, in `fabric.mod.json`'s order. Every
   shared mixin applies once to NeoForge's patched classes, when its target loads. Mixin logs each application
   (`Mixing ... from digicube.mixins.json`) at DEBUG, which the dev runs' INFO logging drops; the JVM property
   `mixin.debug.verbose=true` logs it at INFO. Where a patch adds NeoForge code at an injection point, the hook runs
   beside that code: `MixinMinecraft`'s end of tick right after `ClientTickEvent.Post`, `MixinCamera`'s field of
   view after `ViewportEvent.ComputeFov`, `MixinLivingEntity`'s `hurtServer` change before NeoForge's damage
   events; a cancel in `MixinGuiGraphicsExtractor` or `MixinScreenEffectRenderer` also skips NeoForge's item
   decorators or its fire-overlay event.
   The Fabric module's `MixinCamera` is an event on NeoForge: `Camera.alignWithEntity` posts
   `CalculateDetachedCameraDistanceEvent` and hands the distance its listeners leave to `getMaxZoom`, the argument
   that mixin changes, so `CameraDistanceListener` applies `MountCameraDistance` there, after every other listener.
   `MixinMinecraftTicks` runs the client tick handlers where Fabric does: at the head and the return of
   `Minecraft.tick`, from the first tick, the end after the shared end-of-tick hook (a later injector `order`).
   `ClientTickEvent` waits for the game to load and ends the tick before that hook.
   `MixinLivingEntityDeath` and `MixinServerPlayerDeath` call `EntityEventBinding` where Fabric's living-entity death
   events fire: `hurtServer`'s lethal check, before the totem (`LivingDeathEvent` comes after it), and after the
   drops, at the death broadcast of `die` or the end of `ServerPlayer.die` (no NeoForge event comes there).
4. `META-INF/services/` names `NeoForgePlatformHelper`, the NeoForge `IPlatformHelper`, and
   `NeoForgeClientPlatformHelper`, the NeoForge `IClientPlatformHelper`. Channel checks use `hasChannel`, client
   sends use `ClientPacketDistributor`, and `LoaderBinding` answers Fabric Loader's queries (`ModList`,
   `FMLEnvironment`, `FMLPaths`; a missing config directory is made at the call, as on Fabric). `NetworkingBinding`
   is the one `RegisterPayloadHandlersEvent` listener: every `DCPayloads` type on an `optional()` registrar, version
   `"1"`, the clientbound ones without a handler. `ClientNetworkingBinding` gives each of those a handler in
   `RegisterClientPayloadHandlersEvent` (NeoForge refuses a missing one, so `DevStatePayload`'s is dropped outside
   development); it runs on the network thread and queues the packet itself with its listener, as Fabric does, then
   `client.execute`s the shared receiver. `ClientModCheck` refuses, during configuration, a client that is not
   NeoForge's or negotiated no DigiCube channel: on Fabric the registry sync of Fabric API refuses it, and NeoForge
   would place it in the world, where it fails on the first DigiCube id. `MixinServerConfigurationClientCheck` holds the
   configuration back for it and closes on the pong of one more ping: closing earlier leaves a NeoForge client's
   answer to the negotiation unread, which resets the connection and loses the message. The channels stay optional, or
   a client with DigiCube could not join a server without it. Joining is `ClientPlayerNetworkEvent.LoggingIn`;
   the disconnect clears run in one `LoggingOut` listener, in Fabric's order, on the client thread inside
   `Minecraft.disconnect`. Each serverbound type has its Fabric receiver on an `executesOn(NETWORK)` copy of that
   registrar, which queues the packet itself with its listener on the server's packet processor and there
   `server.execute`s the shared receiver;
   a type without a receiver fails the registration. Fabric's `JOIN` and `DISCONNECT` listeners run in order at
   Fabric's points, from loader mixins: joining inside `PlayerList.placeNewPlayer` as the abilities packet is built
   (`MixinPlayerListJoin`), leaving once per game listener at the head of `Connection.channelInactive` or before the
   listener's `onDisconnect` in `handleDisconnection`, whichever is first (`MixinConnectionDisconnect`);
   `PlayerLoggedInEvent` and `PlayerLoggedOutEvent` (Fabric's `LEAVE`) come later. Client keys use
   `KeyMapping.getKey()`; screen widgets come from `renderables` in order, and the font from `getFont()`.
   Render-data keys are identity-keyed `ContextKey`s; null clears a slot. An entity state keeps them in DigiCube's
   own map (`EntityRenderData`, `MixinEntityRenderState`): NeoForge clears its own render data
   (`RenderStateExtensions.onUpdateEntityRenderState`) right after the extraction that fills ours, so nothing would
   reach the drawing. A level state keeps them in NeoForge's, cleared before each frame's extraction, as on Fabric.
   The client's `render_data` check pins both ([build-and-run.md](build-and-run.md#render-data-on-neoforge)).
   `standInPlayer` hands out NeoForge's `FakePlayerFactory` players through `EntityBinding`: Fabric's default
   profile, survival, no advancement, stat or damage, nothing sent. Unlike Fabric's, its invulnerable flag keeps every
   mob from targeting it, its `die` does nothing, its connection ignores teleports and dismount positions, and a body
   is kept until its level unloads; no scenario reads these. `beforeItemUse` runs
   `EventPlayerBinding.useItem`, the item use callback the server runs first.
   `EventPlayerBinding`'s item, block and entity use callbacks run where Fabric API runs them, from
   `MixinServerPlayerGameModeUse`, `MixinServerGamePacketListenerImplUse` and the client's
   `MixinMultiPlayerGameModeUse` and `MixinMinecraftUse`: NeoForge's `RightClickItem` fires behind vanilla's
   cooldown check, so a Digivice still arriving from a recall would answer `PASS` where Fabric answers `FAIL`, and
   its client events send the use packet whatever they answer.
   NeoForge's `FakePlayer` refuses every ride, as Fabric's does, so `ridingStandInPlayer` seats a new one by the
   mount's `canAddPassenger`, as on Fabric. Its `die` does nothing, so `mortalStandInPlayer` makes a
   `NeoForgeMortalStandIn` instead: a `ServerPlayer` that counts as a fake player (`isFakePlayer()`: survival, no
   advancement), with Fabric's fake-player no-ops, nothing sent and the real `die`, which `digivice_checks` needs for
   its death cases.
   `combatMarks()` hands out `AttachmentBinding`'s store: `digicube:combat_marks` and `digicube:combat_marks2`,
   synced attachments with no serializer, sent at once to the body itself and its trackers and to a new tracker in
   the pairing bundle after the spawn packet. It is called only from the tracker's ordinary send, and it sets a
   readout only when it changed and removes one only when present, since `setData` and `removeData` sync on every
   call; it reads with `getExistingDataOrNull`, as `getData` creates and syncs
   ([architecture.md](architecture.md#data-on-vanilla-entities)). NeoForge copies only saved attachments to a new
   body, so `MixinEntityAttachmentTransfer` (a dimension change) and `MixinPlayerListAttachmentTransfer` (leaving the
   End) copy them where Fabric's attachment API does. `glide` and `setGlide` keep the partner a gliding player holds
   the same way, in `digicube:party_glide`: absent without one.
5. `DigiCubeNeoForge` runs `DigiCube.init()` in the first `RegisterEvent` (attributes): the `DC*` classes
   register in their static initialisers, and NeoForge takes registry entries only while its register events
   fire, so a call from the `@Mod` constructor fails with "Registry is already frozen". The `neoforge`
   dependency in `neoforge.mods.toml` is ordered `AFTER`: register events reach mods in that order, and
   `Mob.createMobAttributes` needs NeoForge's own attributes (`neoforge:swim_speed`) bound. Each Fabric API family
   the Fabric entry points use has one binding class, `com.digicube.neoforge.bind` (client ones in
   `com.digicube.neoforge.client.bind`), called from `DigiCubeNeoForge` or `DigiCubeNeoForgeClient` in the
   order the Fabric entry points first use each family. Every binding's `init(modBus)` runs in a `@Mod`
   constructor, before `DigiCube.init()`, the client one too (on Fabric, `onInitializeClient` follows
   `onInitialize`): a binding that reads the `DC*` registries or the species subscribes to its NeoForge event
   and reads them there, never in `init`. `DigiCubeNeoForgeClient` owns the one `PartyClient` and hands it to
   each binding that uses it. Its `prepare` makes the shared client code's preparation calls that need no Fabric
   API (the render pipelines, the recall and Digitama hooks, the developer panel), in `DigiCubeFabricClient`'s
   order, in `RegisterRenderPipelinesEvent`: on the render thread, after the registries, before the first resource
   reload compiles the pipelines. A call like these added to the Fabric client goes there too; the client dump
   (`DIGICUBE_CLIENT_SCENARIO=dump`) lists the pipelines both loaders register. Key mappings register in
   `RegisterKeyMappingsEvent`, which `Options` posts while it is built, just before it loads the saved bindings.
   `EventClientPlayerBinding`'s pre-attack check runs from the client mixin `MixinMinecraftPreAttack` at Fabric's
   points: asked before `handleKeybinds`' first `isUsingItem` check while the attack key is held or has presses
   waiting, answered at the heads of `startAttack` (false) and `continueAttack` (which stops the block break).
   NeoForge's `InteractionKeyMappingTriggered` fires later, past both methods' early returns, and cancels less.
   `EventLifecycleBinding` gives each server lifecycle event one listener that calls its handlers in Fabric's
   order: `ServerStartedEvent` (two statements before Fabric's, still before the first tick), `ServerTickEvent.Post`,
   `LevelTickEvent.Post` for server levels (after the level's tick, as on Fabric, but outside vanilla's "Exception
   ticking world" wrapper) and `EntityJoinLevelEvent`, cancelled to refuse an entity. `MixinServerLevelEntityCallbacks`
   loads and unloads entities where Fabric does, at the end of `onTrackingStart` and the head of `onTrackingEnd`:
   NeoForge's join event misses entities coming back into reach, and its leave event comes after teardown.
6. Port only the entry point and the event subscriptions. **If you find yourself copying
   business logic into `neoforge/`, that logic was in the wrong module — move it to
   `common/`.** The same holds for client code: `multiloader-loader` already compiles the
   shared client code in `common/src/client` into the new loader. Rather than copy a client
   class from `fabric/`, put its Fabric API calls behind a seam and move it there
   ([architecture.md](architecture.md#shared-client-code)).
7. `./gradlew build` runs the Fabric module's client regression tests on NeoForge too
   ([build-and-run.md](build-and-run.md#the-client-tests-on-neoforge)).
8. `ClientRenderingBinding` registers model layers and entity renderers in `EntityRenderersEvent`, and HUD
   elements in `RegisterGuiLayersEvent` right after the vanilla layer Fabric uses (`MISC_OVERLAYS` is
   `CAMERA_OVERLAYS`, `MOUNT_HEALTH` is `VEHICLE_HEALTH`, wrapped so vanilla keeps its condition). NeoForge draws
   added layers with the HUD hidden and, after the hotbar, in spectator mode, so each element carries its anchor's
   condition. The Fabric module's `MixinHud` is a layer too: NeoForge's `Hud` draws the selected item's name only
   from the `SELECTED_ITEM_NAME` layer, through a two-argument `extractSelectedItemName` it adds (the mixin's
   name-only selector would bind to the one-argument method nothing calls there), so `SelectedItemNameLayer` wraps
   that layer and skips it while `RecallVisuals` holds a recalled Digivice's name back. Level submits and the end
   of extraction run from the client mixins `MixinLevelRenderer` and
   `MixinLevelExtractor` at the return of `submitFeatures` and `extract`, as on Fabric: NeoForge's
   `SubmitCustomGeometryEvent` and `ExtractLevelRenderStateEvent` fire before the gizmos and the outline handling.
   The main pass starts, for the bodies' light, at `MixinChunkSectionsToRender` (before the opaque terrain) and ends at
   `RenderLevelStageEvent.AfterTranslucentParticles`.
   NeoForge's `Hud` stacks the bars on the right by `rightHeight`, which a mount's hearts raise only as they are
   drawn. A Digimon's are not, so the `AIR_LEVEL` wrapper adds their rows for the bubbles' own draw and takes them
   back: vanilla places the bubbles above the mount's heart rows, drawn or not, and moves nothing else for them.
9. `ClientScreenBinding` hooks Create World's DigiCube Mode section where Fabric's screen events run. The client
   mixin `MixinScreenInit` runs `AFTER_INIT` at the tail of `Screen.init(int, int)`, on every call, and of `resize`:
   NeoForge's `ScreenEvent.Init.Post` skips a re-initialisation and a resize. `MixinGuiScreenTick` runs the screen's
   tick right after `Gui.tick` ticks it, since NeoForge has no screen tick event. The cards draw in
   `ScreenEvent.Render.Post` on the open screen only (NeoForge also posts it for background layers), and a refused
   Enter cancels `ScreenEvent.KeyPressed.Pre`, which skips `keyPressed` and counts the key as handled.
10. The client mixin `MixinFaceBakery` keeps vanilla's light on DigiCube's model faces. NeoForge bakes a face's own
   normal into its quad and lights the face by that angle; vanilla lights it by the quad's direction, the nearest
   axis, so a turned element (the Digivice's antenna) would shade differently in every pose. NeoForge also leaves a
   baked normal unnormalised under a scaled matrix, such as the recall's flight, where every face would shade
   wrongly. A quad with a sprite in the `digicube` namespace gets `BakedNormals.UNSPECIFIED`, NeoForge's "use the
   direction"; vanilla's and other mods' quads keep their normals. It covers every item model (there are no block
   models), so a new one needs nothing.
11. Where NeoForge patches vanilla itself, a Digimon and its Digivice keep vanilla's behaviour. `MixinWalkNodeEvaluator`
    keeps ground beside a waterlogged block plain ground, not a water's edge. `DeathDropBinding` takes a dead player's
    own Digivice out of `LivingDropsEvent`, so `Digivices.afterDeath` throws it ahead of them.

What still differs is listed in [build-and-run.md](build-and-run.md#where-neoforge-differs-from-fabric).

`neoforge_version` in `gradle.properties` is the NeoForge the module builds against and the oldest a player may run
(`neoforge.mods.toml` asks for it or newer, and for `minecraft_version_range`).

## Porting to a new Minecraft version

Minecraft now ships a drop every few months (`26.1`, `26.2`, `26.3`, ...). To port:

1. Update `minecraft_version`, `minecraft_version_range`, `neo_form_version`,
   `fabric_version`, `fabric_loader_version` and `neoforge_version` in `gradle.properties`.
2. Update the Loom and ModDevGradle versions in `build.gradle` if needed.
3. Read the Fabric porting notes at <https://docs.fabricmc.net/develop/porting/> and
   NeoForge's migration primer for that version.
4. Expect mixins to break first — they bind to exact vanilla method signatures. On NeoForge they bind to its patched
   classes: check each target there too, and start the game on both loaders, since a mixin applies only when its
   target loads.

Do this on a branch in a worktree of its own, never on `main` ([branches.md](branches.md)).
