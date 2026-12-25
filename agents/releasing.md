# Releasing: version numbers, tags and the release jar

Read this before cutting a release: which number it takes, what each kind of release may hold, the tag that marks
it with its changelog, what is checked on each loader, and how the Fabric and NeoForge jars reach CurseForge. Also
before opening, closing or starting an issue: its milestone is its release line and its label its status.

## Version numbers

The mod's version is `version` in `gradle.properties`, as `MAJOR.MINOR.PATCH` (Fabric Loader reads it as SemVer).
It never repeats the Minecraft version: the jar name already carries it.

| Release | Number | What it holds |
|---|---|---|
| Alpha | `0.1.0` | The first public build: experimental, under heavy development, not stable. Its mechanics may still change a lot. |
| Update | next `0.N.x` | New Digimon, remakes, mechanics and fixes. No fixed date: the line ships as it goes, so each feature finished on `main` can go out as the next number. |
| Hotfix | next `0.N.x` | Urgent fixes for bugs players reported. None is cut while nothing urgent is pending. |
| Major update | `0.N+1.0` | Complex systems: new maps, bosses with their own structures, progression through quests, NPCs and lore. It ships whole, when its goal is done. |
| Stable | `1.0.0` | The first release considered fully stable. |

- The last number counts every release in a major line, update or hotfix alike: `0.1.0` (alpha), then `0.1.1`,
  `0.1.2` and on. A major update resets it: `0.1.5` is followed by `0.2.0`.
