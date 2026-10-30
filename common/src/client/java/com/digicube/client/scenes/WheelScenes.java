package com.digicube.client.scenes;

import com.digicube.Constants;
import com.digicube.analyzer.AnalyzerSavedData;
import com.digicube.digimon.DigimonSpeciesRegistry;
import com.digicube.digivice.DigiviceSavedData;
import com.digicube.digivice.Digivices;
import com.digicube.entity.DigimonEntity;
import com.digicube.party.PartyManager;
import com.digicube.party.PartySavedData;
import com.digicube.registry.DCEntityTypes;
import com.digicube.registry.DCItems;
import com.digicube.scan.ScanSavedData;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * The command wheel and its developer gear, reached through registered key mappings and vanilla window input.
 * Each screen is caught at age twenty. Temporary owned bodies face north of the camera; the staged tamer's bodies
 * remain frozen to its south. No level tick is stepped. Normal payloads change the temporary party, and server
 * predicates check the resulting orders before the next screen. The original registries, inventory, game mode and
 * camera are restored, then the original Digivice is reopened and compared pixel for pixel with its tamer image.
 */
final class WheelScenes {
    private static final String GROUP = "wheel", WHEEL = "gui.digicube.wheel.title", DEVICE = "gui.digicube.party.title";
    private static final int AGE = 20, CX = 213, CY = 120, FIRST_ID = 2_000_000;
    private static final String[] TABS = {"COMBAT", "MOVEMENT", "EVOLUTION", "SPAWNS", "PARTY", "WORLD", "AUDIO"};

    private WheelScenes() {}

    static List<Scene> scenes() {
        Run run = new Run();
        List<Scene> scenes = new ArrayList<>();
        scenes.add(view("selected", c -> run.wheel(c, run::stage, false, null, null)));
        scenes.add(view("digivolve", c -> {
            run.wheel(c, server -> true, false, null, null);
            c.pointer(CX + 100, CY + 30);
        }));
        scenes.add(view("stand_still", c -> {
            run.wheel(c, server -> true, false, null, null);
            c.pointer(CX - 100, CY - 30);
            c.afterCapture(() -> SceneInput.click(c.minecraft(), CX - 100, CY - 30));
        }));
        scenes.add(view("follow", c -> {
            run.wheel(c, server -> run.partner.isHolding(), false, null, null);
            c.pointer(CX - 100, CY - 30);
            c.afterCapture(() -> SceneInput.click(c.minecraft(), CX - 100, CY - 30));
        }));
        scenes.add(view("auto_on", c -> {
            run.wheel(c, server -> !run.partner.isHolding(), false, null, null);
            c.pointer(CX - 15, CY + 42);
            c.afterCapture(() -> SceneInput.click(c.minecraft(), CX - 15, CY + 42));
        }));
        scenes.add(view("first_manual", c -> {
            run.wheel(c, server -> run.partner.manualMask() == 1, false, null, null);
            c.pointer(CX + 15, CY + 42);
            c.afterCapture(() -> SceneInput.click(c.minecraft(), CX + 15, CY + 42));
        }));
        scenes.add(view("both_manual", c -> run.wheel(c, server -> run.partner.manualMask() == 3, false, null, null)));
        for (int key : new int[]{InputConstants.KEY_Q, InputConstants.KEY_E}) {
            scenes.add(view(key == InputConstants.KEY_Q ? "attack_q_refused" : "attack_e_refused", c ->
                    run.wheel(c, server -> !run.partner.hasStandingOrder(), false,
                            minecraft -> SceneInput.key(minecraft, key), null)));
        }
        scenes.add(view("target_in_sight", c -> {
            run.wheel(c, run::target, false, null, run::aimTarget);
            c.afterCapture(() -> SceneInput.key(c.minecraft(), InputConstants.KEY_Q));
        }));
        scenes.add(view("attack_q_ordered", c -> {
            run.wheel(c, server -> run.ordered(0), false, null, run::aimTarget);
            c.pointer(CX - 15, CY + 22);
            c.afterCapture(() -> SceneInput.key(c.minecraft(), InputConstants.KEY_E));
        }));
        scenes.add(view("attack_e_ordered", c -> {
            run.wheel(c, server -> run.ordered(1), false, null, run::aimTarget);
            c.pointer(CX + 100, CY - 30);
            c.afterCapture(() -> SceneInput.click(c.minecraft(), CX + 100, CY - 30));
        }));
        scenes.add(view("called_off", c -> {
            run.wheel(c, server -> run.partner.getTarget() == null && !run.partner.hasStandingOrder(), false, null, null);
            c.pointer(CX - 100, CY + 30);
            c.afterCapture(() -> SceneInput.click(c.minecraft(), CX - 100, CY + 30));
        }));
        scenes.add(view("recalled", c -> run.wheel(c, server ->
                !PartySavedData.get(server).roster().get(run.partner.getUUID()).active() && run.partner.isRemoved(), false, null, null)));
        scenes.add(view("aimed_ride", c -> {
            run.wheel(c, server -> true, true, null, null);
            c.pointer(CX + 100, CY - 30);
        }));
        for (String tab : TABS) {
            scenes.add(view("dev_" + tab.toLowerCase(java.util.Locale.ROOT), c -> run.panel(c, tab)));
        }
        scenes.add(view("dev_restored", c -> {
            run.panel(c, TABS[0]);
            sameImage(c, "wheel/dev_combat");
        }));
        scenes.add(Scene.world(GROUP, "restored", 40, run::restore));
        return scenes;
    }

