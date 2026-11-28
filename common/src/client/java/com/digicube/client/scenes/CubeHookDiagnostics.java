package com.digicube.client.scenes;

import com.digicube.Constants;
import com.digicube.fabric.client.model.NativeCube;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.core.Direction;
import org.joml.Vector3f;

import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

/** Opt-in CPU observations through transformed Cube.compile; every mutable fixture is disposable. */
final class CubeHookDiagnostics {
    private static final int COLOR = 0xA13579BD;
    private static final int LIGHT = 0x12345678;
    private static final int OVERLAY = 0x24681357;
    private static final String COMPILE_DESCRIPTOR =
            "(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V";
    private static final String CALLBACK_DESCRIPTOR =
            "(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;Lcom/mojang/blaze3d/vertex/VertexConsumer;IIILorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;)V";

    private final Field flag;
    private final CubeFrame callback;
    private int cases;

    private record CubeFrame(String method, String descriptor) {}
    private record VertexBits(int x, int y, int z, int color, int u, int v,
                              int overlay, int light, int nx, int ny, int nz) {}
    private record Emission(VertexBits data, List<CubeFrame> path) {}

    private CubeHookDiagnostics() {
        require(NativeCube.class.isAssignableFrom(ModelPart.Cube.class), "transformed NativeCube interface");
        var flags = Arrays.stream(ModelPart.Cube.class.getDeclaredFields())
                .filter(field -> field.getName().equals("digicube$native") || field.getName().endsWith("$digicube$native"))
                .toList();
        require(flags.size() == 1, "one native instance flag");
        flag = flags.getFirst();
        require(flag.getType() == boolean.class && !Modifier.isStatic(flag.getModifiers()), "boolean instance flag");
        require(flag.trySetAccessible(), "read-only flag observation available");
        var setters = Arrays.stream(ModelPart.Cube.class.getDeclaredMethods())
                .filter(method -> method.getName().equals("digicube$markNative"))
                .toList();
        require(setters.size() == 1 && descriptor(setters.getFirst()).equals("()V")
                && Modifier.isPublic(setters.getFirst().getModifiers())
                && !Modifier.isStatic(setters.getFirst().getModifiers()), "one public marker implementation");
        var callbacks = Arrays.stream(ModelPart.Cube.class.getDeclaredMethods())
                .filter(method -> descriptor(method).equals(CALLBACK_DESCRIPTOR))
                .filter(method -> method.getName().equals("digicube$compileNative")
                        || method.getName().endsWith("$digicube$compileNative"))
                .toList();
        require(callbacks.size() == 1 && !Modifier.isStatic(callbacks.getFirst().getModifiers()), "one matching native callback");
        callback = new CubeFrame(callbacks.getFirst().getName(), CALLBACK_DESCRIPTOR);
        Constants.LOG.info("[client-cube-hook] structure flag={} setter=digicube$markNative()V callback={} direct-handler-invocation=false",
                flag.getName(), callback);
    }

    static boolean run(Minecraft client) {
        ClientScenes.requirePresentationThread();
        try {
            require(client.level != null && client.level.tickRateManager().isFrozen(), "frozen scene world");
            long time = client.level.getGameTime();
            var fixture = new CubeHookDiagnostics();
            fixture.affineCases();
            fixture.boxAndEmptyCases();
            fixture.consumerFailure(false);
            fixture.consumerFailure(true);
            fixture.reusedCollector();
            require(fixture.cases == 19, "complete declared case set");
            require(client.level.getGameTime() == time, "no world tick during observations");
            Constants.LOG.info("[client-cube-hook] PASS cases={} affine=12 box=2 empty=2 consumer-failure=2 collector-reuse=1 cpu-only=true",
                    fixture.cases);
            return true;
        } catch (RuntimeException failure) {
            Constants.LOG.error("[client-cube-hook] FAIL {}", failure.toString());
            throw failure;
        }
    }