- A number is never reused. A broken release is replaced by a new one, not rebuilt under the same number.
- No `-beta` or `-alpha` suffix: a `0.` number already says the mod is not stable, and the file's name on
  CurseForge says Alpha ([below](#publishing-to-curseforge)).

## Cutting a release

1. Commit everything the release ships; the working tree is clean.
2. Set `version` in `gradle.properties` in its own commit: `chore: set version to <version>`.
3. Every check of [the release](#what-a-release-checks) passes on that commit, on both loaders.
4. Write the tag message in a scratch file outside the repository: `v` plus the version, a blank line, then the
   [changelog](#the-changelog). Tag with it as an annotated tag named `v` plus the version, then push the branch
   with its tags:

   ```
   v<version>

   **New**
   - Partners can now ...

   **Fixed**
   - Riding Garurumon into water no longer ...
   ```

   ```bash
   git tag -a v<version> -F <message file>
   git push origin main --follow-tags
   ```

5. The pushed tag publishes both jars to CurseForge by itself ([below](#publishing-to-curseforge)). Follow its
   **Release** run in the repository's Actions tab until it is green.

A tag is never moved once pushed. Before that, a release that changes again gets its tag recreated on the new
commit (`git tag -d v<version>`, then tag again).

## What a release checks

Every release ships the Fabric and the NeoForge jar from one commit, under one version and one changelog. Neither
goes out while a check of either fails. On the commit to tag:

| Check | Fabric | NeoForge |
|---|---|---|
| `./gradlew build` | one run builds both jars and runs both loaders' regression tests | the same run |
| Server dump (`DIGICUBE_SCENARIO=dump`) | `:fabric:runServer`, compared with the last release's | `:neoforge:runServer`, compared with Fabric's of this commit |
| Client dump (`DIGICUBE_CLIENT_SCENARIO=dump`) | `:fabric:runClient`, compared with the last release's | `:neoforge:runClient`, compared with Fabric's of this commit |
| The scenarios that cover what changed since the last release ([checks.md](checks.md#index-of-checks)) | `:fabric:runServer` | `:neoforge:runServer`, the same names |
| Client `scenes` and `marks`, when rendering, a screen or the HUD changed | `:fabric:runClient` | `:neoforge:runClient`, and `render_data`, which only NeoForge has |

The last release's dumps come from the same runs at its tag, in a worktree of its own; `v0.1.2` is the first tag that
has the dump scenarios.

Fabric is the reference. A difference between its dump and the last release's is a change the release meant to make;
a difference between the two loaders, in a dump, a verdict or an image, is a fault of the NeoForge module unless
[build-and-run.md](build-and-run.md) names it.

A scenario runs on NeoForge as on Fabric, with the module's name changed:

```powershell
$env:DIGICUBE_SCENARIO='dump'; .\gradlew.bat :neoforge:runServer --console=plain
```

```powershell
$env:DIGICUBE_CLIENT_SCENARIO='dump'; .\gradlew.bat :neoforge:runClient --console=plain
```

Set only one of the two variables at a time. The verdict lines are the same, and each module writes to its own run
folder ([build-and-run.md](build-and-run.md#run-folders)). Compare the two loaders' `digicube_dump.json`, and their
`digicube_client_dump.json`, as text.

## The changelog

The body of the tag message, below its first line, is the changelog players read on CurseForge, in Markdown:

- For players, in English: what changes in the game, in short plain sentences. No internal tasks, tests or docs.
- Under the headings **New**, **Improved** and **Fixed**, in that order. A heading with nothing under it is left
  out. Headings are bold, never `#`: git drops lines starting with `#` from a tag message as comments.
- No semicolons: a comma, "and", or a new sentence instead.

## Publishing to CurseForge

Pushing a `v*` tag runs `.github/workflows/release.yml`, which:

1. Checks that the tag is `v` plus `version` from `gradle.properties` and is annotated, with a changelog.
2. Checks that the repository secret `CURSEFORGE_TOKEN` works and that CurseForge knows every version tag the
   uploads name, both loaders included.
3. Runs `./gradlew build`, which builds and tests both loaders.
4. Runs `./gradlew publishMods`, which uploads two files to the CurseForge project `curseforge_project_id` in
   `gradle.properties`, the Fabric one first:

   | Jar | Name on CurseForge | Loader | Requires |
   |---|---|---|---|
   | `fabric/build/libs/digicube-fabric-<minecraft_version>-<version>.jar` | `DigiCube <version> Alpha (Fabric)` | Fabric | Fabric API |
   | `neoforge/build/libs/digicube-neoforge-<minecraft_version>-<version>.jar` | `DigiCube <version> Alpha (NeoForge)` | NeoForge | nothing |

   Both are Release files for Minecraft `minecraft_version`, client and server, with the tag's changelog. Every file
   goes out as a Release, never an Alpha, since CurseForge hides alpha files from players by default.

The uploads' settings are the `publishMods` block in the root `build.gradle` (the Mod Publish Plugin): what both files
share, then one `curseforge` entry per loader. Each upload waits for both jars, and the NeoForge one for the Fabric
one. The tasks are the root project's: there is no `:fabric:publishMods`, and `publishCurseforgeFabric` alone still needs
the NeoForge jar to build. CurseForge reviews each file before players can download it.

- **Dry run.** Run the Release workflow by hand (Actions, Release, Run workflow) on `main`: the same checks and
  build with a placeholder changelog, and nothing uploaded, since only a tag push hands the token to the upload
  step. Locally, `./gradlew publishMods` is a dry run, with a token or without one: set `RELEASE_CHANGELOG` to the
  changelog, and it prints what it would send for each loader and copies both jars under `build/publishMods`.
- **Only a pushed tag uploads.** The build script asks for both a `CURSEFORGE_TOKEN` and `GITHUB_REF_TYPE` at `tag`, which
  GitHub sets in the tag's run; anything else is a dry run. Never set both by hand: `publishMods` would upload at once,
  without the workflow's checks, and `publishCurseforgeFabric` or `publishCurseforgeNeoForge` one loader alone.
- **A failed run.** A run that fails before its upload sent nothing: fix the cause and use Re-run jobs on the run's
  page. A tag that fails its own checks (no changelog, the wrong version) stays as it is, and the release takes the
  next number. Re-running a run that uploaded a file uploads it a second time: when the Fabric upload went through
  and the NeoForge one failed, do not re-run; upload the NeoForge jar by hand on CurseForge's site, with the settings in
  the table above, from `./gradlew build` on the tag's commit.
- `v0.1.0` and `v0.1.1` were uploaded by hand: their commits have no release workflow, so their tags never run one.
  Neither would a hotfix branched from them: its jar is uploaded by hand. The workflow at `v0.1.2` uploads the Fabric
  jar alone, and so would a hotfix branched from it.
- Modrinth is not wired yet. The plugin publishes there too, from a `modrinth` entry per loader beside the
  `curseforge` ones, with its own project id and token secret.
- The `-sources` and `-javadoc` jars (built only with `-Pextra_jars=true`) are not for players, and older jars in
  either module's `build/libs` are leftovers of earlier versions.

A release is cut from `main`, which holds only what can ship. A hotfix while `main` holds work not ready to ship is
cut from a branch off the release's tag, in a worktree of its own
([branches.md](branches.md#a-hotfix-while-main-holds-unreleased-work)).

## What players see

- `mod_name`, `description` and `mod_author` in `gradle.properties` fill the mod's entry in the in-game mod list.
  `fabric/src/main/resources/fabric.mod.json` has no `contact` block: a link there must name no person (golden
  rule 1), so a repository URL under a personal account cannot go in.
  `neoforge/src/main/resources/META-INF/neoforge.mods.toml` has no URL key for the same reason; its other fields come
  from the same properties.
- The icon is `common/src/main/resources/digicube.png`: square, a power of two on each side.
- Players need Fabric Loader at `fabric_loader_version` or newer and Fabric API: the `depends` block of
  `fabric.mod.json`, filled from `gradle.properties` at build time. On NeoForge they need `neoforge_version` or newer
  and nothing else (`neoforge.mods.toml`).

## Issues and the Roadmap

Each issue's milestone is the release line it ships in: `0.1.x` (the updates and hotfixes of the 0.1 line), `0.2.0`
(the next major update) or `Ports` (a loader or Minecraft port, outside the version lines). Every issue gets one;
an issue without a milestone is not planned yet.

| Status | The issue is |
|---|---|
| Todo | open, without the `in progress` label |
| In Progress | open, with the `in progress` label |
| Done | closed |

The issue list is the source of truth. `.github/workflows/roadmap-sync.yml` copies each issue's status into the
Status field of the Roadmap project on every opened, reopened, closed, labeled and unlabeled event, and adds new
issues to it. Change the label or close the issue: a Status set by hand on the board is overwritten on the issue's
next event. The workflow reads the `ROADMAP_TOKEN` secret, a classic token with the `project` scope (the built-in
token cannot reach a user's project); running it by hand (`workflow_dispatch`) resyncs every issue.