    /** Input precedes the first screen tick, which has already run when the nineteen settling ticks start. */
    private static Scene view(String name, Scene.Stage stage) {
        return Scene.world(GROUP, name, AGE - 1, stage);
    }

    private static final class Run {
        private PartySavedData parties;
        private AnalyzerSavedData analyzer;
        private ScanSavedData scan;
        private DigiviceSavedData devices;
        private GameType gameType;
        private final List<ItemStack> inventory = new ArrayList<>();
        private DigimonEntity partner, mount, enemy;
        private boolean staged;

        /** Server thread: the Digivice's close must precede swapping its registries. */
        boolean stage(MinecraftServer server) {
            ServerPlayer player = StagedTamer.tamer(server);
            if (PartySavedData.get(server).session(player.getUUID()).open) return false;
            if (staged) return true;
            staged = true;
            parties = PartySavedData.get(server);
            analyzer = AnalyzerSavedData.get(server);
            scan = ScanSavedData.get(server);
            devices = DigiviceSavedData.get(server);
            gameType = player.gameMode();
            for (int i = 0; i < player.getInventory().getContainerSize(); i++) inventory.add(player.getInventory().getItem(i).copy());
            var storage = server.overworld().getDataStorage();
            PartySavedData temporary = new PartySavedData();
            storage.set(PartySavedData.TYPE, temporary);
            AnalyzerSavedData known = new AnalyzerSavedData();
            known.open(player.getUUID(), DigimonSpeciesRegistry.all().stream().map(species -> species.id()).toList());
            storage.set(AnalyzerSavedData.TYPE, known);
            storage.set(ScanSavedData.TYPE, new ScanSavedData());
            storage.set(DigiviceSavedData.TYPE, new DigiviceSavedData());
            player.setGameMode(GameType.CREATIVE);
            temporary.session(player.getUUID()).creative = true;
            player.getInventory().clearContent();
            Digivices.replace(player, new ItemStack(DCItems.DIGIVICE));
            player.containerMenu.broadcastChanges();
            partner = body(server, "agumon", 0, -3.5, -4.5, true);
            mount = body(server, "garurumon", 1, .5, -3.5, true);
            if (temporary.roster().get(partner.getUUID()).slot() != 0 || temporary.roster().get(mount.getUUID()).slot() != 1) {
                throw new IllegalStateException("wheel fixtures did not enter their party slots");
            }
            return true;
        }

        boolean target(MinecraftServer server) {
            if (enemy == null) enemy = body(server, "betamon", 2, 4.5, -7.5, false);
            return true;
        }

        boolean ordered(int slot) {
            var attacks = DigimonSpeciesRegistry.getOrThrow(partner.getSpeciesId()).attacks();
            return partner.getTarget() == enemy && partner.hasStandingOrder()
                    && partner.aiMayUse(attacks.get(slot)) && !partner.aiMayUse(attacks.get(1 - slot));
        }

        void aimTarget(SceneContext context) {
            aim(context, FIRST_ID + 2);
        }

