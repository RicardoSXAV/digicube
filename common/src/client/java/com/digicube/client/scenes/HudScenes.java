package com.digicube.client.scenes;

import com.digicube.Constants;
import com.digicube.analyzer.AnalyzerDiscoveryPayload;
import com.digicube.analyzer.AnalyzerSavedData;
import com.digicube.digimon.CombatMark;
import com.digicube.digimon.DigimonSpeciesRegistry;
import com.digicube.digimon.EvolutionState;
import com.digicube.digimon.Progression;
import com.digicube.entity.DigimonEntity;
import com.digicube.fabric.client.digivice.DigiviceScreen;
import com.digicube.fabric.client.digivice.DiscoveryToast;
import com.digicube.fabric.client.digivice.ScanToast;
import com.digicube.fabric.client.party.CommandWheelScreen;
import com.digicube.fabric.client.party.HudPresentation;
import com.digicube.fabric.client.party.PartySession;
import com.digicube.mixin.ToastInstanceAccessor;
import com.digicube.mixin.ToastManagerAccessor;
import com.digicube.party.PartyActionPayload;
import com.digicube.party.PartyManager;
import com.digicube.party.PartyMemberView;
import com.digicube.party.PartySavedData;
import com.digicube.party.PartySnapshotPayload;
import com.digicube.platform.Services;
import com.digicube.registry.DCEntityTypes;
import com.digicube.registry.DCItems;
import com.digicube.scan.ScanToastPayload;
import com.digicube.scan.ScanSavedData;
import com.digicube.scan.Scan;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;

/** Actual HUD placements and vanilla toast queue, with server protocol fixtures and local presentation ages. */
final class HudScenes {
    private static final int HUD_AGE = 40;
    private static final long TOAST_AGE = 1000;
    /** Vanilla Hud.setOverlayMessage keeps the mounting hint for 60 client ticks. */
    private static final int MOUNT_HINT_TICKS = 60;
    private static final UUID MOUNT = UUID.nameUUIDFromBytes("digicube scenes hud mount".getBytes(StandardCharsets.UTF_8));
    private static final int MOUNT_ID = 930_001;

    private HudScenes() {}

    static List<Scene> scenes() {
        State state = new State();
        return List.of(
                scene("party_original", state::begin),
                scene("party_states", state::states),
                scene("party_selected", state::selected),
                scene("order_refused", state::refused),
                scene("discovery_species", context -> state.toast(context,
                        AnalyzerDiscoveryPayload.species(Constants.id("greymon")), DiscoveryToast.class)),
                scene("discovery_mark", context -> state.toast(context,
                        AnalyzerDiscoveryPayload.mark(CombatMark.BURN), DiscoveryToast.class)),
                scene("scan_data", context -> state.toast(context,
                        new ScanToastPayload(ScanToastPayload.Kind.DATA, Constants.id("koromon"), 12, 64), ScanToast.class)),
                scene("scan_ready", context -> state.toast(context,
                        new ScanToastPayload(ScanToastPayload.Kind.READY, Constants.id("koromon"), 0, 100), ScanToast.class)),
                scene("rider_attacks", state::rider),
                scene("restored", state::restore));
    }

    private static Scene scene(String name, Scene.Stage stage) { return Scene.world("hud", name, 0, stage); }

    private static final class State {
        PartySession session;
        PartySnapshotPayload original;
        Runnable restorePresentation;
        boolean hidden, speciesNews, markNews;
        float[] hand;
        byte[] originalPixels;
        PartySavedData parties;
        AnalyzerSavedData analyzer;
        ScanSavedData scan;
        DigimonEntity mount;
        ToastInstanceAccessor toast;

        void plain(SceneContext context) {
            Minecraft minecraft = context.minecraft();
            if (minecraft.gui.hud.isHidden()) minecraft.gui.hud.toggle();
            minecraft.gui.toastManager().clear();
            context.renderWith(render -> HudPresentation.atAge(session, HUD_AGE, render));
        }

