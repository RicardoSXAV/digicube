package com.digicube.client.scenes;

import com.digicube.Constants;
import com.digicube.fabric.client.render.AfterWaterEffects;
import com.digicube.mixin.MixinEvolutionRenderType;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.SubmitNodeCollection;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.feature.CustomFeatureRenderer;
import net.minecraft.client.renderer.feature.FeatureRendererType;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.feature.phase.FeatureRenderPhase;
import net.minecraft.client.renderer.feature.phase.SimpleFeatureRenderPhase;
import net.minecraft.client.renderer.feature.phase.TranslucentFeatureRenderPhase;
import net.minecraft.client.renderer.feature.submit.SubmitNode;
import net.minecraft.client.renderer.feature.submit.TranslucentSubmit;
import net.minecraft.client.renderer.rendertype.OutputTarget;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Opt-in observations of transformed submit routing; all collectors and render setups are disposable. */
final class ClientSubmitRoutingDiagnostics {
    private static final List<String> REQUIRED = List.of(
            "public/custom/OUTLINE/matching", "public/custom/TRANSLUCENT/matching", "public/custom/SOLID/matching",
            "public/model/TRANSLUCENT/matching", "public/model/SOLID/matching",
            "public/custom/OUTLINE/ordinary", "public/custom/TRANSLUCENT/ordinary", "public/custom/SOLID/ordinary",
            "public/model/TRANSLUCENT/ordinary", "public/model/SOLID/ordinary",
            "public/custom/OUTLINE/same-name", "public/custom/TRANSLUCENT/same-name", "public/custom/SOLID/same-name",
            "public/model/TRANSLUCENT/same-name", "public/model/SOLID/same-name",
            "wrapper/model/true", "wrapper/custom/true", "wrapper/model/false", "wrapper/custom/false",
            "wrapper/model/wrong-kind", "wrapper/custom/wrong-kind", "wrapper/original-failure/true", "wrapper/original-failure/false",
            "orders/cleanup-cycle/0", "orders/cleanup-cycle/1", "orders/translucent-distance", "orders/consumer-failure-discard");
    private final Set<String> cases = new LinkedHashSet<>();
    private final OutputTarget impostor = new OutputTarget("digicube_after_water", () -> {
        throw new IllegalStateException("diagnostic output target must never be resolved");
    });
    private final Method modelHook = hook("digicube$modelAfterWater", TranslucentFeatureRenderPhase.class, TranslucentSubmit.class);
    private final Method customHook = hook("digicube$geometryAfterWater", SimpleFeatureRenderPhase.class, SubmitNode.class);

    private enum Branch { OUTLINE, TRANSLUCENT, SOLID }
    private record Seen(FeatureRenderPhase<?> phase, SubmitNode node, boolean strict) {}

    static boolean run(Minecraft client) {
        ClientScenes.requirePresentationThread();
        try {
            require(client.level != null && client.level.tickRateManager().isFrozen(), "frozen scene world");
            require(!SharedConstants.DEBUG_SHUFFLE_MODELS, "deterministic native batching");
            long time = client.level.getGameTime();
            var pipelines = List.copyOf(RenderPipelines.getStaticPipelines());
            var fixture = new ClientSubmitRoutingDiagnostics();
            fixture.publicRoutes();
            fixture.wrappers();
            fixture.orderedDrainCycles();
            require(client.level.getGameTime() == time, "no world tick during observations");
            require(pipelines.equals(List.copyOf(RenderPipelines.getStaticPipelines())), "registered pipelines unchanged");
            require(new ArrayList<>(fixture.cases).equals(REQUIRED), "complete ordered case set");
            Constants.LOG.info("[client-submit-routing] PASS cases={} public=15 wrappers=8 order-cycles=2 distance=1 consumer-failure=1 isolated=true",
                    fixture.cases.size());
            return true;
        } catch (RuntimeException failure) {
            Constants.LOG.error("[client-submit-routing] FAIL {}", failure.toString());
            throw failure;
        }
    }