    private void affineCases() {
        for (int poseKind = 0; poseKind < 3; poseKind++) {
            String name = switch (poseKind) { case 0 -> "identity"; case 1 -> "translation"; default -> "mirrored-nonuniform"; };
            var cube = authoredCube();
            require(!marked(cube), name + " new cube starts unmarked");
            List<VertexBits> ordinary = observe(name + "/ordinary", cube, pose(poseKind), false, 8);
            if (poseKind == 0) require(ordinary.equals(identityExpected()), "explicit identity positions, normals, UVs and packed arguments");
            marker(cube).digicube$markNative();
            require(marked(cube), name + " first marker persists");
            List<VertexBits> first = observe(name + "/marked", cube, pose(poseKind), true, 8);
            require(first.equals(ordinary), name + " marked output equals actual ordinary output");
            marker(cube).digicube$markNative();
            require(marked(cube), name + " repeated marker remains true");
            require(observe(name + "/marked-again", cube, pose(poseKind), true, 8).equals(first), name + " repeated marker is idempotent");
            var fresh = authoredCube();
            require(!marked(fresh), name + " other instance remains unmarked");
            require(observe(name + "/fresh-ordinary", fresh, pose(poseKind), false, 8).equals(ordinary), name + " per-instance fallback");
        }
    }

    private void boxAndEmptyCases() {
        var box = cube(Set.of(Direction.values()));
        var ordinary = observe("constructor-box/ordinary", box, pose(0), false, 24);
        marker(box).digicube$markNative();
        require(observe("constructor-box/marked", box, pose(0), true, 24).equals(ordinary), "ordinary constructor polygons remain equivalent when marked");
        var empty = cube(Set.of());
        observe("empty/ordinary", empty, pose(2), false, 0);
        marker(empty).digicube$markNative();
        observe("empty/marked", empty, pose(2), true, 0);
    }

    private List<VertexBits> observe(String name, ModelPart.Cube cube, PoseStack stack, boolean nativePath, int count) {
        var collector = new Capture(0, null);
        invoke(cube, stack, collector, COLOR, LIGHT, OVERLAY);
        require(collector.seen.size() == count, name + " vertex count");
        verifyPaths(name, collector, nativePath);
        require(marked(cube) == nativePath, name + " marker unchanged by compile");
        List<VertexBits> data = collector.seen.stream().map(Emission::data).toList();
        record(name, nativePath, collector);
        return data;
    }

    private void consumerFailure(boolean nativePath) {
        var cube = authoredCube();
        if (nativePath) marker(cube).digicube$markNative();
        var sentinel = new IllegalStateException("deliberate isolated consumer failure");
        var collector = new Capture(3, sentinel);
        RuntimeException caught = null;
        try {
            invoke(cube, pose(2), collector, COLOR, LIGHT, OVERLAY);
        } catch (RuntimeException failure) {
            caught = failure;
        }
        require(caught == sentinel, "exact consumer exception propagates");
        require(collector.seen.size() == 3, "no retry or emission after consumer failure");
        require(marked(cube) == nativePath, "consumer failure leaves marker unchanged");
        verifyPaths("consumer-failure", collector, nativePath);
        record("consumer-failure/" + nativePath, nativePath, collector);
    }

    private void reusedCollector() {
        var cube = authoredCube();
        marker(cube).digicube$markNative();
        var collector = new Capture(0, null);
        var stack = pose(1);
        invoke(cube, stack, collector, COLOR, LIGHT, OVERLAY);
        var first = List.copyOf(collector.seen);
        invoke(cube, stack, collector, ~COLOR, ~LIGHT, ~OVERLAY);
        require(collector.seen.size() == 16 && collector.seen.subList(0, 8).equals(first), "collector append preserves first invocation");
        for (int index = 0; index < 8; index++) {
            VertexBits a = first.get(index).data();
            VertexBits b = collector.seen.get(index + 8).data();
            require(b.equals(new VertexBits(a.x(), a.y(), a.z(), ~COLOR, a.u(), a.v(), ~OVERLAY, ~LIGHT, a.nx(), a.ny(), a.nz())),
                    "second invocation forwards current packed arguments");
        }
        verifyPaths("collector-reuse", collector, true);
        record("collector-reuse", true, collector);
    }