        void begin(SceneContext context) {
            Minecraft minecraft = context.minecraft();
            hidden = minecraft.gui.hud.isHidden();
            hand = new float[]{minecraft.player.xBob, minecraft.player.xBobO, minecraft.player.yBob, minecraft.player.yBobO};
            if (minecraft.gui.screen() != null) {
                SceneInput.key(minecraft, InputConstants.KEY_ESCAPE);
                // A late close must not arrive after the next open and leave the screen fed with closed snapshots.
                context.until(closed());
            }
            context.check(image -> {
                originalPixels = pixels(image);
                return null;
            });
            context.until(client -> {
                if (client.gui.screen() != null || !client.player.getMainHandItem().is(DCItems.DIGIVICE)) return false;
                client.gameMode.useItem(client.player, InteractionHand.MAIN_HAND);
                return true;
            });
            context.until(client -> {
                if (!(client.gui.screen() instanceof DigiviceScreen screen)) return false;
                session = screen.sceneSession();
                SceneInput.key(client, InputConstants.KEY_ESCAPE);
                return true;
            });
            context.until(closed());
            context.until(client -> {
                original = session.snapshot();
                if (!original.collection().isEmpty() || original.party().size() != 3) return false;
                restorePresentation = HudPresentation.remember(session);
                speciesNews = session.news().fresh(Constants.id("greymon"));
                markNews = session.news().fresh(CombatMark.BURN);
                plain(context);
                return true;
            });
            int[] ticks = {0};
            context.until(client -> ++ticks[0] > 2);
        }

        Predicate<Minecraft> closed() {
            AtomicReference<CompletableFuture<Boolean>> asked = new AtomicReference<>();
            return client -> {
                if (asked.get() == null) asked.set(client.getSingleplayerServer().submit(() ->
                        PartySavedData.get(client.getSingleplayerServer()).session(StagedTamer.tamer(client.getSingleplayerServer()).getUUID()).open));
                if (!asked.get().isDone()) return false;
                boolean open = asked.getAndSet(null).join();
                return !open;
            };
        }

        void states(SceneContext context) {
            plain(context);
            // Protocol presentation coverage: current gameplay stows defeated partners outside the party slots.
            List<PartyMemberView> cards = original.party().stream().map(member -> member.slot() == 0 ? member
                    : new PartyMemberView(member.id(), member.species(), member.nickname(), 0, member.maxHealth(),
                    member.level(), member.xp(), member.slot(), false, member.slot() == 1 ? 1200 : 0)).toList();
            snapshot(context, new PartySnapshotPayload(false, original.page(), original.total(), cards, List.of(),
                    "hud states", original.known(), original.marks(), original.scan()));
        }

        void selected(SceneContext context) {
            plain(context);
            int before = HudPresentation.selected(session);
            SceneInput.key(context.minecraft(), InputConstants.KEY_DOWN);
            context.until(client -> HudPresentation.selected(session) == (before + 1) % 3);
        }

        void refused(SceneContext context) {
            plain(context);
            snapshot(context, original);
            context.until(client -> {
                SceneInput.mouseButton(client, GLFW.GLFW_MOUSE_BUTTON_MIDDLE);
                return true;
            });
            context.until(client -> {
                if (!(client.gui.screen() instanceof CommandWheelScreen)) return false;
                SceneInput.key(client, InputConstants.KEY_Q);
                SceneInput.key(client, InputConstants.KEY_ESCAPE);
                return true;
            });
            context.until(client -> HudPresentation.notice(session, StagedTamer.PARTY.getFirst().id()) != null);
        }

        void toast(SceneContext context, CustomPacketPayload payload, Class<? extends Toast> type) {
            plain(context);
            restorePresentation.run();
            context.onServer(server -> send(server, payload));
            context.until(client -> {
                var visible = ((ToastManagerAccessor) client.gui.toastManager()).digicube$visibleToasts();
                if (visible.size() != 1) return false;
                toast = (ToastInstanceAccessor) visible.getFirst();
                return type.isInstance(toast.digicube$toast()) && toast.digicube$visiblePortion() == 1.0F
                        && toast.digicube$toast().getWantedVisibility() == Toast.Visibility.SHOW;
            });
            context.renderWith(render -> HudPresentation.atAge(session, HUD_AGE, () -> {
                ClientScenes.requirePresentationThread();
                long age = toast.digicube$fullyVisibleFor();
                try {
                    toast.digicube$fullyVisibleFor(TOAST_AGE);
                    render.run();
                } finally {
                    toast.digicube$fullyVisibleFor(age);
                }
            }));
            context.afterCapture(() -> context.minecraft().gui.toastManager().clear());
        }