    private RenderType type(String name, Branch branch, OutputTarget target) {
        // Reuse immutable vanilla pipelines; do not register or prepare any pipeline or resolve a target.
        var pipeline = branch == Branch.SOLID ? RenderPipelines.ENTITY_CUTOUT : RenderPipelines.ENTITY_TRANSLUCENT_EMISSIVE;
        var setup = RenderSetup.builder(pipeline).setOutputTarget(target)
                .setOutline(branch == Branch.OUTLINE ? RenderSetup.OutlineProperty.IS_OUTLINE : RenderSetup.OutlineProperty.NONE);
        RenderType result = MixinEvolutionRenderType.digicube$create("digicube_submit_probe_" + name, setup.createRenderSetup());
        require(result.outputTarget() == target && result.isOutline() == (branch == Branch.OUTLINE)
                && result.hasBlending() == (branch != Branch.SOLID), "render type fixture " + name);
        require(AfterWaterEffects.afterWater(result) == (target == AfterWaterEffects.TARGET), "target identity " + name);
        return result;
    }

    private static Model<Object> model(RenderType type) {
        return new Model<>(new ModelPart(List.of(), Map.of()), ignored -> type) {
            @Override public void setupAnim(Object state) { throw new IllegalStateException("diagnostic model must not be drawn"); }
        };
    }

    private static SubmitNodeCollector.CustomGeometryRenderer geometry() {
        return new SubmitNodeCollector.CustomGeometryRenderer() {
            @Override public void render(PoseStack.Pose pose, VertexConsumer vertices) {
                throw new IllegalStateException("diagnostic geometry must not be drawn");
            }
        };
    }

    private static PoseStack pose(float z) {
        var stack = new PoseStack();
        stack.translate(2, -3, z);
        stack.scale(2, 3, 4);
        return stack;
    }

    private void publicRoutes() {
        OutputTarget[] targets = {AfterWaterEffects.TARGET, OutputTarget.MAIN_TARGET, impostor};
        String[] names = {"matching", "ordinary", "same-name"};
        for (int i = 0; i < targets.length; i++) {
            for (Branch branch : Branch.values()) {
                String name = "public/custom/" + branch + "/" + names[i];
                RenderType type = type(name, branch, targets[i]);
                var collection = new SubmitNodeCollection();
                var stack = pose(7);
                var source = stack.last();
                var matrix = new Matrix4f(source.pose());
                var normal = new Matrix3f(source.normal());
                var geometry = geometry();
                collection.submitCustomGeometry(stack, type, geometry);
                stack.translate(100, 200, 300);
                stack.scale(5, 7, 11);
                var expected = i == 0 ? collection.afterTerrain : switch (branch) {
                    case OUTLINE -> collection.outline;
                    case TRANSLUCENT -> collection.translucentCustomGeometry;
                    case SOLID -> collection.solid;
                };
                Seen seen = single(collection, expected, false);
                require(seen.node() instanceof CustomFeatureRenderer.Submit, name + " record kind");
                var submit = (CustomFeatureRenderer.Submit) seen.node();
                require(submit.renderType() == type && submit.customGeometryRenderer() == geometry, name + " original arguments");
                captured(submit.pose(), source, matrix, normal, name);
                done(name);
            }
            for (Branch branch : List.of(Branch.TRANSLUCENT, Branch.SOLID)) {
                String name = "public/model/" + branch + "/" + names[i];
                RenderType type = type(name, branch, targets[i]);
                var collection = new SubmitNodeCollection();
                var stack = pose(7);
                var source = stack.last();
                var matrix = new Matrix4f(source.pose());
                var normal = new Matrix3f(source.normal());
                var model = model(type);
                Object state = new Object();
                collection.submitModel(model, state, stack, type, 123, 456, 0xFF123456, null, 0, null);
                stack.translate(100, 200, 300);
                stack.scale(5, 7, 11);
                FeatureRenderPhase<?> expected = branch == Branch.SOLID ? collection.solid
                        : i == 0 ? collection.afterTerrain : collection.translucentModels;
                Seen seen = single(collection, expected, expected == collection.translucentModels);
                require(seen.node() instanceof ModelFeatureRenderer.Submit<?>, name + " record kind");
                var submit = (ModelFeatureRenderer.Submit<?>) seen.node();
                require(submit.renderType() == type && submit.model() == model && submit.state() == state
                        && submit.lightCoords() == 123 && submit.overlayCoords() == 456 && submit.tintedColor() == 0xFF123456
                        && submit.sprite() == null && submit.sheetedDecalPose() == null, name + " original arguments");
                captured(submit.pose(), source, matrix, normal, name);
                done(name);
            }
        }
    }