    private static void invoke(ModelPart.Cube cube, PoseStack stack, Capture collector, int color, int light, int overlay) {
        var sourcePose = stack.last();
        var beforePose = sourcePose.copy();
        var beforeNormalProbe = normalProbe(sourcePose);
        var polygonArray = cube.polygons;
        var polygons = cube.polygons.clone();
        var vertexArrays = Arrays.stream(polygons).map(ModelPart.Polygon::vertices).toList();
        var geometry = geometryBits(cube);
        try {
            cube.compile(sourcePose, collector, light, overlay, color);
        } finally {
            require(stack.last() == sourcePose && stack.isEmpty(), "caller pose identity and depth preserved");
            require(sourcePose.pose().equals(beforePose.pose()) && sourcePose.normal().equals(beforePose.normal()), "caller pose matrices preserved");
            require(normalProbe(sourcePose).equals(beforeNormalProbe), "caller normal-trust behavior preserved");
            require(cube.polygons == polygonArray && Arrays.equals(cube.polygons, polygons), "polygon array and records preserved");
            for (int index = 0; index < polygons.length; index++)
                require(cube.polygons[index] == polygons[index] && cube.polygons[index].vertices() == vertexArrays.get(index), "polygon and vertex-array identities preserved");
            require(geometryBits(cube).equals(geometry), "all source vertex and normal bits preserved");
        }
    }

    private void verifyPaths(String name, Capture collector, boolean nativePath) {
        var compile = new CubeFrame("compile", COMPILE_DESCRIPTOR);
        List<CubeFrame> expected = nativePath ? List.of(callback, compile) : List.of(compile);
        for (Emission emission : collector.seen)
            require(emission.path().equals(expected), name + " exact transformed public-call path: " + emission.path());
    }

    private void record(String name, boolean nativePath, Capture collector) {
        cases++;
        Constants.LOG.info("[client-cube-hook] case={} marked={} path={} vertices={}", name, nativePath,
                collector.seen.isEmpty() ? List.of() : collector.seen.getFirst().path(), collector.seen.stream().map(Emission::data).toList());
    }

    private boolean marked(ModelPart.Cube cube) {
        try {
            return flag.getBoolean(cube);
        } catch (IllegalAccessException failure) {
            throw new IllegalStateException("cannot observe native flag", failure);
        }
    }

    private static NativeCube marker(ModelPart.Cube cube) {
        if (cube instanceof NativeCube marker) return marker;
        throw new IllegalStateException("Cube was not transformed");
    }

    private static ModelPart.Cube cube(Set<Direction> faces) {
        return new ModelPart.Cube(7, 11, 1, 2, 3, 5, 7, 11, 0, 0, 0, false, 64, 64, faces);
    }

    private static ModelPart.Cube authoredCube() {
        var cube = cube(Set.of(Direction.UP, Direction.DOWN));
        require(cube.polygons.length == 2, "two disposable polygon slots");
        cube.polygons[0] = new ModelPart.Polygon(new ModelPart.Vertex[] {
                new ModelPart.Vertex(16, 32, 48, 0.125f, 0.25f), new ModelPart.Vertex(48, 32, 48, 0.375f, 0.25f),
                new ModelPart.Vertex(48, 64, 48, 0.375f, 0.75f), new ModelPart.Vertex(16, 64, 48, 0.125f, 0.75f)
        }, new Vector3f(0.6f, 0.8f, 0));
        cube.polygons[1] = new ModelPart.Polygon(new ModelPart.Vertex[] {
                new ModelPart.Vertex(-32, 16, 0, 0.5f, 0.125f), new ModelPart.Vertex(-16, 16, 32, 0.75f, 0.125f),
                new ModelPart.Vertex(-16, 48, 32, 0.75f, 0.875f), new ModelPart.Vertex(-32, 48, 0, 0.5f, 0.875f)
        }, new Vector3f(-0.8f, 0, 0.6f));
        return cube;
    }

    private static PoseStack pose(int kind) {
        var stack = new PoseStack();
        if (kind > 0) stack.translate(2.5f, -3.25f, 0.75f);
        if (kind == 2) stack.scale(-2, 3, 0.5f);
        return stack;
    }

