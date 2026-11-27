package com.digicube.client.scenes;

import com.digicube.Constants;
import com.digicube.digivice.DigiviceRecallPayload;
import com.digicube.digivice.Digivices;
import com.digicube.fabric.client.FlightFeel;
import com.digicube.fabric.client.digivice.DigitamaVisuals;
import com.digicube.fabric.client.digivice.DigiviceArt;
import com.digicube.fabric.client.digivice.RecallFlight;
import com.digicube.fabric.client.digivice.RecallPath;
import com.digicube.fabric.client.digivice.RecallVisuals;
import com.digicube.registry.DCItems;
import com.digicube.scan.DigitamaUsePayload;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.feature.CustomFeatureRenderer;
import net.minecraft.client.renderer.feature.ItemFeatureRenderer;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEquipment;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;

/** Opt-in, synchronous observations of loaded hooks after all ordinary scene captures. */
final class ClientHookDiagnostics {
    private static final UUID TOKEN = new UUID(0, 1);
    private static final String[] FLIGHT = {"roll", "previousRoll", "fov", "previousFov", "shake"};
    private static final Set<String> REQUIRED = Set.of("camera/neutral", "camera/roll", "camera/shake", "camera/fov",
            "camera/combined", "camera/panoramic", "hud/plain", "hud/hidden", "hud/token", "hud/arrived", "hud/observer",
            "hud/replay-main", "hud/replay-off", "hud/replay-token", "hands/ordinary", "hands/recall",
            "hands/egg", "hands/both", "hands/opposite", "hands/third-person", "hands/foreign", "grip/right", "grip/left", "grip/fixed",
            "grip/foreign", "grip/non-device");
    private final Minecraft client;
    private final Set<String> observed = new LinkedHashSet<>();
    private final Map<Object, Object> recalls = map(RecallVisuals.class, "ACTIVE");
    private final Map<Object, Object> eggs = map(DigitamaVisuals.class, "ACTIVE");
    private final ItemStack device = device(TOKEN);

    private ClientHookDiagnostics(Minecraft client) { this.client = client; }

    static boolean run(Minecraft client) {
        ClientScenes.requirePresentationThread();
        try {
            new ClientHookDiagnostics(client).observe();
            return true;
        } catch (RuntimeException failure) {
            Constants.LOG.error("[client-hook-diagnostics] FAIL {}", failure.toString());
            throw failure;
        }
    }

    private void observe() {
        require(client.level != null && client.player != null && client.level.tickRateManager().isFrozen(), "frozen world");
        require(client.getCameraEntity() == client.player && client.options.getCameraType().isFirstPerson(), "local first person");
        require(client.player.isAlive() && !client.player.isSpectator() && !client.player.isInvisible()
                && !client.player.isPassenger(), "visible unmounted player");
        require(recalls.isEmpty() && eggs.isEmpty(), "no active real hand effects");
        long time = client.level.getGameTime();
        var cameraType = client.options.getCameraType();
        // The final Digispace capture keeps its screen open; these collectors do not draw or close it.
        var screen = client.gui.screen(); var overlay = client.gui.overlay();
        try (var scope = new Scope()) {
            scope.restore.add(() -> {
                client.options.setCameraType(cameraType);
                require(client.options.getCameraType() == cameraType, "camera option restored");
            });
            scope.map(recalls); scope.map(eggs); scope.map(map(DigiviceArt.class, "PIXELS"));
            for (String name : FLIGHT) scope.field(FlightFeel.class, null, name);
            scope.field(Hud.class, client.gui.hud, "lastToolHighlight");
            scope.field(Hud.class, client.gui.hud, "toolHighlightTimer");
            scope.map(map(EntityEquipment.class, get(LivingEntity.class, client.player, "equipment"), "items"));
            for (var hand : InteractionHand.values()) {
                ItemStack original = client.player.getItemInHand(hand);
                scope.restore.add(() -> {
                    client.player.setItemInHand(hand, original);
                    require(client.player.getItemInHand(hand) == original, "hand reference restored");
                });
            }
            var model = client.getEntityRenderDispatcher().getPlayerRenderer(client.player).getModel();
            for (var arm : List.of(model.leftArm, model.rightArm)) for (String name : List.of("x", "y", "z", "xRot", "yRot", "zRot",
                    "xScale", "yScale", "zScale", "visible", "skipDraw")) scope.field(ModelPart.class, arm, name);
            scope.field(ModelPart.class, model.leftSleeve, "visible"); scope.field(ModelPart.class, model.rightSleeve, "visible");
            cameras(); hud(); hands();
            require(client.level.getGameTime() == time && client.options.getCameraType() == cameraType, "time and options unchanged");
            require(observed.equals(REQUIRED), "complete case set: " + observed);
        }
        require(client.level.getGameTime() == time && client.options.getCameraType() == cameraType, "restored frame boundary");
        require(client.gui.screen() == screen && client.gui.overlay() == overlay, "screen and overlay references unchanged");
        Constants.LOG.info("[client-hook-diagnostics] PASS cases={} families=camera,hud,hands,grip restored=true", observed.size());
    }