    private static void captured(PoseStack.Pose actual, PoseStack.Pose source, Matrix4f matrix, Matrix3f normal, String name) {
        require(actual != source && actual.pose().equals(matrix) && actual.normal().equals(normal), name + " captured pose");
        require(!source.pose().equals(matrix) && !source.normal().equals(normal), name + " nonvacuous source mutation");
    }

    private void wrappers() {
        for (boolean matching : new boolean[]{true, false}) {
            var type = type("wrapper_" + matching, Branch.TRANSLUCENT, matching ? AfterWaterEffects.TARGET : impostor);
            var pose = pose(9).last().copy();
            var model = new ModelFeatureRenderer.Submit<>(type, pose, model(type), new Object(), 12, 34, 56, null, null);
            var custom = new CustomFeatureRenderer.Submit(pose, type, geometry());
            wrapper("wrapper/model/" + matching, modelHook, model, pose, matching, true);
            wrapper("wrapper/custom/" + matching, customHook, custom, pose, matching, false);
        }
        // Wrong kinds must reach the original operation without inspecting any feature or distance data.
        var other = new TranslucentSubmit() {
            @Override public float distanceToCameraSq() { throw new IllegalStateException("wrong-kind distance observed"); }
            @Override public FeatureRendererType<? extends TranslucentSubmit> featureType() {
                throw new IllegalStateException("wrong-kind feature observed");
            }
        };
        wrapper("wrapper/model/wrong-kind", modelHook, other, null, false, true);
        var type = type("wrong_custom", Branch.TRANSLUCENT, AfterWaterEffects.TARGET);
        var pose = pose(9).last().copy();
        var wrongCustom = new ModelFeatureRenderer.Submit<>(type, pose, model(type), new Object(), 12, 34, 56, null, null);
        wrapper("wrapper/custom/wrong-kind", customHook, wrongCustom, pose, false, false);
        for (boolean model : new boolean[]{true, false}) {
            var collection = new SubmitNodeCollection();
            Object phase = model ? collection.translucentModels : collection.solid;
            SubmitNode node = model ? other : wrongCustom;
            var marker = new IllegalStateException("diagnostic original operation marker");
            int[] calls = {0};
            Operation<Void> original = args -> {
                calls[0]++;
                require(args.length == 2 && args[0] == phase && args[1] == node, "throwing original arguments");
                throw marker;
            };
            boolean propagated = false;
            try {
                invoke(model ? modelHook : customHook, collection, phase, node, original);
            } catch (RuntimeException failure) {
                require(failure == marker, "same original operation failure propagated");
                propagated = true;
            }
            require(propagated && calls[0] == 1 && empty(collection), "original failure neither swallowed, retried nor rerouted");
            done("wrapper/original-failure/" + model);
        }
    }