        void rider(SceneContext context) {
            plain(context);
            context.onServer(server -> {
                var player = StagedTamer.tamer(server);
                parties = PartySavedData.get(server);
                analyzer = AnalyzerSavedData.get(server);
                scan = ScanSavedData.get(server);
                var staged = new PartySavedData();
                server.overworld().getDataStorage().set(PartySavedData.TYPE, staged);
                var known = new AnalyzerSavedData();
                known.open(player.getUUID(), DigimonSpeciesRegistry.all().stream().map(species -> species.id()).toList());
                server.overworld().getDataStorage().set(AnalyzerSavedData.TYPE, known);
                server.overworld().getDataStorage().set(ScanSavedData.TYPE, new ScanSavedData());
                original.scan().forEach(bar -> Scan.set(player, bar.family(), bar.data()));
                mount = DCEntityTypes.DIGIMON.create(server.overworld(), EntitySpawnReason.COMMAND);
                if (mount == null) throw new IllegalStateException("no HUD mount");
                mount.setUUID(MOUNT);
                mount.setId(MOUNT_ID);
                mount.initializeAs(DigimonSpeciesRegistry.getOrThrow(Constants.id("golemon")), 30);
                mount.evolution().origin = Constants.id("gotsumon");
                mount.evolution().phase = EvolutionState.Phase.EVOLVED;
                // TAMER fills charge before entering EVOLVED; frozen fixtures must stage that complete state.
                mount.evolution().charge = Progression.DIGISOUL_CAPACITY;
                mount.evolution().initialized = true;
                mount.setCustomName(Component.literal("Granite"));
                mount.setOwner(player);
                mount.setNoAi(true);
                mount.setNoGravity(true);
                mount.snapTo(SceneWorld.X, SceneWorld.Y, SceneWorld.Z + 2, SceneWorld.YAW, 0);
                if (!server.overworld().addFreshEntity(mount)) throw new IllegalStateException("HUD mount was not added");
                var member = staged.roster().get(MOUNT);
                if (member == null || PartyManager.live(staged, member) != mount) throw new IllegalStateException("HUD mount is not a live partner");
                if (!mount.canGiveRide(player)) throw new IllegalStateException("HUD mount cannot give its owner a ride");
                Constants.LOG.info("[hud-scenes] staged mount id={} uuid={} slot={} attacks={}", mount.getId(), mount.getUUID(), member.slot(), mount.riderAttacks().size());
            });
            int[] tracked = {0};
            context.until(client -> {
                boolean present = client.level.getEntity(MOUNT_ID) instanceof DigimonEntity;
                boolean party = session.snapshot().party().stream().anyMatch(member -> member.id().equals(MOUNT));
                if (tracked[0]++ % 200 == 0 || present && party) Constants.LOG.info("[hud-scenes] mount tracking wait={} present={} party={} snapshot={}", tracked[0], present, party, session.snapshot().party().stream().map(PartyMemberView::id).toList());
                return present && party;
            });
            context.until(client -> {
                session.send(new PartyActionPayload(PartyActionPayload.RIDE, MOUNT, 0));
                Constants.LOG.info("[hud-scenes] ride requested");
                return true;
            });
            int[] riding = {0};
            context.until(client -> {
                if (riding[0]++ % 200 == 0) Constants.LOG.info("[hud-scenes] ride wait={} vehicle={} message={}", riding[0], client.player.getVehicle(), session.snapshot().message());
                if (!session.snapshot().message().isEmpty()) throw new IllegalStateException("HUD ride refused: " + session.snapshot().message());
                if (!(client.player.getVehicle() instanceof DigimonEntity body) || !body.getUUID().equals(MOUNT)
                        || body.rider() != client.player || body.riderAttacks().size() != 2) return false;
                return true;
            });
            int[] settled = {0};
            context.until(client -> ++settled[0] > MOUNT_HINT_TICKS);
            context.renderWith(render -> {
                Minecraft client = context.minecraft();
                CameraType camera = client.options.getCameraType();
                DigimonEntity body = (DigimonEntity) client.player.getVehicle();
                int age = body.tickCount;
                Vec3 seated = client.player.position();
                float yaw = client.player.getYRot(), pitch = client.player.getXRot();
                float oldYaw = client.player.yRotO, oldPitch = client.player.xRotO;
                try {
                    // Riding is real; only this frame's camera returns to the common fixed world viewpoint.
                    client.player.setPos(SceneWorld.X, SceneWorld.Y, SceneWorld.Z);
                    client.options.setCameraType(CameraType.FIRST_PERSON);
                    body.tickCount = 20;
                    HudPresentation.atAge(session, HUD_AGE, render);
                } finally {
                    body.tickCount = age;
                    client.player.setPos(seated);
                    client.player.setYRot(yaw);
                    client.player.setXRot(pitch);
                    client.player.yRotO = oldYaw;
                    client.player.xRotO = oldPitch;
                    client.options.setCameraType(camera);
                }
            });
        }

