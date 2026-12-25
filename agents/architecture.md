# Architecture: layout, modules and sides

Read this before adding a class, a loader hook, a mixin, a service or a resource file: where each kind of code
and file goes, the boundary between `common` and the loader modules and its platform services, data on vanilla
entities, and what may run on which side.

## Repository layout

```
digicube/
├── AGENTS.md               <- start here: rules for every task and the map of agents/
├── agents/                 <- topic guides for agents; species/ holds per-species notes
├── README.md               <- human setup guide
├── gradle.properties       <- ALL version numbers and mod identity
├── settings.gradle         <- which modules exist
├── build.gradle            <- Gradle plugin versions and the release upload
├── buildSrc/               <- shared build logic ("convention plugins")
│   └── src/main/groovy/
│       ├── multiloader-common.gradle   <- applied to every module
│       └── multiloader-loader.gradle   <- applied to loader modules only
│
├── common/                 <- 90%+ of the mod lives here. No loader imports.
│   ├── src/client/java/    <- shared client code: every loader compiles it in; main cannot see it (below)
│   └── src/main/
│       ├── java/com/digicube/
│       │   ├── Constants.java          <- MOD_ID, LOG, id() helper
│       │   ├── DigiCube.java           <- shared entry point
│       │   ├── digimon/                <- the domain model (species, stages, evolution, progression)
│       │   ├── entity/                 <- DigimonEntity, projectiles, AI goals
│       │   ├── party/                  <- Digivice collection, party slots, sync payloads
│       │   ├── analyzer/               <- what each tamer has witnessed: the record, the witness, its payload
│       │   ├── spawn/                  <- wild spawner, spawn tables, wild settings
│       │   ├── starter/                <- first-partner prompt: starter set, saved data, flow, payloads
│       │   ├── dev/                    <- developer panel: server actions, battle testing, payloads, gate
│       │   ├── command/                <- /digicube commands
│       │   ├── registry/               <- DCItems, DCBlocks, DCEntityTypes, ...
│       │   ├── platform/               <- ServiceLoader bridge to loader features
│       │   └── mixin/                  <- cross-loader mixins (last resort)
│       └── resources/
│           ├── digicube.mixins.json
│           ├── pack.mcmeta
│           ├── digicube.png            <- mod icon
│           ├── assets/digicube/        <- client-side: textures, models, lang, sounds
│           └── data/digicube/          <- server-side: recipes, loot, tags, species
│
├── fabric/                 <- thin Fabric adapter. Keep it small.
│   └── src/main/
│       ├── java/com/digicube/fabric/
│       │   ├── DigiCubeFabric.java              <- main entry point
│       │   ├── client/DigiCubeFabricClient.java <- client-only entry point
│       │   ├── client/                          <- client code that calls the Fabric API; the rest of
│       │   │                                       each package is in common/src/client
│       │   ├── dev/FabricDevNetworking.java     <- developer panel transport
│       │   ├── platform/FabricPlatformHelper.java
│       │   └── mixin/                           <- Fabric-only mixins
│       └── resources/
│           ├── fabric.mod.json
│           ├── digicube.fabric.mixins.json
│           └── META-INF/services/...            <- wires up the platform helpers
│
└── neoforge/               <- thin NeoForge adapter, laid out like fabric/ (porting.md)
    └── src/main/
        ├── java/com/digicube/neoforge/
        │   ├── DigiCubeNeoForge.java, client/DigiCubeNeoForgeClient.java <- entry points
        │   ├── bind/, client/bind/              <- one class per Fabric API family in use
        │   └── platform/, mixin/                <- as in fabric/
        └── resources/                           <- as in fabric/, with META-INF/neoforge.mods.toml
```

**How the modules combine:** a loader module does not depend on a compiled `common` jar.
`multiloader-loader.gradle` feeds `common`'s *source files* (`commonJava` from `src/main`,
`commonClientJava` from `src/client`) into each loader module's compile task, so the jar in its
`build/libs/` (`digicube-<loader>-26.2-<version>.jar`) stands alone.

## The module boundary — the most important rule

`common/` compiles against **plain, un-modded Minecraft**. It physically cannot see
loader classes; if you import one, compilation fails.

When common code needs something only a loader can do — registering an event, checking
whether a mod is installed, opening a config screen:

1. Add a method to `IPlatformHelper` (`common/src/main/java/com/digicube/platform/services/`).
2. Implement it in both loaders' helpers, `FabricPlatformHelper` and `NeoForgePlatformHelper`.
3. Call it from common as `Services.PLATFORM.yourMethod()`.

The wiring is plain Java `ServiceLoader`: in each loader module,
`src/main/resources/META-INF/services/com.digicube.platform.services.IPlatformHelper`
holds the implementation's full class name. **A new service interface needs a matching file
in both**, or the mod crashes on startup with "No implementation found for service".

Create a service only for a capability that genuinely differs per loader.