    private void wrapper(String name, Method hook, SubmitNode node, PoseStack.Pose pose, boolean matching, boolean model) {
        var collection = new SubmitNodeCollection();
        Object phase = model ? collection.translucentModels : collection.solid;
        int[] calls = {0};
        Operation<Void> original = args -> {
            require(args.length == 2 && args[0] == phase && args[1] == node, name + " original operation arguments");
            calls[0]++;
            return null;
        };
        invoke(hook, collection, phase, node, original);
        require(calls[0] == (matching ? 0 : 1), name + " exact delegation count");
        List<Seen> results = drain(collection);
        if (matching) {
            require(results.size() == 1 && results.getFirst().phase() == collection.afterTerrain
                    && results.getFirst().node() == node && !results.getFirst().strict(), name + " exact routed node");
            var actualPose = node instanceof ModelFeatureRenderer.Submit<?> submit ? submit.pose()
                    : ((CustomFeatureRenderer.Submit) node).pose();
            require(actualPose == pose, name + " exact routed pose");
        } else {
            require(results.isEmpty(), name + " no extra destination");
        }
        require(drain(collection).isEmpty(), name + " no retained node");
        done(name);
    }

    private void orderedDrainCycles() {
        var storage = new SubmitNodeStorage();
        var first = type("batch_a", Branch.TRANSLUCENT, AfterWaterEffects.TARGET);
        var second = type("batch_b", Branch.TRANSLUCENT, AfterWaterEffects.TARGET);
        var model = model(first);
        Map<SubmitNodeCollector.CustomGeometryRenderer, String> labels = new IdentityHashMap<>();
        Map<Integer, SubmitNodeCollection> previous = new java.util.HashMap<>();
        for (int cycle = 0; cycle < 2; cycle++) {
            Map<FeatureRenderPhase<?>, Integer> orders = new IdentityHashMap<>();
            for (int order : new int[]{17, -3, 0}) {
                var collection = storage.order(order);
                require(cycle == 0 ? previous.get(order) == null : collection == previous.get(order), "next cycle reuses its emptied collection");
                previous.put(order, collection);
                orders.put(collection.afterTerrain, order);
                for (String label : List.of("a1", "b1", "a2")) {
                    var geometry = geometry();
                    labels.put(geometry, label);
                    collection.submitCustomGeometry(pose(order), label.startsWith("a") ? first : second, geometry);
                }
                collection.submitModel(model, "model", pose(order), first, 1, 2, 3, null, 0, null);
            }
            var outputOrders = new ArrayList<Integer>();
            Map<Integer, List<String>> names = new java.util.HashMap<>();
            storage.drainPhases(phase -> {
                require(orders.containsKey(phase), "all ordered probes route to their own after-terrain phase");
                int order = orders.get(phase);
                phase.sortInto((node, strict) -> {
                    require(!strict, "after-terrain keeps native batch ordering");
                    outputOrders.add(order);
                    String label = node instanceof CustomFeatureRenderer.Submit custom ? labels.get(custom.customGeometryRenderer())
                            : node instanceof ModelFeatureRenderer.Submit<?> submit ? (String) submit.state() : null;
                    require(label != null, "recognized ordered node");
                    names.computeIfAbsent(order, ignored -> new ArrayList<>()).add(label);
                });
            });
            require(outputOrders.equals(List.of(-3, -3, -3, -3, 0, 0, 0, 0, 17, 17, 17, 17)), "explicit ascending order partitions");
            for (var labelsAtOrder : names.values()) {
                require(labelsAtOrder.size() == 4 && new LinkedHashSet<>(labelsAtOrder).equals(Set.of("a1", "a2", "b1", "model")),
                        "single destination for every mixed-batch node");
                require(labelsAtOrder.indexOf("a2") == labelsAtOrder.indexOf("a1") + 1, "native same-batch insertion order");
                // Neither independent batch order nor the order of distinct feature types is globally FIFO.
            }
            require(storage.getSubmitsPerOrder().size() == 3, "first drain retains newly emptied orders");
            for (var collection : storage.getSubmitsPerOrder().values()) require(empty(collection), "first drain clears every phase");
            done("orders/cleanup-cycle/" + cycle);
        }
        storage.drainPhases(phase -> { throw new IllegalStateException("empty cleanup unexpectedly emitted a phase"); });
        require(storage.getSubmitsPerOrder().isEmpty(), "empty follow-up drain removes all orders");
        require(storage.order(17) != previous.get(17) && empty(storage.order(17)), "removed order recreates an empty collection");
        storage.drainPhases(phase -> { throw new IllegalStateException("new empty order unexpectedly emitted a phase"); });
        require(storage.getSubmitsPerOrder().isEmpty(), "recreated empty order removed");
        var collection = new SubmitNodeCollection();
        var ordinary = type("distance", Branch.TRANSLUCENT, OutputTarget.MAIN_TARGET);
        var ordinaryModel = model(ordinary);
        collection.submitModel(ordinaryModel, "near", pose(1), ordinary, 1, 2, 3, null, 0, null);
        collection.submitModel(ordinaryModel, "far", pose(9), ordinary, 1, 2, 3, null, 0, null);
        var seen = drain(collection);
        require(seen.size() == 2 && seen.stream().allMatch(s -> s.phase() == collection.translucentModels && s.strict()), "native translucent phase");
        require(((ModelFeatureRenderer.Submit<?>) seen.get(0).node()).state().equals("far")
                && ((ModelFeatureRenderer.Submit<?>) seen.get(1).node()).state().equals("near"), "native back-to-front distance order");
        require(drain(collection).isEmpty(), "translucent distance entries cleared");
        done("orders/translucent-distance");
        var abandoned = new SubmitNodeCollection();
        abandoned.submitCustomGeometry(pose(1), first, geometry());
        var marker = new IllegalStateException("diagnostic output consumer marker");
        boolean propagated = false;
        try {
            abandoned.afterTerrain.sortInto((node, strict) -> { throw marker; });
        } catch (RuntimeException failure) {
            require(failure == marker, "same phase consumer failure propagated");
            propagated = true;
        }
        require(propagated && !abandoned.afterTerrain.isEmpty(), "failed sorting does not claim successful cleanup");
        // This disposable failed collector is abandoned; only successful drain cycles claim empty cleanup.
        done("orders/consumer-failure-discard");
    }