    private static List<VertexBits> identityExpected() {
        return List.of(bits(1, 2, 3, COLOR, 0.125f, 0.25f, OVERLAY, LIGHT, 0.6f, 0.8f, 0),
                bits(3, 2, 3, COLOR, 0.375f, 0.25f, OVERLAY, LIGHT, 0.6f, 0.8f, 0),
                bits(3, 4, 3, COLOR, 0.375f, 0.75f, OVERLAY, LIGHT, 0.6f, 0.8f, 0),
                bits(1, 4, 3, COLOR, 0.125f, 0.75f, OVERLAY, LIGHT, 0.6f, 0.8f, 0),
                bits(-2, 1, 0, COLOR, 0.5f, 0.125f, OVERLAY, LIGHT, -0.8f, 0, 0.6f),
                bits(-1, 1, 2, COLOR, 0.75f, 0.125f, OVERLAY, LIGHT, -0.8f, 0, 0.6f),
                bits(-1, 3, 2, COLOR, 0.75f, 0.875f, OVERLAY, LIGHT, -0.8f, 0, 0.6f),
                bits(-2, 3, 0, COLOR, 0.5f, 0.875f, OVERLAY, LIGHT, -0.8f, 0, 0.6f));
    }

    private static List<Integer> geometryBits(ModelPart.Cube cube) {
        var bits = new ArrayList<Integer>();
        for (var polygon : cube.polygons) {
            bits.add(Float.floatToRawIntBits(polygon.normal().x()));
            bits.add(Float.floatToRawIntBits(polygon.normal().y()));
            bits.add(Float.floatToRawIntBits(polygon.normal().z()));
            for (var vertex : polygon.vertices()) {
                bits.add(Float.floatToRawIntBits(vertex.x())); bits.add(Float.floatToRawIntBits(vertex.y())); bits.add(Float.floatToRawIntBits(vertex.z()));
                bits.add(Float.floatToRawIntBits(vertex.u())); bits.add(Float.floatToRawIntBits(vertex.v()));
            }
        }
        return List.copyOf(bits);
    }

    private static List<Integer> normalProbe(PoseStack.Pose pose) {
        var value = pose.transformNormal(2, 3, 5, new Vector3f());
        return List.of(Float.floatToRawIntBits(value.x()), Float.floatToRawIntBits(value.y()), Float.floatToRawIntBits(value.z()));
    }

    private static VertexBits bits(float x, float y, float z, int color, float u, float v, int overlay, int light, float nx, float ny, float nz) {
        return new VertexBits(Float.floatToRawIntBits(x), Float.floatToRawIntBits(y), Float.floatToRawIntBits(z), color,
                Float.floatToRawIntBits(u), Float.floatToRawIntBits(v), overlay, light,
                Float.floatToRawIntBits(nx), Float.floatToRawIntBits(ny), Float.floatToRawIntBits(nz));
    }

    private static String descriptor(Method method) {
        return MethodType.methodType(method.getReturnType(), method.getParameterTypes()).toMethodDescriptorString();
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }

    private static final class Capture implements VertexConsumer {
        private final List<Emission> seen = new ArrayList<>();
        private final StackWalker walker = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);
        private final int failAt;
        private final RuntimeException failure;

        private Capture(int failAt, RuntimeException failure) { this.failAt = failAt; this.failure = failure; }

        @Override public void addVertex(float x, float y, float z, int color, float u, float v, int overlay, int light, float nx, float ny, float nz) {
            List<CubeFrame> path = walker.walk(frames -> frames.filter(frame -> frame.getDeclaringClass() == ModelPart.Cube.class)
                    .map(frame -> new CubeFrame(frame.getMethodName(), frame.getDescriptor())).toList());
            seen.add(new Emission(bits(x, y, z, color, u, v, overlay, light, nx, ny, nz), path));
            if (failAt > 0 && seen.size() == failAt) throw failure;
        }

        private static IllegalStateException unexpected() { return new IllegalStateException("unexpected split vertex-consumer path"); }
        @Override public VertexConsumer addVertex(float x, float y, float z) { throw unexpected(); }
        @Override public VertexConsumer setColor(int r, int g, int b, int a) { throw unexpected(); }
        @Override public VertexConsumer setColor(int color) { throw unexpected(); }
        @Override public VertexConsumer setUv(float u, float v) { throw unexpected(); }
        @Override public VertexConsumer setUv1(int u, int v) { throw unexpected(); }
        @Override public VertexConsumer setUv2(int u, int v) { throw unexpected(); }
        @Override public VertexConsumer setNormal(float x, float y, float z) { throw unexpected(); }
        @Override public VertexConsumer setLineWidth(float width) { throw unexpected(); }
    }
}