For development scenarios, `IPlatformHelper.ridingStandInPlayer` and `mortalStandInPlayer` retain the loader's
specialized passenger and damage behavior for battle and death checks. `beforeItemUse` invokes the loader's actual
item-use callbacks for the recall refusal check. `CombatScenario.tickItemScenarios` runs Digivice and recall checks
at their earlier end-of-level-tick slot, before natural spawning; `CombatScenario.tick` dispatches the other scenarios
after spawning. Both `_reload` variants use the item dispatcher, preserving custody's original callback order.

### What goes where

| Put it in `common/` | Put it in the loader modules |
|---|---|
| Digimon domain model, stats, evolution logic | Entry points (`ModInitializer`, `@Mod`) |
| Item / block / entity classes and registration | Loader event subscriptions |
| Recipes, loot tables, tags, lang, models, textures | Renderer and model-layer registration |
| Anything using only `net.minecraft.*` | Networking channel setup |
| Renderers, models, screens with no loader API (`src/client`) | Client code that needs a loader API |

`PartyNetworking` in common owns the Digivice use guards, party actions and snapshot/health synchronization.
`FabricPartyNetworking` keeps the event subscriptions in order and schedules action handling with
`server().execute`; on NeoForge the `bind/` classes do. The end-of-server-tick handler updates `PartyManager`, then
`AnalyzerWitness`, before building snapshots or consuming health changes. Capability checks and sends use
`Services.PLATFORM`; snapshot deduplication and the twenty-tick refresh stay in common. The `tamer_checks`,
`analyzer_checks`, `order_checks`, `recall_checks` and `evolution_checks` scenarios cover these paths.

What a leaving player sets off runs on the server thread, before the player is saved: the Fabric classes bind
`PartyNetworking.disconnect`, `StarterFlow.disconnect` and `Digivices.disconnect` to `ServerPlayerEvents.LEAVE`, the head
of `PlayerList.remove`. Bind nothing to `ServerPlayConnectionEvents.DISCONNECT`: a lost line fires it on the network
thread, where a partner discarded breaks the walk over the tracked entities (`ChunkMap.tick`) and crashes the server.
`server.execute` is no way out: a stopped server runs the task on the calling thread, and two at once break the count of
running tasks its last save waits on, so it never ends. A stopping server removes nobody whose line is still open, so
`MixinPlayerList` takes the partners in as it says goodbye, after the players are saved and before the worlds are, and
saves a rider again. A rider is always saved off the mount, on the ground below or at the water's surface
(`PartyManager.disconnect`): the mount is not there when the player is back. `leave_checks` pins this.

### Shared client code

`common/src/client/java` is a source set of its own for client code that needs no loader API: renderers, models,
screens, the GUI language. It compiles against `common`'s main and plain Minecraft (`:common:clientClasses`, part
of `check`), so a loader import or a reference to a `fabric/` class fails the build there, and `common`'s main
cannot see it. Every loader compiles it into its own jar beside the main sources. Its classes keep the
`com.digicube.fabric.client.*` packages they share with `fabric/`'s client code, so one package can sit in both
trees: the shared half never names the `fabric/` half, the other way round is fine. A client class belongs here
once it and every class it references (javadoc links included) need no loader API; move it with `git mv` and keep
its package.

A seam makes a class shareable when only part of what it reaches is Fabric's. An accessor or invoker it calls is a
mixin in `common`'s `com.digicube.mixin`, listed under `"client"` in `digicube.mixins.json` (`MixinEvolutionRenderType`,
`MixinEvolutionPipelines`). State or drawing it takes from a `fabric/` class moves into a shared class that the
`fabric/` one writes or calls: `RiderAim` (the hands rule and the aimed spike wave, set by `RiderControls`),
`BurningFlames.Burning` (the key stays in `BurnedVisuals`), `ShockCrackle` (`ShockedBodies` keeps who is shocked).
State a screen reads sits in a shared abstract session: `PartySession` (`PartyClient`), `DevSession` (`DevClient`),
`StarterSession` (`StarterClient`). `PartyClient` and `RiderControls` are shared client code registered by
`FabricPartyClient`; `DevClient` and `StarterClient` are shared too, with callbacks in `FabricPanelClients`.
`ModePicker` is the mode section's widgets and pick (`ModeSection` keeps the screen hooks), and
`RecallVisuals` hands `DroppedDigiviceRenderer.recalledBy` its recall check. A loader question goes through
`Services.PLATFORM`, as `ShaderPacks` asks `isModLoaded("iris")` and `RiderControls` the `configDirectory()` its
settings file sits in; a client-only one through `ClientServices.PLATFORM` (`IClientPlatformHelper` in
`common/src/client`, implemented by each loader's client helper and listed in its own `META-INF/services/` file). It
carries a key mapping's `boundKey` (the wheel key `CommandWheelScreen` holds), payloads to the server (`sendToServer`,
after `canSendToServer` wherever the server may not take one), a screen's `widgets` and `font` (`ModeSection`), and
per-frame data on render states: `renderDataKey()` makes a `RenderDataKey` whose `get` and `set` read and write it on
a state (`carriesRenderData` tells whether one holds any), as the extraction mixins fill `RiderVisuals`' keys and the
draw mixins read them. A handler for a loader event is a plain public method the loader's client entry point
registers where the class used to, so each event runs its handlers in the same order: `tick(Minecraft)` at the end
of a client tick (`HoofBeats`, `SwimWake`), `clear(Minecraft)` on disconnecting too (`FlightFeel`, `EvolutionAudio`),
`WetSurfaces.submit` with the level's submits.

