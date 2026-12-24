package com.digicube.fabric.client.render;

import com.digicube.Constants;
import com.digicube.client.scenes.BodyLightScene;
import com.digicube.entity.BodyLightVolume;
import com.digicube.mixin.MixinEvolutionPipelines;
import com.digicube.platform.Services;
import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.pipeline.BindGroupLayout;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import net.minecraft.client.renderer.DynamicUniformStorage;
import net.minecraft.client.renderer.RenderPipelines;

import java.nio.ByteBuffer;
import java.util.List;
import java.util.Map;

import static com.digicube.entity.BodyLightVolume.SIDE;

/** Replace only the vertex stage of the three standard terrain layers while a light is visible. */
public final class BodyLightTerrain implements AutoCloseable {
    private static final Map<RenderPipeline, RenderPipeline> PIPELINES = pipelines();

    private static Map<RenderPipeline, RenderPipeline> pipelines() {
        if (Services.PLATFORM.isModLoaded("sodium") || Services.PLATFORM.isModLoaded("iris")) return Map.of();
        return Map.of(RenderPipelines.SOLID_TERRAIN, lit(RenderPipelines.SOLID_TERRAIN),
                RenderPipelines.CUTOUT_TERRAIN, lit(RenderPipelines.CUTOUT_TERRAIN),
                RenderPipelines.TRANSLUCENT_TERRAIN, lit(RenderPipelines.TRANSLUCENT_TERRAIN));
    }

    private static RenderPipeline lit(RenderPipeline base) {
        var builder = RenderPipeline.builder().withLocation(Constants.id(base.getLocation().getPath() + "_body_light"))
                .withVertexShader(Constants.id("core/body_light")).withFragmentShader(base.getFragmentShader())
                .withColorTargetState(base.getColorTargetState()).withDepthStencilState(base.getDepthStencilState())
                .withCull(base.isCull()).withPolygonMode(base.getPolygonMode())
                .withVertexBinding(0, base.getVertexFormatBinding(0)).withPrimitiveTopology(base.getPrimitiveTopology());
        base.getShaderDefines().flags().forEach(builder::withShaderDefine);
        base.getShaderDefines().values().forEach((name, value) -> builder.withShaderDefine(name, Float.parseFloat(value)));
        base.getBindGroupLayouts().forEach(builder::withBindGroupLayout);
        builder.withBindGroupLayout(BindGroupLayout.builder().withSampler("BodyCover")
                .withUniform("BodyFields", UniformType.UNIFORM_BUFFER).build());
        return MixinEvolutionPipelines.digicube$register(builder.build());
    }

    /** Called at client setup so resource reload also validates the three programs. */
    public static boolean available() { return !PIPELINES.isEmpty(); }

    private final GpuTexture atlas = RenderSystem.getDevice().createTexture("Body light cover",
            GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, GpuFormat.R8_UNORM,
            SIDE * SIDE, SIDE * 2 * BodyLights.LIMIT, 1, 1);
    private final GpuTextureView view = RenderSystem.getDevice().createTextureView(atlas);
    private final ByteBuffer upload = ByteBuffer.allocateDirect(BodyLightVolume.SIZE);
    private final DynamicUniformStorage<Frame> frames = new DynamicUniformStorage<>("Body lights",
            16 + 48 * BodyLights.LIMIT, 1);
    private GpuBufferSlice frame;
    private final BodyLightScene scene;

    BodyLightTerrain(BodyLightScene scene) {
        this.scene = scene;
    }

    void begin(List<BodyLights.Slot> slots, float partial) {
        int active = 0;
        for (var slot : slots) {
            if (slot.id == 0) continue;
            active++;
            var track = slot.track;
            if ((slot.dirty & (1 << track.row())) != 0) upload(track.current(), 2 * slot.index + track.row());
            if (track.previousRow() != track.row() && (slot.dirty & (1 << track.previousRow())) != 0) {
                upload(track.previous(), 2 * slot.index + track.previousRow());
            }
            slot.dirty = 0;
        }
        frame = frames.writeUniform(new Frame(slots, active, partial));
    }

    private void upload(BodyLightVolume field, int row) {
        upload.clear().put(field.vertices()).flip();
        RenderSystem.getDevice().createCommandEncoder().writeToTexture(atlas, upload, 0, 0, 0, row * SIDE, SIDE * SIDE, SIDE);
    }

    /** The shader subtracts integer origins before converting to float, including at the world border. */
    private record Frame(List<BodyLights.Slot> slots, int active, float partial) implements DynamicUniformStorage.DynamicUniform {
        @Override public void write(ByteBuffer out) {
            var data = Std140Builder.intoBuffer(out).putFloat(partial).putInt(active).putVec2(0, 0);
            for (var slot : slots) {
                if (slot.id == 0) continue;
                var light = slot.track;
                var from = light.previous().origin();
                var to = light.current().origin();
                var center = light.center(partial);
                data.putIVec4(from.getX(), from.getY(), from.getZ(), (2 * slot.index + light.previousRow()) * SIDE);
                data.putIVec4(to.getX(), to.getY(), to.getZ(), (2 * slot.index + light.row()) * SIDE);
                data.putVec4((float) (center.x - to.getX()), (float) (center.y - to.getY()),
                        (float) (center.z - to.getZ()), light.strength());
            }
        }
    }

    public RenderPipeline bind(RenderPass pass, RenderPipeline original) {
        if (frame == null) return original;
        var lit = PIPELINES.get(original);
        if (lit == null) return original;
        if (scene != null) scene.bound(original);
        pass.setUniform("BodyFields", frame);
        pass.bindTexture("BodyCover", view, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
        return lit;
    }

    void end() {
        if (frame == null) return;
        frame = null;
        frames.endFrame();
    }

    @Override public void close() {
        frames.close();
        view.close();
        atlas.close();
    }
}
