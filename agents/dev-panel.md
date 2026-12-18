# Developer panel and battle testing

Read this before adding a panel section, a server action or a battle-testing feature.

The developer panel is tooling, not a player feature, and not a command front-end: its one job is calibrating
mechanics in play. It has no key. In a development environment the command wheel shows a gear in the bottom
right corner (`DevGear`); resting the cursor on it opens `DevPanelScreen`, centred and translucent, and Esc
closes it. `DevClient` lives in `common/src/client`; `FabricPanelClients` keeps its development-only registration,
client-thread payload delivery, disconnect reset, end-of-tick expiry and after-hotbar readout.

The panel draws what `DevTabs` declares: tabs, each tab a scrolling column of section cards with an index on
the left, each card ending in its own action bar, and a search in the title bar over every tab, section and
config (`DevSearch`). `DevCatalog` is the single place that declares content. A plain tuning section is one
chain (`tab(..).section(..).number(..) .toggle(..).choice(..).tuning(..)`) over `DevValue`s and needs no
interface code; a special body implements `DevBody` and registers its controls on the `DevCanvas`
(`BattleTestingBody`). Sections marked `example()` are placeholders whose values live only in the panel; wire
one by giving its rows a `DevValue` that reads and writes the real number. `DevLayout` holds the arithmetic;
`:fabric:devPanelTest` pins declarations, search, cards, the tab row and number rows. Besides Battle Testing, the
PARTY tab's ANALYZER RECORD section is real: REVEAL ALL and FORGET ALL act on the player's Analyzer record
(`AnalyzerWitness`, [screens.md](screens.md#the-digivice-screen)).

Server side: `DevPanel.handle` (common) admits, in a development environment only, an operator or the
singleplayer world owner (a survival world made without cheats gives its host no permission level, and
survival is where the balance testing happens); `DevActions` is the registry of server actions, each a
`(server, player, args) -> reply` lambda. The two payloads (`DevActionPayload`: action id + argument tag,
`DevStatePayload`: state tag + reply) never change when an action is added.

## Battle testing

`DIGICUBE_CLIENT_SCENARIO=scenes` also captures all seven tabs as `wheel/dev_<tab>.png`. Each panel opens from a
latched command wheel's gear; typing the tab name and Enter uses its normal search before the first screen tick.
The capture is at age twenty, with no developer action or value changed. Returning to COMBAT must reproduce
`wheel/dev_combat` exactly before the temporary wheel fixture is restored.

Battle Testing (`BattleTest`) stages two sides of wild Digimon in front of the player (`BattleRoster`: up to
four kinds a side, each a species, level and count, at most 40 bodies, in ranks), keeps every fighter on the
nearest enemy and lets them fight until a side is down with their real stats; the readout travels in the state
tag every five ticks and `BattleReadout` draws it as a HUD bar. A staged fighter carries its side
(`DigimonEntity.battleSide`, synced): team-mates spare each other, and one that can carry a rider takes any
player on a right click (`mobInteract`) and hands them the reins; this is the only place a right click mounts,
never outside a developer fight. Check with `DIGICUBE_SCENARIO=battle_checks`
(`[battle-checks] RESULT n of n checks passed`).

## Looking at a body before it is in the game

`SpeciesPreviews` registers sheets named in its list (empty while every body is in the catalog) in a development environment alone, outside `species.json`: nothing
spawns, scans or evolves into them, and scenarios and scene captures never see them. `/muchomon <clip>` (`ClipViewer`)
stands that body in front of the player and repeats one clip on it as animation alone; a gait is walked over the ground at
its own pace, `show` goes through every clip, `stop` lets it stand, `clear` removes it. The client plays the clip over the
gait (`ClipView`, `DigimonRenderState.viewedClip`) with its `attack_effects` clip, when it has one. Adding the species to the catalog takes it off the list; the viewer goes on working on the catalog's body.
