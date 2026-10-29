package com.digicube.client.scenes;

import com.digicube.Constants;
import com.digicube.analyzer.AnalyzerDiscoveryPayload;
import com.digicube.analyzer.AnalyzerRecord;
import com.digicube.analyzer.AnalyzerSavedData;
import com.digicube.digimon.CombatMark;
import com.digicube.digimon.DigimonFamilies;
import com.digicube.digimon.DigimonSpecies;
import com.digicube.digimon.DigimonSpeciesRegistry;
import com.digicube.digimon.Progression;
import com.digicube.fabric.client.digivice.DigiviceScreen;
import com.digicube.fabric.client.party.HudPresentation;
import com.digicube.party.PartyMemberView;
import com.digicube.party.PartySavedData;
import com.digicube.party.PartySnapshotPayload;
import com.digicube.platform.Services;
import com.digicube.registry.DCItems;
import com.digicube.scan.Scan;
import com.digicube.scan.DigitamaItem;
import com.digicube.scan.ScanBar;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;

/**
 * The Analyzer reached through the tamer's held Digivice and vanilla window input. Each image opens a fresh screen,
 * counts its actual ticks from before the first one, and captures a stated age. Temporary discoveries, marks and
 * converted inventory items are restored at the end. The shared screen's presentation scope samples the existing
 * egg's countdown only during final SCAN captures; actual incubation, payloads and input keep their normal paths.
 */
final class AnalyzerScenes {
    private static final String GROUP = "analyzer", TITLE = "gui.digicube.party.title";
    private static final Identifier NEWS = Constants.id("betamon");
    private static final int INPUT_AGE = 20;

    private AnalyzerScenes() {}

    static List<Scene> scenes() {
        Fixture fixture = new Fixture();
        List<Scene> scenes = new ArrayList<>();
        scenes.add(scene("digimon_list_new", 60, fixture, false, true, false, (client, age) -> {}));
        scenes.add(scene("digimon_new_opened", 60, fixture, false, false, false, (client, age) -> {
            if (age == 0) search(client, "betamon");
        }));
        scenes.add(scene("digimon_known", 60, fixture, false, false, false, (client, age) -> {}));
        scenes.add(scene("digimon_unseen", 60, fixture, false, false, false, (client, age) -> {
            if (age == 0) {
                List<DigimonSpecies> entries = DigimonSpeciesRegistry.all().stream()
                        .sorted(Comparator.comparingInt((DigimonSpecies species) -> species.stage().ordinal())
                                .thenComparing(species -> species.id().toString())).toList();
                int from = -1, to = -1;
                for (int i = 0; i < entries.size(); i++) {
                    if (entries.get(i).id().equals(StagedTamer.PARTY.getFirst().species())) from = i;
                    if (to < 0 && !fixture.known.contains(entries.get(i).id())) to = i;
                }
                if (from < 0 || to < 0) throw new IllegalStateException("no known/unseen Analyzer pair");
                for (int i = 0; i < Math.abs(to - from); i++)
                    SceneInput.key(client, to > from ? InputConstants.KEY_DOWN : InputConstants.KEY_UP);
            }
        }));
        scenes.add(scene("digimon_view_3d", 60, fixture, false, false, false, (client, age) -> {
            if (age == INPUT_AGE) {
                click(client, 211, 181);
                // The preview is constructed by extraction, before this tick advances its clock. A slow display
                // cannot postpone its first frame and silently shorten the forty preview ticks in this image.
                draw(client);
            }
        }));
        int[][] moments = {{20, 45, 65, 95, 125, 175}, {20, 50, 120, 155}, {20, 25, 45, 60},
                {20, 50, 100}, {20, 45, 75, 140, 200}, {20, 40, 75, 120}, {20, 60, 120}};
        for (CombatMark mark : CombatMark.values()) for (int tick : moments[mark.ordinal()]) {
            scenes.add(scene("marks_" + mark.id() + "_tick_" + tick, tick, fixture, true, false, false,
                    (client, age) -> {
                        if (age != 0) return;
                        SceneInput.key(client, InputConstants.KEY_TAB);
                        // Selecting the first row again must also restart its run through real input.
                        if (mark.ordinal() == 0) {
                            SceneInput.key(client, InputConstants.KEY_DOWN);
                            SceneInput.key(client, InputConstants.KEY_UP);
                        } else for (int i = 0; i < mark.ordinal(); i++) SceneInput.key(client, InputConstants.KEY_DOWN);
                    }));
        }
        for (int bay = 0; bay < 4; bay++) {
            int chosen = bay;
            scenes.add(scene("scan_family_" + bay, 60, fixture, false, false, false, (client, age) -> {
                scan(client, age);
                if (age == INPUT_AGE) click(client, 91 + chosen * 98, 115);
            }));
        }
        scenes.add(scene("scan_convert_pour", 52, fixture, false, false, false, (client, age) -> {
            scan(client, age);
            if (age == 40) click(client, 354, 225);
        }));
        scenes.add(scene("scan_converted", 60, fixture, false, false, false, AnalyzerScenes::scan));
        scenes.add(scene("digimon_restored", 60, fixture, false, false, true, (client, age) -> {}));
        return List.copyOf(scenes);
    }

