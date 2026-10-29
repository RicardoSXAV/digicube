package com.digicube.client.scenes;

import com.digicube.Constants;
import com.digicube.fabric.client.digivice.DigispaceCamera;
import com.digicube.fabric.client.digivice.DigispacePresentation;
import com.digicube.fabric.client.digivice.DigiviceScreen;
import com.digicube.fabric.client.party.HudPresentation;
import com.digicube.fabric.client.party.PartySession;
import com.digicube.mode.DigiCubeMode;
import com.digicube.mode.DigiCubeModePayload;
import com.digicube.mode.DigiCubeModes;
import com.digicube.party.PartyMemberView;
import com.digicube.party.PartySavedData;
import com.digicube.party.PartySnapshotPayload;
import com.digicube.platform.Services;
import com.digicube.registry.DCItems;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;

/**
 * Digispace presentation samples, reached through server payload transport and vanilla input. Ready, growth and
 * bound views are protocol fixtures, not a claim that the staged tamer has evolved: the real roster stays unchanged.
 * Every route is already noticed in these views, and the Baby II confirmation is shown but never accepted.
 */
final class DigispaceScenes {
    private static final String GROUP = "digispace";
    private static final int AGE = 60, HATCH_TICKS = 1_200;
    private static final UUID EMBER = StagedTamer.PARTY.getFirst().id();
    private static final UUID PIP = StagedTamer.RESERVE.getFirst().id();

    private enum View {
        ISLAND, WANDERING, PANNED, SELECTED, DOCK, DIGITAMA, FIRST, FIRST_OTHER, GROWTH, CONFIRM, BOUND
    }

    private DigispaceScenes() {}

    static List<Scene> scenes() {
        Run run = new Run();
        List<Scene> scenes = new ArrayList<>();
        scenes.add(Scene.world(GROUP, "before", 0, context -> run.ordinary(context, false)));
        for (View view : View.values()) {
            scenes.add(Scene.world(GROUP, view.name().toLowerCase(java.util.Locale.ROOT), 0,
                    context -> run.view(context, view)));
        }
        scenes.add(Scene.world(GROUP, "restored", 0, context -> run.ordinary(context, true)));
        return scenes;
    }

    private static final class Run {
        private PartySnapshotPayload original;
        private DigiCubeMode originalMode;
        private List<MemberState> members;
        private ItemStack held;
        private PartySession session;
        private Runnable restoreSession;
        private boolean closedSnapshotSeen;

        void ordinary(SceneContext context, boolean restoring) {
            Minecraft minecraft = context.minecraft();
            quiet(minecraft);
            close(minecraft);
            context.onServer(server -> {
                if (restoring) {
                    verify(server);
                    Services.PLATFORM.sendToPlayer(StagedTamer.tamer(server), new DigiCubeModePayload(originalMode));
                } else {
                    members = state(server);
                    held = StagedTamer.tamer(server).getMainHandItem().copy();
                }
            });
            Predicate<Minecraft> closed = closed();
            boolean[] used = {false};
            context.beforeScreenTick(client -> {
                if (!used[0]) {
                    if (!closed.test(client)) return false;
                    if (!client.player.getMainHandItem().is(DCItems.DIGIVICE)) throw new IllegalStateException("no staged Digivice");
                    client.gameMode.useItem(client.player, InteractionHand.MAIN_HAND);
                    used[0] = true;
                    return false;
                }
                if (!(client.gui.screen() instanceof DigiviceScreen screen)) return false;
                if (!restoring && original == null) {
                    original = screen.sceneSession().snapshot();
                    originalMode = screen.sceneSession().mode();
                    session = screen.sceneSession();
                }
                return DigispacePresentation.age(screen) >= 39;
            });
            if (restoring) {
                context.check(image -> same(image, minecraft.gameDirectory.toPath().resolve(ClientScenes.FOLDER)
                        .resolve(GROUP).resolve("before.png")));
                context.afterCapture(() -> restoreSession.run());
            } else context.afterCapture(() -> {
                restoreSession = HudPresentation.remember(session);
                close(minecraft);
            });
        }