### Data on vanilla entities

State DigiCube keeps on an entity class it does not own (a mixin on `LivingEntity`, say) lives in the loader's data
attachments behind a platform seam, never in `SynchedEntityData` defined from a mixin: NeoForge refuses synced data
added to a foreign class. The combat marks are the example (`CombatMarkStore`, `IPlatformHelper.combatMarks()`,
[combat.md](combat.md#combat-marks)). The server keeps its own copy and reads it at once; `MixinServerEntity` puts it
in the attachment only from vanilla's ordinary tracker send, `ServerEntity.sendChanges` right after
`updateDataBeforeSync`, each tick, so a client gets the marks in the same flush as that tick's on-fire flag and health,
which its renderers read with them. An attachment synced as soon as it is set would arrive a tick early, and a Burn
would end a frame before its fire. Pairing (`sendPairingData`) never writes it: the new client is already among the
trackers then, so a write would reach it before its spawn packet (an unknown target) and reach the others ahead of the
entity data. A client that starts tracking the body gets the values last sent, from the loader's start-tracking sync
after the spawn packet, as vanilla's pairing sends it the entity data last sent; the client marks check's pairing case
pins this ([checks.md](checks.md#client-marks)). Fabric's `FabricCombatMarkStore` syncs a changed attachment to the
body itself and to every client tracking it, and, with no persistence codec, never saves it. Fabric also copies a
body's attachments to the body a dimension change makes (and a player's to the body it gets leaving the End, not after
a death): clients there see the old marks until the tracker's next send, a tick at most; the server reads its own
copy, which starts empty. NeoForge's store does the same ([porting.md](porting.md#adding-neoforge)).

A changed packed value also stays pending (`CombatMarkTracking`) until the tracker packs dirty data, including a
value changed back before sending. `MixinServerEntity` includes it only in `sendChanges`' dirty-data movement gate:
marked bodies retain intermediate movement and head updates without forcing velocity updates through `needsSync`.
`sendPairingData` leaves it pending; `sendDirtyEntityData` consumes it after `packDirty`. The real packet cadence,
unmarked control and transient pairing case are pinned by `mark_tracker_checks` ([checks.md](checks.md#client-marks)).

## Assets vs data

| `assets/digicube/` — client | `data/digicube/` — server |
|---|---|
| `textures/`, `models/`, `items/` | `recipe/`, `loot_table/`, `advancement/` |
| `lang/en_us.json` | `tags/` |
| `sounds/`, `sounds.json` | `species/` (DigiCube's own species files) |

A dedicated server never reads `assets/`, a resource pack never `data/`: a file in the wrong tree is silently
ignored.

## Client / server side safety

A dedicated server jar has no `net.minecraft.client.*`: touching it there is an instant `NoClassDefFoundError`.

Rules:

- **Never** reference `net.minecraft.client.*` from `common/src/main`, except inside a mixin
  that is listed under `"client"` in the mixin config, and in `com.digicube.client`, whose
  classes only client code reaches (the client dump, `ClientDumpScenario`). A client mixin
  that calls shared client code sits in `common/src/client`, in the same mixin package and
  config: `MixinMinecraft` runs the dump and the scenes runner (`ClientScenes`) from there.
- The shared client code in `common/src/client` ships in the jar a dedicated server loads,
  so only client code may reach it: a client entry point, a mixin listed under `"client"`, or
  another client class.
- Client-only registration — renderers, screens, key binds, model layers — goes in the loaders' client entry
  points, `DigiCubeFabricClient` and `DigiCubeNeoForgeClient` (its `client/bind/` classes). Which model layers, entity
  renderers and particle providers exist is shared code: the ordered lists of `ClientRegistrations` and each
  particle class's `providers()`, which `FabricClientRegistrations` hands to Fabric's registries in order
  and `ClientRenderingBinding` and `ClientParticleBinding` to NeoForge's.
- Game logic — damage, evolution, inventory changes, world edits — runs on the **server**
  side and is synced to clients. Never decide gameplay outcomes on the client.
- Check `level.isClientSide()` before spawning particles or sounds locally, and before
  running server-authoritative logic.
- Test every feature with **`:fabric:runServer`** and `:neoforge:runServer`, not just the client:
  anything a Digimon does in a fight, with the headless scenarios in [testing.md](testing.md).
