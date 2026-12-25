# Conventions: naming, registration and style

Read this before adding an identifier, a registry entry, an item, a translation key or a new file, and when
looking something up in Fabric, NeoForge or Minecraft sources.

## Naming

| Kind | Convention | Example |
|---|---|---|
| Mod id | lowercase, no separators | `digicube` |
| Registry holder class | `DC` + plural noun | `DCItems`, `DCBlocks`, `DCEntityTypes`, `DCSounds` |
| Registry field | `SCREAMING_SNAKE_CASE`, matches its id | `DIGIVICE` for `digicube:digivice` |
| `Identifier` path | `snake_case`, English | `training_dummy` |
| Java package | `com.digicube.<feature>` | `com.digicube.digimon` |
| Fabric package | `com.digicube.fabric.<feature>` | `com.digicube.fabric.client` |
| NeoForge package | `com.digicube.neoforge.<feature>` | `com.digicube.neoforge.bind` |
| Mixin class | `Mixin` + target class name | `MixinMinecraft` |
| Mixin injected member | prefixed `digicube$` | `digicube$onClientInit` |
| Translation key | `<type>.digicube.<path>` | `item.digicube.digivice` |
| Species translation key | `digimon.digicube.<name>` | `digimon.digicube.agumon` |

**Always build identifiers with `Constants.id("thing")`.** Never write
`Identifier.fromNamespaceAndPath("digicube", ...)` inline, and never a bare string
literal `"digicube:thing"`.

Digimon names use their **Japanese romanisation** as the id (`agumon`, `greymon`,
`wargreymon`). English dub names, where they differ, belong in `en_us.json` only.

## Registration

Registration happens in the `DC*` classes under
`common/src/main/java/com/digicube/registry/`. Fields are `static final` and register
themselves in the static initialiser; each class exposes an `init()` that the loader
entry point calls to force class loading.

Since Minecraft 1.21.2 an `Item` must know its own id **before** construction, hence the
factory / `setId` pattern:

```java
private static ResourceKey<Item> key(String path) {
    return ResourceKey.create(Registries.ITEM, Constants.id(path));
}

private static Item register(ResourceKey<Item> key, Function<Item.Properties, Item> factory, Item.Properties properties) {
    Item item = factory.apply(properties.setId(key));
    return Registry.register(BuiltInRegistries.ITEM, key, item);
}
```

Copy this shape for blocks (`Registries.BLOCK` / `BuiltInRegistries.BLOCK`), entity types,
sounds and so on. Do **not** reach for Fabric's registry helpers — they would drag a loader
import into `common/`.

A custom payload's `TYPE` and `STREAM_CODEC` go in `DCPayloads.CLIENTBOUND` or `SERVERBOUND`.
Each loader registers every type listed there (`FabricPayloadTypes` on Fabric, `NetworkingBinding` on
NeoForge) before it binds a handler, and the registry dump lists them. A handler's body lives in common beside
its payload (`DigiviceCursorPayload.handle`, `AerialInputPayload.handle`); the loader only binds it to the channel and
runs it on the server thread. Common code that sends asks `Services.PLATFORM.canSend` before it builds a
payload and sends with `sendToPlayer`.

A HUD element goes in through the loader's HUD helper (`FabricHud.after` or `replace` on
Fabric, `ClientRenderingBinding`'s on NeoForge) against a `HudPlacements.Anchor`, which each helper maps to its
loader's own layer id; the helper records the placement for the client dump. Never call the loader's HUD registry.

### Checklist: adding an item

Miss a step and it shows up in game as a black-and-purple cube named `item.digicube.foo`.

- [ ] `ResourceKey` + `Item` field in `DCItems`
- [ ] `common/src/main/resources/assets/digicube/items/foo.json` — client item definition
- [ ] `common/src/main/resources/assets/digicube/models/item/foo.json` — the model
- [ ] `common/src/main/resources/assets/digicube/textures/item/foo.png` — 16x16 PNG
- [ ] `item.digicube.foo` in `assets/digicube/lang/en_us.json`
- [ ] Add player-facing items to the DigiCube Creative tab's ordered `mainStacks` and a
      vanilla category's `placements` in `common/.../registry/DCCreativeTabEntries.java`

Verify in game with `/give @s digicube:foo`.

The dedicated **DigiCube** tab is the home for all player-facing mod items, with the
Digivice as its icon and first item. The Digivice also appears in **Tools & Utilities**,
after the compass, and in Creative search. Retain appropriate vanilla-category
entries as the collection grows. What each tab holds, in which order and after which
vanilla item, lives in `common/.../registry/DCCreativeTabEntries.java`, which names a
vanilla tab by its id: `CreativeModeTabs` keeps its keys private outside a loader. A
loader only registers the tab and runs the placements, on Fabric in
`fabric/.../registry/DCCreativeTabs.java` and on NeoForge in `CreativeTabBinding`;
initialize it after `DCItems` on both sides. Loader tab APIs never go in `common/`.

## Formatting

JSON files use **2-space** indentation; Java uses **4 spaces**. In `AGENTS.md` and these guides, Markdown links are
relative to the file they sit in; paths in backticks are relative to the repository root.

## Where to look things up

- Fabric docs, with the selector set to **26.2**: <https://docs.fabricmc.net/develop/>
- Fabric API source: <https://github.com/FabricMC/fabric>
- NeoForge docs: <https://docs.neoforged.net/>
- The MultiLoader template this layout follows: <https://github.com/jaredlll08/MultiLoader-Template>
- Cobblemon, the reference for a large data-driven creature mod: <https://gitlab.com/cable-mc/cobblemon>
- Blockbench, for models and animations: <https://www.blockbench.net/>