        void view(SceneContext context, View view) {
            Minecraft minecraft = context.minecraft();
            quiet(minecraft);
            if (minecraft.gui.screen() != null) throw new IllegalStateException("the preceding Digispace view stayed open");
            Runnable restoreHerd = DigispacePresentation.isolateHerd();
            PartySnapshotPayload snapshot = snapshot(view);
            DigiCubeMode mode = view == View.BOUND ? DigiCubeMode.CLASSIC : originalMode;
            Predicate<Minecraft> closed = closed();
            boolean[] sent = {false};
            int[] lastAge = {-1};
            context.beforeScreenTick(client -> {
                if (!sent[0]) {
                    if (!closed.test(client)) return false;
                    // CLOSE only changes session.open. Its next ordinary periodic snapshot must reach the client
                    // before the first fixture, otherwise that late closed view could overwrite the fixture.
                    if (!closedSnapshotSeen && !session.snapshot().collection().isEmpty()) return false;
                    closedSnapshotSeen = true;
                    context.onServer(server -> {
                        verify(server);
                        var tamer = StagedTamer.tamer(server);
                        Services.PLATFORM.sendToPlayer(tamer, new DigiCubeModePayload(mode));
                        Services.PLATFORM.sendToPlayer(tamer, snapshot);
                    });
                    sent[0] = true;
                    return false;
                }
                if (!(client.gui.screen() instanceof DigiviceScreen screen)) return false;
                int age = DigispacePresentation.age(screen);
                if (lastAge[0] < 0 && age != 0) throw new IllegalStateException("missed the Digispace screen's first tick: " + age);
                if (!screen.sceneSession().snapshot().equals(snapshot) || screen.sceneSession().mode() != mode)
                    throw new IllegalStateException("the protocol presentation was replaced during " + view);
                if (age != lastAge[0]) input(client, view, age);
                lastAge[0] = age;
                return age >= (view == View.WANDERING ? 120 : AGE) - 1;
            });
            context.renderWith(render -> {
                boolean rendered = false;
                try {
                    if (!(minecraft.gui.screen() instanceof DigiviceScreen screen)) throw new IllegalStateException("no Digispace screen");
                    HudPresentation.atAge(screen.sceneSession(), view == View.WANDERING ? 120 : AGE, render);
                    rendered = true;
                } finally {
                    if (!rendered) restoreHerd.run();
                }
            });
            context.afterCapture(() -> {
                try {
                    close(minecraft);
                } finally {
                    restoreHerd.run();
                }
            });
        }

        private PartySnapshotPayload snapshot(View view) {
            List<PartyMemberView> collection = original.collection().stream().map(member -> {
                boolean growth = view == View.GROWTH || view == View.CONFIRM;
                if (member.id().equals(EMBER) && growth) return copy(member, member.species(), member.level(), -1, member.phase(), member.origin(), member.line(), member.firstEvolution());
                if (member.id().equals(PIP) && growth) return copy(member, member.species(), 10, 0, "RESTING", "", "", true);
                if (member.id().equals(EMBER) && view == View.BOUND)
                    return copy(member, Constants.id("greymon"), 20, 0, "EVOLVED", Constants.id("agumon").toString(), Constants.id("greymon").toString(), false);
                if (member.id().equals(EMBER) && (view == View.FIRST || view == View.FIRST_OTHER))
                    return copy(member, member.species(), 20, 0, "RESTING", "", "", true);
                return copy(member, member.species(), member.level(), member.slot(), member.phase(), member.origin(), member.line(), member.firstEvolution());
            }).toList();
            return new PartySnapshotPayload(true, original.page(), original.total(),
                    collection.stream().filter(member -> member.slot() >= 0).sorted(java.util.Comparator.comparingInt(PartyMemberView::slot)).toList(),
                    collection, "", original.known(), original.marks(), original.scan());
        }

        private void verify(MinecraftServer server) {
            if (!members.equals(state(server)) || DigiCubeModes.of(server) != originalMode
                    || !ItemStack.matches(held, StagedTamer.tamer(server).getMainHandItem()))
                throw new IllegalStateException("Digispace presentation changed the staged party, mode or held item");
        }
    }

    private static PartyMemberView copy(PartyMemberView member, Identifier species, int level, int slot,
                                        String phase, String origin, String line, boolean first) {
        return new PartyMemberView(member.id(), species, member.nickname(), member.health(), member.maxHealth(),
                level, member.xp(), slot, slot >= 0, member.restTicks(), member.soul(), phase,
                member.cooldown(), member.originRequired(), origin, first, member.generation(), member.sequence(),
                member.holding(), member.attacking(), member.soulHeld(), member.manual(), member.target(), line,
                Integer.MAX_VALUE, member.egg() ? HATCH_TICKS : 0);
    }

    /** State a forbidden party action could change; ordinary reserve clocks and periodic entity NBT are not pinned. */
    private record MemberState(UUID id, Identifier species, String nickname, int level, int xp, int slot,
                               long generation, long sequence, String phase, String origin, String line, int manual, int noticed) {}

    private static List<MemberState> state(MinecraftServer server) {
        var data = PartySavedData.get(server);
        return data.roster().owned(StagedTamer.tamer(server).getUUID()).stream()
                .map(member -> PartyMemberView.of(data, member, DigiCubeModes.of(server)))
                .map(member -> new MemberState(member.id(), member.species(), member.nickname(), member.level(), member.xp(),
                        member.slot(), member.generation(), member.sequence(), member.phase(), member.origin(), member.line(),
                        member.manual(), member.noticed())).toList();
    }