    private Camera camera(boolean panoramic) {
        var camera = new Camera(); camera.setLevel(client.level); camera.setEntity(client.player);
        // Seed only this disposable camera; neither a client tick nor a settings change is needed.
        put(Camera.class, camera, "fovModifier", 1F); put(Camera.class, camera, "oldFovModifier", 1F);
        put(Camera.class, camera, "eyeHeight", client.player.getEyeHeight());
        put(Camera.class, camera, "eyeHeightOld", client.player.getEyeHeight());
        if (panoramic) camera.enablePanoramicMode();
        require(camera.getCameraEntityPartialTicks(DeltaTracker.ONE) == 1F, "camera partial tick");
        camera.update(DeltaTracker.ONE);
        return camera;
    }

    private void flight(float roll, float fov, float shake) {
        float[] values = {roll, roll, fov, fov, shake};
        for (int i = 0; i < FLIGHT.length; i++) put(FlightFeel.class, null, FLIGHT[i], values[i]);
    }

    private void cameras() {
        try (var age = new Scope()) {
            age.field(Entity.class, client.player, "tickCount");
            client.player.tickCount = 20;
            camerasAtAge();
        }
    }

    private void camerasAtAge() {
        flight(0, 0, 0);
        Camera neutral = camera(false);
        require(neutral.getFov() > 0, "nonzero base FOV");
        float hud = (float) invoke(Camera.class, neutral, "calculateHudFov", new Class<?>[]{float.class}, 1F);
        done("camera/neutral", "playerAge=20 partial=1 fov=" + neutral.getFov());
        String[] names = {"roll", "shake", "fov", "combined", "panoramic"};
        float[][] inputs = {{17, 0, 0}, {0, 0, .5F}, {0, .25F, 0}, {17, .25F, .5F}, {0, .25F, 0}};
        for (int i = 0; i < names.length; i++) {
            float[] input = inputs[i]; flight(input[0], input[1], input[2]);
            Camera actual = camera(i == 4);
            float[] shake = FlightFeel.shake(1);
            float yaw = shake == null ? neutral.yRot() : neutral.yRot() + shake[0];
            float pitch = shake == null ? neutral.xRot() : neutral.xRot() + shake[1];
            var expected = new Camera();
            invoke(Camera.class, expected, "setRotation", new Class<?>[]{float.class, float.class}, yaw, pitch);
            Quaternionf rotation = new Quaternionf(expected.rotation());
            if (input[0] != 0) rotation.rotateZ(input[0] * ((float) Math.PI / 180F));
            require(actual.rotation().equals(rotation) && bits(actual.yRot()) == bits(yaw) && bits(actual.xRot()) == bits(pitch), "camera orientation " + names[i]);
            require(actual.forwardVector().equals(new Vector3f(0, 0, -1).rotate(rotation))
                    && actual.upVector().equals(new Vector3f(0, 1, 0).rotate(rotation))
                    && actual.leftVector().equals(new Vector3f(-1, 0, 0).rotate(rotation)), "camera basis " + names[i]);
            float expectedFov = (i == 4 ? 90F : neutral.getFov()) * (1 + input[1]);
            require(bits(actual.getFov()) == bits(expectedFov) && actual.position().equals(neutral.position()), "camera FOV/position " + names[i]);
            require(bits((float) invoke(Camera.class, actual, "calculateHudFov", new Class<?>[]{float.class}, 1F)) == bits(hud), "HUD FOV unchanged");
            require(!actual.rotation().equals(neutral.rotation()) || bits(actual.getFov()) != bits(neutral.getFov()), "nonvacuous camera " + names[i]);
            done("camera/" + names[i], "input=" + Arrays.toString(input) + " fov=" + actual.getFov() + " rotation=" + actual.rotation());
        }
        flight(0, 0, 0);
    }