        /** The own key handler consumes the mapping; no screen implementation or payload shortcut is used. */
        void wheel(SceneContext context, Predicate<MinecraftServer> ready, boolean aimed,
                   Consumer<Minecraft> firstInput, Consumer<SceneContext> heading) {
            close(context.minecraft());
            context.pointer(CX, CY);
            Predicate<Minecraft> serverReady = server(ready);
            int[] phase = {0};
            context.beforeScreenTick(minecraft -> {
                SceneFrame.pointAt(minecraft, CX, CY);
                if (phase[0] == 0) {
                    if (!serverReady.test(minecraft)) return false;
                    if (minecraft.level.getEntity(FIRST_ID + 1) == null) return false;
                    if (!minecraft.player.getInventory().contains(stack -> stack.is(DCItems.DIGIVICE))) return false;
                    // The ordinary outline also proves that the temporary roster snapshot reached this connection.
                    showHud(minecraft);
                    aim(context, FIRST_ID + 1);
                    if (!minecraft.shouldEntityAppearGlowing(minecraft.level.getEntity(FIRST_ID + 1))) return false;
                    if (!aimed) {
                        quiet(minecraft);
                        context.camera(180, 15);
                        if (heading != null) {
                            if (minecraft.level.getEntity(FIRST_ID + 2) == null) return false;
                            heading.accept(context);
                        }
                    }
                    clickMapping("key.digicube.command_wheel");
                    phase[0] = 1;
                    return false;
                }
                if (!titled(minecraft.gui.screen(), WHEEL)) return false;
                quiet(minecraft);
                if (firstInput != null) firstInput.accept(minecraft);
                return true;
            });
        }

        /** A latched wheel receives the gear click; the panel's own search selects its tab before its first tick. */
        void panel(SceneContext context, String tab) {
            wheel(context, server -> true, false, null, null);
            int[] ticks = {0};
            context.beforeScreenTick(minecraft -> {
                if (++ticks[0] == 1) return false; // Let the wheel's first tick latch the tap.
                if (titled(minecraft.gui.screen(), WHEEL)) SceneInput.click(minecraft, 407, 220);
                if (minecraft.gui.screen() == null || !minecraft.gui.screen().getTitle().getString().equals("Dev Panel")) return false;
                SceneInput.type(minecraft, tab);
                SceneInput.key(minecraft, InputConstants.KEY_RETURN);
                SceneFrame.pointAt(minecraft, -100, -100);
                context.pointer(-100, -100);
                return true;
            });
        }

        void restore(SceneContext context) {
            Minecraft minecraft = context.minecraft();
            close(minecraft);
            quiet(minecraft);
            context.camera(SceneWorld.YAW, SceneWorld.PITCH);
            context.onServer(server -> {
                if (!partner.isRemoved()) partner.discard();
                mount.discard();
                enemy.discard();
                ServerPlayer player = StagedTamer.tamer(server);
                var storage = server.overworld().getDataStorage();
                storage.set(PartySavedData.TYPE, parties);
                storage.set(AnalyzerSavedData.TYPE, analyzer);
                storage.set(ScanSavedData.TYPE, scan);
                storage.set(DigiviceSavedData.TYPE, devices);
                player.setGameMode(gameType);
                for (int i = 0; i < inventory.size(); i++) player.getInventory().setItem(i, inventory.get(i));
                player.containerMenu.broadcastChanges();
                parties.session(player.getUUID()).sync.invalidate();
            });
            context.until(client -> client.level.getEntity(FIRST_ID) == null && client.level.getEntity(FIRST_ID + 1) == null
                    && client.level.getEntity(FIRST_ID + 2) == null);
            context.until(client -> {
                if (!ItemStack.matches(client.player.getMainHandItem(), inventory.getFirst())) return false;
                // Recall selected slot one, the only remaining temporary member. Restore the staged slot zero by key.
                clickMapping("key.digicube.party_previous");
                return true;
            });
            int[] selectionTicks = {0};
            context.until(client -> {
                if (++selectionTicks[0] < 2) return false;
                client.gameMode.useItem(client.player, InteractionHand.MAIN_HAND);
                return true;
            });
            context.until(client -> titled(client.gui.screen(), DEVICE));
            sameImage(context, "tamer/digivice_analyzer");
        }
    }