    private static void input(Minecraft minecraft, View view, int age) {
        if (age == 0) SceneInput.key(minecraft, InputConstants.KEY_E);
        if (age == 16) {
            if (view == View.DIGITAMA) {
                render(minecraft);
                SceneInput.key(minecraft, GLFW.GLFW_KEY_MINUS);
                SceneInput.key(minecraft, GLFW.GLFW_KEY_MINUS);
            } else if (view != View.ISLAND && view != View.WANDERING && view != View.PANNED) {
                SceneInput.key(minecraft, InputConstants.KEY_P);
            }
        }
        if (age == 24) {
            if (view == View.PANNED) {
                render(minecraft);
                SceneInput.key(minecraft, GLFW.GLFW_KEY_EQUAL);
                render(minecraft);
                var screen = (DigiviceScreen) minecraft.gui.screen();
                var before = DigispacePresentation.camera(screen);
                double pointerX = minecraft.mouseHandler.xpos(), pointerY = minecraft.mouseHandler.ypos();
                SceneInput.drag(minecraft, gui(58), gui(80), gui(88), gui(100));
                var after = DigispacePresentation.camera(screen);
                if (before.zoom() != DigispaceCamera.DEFAULT_ZOOM + 1 || after.zoom() != before.zoom()
                        || !(after.centerX() < before.centerX() && after.centerY() < before.centerY())
                        || minecraft.mouseHandler.xpos() != pointerX || minecraft.mouseHandler.ypos() != pointerY)
                    throw new IllegalStateException("the Digispace camera did not pan through the restored pointer");
                Constants.LOG.info("[client-scenario] digispace pan zoom={} center=({}, {}) -> ({}, {})",
                        after.zoom(), before.centerX(), before.centerY(), after.centerX(), after.centerY());
            } else if (view == View.DIGITAMA) {
                DigispaceCamera camera = new DigispaceCamera(43, 48, 390, 190);
                camera.zoomBy(-1, -100, -100);
                camera.zoomBy(-1, -100, -100);
                double[] position = DigispacePresentation.position(StagedTamer.DIGITAMA);
                render(minecraft);
                SceneInput.click(minecraft, gui(camera.screenX(position[0])), gui(camera.screenY(position[1]) - 3));
            } else if (view != View.ISLAND && view != View.WANDERING && view != View.DOCK) {
                render(minecraft);
                SceneInput.click(minecraft, gui(224), gui(219));
                if (view == View.SELECTED) SceneInput.key(minecraft, InputConstants.KEY_P);
            }
        }
        if (age == 34 && (view == View.FIRST || view == View.FIRST_OTHER || view == View.GROWTH || view == View.CONFIRM || view == View.BOUND)) {
            render(minecraft);
            SceneInput.click(minecraft, gui(280), gui(188));
        }
        if (age == 44 && view == View.FIRST_OTHER) SceneInput.key(minecraft, InputConstants.KEY_RIGHT);
        // Only Baby II growth asks in TAMER. A Rookie's Enter would evolve immediately and must never be sent here.
        if (age == 44 && view == View.CONFIRM) SceneInput.key(minecraft, InputConstants.KEY_RETURN);
    }

    /** The fixed 480 by 270 Digivice plate fitted into the runner's 427 by 240 GUI. */
    private static int gui(double plate) { return (int) Math.round(plate * (240.0 / 270.0)); }

    /** Immediate controls declare their hit rectangles while drawing; render at the ordinary clock before clicking. */
    private static void render(Minecraft minecraft) {
        SceneFrame.capture(minecraft, SceneFrame.POINTER_X, SceneFrame.POINTER_Y, false, NativeImage::close);
    }

    private static void quiet(Minecraft minecraft) {
        if (!minecraft.gui.hud.isHidden()) minecraft.gui.hud.toggle();
        minecraft.gui.toastManager().clear();
    }

    /** Esc first leaves a confirmation, then its sheet, then the screen; it never accepts a choice. */
    private static void close(Minecraft minecraft) {
        for (int i = 0; i < 3 && minecraft.gui.screen() instanceof DigiviceScreen; i++) SceneInput.key(minecraft, InputConstants.KEY_ESCAPE);
        if (minecraft.gui.screen() != null) throw new IllegalStateException("a Digispace screen did not close with Esc");
    }

    private static Predicate<Minecraft> closed() {
        AtomicReference<CompletableFuture<Boolean>> asked = new AtomicReference<>();
        return minecraft -> {
            if (asked.get() == null) {
                var server = minecraft.getSingleplayerServer();
                asked.set(server.submit(() -> !PartySavedData.get(server).session(StagedTamer.tamer(server).getUUID()).open));
            }
            if (!asked.get().isDone()) return false;
            return asked.getAndSet(null).join();
        };
    }

    private static String same(NativeImage image, Path path) {
        try (var stream = java.nio.file.Files.newInputStream(path); NativeImage before = NativeImage.read(stream)) {
            if (image.getWidth() != before.getWidth() || image.getHeight() != before.getHeight()) return "restored Digivice size changed";
            for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++)
                if (image.getPixel(x, y) != before.getPixel(x, y)) return "restored Digivice differs at " + x + "," + y;
            return null;
        } catch (IOException failure) {
            throw new IllegalStateException("cannot compare the restored Digivice", failure);
        }
    }
}