    private static void scan(Minecraft client, int age) {
        if (age == 0) {
            SceneInput.key(client, InputConstants.KEY_TAB);
            SceneInput.key(client, InputConstants.KEY_TAB);
        }
    }

    private static void search(Minecraft client, String text) {
        SceneInput.key(client, GLFW.GLFW_KEY_SLASH);
        SceneInput.type(client, text);
        SceneInput.key(client, InputConstants.KEY_RETURN);
    }

    private static Scene scene(String name, int ticks, Fixture fixture, boolean marks, boolean news, boolean restore,
                               BiConsumer<Minecraft, Integer> input) {
        return Scene.world(GROUP, name, 0, context -> {
            Minecraft client = context.minecraft();
            Screen previous = client.gui.screen();
            if (previous != null) {
                if (!titled(previous)) throw new IllegalStateException("expected the staged Digivice or no screen");
                SceneInput.key(client, InputConstants.KEY_ESCAPE);
                if (client.gui.screen() == previous) throw new IllegalStateException("the Digivice did not close");
            }
            if (!client.gui.hud.isHidden()) client.gui.hud.toggle();
            client.gui.toastManager().clear();
            if (name.startsWith("scan_")) context.renderWith(render -> {
                if (!(client.gui.screen() instanceof DigiviceScreen screen))
                    throw new IllegalStateException("the Analyzer capture has no Digivice screen");
                screen.sceneSnapshot(ticks, AnalyzerScenes::scanSnapshot,
                        () -> HudPresentation.atAge(screen.sceneSession(), ticks, render));
            });
            context.beforeScreenTick(new java.util.function.Predicate<>() {
                private CompletableFuture<Boolean> prepared;
                private boolean used;
                private Screen screen;
                private int age;

                @Override public boolean test(Minecraft minecraft) {
                    if (!used) {
                        if (prepared == null) {
                            MinecraftServer server = minecraft.getSingleplayerServer();
                            prepared = server.submit(() -> {
                                if (PartySavedData.get(server).session(StagedTamer.tamer(server).getUUID()).open) return false;
                                fixture.prepare(server, name, marks, news, restore);
                                return true;
                            });
                        }
                        if (!prepared.isDone()) return false;
                        if (!prepared.join()) { prepared = null; return false; }
                        if (minecraft.gui.screen() != null || !minecraft.player.getMainHandItem().is(DCItems.DIGIVICE))
                            throw new IllegalStateException("the tamer cannot use the staged Digivice");
                        minecraft.gameMode.useItem(minecraft.player, InteractionHand.MAIN_HAND);
                        used = true;
                    }
                    if (!titled(minecraft.gui.screen())) return false;
                    if (screen == null) screen = minecraft.gui.screen();
                    if (minecraft.gui.screen() != screen) throw new IllegalStateException("the Analyzer screen was replaced");
                    input.accept(minecraft, age);
                    minecraft.gui.toastManager().clear();
                    if (++age < ticks) return false;
                    Constants.LOG.info("[client-scenario] analyzer {} screen_ticks={}", name, age);
                    return true;
                }
            });
        });
    }

    /** Keep every view field and member in order, sampling only the one staged egg's initial countdown. */
    private static PartySnapshotPayload scanSnapshot(PartySnapshotPayload snapshot) {
        List<PartyMemberView> collection = new ArrayList<>();
        int matching = 0, eggs = 0;
        for (PartyMemberView member : snapshot.collection()) {
            if (member.egg()) eggs++;
            if (!member.id().equals(StagedTamer.DIGITAMA)) {
                collection.add(member);
                continue;
            }
            matching++;
            if (!member.egg() || !StagedTamer.DIGITAMA_FAMILY.equals(DigimonFamilies.of(member.species())))
                throw new IllegalStateException("the staged Digitama hatched or changed family");
            collection.add(new PartyMemberView(member.id(), member.species(), member.nickname(), member.health(),
                    member.maxHealth(), member.level(), member.xp(), member.slot(), member.deployed(), member.restTicks(),
                    member.soul(), member.phase(), member.cooldown(), member.originRequired(), member.origin(),
                    member.firstEvolution(), member.generation(), member.sequence(), member.holding(), member.attacking(),
                    member.soulHeld(), member.manual(), member.target(), member.line(), member.noticed(),
                    Progression.DIGITAMA_HATCH_TICKS));
        }
        if (matching != 1 || eggs != 1) throw new IllegalStateException("the staged Digitama is missing or ambiguous");
        return new PartySnapshotPayload(snapshot.openScreen(), snapshot.page(), snapshot.total(), snapshot.party(),
                collection, snapshot.message(), snapshot.known(), snapshot.marks(), snapshot.scan());
    }