        void restore(SceneContext context) {
            plain(context);
            context.check(image -> Arrays.equals(originalPixels, pixels(image)) ? null
                    : "HUD cleanup did not restore the original party frame");
            context.onServer(server -> {
                var player = StagedTamer.tamer(server);
                player.stopRiding();
                mount.discard();
                server.overworld().getDataStorage().set(PartySavedData.TYPE, parties);
                server.overworld().getDataStorage().set(AnalyzerSavedData.TYPE, analyzer);
                server.overworld().getDataStorage().set(ScanSavedData.TYPE, scan);
                parties.session(player.getUUID()).sync.invalidate();
                player.teleportTo(player.level(), SceneWorld.X, SceneWorld.Y, SceneWorld.Z, Set.of(), SceneWorld.YAW, SceneWorld.PITCH, true);
                send(server, original);
            });
            context.until(client -> !client.player.isPassenger() && client.level.getEntity(MOUNT_ID) == null
                    && client.options.getCameraType() == CameraType.FIRST_PERSON
                    && session.snapshot().party().equals(original.party())
                    && client.player.position().distanceToSqr(new Vec3(SceneWorld.X, SceneWorld.Y, SceneWorld.Z)) < 1.0E-8
                    // The ride drops the aim: wait until the front partner is outlined again, as in party_original.
                    && client.level.getEntity(StagedTamer.PARTY.getFirst().id()) instanceof DigimonEntity front
                    && client.shouldEntityAppearGlowing(front));
            context.until(client -> {
                client.player.xBob = hand[0]; client.player.xBobO = hand[1];
                client.player.yBob = hand[2]; client.player.yBobO = hand[3];
                return true;
            });
            context.afterCapture(() -> {
                if (!speciesNews) session.news().opened(Constants.id("greymon"));
                if (!markNews) session.news().opened(CombatMark.BURN);
                restorePresentation.run();
                if (context.minecraft().gui.hud.isHidden() != hidden) context.minecraft().gui.hud.toggle();
            });
        }

        void snapshot(SceneContext context, PartySnapshotPayload payload) {
            context.onServer(server -> send(server, payload));
            context.until(client -> session.snapshot().equals(payload));
        }

        void send(MinecraftServer server, CustomPacketPayload payload) {
            Services.PLATFORM.sendToPlayer(StagedTamer.tamer(server), payload);
        }
    }

    private static byte[] pixels(com.mojang.blaze3d.platform.NativeImage image) {
        var buffer = image.getPixelBytes();
        byte[] bytes = new byte[buffer.remaining()];
        buffer.get(bytes);
        return bytes;
    }
}