    private static ItemStack device(UUID token) {
        var stack = new ItemStack(DCItems.DIGIVICE);
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putString("digicube_device", token.toString()));
        require(token.equals(Digivices.token(stack)), "fixture token round trip");
        return stack;
    }

    private RecallVisuals recall(InteractionHand hand, boolean own, boolean full) {
        var eye = client.player.getEyePosition(1);
        var source = eye.add(0, 0, 1);
        var packet = new DigiviceRecallPayload(TOKEN, hand, client.player.getId(), new UUID(0, 2),
                client.level.dimension().identifier(), source, eye, true, 0, 0, 32);
        var effect = construct(RecallVisuals.class, new Class<?>[]{ClientLevel.class, DigiviceRecallPayload.class, boolean.class}, client.level, packet, own);
        if (full) {
            int side = (hand == InteractionHand.MAIN_HAND ? client.player.getMainArm() : client.player.getMainArm().getOpposite()) == HumanoidArm.RIGHT ? 1 : -1;
            var view = new RecallFlight.View(eye, new Quaternionf(client.gameRenderer.mainCamera().rotation()), new Matrix4f(), 1, new Quaternionf(), side);
            var rest = new Quaternionf(); var held = view.held();
            put(RecallVisuals.class, effect, "source", source); put(RecallVisuals.class, effect, "rest", rest);
            put(RecallVisuals.class, effect, "view", view); put(RecallVisuals.class, effect, "held", held);
            put(RecallVisuals.class, effect, "plan", RecallFlight.plan(packet.journey(), RecallPath.of(client.level), source, rest, source, true, view, held));
            put(RecallVisuals.class, effect, "firstPerson", true);
            require(.025F < packet.journey().departure() && .025F < packet.journey().flightAt()
                    && .025F < packet.journey().arriveAt(), "sound-free early recall");
        }
        return effect;
    }

    private int text() {
        var state = new GuiRenderState();
        invoke(Hud.class, client.gui.hud, "extractSelectedItemName", new Class<?>[]{GuiGraphicsExtractor.class},
                new GuiGraphicsExtractor(client, state, 854, 480));
        int[] count = {0}; state.forEachText(value -> count[0]++);
        return count[0];
    }

    private void highlight(ItemStack stack) {
        put(Hud.class, client.gui.hud, "lastToolHighlight", stack); put(Hud.class, client.gui.hud, "toolHighlightTimer", 20);
    }

    private void hud() {
        for (String name : List.of("plain", "hidden", "token", "arrived", "observer")) {
            recalls.clear(); var effect = recall(InteractionHand.MAIN_HAND, !name.equals("observer"), false);
            if (!name.equals("plain")) recalls.put(client.player.getId(), effect);
            if (name.equals("arrived")) put(RecallVisuals.class, effect, "arrived", true);
            var stack = name.equals("token") ? device(new UUID(0, 3)) : device;
            highlight(stack); int count = text();
            require(count == (name.equals("hidden") ? 0 : 1), "selected name " + name);
            require(get(Hud.class, client.gui.hud, "lastToolHighlight") == stack
                    && get(Hud.class, client.gui.hud, "toolHighlightTimer").equals(20), "HUD extraction preserves fields");
            done("hud/" + name, "text=" + count);
        }
        recalls.clear();
        for (String name : List.of("main", "off", "token")) {
            var hand = name.equals("off") ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
            var effect = recall(hand, true, false);
            client.player.setItemInHand(hand, name.equals("token") ? device(new UUID(0, 3)) : device);
            highlight(device);
            invoke(RecallVisuals.class, effect, "reveal", new Class<?>[]{Minecraft.class, boolean.class}, client, false);
            require(get(Hud.class, client.gui.hud, "lastToolHighlight") == (name.equals("main") ? ItemStack.EMPTY : device), "actual replay cast " + name);
            require(get(Hud.class, client.gui.hud, "toolHighlightTimer").equals(20) && get(RecallVisuals.class, effect, "arrived").equals(true), "replay state");
            done("hud/replay-" + name, "replayed=" + name.equals("main"));
        }
    }

    private void hands() {
        client.player.setItemInHand(InteractionHand.MAIN_HAND, device);
        client.player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        var renderer = new ItemInHandRenderer(client, client.getEntityRenderDispatcher(), client.getItemModelResolver());
        // This detached fixture allocates a random seed normally; it never joins the world or ticks.
        var foreign = new RemotePlayer(client.level, client.getGameProfile());
        // A new entity has no ID until one is assigned; the hand renderer seeds item models from it.
        require(client.level.getEntity(Integer.MAX_VALUE) == null && client.player.getId() != Integer.MAX_VALUE, "unused fixture ID");
        foreign.setId(Integer.MAX_VALUE);
        Output ordinary = arm(renderer, client.player, InteractionHand.MAIN_HAND);
        require(ordinary.models == 1 && ordinary.items > 0 && ordinary.custom == 0, "ordinary device hand");
        done("hands/ordinary", ordinary);
        var effect = recall(InteractionHand.MAIN_HAND, true, true); recalls.put(client.player.getId(), effect);
        Output recalled = arm(renderer, client.player, InteractionHand.MAIN_HAND);
        require(recalled.models == 1 && recalled.items == 0 && recalled.custom > 0, "recall replaces vanilla");
        require(get(RecallVisuals.class, effect, "received").equals(true) && get(RecallVisuals.class, effect, "arrived").equals(false), "real recall callback state");
        require(get(RecallVisuals.class, effect, "flightSound") == null && get(RecallVisuals.class, effect, "woke").equals(false)
                && get(RecallVisuals.class, effect, "launched").equals(false), "recall stayed before sound cues");
        done("hands/recall", recalled); recalls.clear();
        var family = Constants.id("koromon");
        var pixels = DigiviceArt.pixels(family.withPath(path -> "textures/item/digitama/" + path + ".png"));
        require(pixels != null && Arrays.stream(pixels.argb()).anyMatch(color -> color >>> 24 != 0), "actual egg texture");
        var egg = construct(DigitamaVisuals.class, new Class<?>[]{ClientLevel.class, DigitamaUsePayload.class, boolean.class},
                client.level, new DigitamaUsePayload(TOKEN, family, InteractionHand.MAIN_HAND, client.player.getId()), true);
        eggs.put(client.player.getId(), egg);
        Output broken = arm(renderer, client.player, InteractionHand.MAIN_HAND);
        require(broken.models == 1 && broken.items == 0 && broken.custom > 0, "egg replaces vanilla");
        done("hands/egg", broken);
        effect = recall(InteractionHand.MAIN_HAND, true, true); recalls.put(client.player.getId(), effect);
        Output both = arm(renderer, client.player, InteractionHand.MAIN_HAND);
        require(both.equals(recalled) && get(RecallVisuals.class, effect, "received").equals(true), "recall runs before egg submissions");
        require(get(RecallVisuals.class, effect, "arrived").equals(false) && get(RecallVisuals.class, effect, "flightSound") == null
                && get(RecallVisuals.class, effect, "woke").equals(false) && get(RecallVisuals.class, effect, "launched").equals(false), "combined recall stayed before sound cues");
        done("hands/both", both);
        // The off hand holds an ordinary stack so its control submits an item; the recall's hand guard runs after valid.
        client.player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.STONE));
        effect = recall(InteractionHand.MAIN_HAND, true, true); recalls.put(client.player.getId(), effect);
        Output opposite = arm(renderer, client.player, InteractionHand.OFF_HAND);
        require(get(RecallVisuals.class, effect, "received").equals(true) && beforeCues(effect), "wrong hand passes valid, stays before sound cues");
        recalls.clear(); eggs.clear();
        Output oppositeControl = arm(renderer, client.player, InteractionHand.OFF_HAND);
        require(oppositeControl.models == 0 && oppositeControl.items > 0 && oppositeControl.custom == 0
                && opposite.equals(oppositeControl), "nonvacuous opposite-hand control");
        client.player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        done("hands/opposite", opposite);
        // Third person: both hooks check the camera before valid, so the recall is never received.
        var cameraType = client.options.getCameraType();
        client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        effect = recall(InteractionHand.MAIN_HAND, true, true); recalls.put(client.player.getId(), effect); eggs.put(client.player.getId(), egg);
        Output third = arm(renderer, client.player, InteractionHand.MAIN_HAND);
        require(get(RecallVisuals.class, effect, "received").equals(false) && beforeCues(effect), "third-person recall not received");
        recalls.clear(); eggs.clear();
        Output thirdControl = arm(renderer, client.player, InteractionHand.MAIN_HAND);
        client.options.setCameraType(cameraType);
        require(client.options.getCameraType() == cameraType && thirdControl.models == 1 && thirdControl.items > 0
                && thirdControl.custom == 0 && third.equals(thirdControl), "nonvacuous third-person control");
        done("hands/third-person", third);
        Output foreignControl = arm(renderer, foreign, InteractionHand.MAIN_HAND);
        require(foreignControl.models == 0 && foreignControl.items > 0 && foreignControl.custom == 0, "nonvacuous foreign item control");
        effect = recall(InteractionHand.MAIN_HAND, true, true); recalls.put(client.player.getId(), effect); eggs.put(client.player.getId(), egg);
        Output foreignEffect = arm(renderer, foreign, InteractionHand.MAIN_HAND);
        require(foreignEffect.equals(foreignControl) && get(RecallVisuals.class, effect, "received").equals(false), "supplied player identity");
        done("hands/foreign", foreignEffect); recalls.clear(); eggs.clear();
        for (var context : List.of(ItemDisplayContext.FIRST_PERSON_RIGHT_HAND, ItemDisplayContext.FIRST_PERSON_LEFT_HAND, ItemDisplayContext.FIXED)) {
            Output output = collect((pose, nodes) -> renderer.renderItem(client.player, device, context, pose, nodes, LightCoordsUtil.FULL_BRIGHT));
            require(output.models == (context == ItemDisplayContext.FIXED ? 0 : 1) && output.items > 0, "grip display context");
            done("grip/" + (context == ItemDisplayContext.FIXED ? "fixed" : context == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND ? "right" : "left"), output);
        }
        Output other = collect((pose, nodes) -> renderer.renderItem(foreign, device, ItemDisplayContext.FIRST_PERSON_RIGHT_HAND, pose, nodes, LightCoordsUtil.FULL_BRIGHT));
        require(other.models == 0 && other.items > 0, "grip supplied entity"); done("grip/foreign", other);
        Output stone = collect((pose, nodes) -> renderer.renderItem(client.player, new ItemStack(Items.STONE), ItemDisplayContext.FIRST_PERSON_RIGHT_HAND, pose, nodes, LightCoordsUtil.FULL_BRIGHT));
        require(stone.models == 0 && stone.items > 0, "grip item guard"); done("grip/non-device", stone);
    }

    private Output arm(ItemInHandRenderer renderer, AbstractClientPlayer player, InteractionHand hand) {
        long time = client.level.getGameTime();
        Output output = collect((pose, nodes) -> invoke(ItemInHandRenderer.class, renderer, "submitArmWithItem",
                new Class<?>[]{AbstractClientPlayer.class, float.class, float.class, InteractionHand.class, float.class,
                        ItemStack.class, float.class, PoseStack.class, SubmitNodeCollector.class, int.class},
                player, .5F, 0F, hand, 0F, hand == InteractionHand.MAIN_HAND ? device : player.getItemInHand(hand), .25F, pose, nodes, LightCoordsUtil.FULL_BRIGHT));
        require(client.level.getGameTime() == time, "synchronous hand observation");
        return output;
    }

    private static boolean beforeCues(RecallVisuals effect) {
        return get(RecallVisuals.class, effect, "arrived").equals(false) && get(RecallVisuals.class, effect, "flightSound") == null
                && get(RecallVisuals.class, effect, "woke").equals(false) && get(RecallVisuals.class, effect, "launched").equals(false);
    }

    private record Output(int models, int items, int custom, List<String> poses) {}

    private static Output collect(BiConsumer<PoseStack, SubmitNodeStorage> render) {
        var pose = new PoseStack(); var nodes = new SubmitNodeStorage(); var before = pose.last().copy();
        render.accept(pose, nodes);
        require(pose.isEmpty() && pose.last().pose().equals(before.pose()) && pose.last().normal().equals(before.normal()), "balanced pose stack");
        int[] counts = new int[3]; var poses = new ArrayList<String>();
        nodes.drainPhases(phase -> phase.sortInto((node, ordered) -> {
            if (node instanceof ModelFeatureRenderer.Submit<?> model) { counts[0]++; poses.add("model:" + matrix(model.pose().pose())); }
            else if (node instanceof ItemFeatureRenderer.Submit item) { counts[1]++; poses.add("item:" + item.displayContext() + ":" + matrix(item.pose().pose())); }
            else if (node instanceof CustomFeatureRenderer.Submit custom) { counts[2]++; poses.add("custom:" + matrix(custom.pose().pose())); }
            else throw new IllegalStateException("unexpected hand submit " + node.getClass().getName());
        }));
        poses.sort(String::compareTo);
        return new Output(counts[0], counts[1], counts[2], List.copyOf(poses));
    }

    private static String matrix(Matrix4f matrix) {
        float[] values = matrix.get(new float[16]); int[] bits = new int[16];
        for (int i = 0; i < 16; i++) bits[i] = bits(values[i]);
        return Arrays.toString(bits);
    }

    private void done(String name, Object detail) {
        require(REQUIRED.contains(name) && observed.add(name), "unique declared case " + name);
        Constants.LOG.info("[client-hook-diagnostics] case {} {}", name, detail);
    }

    private static int bits(float value) { return Float.floatToRawIntBits(value); }
    private static void require(boolean condition, String reason) { if (!condition) throw new IllegalStateException(reason); }
    private static Field field(Class<?> owner, String name) {
        try { var field = owner.getDeclaredField(name); field.setAccessible(true); return field; }
        catch (ReflectiveOperationException failure) { throw new IllegalStateException("missing diagnostic field " + owner.getName() + "." + name, failure); }
    }
    private static Object get(Class<?> owner, Object target, String name) {
        try { return field(owner, name).get(target); }
        catch (IllegalAccessException failure) { throw new IllegalStateException("cannot read diagnostic field " + name, failure); }
    }
    private static void put(Class<?> owner, Object target, String name, Object value) {
        try { field(owner, name).set(target, value); }
        catch (IllegalAccessException failure) { throw new IllegalStateException("cannot write diagnostic field " + name, failure); }
    }
    private static Map<Object, Object> map(Class<?> owner, String name) { return map(owner, null, name); }
    @SuppressWarnings("unchecked") private static Map<Object, Object> map(Class<?> owner, Object target, String name) { return (Map<Object, Object>) get(owner, target, name); }
    private static Object invoke(Class<?> owner, Object target, String name, Class<?>[] types, Object... args) {
        try { Method method = owner.getDeclaredMethod(name, types); method.setAccessible(true); return method.invoke(target, args); }
        catch (InvocationTargetException failure) { throw new IllegalStateException("diagnostic target failed " + name, failure.getCause()); }
        catch (ReflectiveOperationException failure) { throw new IllegalStateException("missing diagnostic method " + owner.getName() + "." + name, failure); }
    }
    private static <T> T construct(Class<T> owner, Class<?>[] types, Object... args) {
        try { var constructor = owner.getDeclaredConstructor(types); constructor.setAccessible(true); return constructor.newInstance(args); }
        catch (ReflectiveOperationException failure) { throw new IllegalStateException("cannot construct diagnostic " + owner.getName(), failure); }
    }

    /** Every registered restoration is attempted even when another restoration fails. */
    private static final class Scope implements AutoCloseable {
        final List<Runnable> restore = new ArrayList<>();
        void field(Class<?> owner, Object target, String name) {
            Object original = get(owner, target, name); boolean primitive = ClientHookDiagnostics.field(owner, name).getType().isPrimitive();
            restore.add(() -> {
                put(owner, target, name, original); Object restored = get(owner, target, name);
                require(primitive ? original.equals(restored) : original == restored, "field restored " + name);
            });
        }
        void map(Map<Object, Object> values) {
            var original = new LinkedHashMap<>(values);
            restore.add(() -> {
                values.clear(); values.putAll(original);
                require(values.size() == original.size(), "map size restored");
                var before = original.entrySet().iterator(); var after = values.entrySet().iterator();
                while (before.hasNext()) { var a = before.next(); var b = after.next(); require(a.getKey() == b.getKey() && a.getValue() == b.getValue(), "map references/order restored"); }
            });
        }
        @Override public void close() {
            RuntimeException failure = null;
            for (int i = restore.size() - 1; i >= 0; i--) try { restore.get(i).run(); }
            catch (RuntimeException problem) { if (failure == null) failure = problem; else failure.addSuppressed(problem); }
            if (failure != null) throw failure;
        }
    }
}