    private static boolean titled(Screen screen) {
        return screen != null && screen.getTitle().getContents() instanceof TranslatableContents text
                && text.getKey().equals(TITLE);
    }

    /** Resolve the screen's fixed 480 by 270 plate to the held 427 by 240 GUI, then use the window's mouse callback. */
    private static void click(Minecraft client, int plateX, int plateY) {
        draw(client);
        float scale = Math.min((float) (SceneFrame.WIDTH / SceneFrame.GUI_SCALE) / 480,
                (float) (SceneFrame.HEIGHT / SceneFrame.GUI_SCALE) / 270);
        int originX = Math.round((SceneFrame.WIDTH / SceneFrame.GUI_SCALE - 480 * scale) / 2);
        int originY = Math.round((SceneFrame.HEIGHT / SceneFrame.GUI_SCALE - 270 * scale) / 2);
        SceneInput.click(client, originX + Math.round(plateX * scale), originY + Math.round(plateY * scale));
    }

    /** Build the actual immediate-mode hit list at this exact age; discard the auxiliary frame after readback. */
    private static void draw(Minecraft client) {
        // The screen draws from its own tick count. Replacing the global time source here would also change the
        // integrated server's deadlines while it runs on another thread.
        SceneFrame.capture(client, SceneFrame.POINTER_X, SceneFrame.POINTER_Y, false, NativeImage::close);
    }

    /** Owned by this scene list only; every saved field is read or restored on the integrated server thread. */
    private static final class Fixture {
        private List<Identifier> known;
        private Set<CombatMark> originalMarks;
        private List<ItemStack> inventory;
        private List<ScanBar> bars;

        private void prepare(MinecraftServer server, String name, boolean marks, boolean news, boolean restore) {
            ServerPlayer player = StagedTamer.tamer(server);
            AnalyzerSavedData data = AnalyzerSavedData.get(server);
            if (known == null) {
                AnalyzerRecord original = data.record(player.getUUID());
                known = original.species();
                originalMarks = original.marks();
                bars = Scan.bars(server, player.getUUID());
                for (ScanBar bar : bars) if (bar.data() != StagedTamer.SCAN.get(bar.family()))
                    throw new IllegalStateException("the staged scan changed before the Analyzer scenes");
                inventory = new ArrayList<>();
                for (int i = 0; i < player.getInventory().getContainerSize(); i++)
                    inventory.add(player.getInventory().getItem(i).copy());
            }
            AnalyzerRecord record = data.open(player.getUUID(), known);
            (marks ? Set.of(CombatMark.values()) : originalMarks).forEach(record::add);
            if (news) Services.PLATFORM.sendToPlayer(player, AnalyzerDiscoveryPayload.species(NEWS));
            if (name.equals("scan_converted")) {
                Identifier family = Constants.id("koromon");
                ScanBar bar = Scan.bars(server, player.getUUID()).stream()
                        .filter(value -> value.family().equals(family)).findFirst().orElseThrow();
                int eggs = 0;
                for (int i = 0; i < player.getInventory().getContainerSize(); i++)
                    if (family.equals(DigitamaItem.family(player.getInventory().getItem(i)))) eggs++;
                if (bar.data() != 0 || eggs != 1) throw new IllegalStateException("CONVERT did not deliver its Digitama");
            }
            if (restore) {
                StagedTamer.SCAN.forEach((family, value) -> Scan.set(player, family, value));
                for (int i = 0; i < inventory.size(); i++) player.getInventory().setItem(i, inventory.get(i).copy());
                player.inventoryMenu.broadcastChanges();
                if (!bars.equals(Scan.bars(server, player.getUUID())))
                    throw new IllegalStateException("the scan bars were not restored exactly");
            }
            PartySavedData.get(server).session(player.getUUID()).sync.invalidate();
        }
    }
}
