# Build and run

Read this when a task needs more than `./gradlew build`: the client or the dedicated server on either loader, the
first build, refreshing dependencies, what NeoForge does differently, its checks, client tests and render data, dev-run
folders and crash logs.

Run from the repository root. On Windows use `gradlew.bat`; the examples below use the
POSIX form.

On macOS and Linux, run Gradle as the current user, without `sudo`. If `./gradlew`
cannot be executed, restore its executable permission with `chmod +x gradlew`.
The project compiles with Java 25. Gradle downloads that toolchain automatically
through the resolver in `settings.gradle` if it is not installed.

```bash
./gradlew build
```

```bash
./gradlew :fabric:runClient
```

```bash
./gradlew :fabric:runServer
```

```bash
./gradlew :neoforge:runClient
```

```bash
./gradlew :neoforge:runServer
```

```bash
./gradlew clean
```

```bash
./gradlew --refresh-dependencies
```

`build` compiles both loader modules, runs their regression tests and assembles their jars; it is the gate
before calling anything done. `runClient` and `runServer` launch Minecraft with the mod already loaded, on the
loader of the module named. Name the module: a bare `runClient` starts one game per loader.
`--refresh-dependencies` is needed after changing versions in `gradle.properties`.

`--args="..."` passes arguments to the game on Fabric only. On NeoForge it replaces the launch arguments, main class
included, and the game does not start: add them to the run's `programArguments` in `neoforge/build.gradle`, and take
them out again, since `:neoforge:clientScenarioLaunchTest`, part of `build`, allows the client `--username Dev` alone
and the server none.

The first `build` downloads and decompiles Minecraft and takes **10–30 minutes**.
A new `neoforge_version` makes the next one prepare Minecraft again for that module.
Later builds take seconds. Each loader's jar lands in its own `build/libs/`
(`fabric/build/libs/`, `neoforge/build/libs/`); ignore the `-sources` and `-javadoc` ones.

## Checks on NeoForge