    private static Seen single(SubmitNodeCollection collection, FeatureRenderPhase<?> expected, boolean strict) {
        var seen = drain(collection);
        require(seen.size() == 1 && seen.getFirst().phase() == expected && seen.getFirst().strict() == strict, "one correct destination");
        require(drain(collection).isEmpty(), "second drain has no duplicate");
        return seen.getFirst();
    }

    private static List<Seen> drain(SubmitNodeCollection collection) {
        var result = new ArrayList<Seen>();
        for (var phase : collection.allPhases()) phase.sortInto((node, strict) -> result.add(new Seen(phase, node, strict)));
        require(empty(collection), "all phases empty after native sorting");
        return result;
    }

    private static boolean empty(SubmitNodeCollection collection) {
        return collection.allPhases().stream().allMatch(FeatureRenderPhase::isEmpty);
    }

    private static Method hook(String name, Class<?> phase, Class<?> node) {
        var methods = Arrays.stream(SubmitNodeCollection.class.getDeclaredMethods())
                .filter(method -> method.getName().contains(name) && method.getReturnType() == void.class
                        && !Modifier.isStatic(method.getModifiers())
                        && Arrays.equals(method.getParameterTypes(), new Class<?>[]{phase, node, Operation.class})).toList();
        require(methods.size() == 1, "unique transformed wrapper " + name);
        Method method = methods.getFirst();
        require(method.trySetAccessible(), "accessible transformed wrapper " + name);
        return method;
    }

    private static void invoke(Method method, Object owner, Object... args) {
        try {
            method.invoke(owner, args);
        } catch (InvocationTargetException failure) {
            Throwable cause = failure.getCause();
            if (cause instanceof RuntimeException runtime) throw runtime;
            if (cause instanceof Error error) throw error;
            throw new IllegalStateException("unexpected checked wrapper failure", cause);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("cannot invoke transformed wrapper", failure);
        }
    }

    private void done(String name) {
        require(cases.add(name), "case observed once: " + name);
        Constants.LOG.info("[client-submit-routing] case {}", name);
    }

    private static void require(boolean condition, String detail) {
        if (!condition) throw new IllegalStateException("submit routing diagnostic: " + detail);
    }
}