    private static DigimonEntity body(MinecraftServer server, String species, int offset, double x, double z, boolean owned) {
        ServerPlayer player = StagedTamer.tamer(server);
        DigimonEntity entity = DCEntityTypes.DIGIMON.create(player.level(), EntitySpawnReason.COMMAND);
        if (entity == null) throw new IllegalStateException("no wheel body for " + species);
        entity.setId(FIRST_ID + offset);
        entity.setUUID(UUID.nameUUIDFromBytes(("digicube scenes wheel " + species).getBytes(StandardCharsets.UTF_8)));
        entity.initializeAs(DigimonSpeciesRegistry.getOrThrow(Constants.id(species)), 14);
        entity.setCustomName(Component.literal(species.equals("agumon") ? "Ember" : species.equals("garurumon") ? "Frost" : "Target"));
        entity.setNoAi(true);
        entity.setSilent(true);
        entity.setPersistenceRequired();
        entity.snapTo(x, SceneWorld.Y, z, 0, 0);
        entity.setYHeadRot(0);
        entity.setYBodyRot(0);
        if (owned) entity.setOwner(player);
        if (!player.level().addFreshEntity(entity)) throw new IllegalStateException("wheel body rejected: " + species);
        if (owned && PartyManager.live(PartySavedData.get(server), PartySavedData.get(server).roster().get(entity.getUUID())) != entity) {
            throw new IllegalStateException("wheel body did not enter the live party: " + species);
        }
        return entity;
    }

    private static void aim(SceneContext context, int id) {
        Minecraft minecraft = context.minecraft();
        var entity = minecraft.level.getEntity(id);
        double dx = entity.getX() - minecraft.player.getX(), dz = entity.getZ() - minecraft.player.getZ();
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float pitch = (float) Math.toDegrees(Math.atan2(minecraft.player.getEyeY() - entity.getY() - entity.getBbHeight() * .5, Math.hypot(dx, dz)));
        context.camera(yaw, pitch);
    }

    private static void clickMapping(String name) {
        KeyMapping mapping = KeyMapping.get(name);
        if (mapping == null || mapping.isUnbound()) throw new IllegalStateException("missing scene key mapping " + name);
        KeyMapping.click(InputConstants.getKey(mapping.saveString()));
    }

    private static Predicate<Minecraft> server(Predicate<MinecraftServer> ready) {
        return new Predicate<>() {
            CompletableFuture<Boolean> result;
            int ticks;

            @Override public boolean test(Minecraft minecraft) {
                if (++ticks > 200) throw new IllegalStateException("wheel server state did not arrive within 200 client ticks");
                MinecraftServer server = minecraft.getSingleplayerServer();
                if (result == null) result = server.submit(() -> ready.test(server));
                if (!result.isDone()) return false;
                boolean done = result.join();
                result = null;
                return done;
            }
        };
    }

    private static boolean titled(Screen screen, String title) {
        return screen != null && screen.getTitle().getContents() instanceof TranslatableContents text && text.getKey().equals(title);
    }

    private static void close(Minecraft minecraft) {
        if (minecraft.gui.screen() == null) return;
        Screen before = minecraft.gui.screen();
        SceneInput.key(minecraft, InputConstants.KEY_ESCAPE);
        if (minecraft.gui.screen() == before) throw new IllegalStateException("scene screen did not close with Escape");
    }

    private static void showHud(Minecraft minecraft) {
        if (minecraft.gui.hud.isHidden()) minecraft.gui.hud.toggle();
    }

    private static void quiet(Minecraft minecraft) {
        if (!minecraft.gui.hud.isHidden()) minecraft.gui.hud.toggle();
        minecraft.gui.toastManager().clear();
    }

    private static void sameImage(SceneContext context, String name) {
        context.check(image -> {
            var path = context.minecraft().gameDirectory.toPath().resolve(ClientScenes.FOLDER).resolve(name + ".png");
            try (var input = Files.newInputStream(path); NativeImage before = NativeImage.read(input)) {
                if (image.getWidth() != before.getWidth() || image.getHeight() != before.getHeight()) return "restored size differs from " + name;
                int changed = 0;
                for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) {
                    if (image.getPixel(x, y) != before.getPixel(x, y)) changed++;
                }
                return changed == 0 ? null : "restored frame differs from " + name + " at " + changed + " pixels";
            } catch (IOException failure) {
                throw new IllegalStateException("could not read scene " + name, failure);
            }
        });
    }
}