The runners are shared code: both loaders take the same variables and names ([checks.md](checks.md#index-of-checks))
and log the same verdict lines. `DIGICUBE_SCENARIO` goes with `:neoforge:runServer`, which writes to
`neoforge/runs/server/` (`logs/latest.log`, `digicube_dump.json`; accept its own `eula.txt` once).
`DIGICUBE_CLIENT_SCENARIO` goes with `:neoforge:runClient`, which plays in `neoforge/runs/client-scenarios/`
([Run folders](#run-folders)). Set one of the two variables at a time:

```powershell
$env:DIGICUBE_SCENARIO='dump'; .\gradlew.bat :neoforge:runServer --console=plain
```

Fabric's result on the same commit is the reference NeoForge's is compared with. The differences to expect are
[below](#where-neoforge-differs-from-fabric); what its stand-in players do differently is in
[porting.md](porting.md#adding-neoforge). `DIGICUBE_HOOK_DIAGNOSTICS` cannot pass on NeoForge: its `hud/hidden` case
calls the item-name method that NeoForge's `Hud` does not draw through. The other opt-in observations of `scenes` have
no known result there.

## Where NeoForge differs from Fabric

Both loaders play the same game. A difference that is not listed here is a fault of the `neoforge/` module.

- **Who may join.** Each server takes only its own loader's clients, and refuses the others before the world, DigiCube
  or not. A NeoForge server asks for a NeoForge client with DigiCube (`ClientModCheck`), since NeoForge synchronises its
  registries only with its own clients. A Fabric server refuses a client that cannot receive `fabric:registry/sync`, the
  channel of Fabric API's registry sync, which NeoForge does not have. Only the words of the refusal differ.
- **A rider's aim.** NeoForge seats the rider again as each packet of the mount's movement arrives
  (`resyncPlayerWithVehicle`), so `DigimonEntity.riderAim` starts from where the rider is. On Fabric it starts from the
  seat of a tick earlier: at Birdramon's top speed (1.96 blocks a tick), aiming 30 degrees off the flight, about a block
  to the side. There is no difference at a hover or aiming along the flight.
- **Drowning.** A Digimon hurt by drowning shows no bubbles, as no mob does on NeoForge, whose own breathing hook adds
  them on the server, where nothing draws them. On Fabric eight appear at each hit. Air, damage and timing are the same.
- **Key Binds.** The screen marks DigiCube's default keys as shared with vanilla's, as it marks vanilla's own defaults
  that share one; vanilla marks a pair only when one of the two was changed. The keys work the same.
- **A crash in a tick.** When a DigiCube handler throws, NeoForge first logs an `EVENTBUS` error, and one thrown at the
  end of a level's tick is reported without vanilla's "Exception ticking world" section. The server stops on both.
- **The server dump** also holds NeoForge's own `neoforge:gliding_flight` and `neoforge:swim_speed` on the Digimon,
  `neoforge:poison` in three vanilla damage tags, and NeoForge's two attachment registries with DigiCube's attachments.

## The client tests on NeoForge

`neoforge/build.gradle` compiles `fabric/src/nativeTest` beside the NeoForge module's own classes and registers every
Fabric task over it under the same name, main class, working directory and evidence property, the same ones hooked
into `check`. They run as plain programs on ModDevGradle's `vanillaDeobfuscated` Minecraft artifact, because
NeoForge's patched classes need a running FML. Fabric uses Loom's game jar; neither task runtime boots a loader.
A task added to `fabric/build.gradle` gets its row in that table too, with the same `check` membership.

`:fabric:clientDumpProviderTest` and `:neoforge:clientDumpProviderTest` check the client dump's particle-provider lookup
against numeric-keyed and identifier-keyed resources, preserving stored provider identity and missing entries without
creating particles.

## Render data on NeoForge

`DIGICUBE_CLIENT_SCENARIO=render_data` on `:neoforge:runClient` (`RenderDataScenario`, in the `neoforge/` module) stages
the scenes world with a cow Burned, Inked and shocked, an unmarked cow, the tamer falling until their Biyomon takes
their hand (the grip comes from the server) and letting go again, and the tamer on a Greymon seen from behind.
Each time one is drawn (`RenderLivingEvent.Post`) its state must carry, key by key, what its own body shows then, and
still carry it at the frame's end: a lost key, one from another body or one from an earlier frame fails. `reused_state`
gives one state to a second body; `level` follows a level state's data to the submits and to the next extraction, its
emblem rows against the marked bodies drawn, and fails if any other body was drawn. Each case logs
`[client-render-data] PASS|FAIL <case>`; the run quits with `[client-scenario] PASS|FAIL render_data cases=8 failed=<n>`.
The run's folder keeps six frames to look at in `render_data/`: the cow marked, shocked and after, the glider, the rider
from behind and from the side.

## Run folders

Dev-run game files (worlds, logs, configs) live in `fabric/runs/client/` and
`fabric/runs/server/` and are git-ignored. Crash logs are at `runs/*/logs/latest.log` —
**read the actual stack trace before theorising about a cause.**

NeoForge normally uses `neoforge/runs/client/` and `neoforge/runs/server/`, so the two loaders never share a
world, a config or an accepted `eula.txt`. When
`DIGICUBE_CLIENT_SCENARIO` is nonblank, `:neoforge:runClient` instead uses
`neoforge/runs/client-scenarios/`. Before Java starts, a run prerequisite generates
`config/fml.toml` there with `earlyWindowControl = false`; the configuration is checked
again immediately before launch. This suppresses FML's early display without changing
the ordinary client's configuration. Missing or unexpected configuration stops the run.
The scenario's `digicube_client_dump.json`, `digicube_scenes/` and logs live in that
separate directory. These generated files are not packaged in the mod.

`:neoforge:clientScenarioLaunchTest`, included in `build`, checks the actual run models
and prerequisite graph without starting Minecraft. Run it with the scenario variable
absent, empty, whitespace, `dump` and `scenes` to cover both paths.
`:neoforge:verifyClientScenarioConfig` generates and verifies the unattended configuration
without starting Minecraft; it does nothing when the scenario variable is blank.

The scene capture (`DIGICUBE_CLIENT_SCENARIO=scenes`) on NeoForge also loads `digicube_scene_atlas`, a development
mod with no code (`neoforge/src/sceneAtlas`). NeoForge adds three sprites to the block atlas (`block/milk_still`,
`block/milk_flowing`, `neoforge:white`), and they move nearly every other sprite: the same texels from another place
round differently on the GPU, 1 of 255 on scattered grass pixels. The mod's `pack.mcmeta` filter hides the three, so
the images are compared with Fabric's pixel by pixel, with no tolerance. Its patterns are anchored because a filter
matches any part of a path. It logs two warnings that `neoforge:textures/white.png` is missing. No other run loads
it and the jar holds none of it: an ordinary game keeps the sprites, which NeoForge's milk and other mods use.
`:neoforge:sceneAtlasTest`, included in `build`, checks the mods each run loads and the jar; run it with `scenes`
and without. A NeoForge update that adds a block sprite shows up as differing grass pixels: hide it there too.
