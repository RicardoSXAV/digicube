package com.digicube.client;

import com.digicube.Constants;
import com.digicube.dev.DumpJson;
import com.digicube.dev.DumpScenario;
import com.digicube.mixin.EntityModelSetAccessor;
import com.digicube.mixin.EntityRenderDispatcherAccessor;
import com.digicube.mixin.ParticleEngineAccessor;
import com.digicube.platform.Services;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.PoseStack;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * {@code DIGICUBE_CLIENT_SCENARIO=dump}: what DigiCube registers on the client, written as one canonical JSON
 * ({@value #FILE} in the game directory) once the title screen is up, then the client quits with
 * {@code [client-scenario] PASS dump <sha256>}. The registry dump ({@link DumpScenario}) covers what the server
 * shares with it; this one holds the client's own: key mappings, the renderer of each entity type, every model layer
 * as the hash of its baked geometry, particle providers, render pipelines and HUD placements ({@link HudPlacements}).
 * {@code MixinMinecraft} runs it at the end of each client tick, so no loader adds a hook.
 */
public final class ClientDumpScenario {

    public static final String FILE = "digicube_client_dump.json";
    private static final String NAME = System.getenv("DIGICUBE_CLIENT_SCENARIO");
    private static boolean done;

    private ClientDumpScenario() {}

    public static void tick(Minecraft minecraft) {
        if (done || !"dump".equals(NAME) || !Services.PLATFORM.isDevelopmentEnvironment()) return;
        if (minecraft.gui.overlay() != null || minecraft.gui.screen() == null) return;
        done = true;
        String verdict;
        try {
            byte[] bytes = DumpJson.write(build(minecraft)).getBytes(StandardCharsets.UTF_8);
            Path file = minecraft.gameDirectory.toPath().resolve(FILE);
            Files.write(file, bytes);
            Constants.LOG.info("[client-scenario] dump wrote {} ({} bytes)", file.toAbsolutePath().normalize(), bytes.length);
            verdict = "PASS dump " + DumpJson.sha256(bytes);
        } catch (IOException | RuntimeException failure) {
            Constants.LOG.error("[client-scenario] dump failed", failure);
            verdict = "FAIL dump " + failure;
        }
        Constants.LOG.info("[client-scenario] {}", verdict);
        minecraft.stop();
    }

    /** The whole client dump; its keys are sorted when written. */
    public static JsonObject build(Minecraft minecraft) {
        DumpJson json = new DumpJson();
        JsonObject root = new JsonObject();
        root.addProperty("format", 1);
        root.add("key_mappings", keyMappings(minecraft));
        root.add("entity_renderers", entityRenderers(minecraft));
        root.add("model_layers", modelLayers(minecraft));
        root.add("particle_providers", particleProviders(minecraft));
        root.add("render_pipelines", renderPipelines(json));
        root.add("hud", json.of(HudPlacements.all()));
        return root;
    }

    private static JsonObject keyMappings(Minecraft minecraft) {
        JsonObject keys = new JsonObject();
        for (KeyMapping key : minecraft.options.keyMappings) {
            boolean ours = key.getName().startsWith("key." + Constants.MOD_ID + ".") || ours(key.getCategory().id());
            if (!ours) continue;
            JsonObject described = new JsonObject();
            described.addProperty("category", key.getCategory().id().toString());
            described.addProperty("default", key.getDefaultKey().getName());
            keys.add(key.getName(), described);
        }
        return keys;
    }

    private static JsonObject entityRenderers(Minecraft minecraft) {
        JsonObject renderers = new JsonObject();
        ((EntityRenderDispatcherAccessor) (Object) minecraft.getEntityRenderDispatcher()).digicube$renderers().forEach((type, renderer) -> {
            Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
            if (ours(id)) renderers.addProperty(id.toString(), name(renderer.getClass()));
        });
        return renderers;
    }

    /** Each DigiCube model layer baked, as its part and cube counts and the hash of every cube's posed vertices. */
    private static JsonObject modelLayers(Minecraft minecraft) {
        JsonObject layers = new JsonObject();
        var models = minecraft.getEntityModels();
        for (ModelLayerLocation location : ((EntityModelSetAccessor) (Object) models).digicube$roots().keySet()) {
            if (!ours(location.model())) continue;
            ModelPart root = models.bakeLayer(location);
            List<String> cubes = new ArrayList<>();
            float[] matrix = new float[16];
            root.visit(new PoseStack(), (pose, path, index, cube) -> {
                StringBuilder line = new StringBuilder(path).append('#').append(index);
                pose.pose().get(matrix);
                for (float value : matrix) line.append(' ').append(value);
                for (ModelPart.Polygon polygon : cube.polygons)
                    for (ModelPart.Vertex vertex : polygon.vertices())
                        line.append(' ').append(vertex.x()).append(',').append(vertex.y()).append(',').append(vertex.z())
                                .append(',').append(vertex.u()).append(',').append(vertex.v());
                cubes.add(line.toString());
            });
            Collections.sort(cubes);
            JsonObject described = new JsonObject();
            described.addProperty("parts", root.getAllParts().size());
            described.addProperty("cubes", cubes.size());
            described.addProperty("sha256", DumpJson.sha256(String.join("\n", cubes)));
            layers.add(location.toString(), described);
        }
        return layers;
    }

    private static JsonObject particleProviders(Minecraft minecraft) {
        JsonObject providers = new JsonObject();
        var registered = ((ParticleEngineAccessor) (Object) minecraft.particleEngine).digicube$resources().getProviders();
        BuiltInRegistries.PARTICLE_TYPE.listElements().filter(holder -> ours(holder.key().identifier())).forEach(holder -> {
            ParticleProvider<?> provider = registeredParticleProvider(registered, holder.key().identifier(),
                    BuiltInRegistries.PARTICLE_TYPE.getId(holder.value()));
            providers.addProperty(holder.key().identifier().toString(), provider == null ? "<none>" : name(provider.getClass()));
        });
        return providers;
    }

    /** Particle resources key providers by numeric registry ID or by identifier, depending on the loader. */
    static <T> T registeredParticleProvider(Map<?, T> providers, Identifier identifier, int registryId) {
        // A primitive-key map casts Object keys to Integer, so a missing entry cannot fall back to an identifier.
        Object key = providers instanceof Int2ObjectMap<?> ? Integer.valueOf(registryId) : identifier;
        return providers.get(key);
    }

    private static JsonObject renderPipelines(DumpJson json) {
        JsonObject pipelines = new JsonObject();
        for (RenderPipeline pipeline : RenderPipelines.getStaticPipelines()) {
            if (!ours(pipeline.getLocation())) continue;
            JsonObject described = new JsonObject();
            described.add("vertex_shader", json.of(pipeline.getVertexShader()));
            described.add("fragment_shader", json.of(pipeline.getFragmentShader()));
            described.add("shader_defines", json.of(pipeline.getShaderDefines()));
            described.add("bind_group_layouts", json.of(pipeline.getBindGroupLayouts()));
            described.add("depth_stencil", json.of(pipeline.getDepthStencilState()));
            described.add("color_targets", json.of(pipeline.getColorTargetStates()));
            described.add("vertex_formats", json.of(pipeline.getVertexFormatBindings()));
            described.add("polygon_mode", json.of(pipeline.getPolygonMode()));
            described.add("topology", json.of(pipeline.getPrimitiveTopology()));
            described.addProperty("cull", pipeline.isCull());
            described.addProperty("wants_depth_texture", pipeline.wantsDepthTexture());
            pipelines.add(pipeline.getLocation().toString(), described);
        }
        return pipelines;
    }

    /** A class's name, or {@code <function>} for a lambda's hidden class, whose name changes from run to run. */
    private static String name(Class<?> type) {
        return type.isHidden() || type.isSynthetic() ? "<function>" : type.getName();
    }

    private static boolean ours(Identifier id) {
        return id != null && id.getNamespace().equals(Constants.MOD_ID);
    }
}
