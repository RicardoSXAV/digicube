package com.digicube.fabric.client.render;

import com.digicube.client.scenes.BodyLightScene;
import com.digicube.entity.BodyLightTrack;
import com.digicube.entity.BodyLightVolume;
import com.digicube.entity.DigimonEntity;
import com.digicube.entity.MovingBlockLight;
import com.digicube.fabric.client.model.NativeGroundModel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Small local light fields belong to the client displaying them. Keep the block engine for other terrain renderers. */
public final class BodyLights {
    public interface Access {
        BodyLights digicube$bodyLights();
    }

    static final int LIMIT = 4;
    private record Source(int id, Vec3 center, int strength, double distance) {}
    private final List<Source> sources = new ArrayList<>();
    private final List<Slot> slots = new ArrayList<>();
    private BodyLightVolume.Builder builder;
    private BodyLightTerrain terrain;
    private ClientLevel level;
    private boolean active;
    private final BodyLightScene scene = BodyLightScene.create();

    static final class Slot {
        final int index;
        final BodyLightTrack track = new BodyLightTrack();
        int id;
        int dirty;

        Slot(int index) { this.index = index; }
    }

    public static BodyLights get() {
        return ((Access) Minecraft.getInstance()).digicube$bodyLights();
    }

    public static void tick(Minecraft client) {
        var lights = get();
        lights.update(client);
        if (lights.scene != null) lights.scene.tick(client);
    }

    private void update(Minecraft client) {
        if (client.level != level) {
            slots.clear();
            active = false;
            level = client.level;
        }
        if (level == null || client.isPaused()) return;
        var engine = level.getLightEngine();
        var fallback = MovingBlockLight.of(engine);
        var camera = client.gameRenderer.mainCamera().position();
        sources.clear();
        for (var entity : level.entitiesForRendering()) {
            if (!(entity instanceof DigimonEntity body) || !body.isAlive() || body.isInvisible()) continue;
            var definition = NativeGroundModel.definitions().get(body.getSpeciesId());
            if (definition == null) continue;
            Vec3 point = body.getBoundingBox().getCenter();
            int light=definition.blockLight();
            var frame=body.fledglingFrame();
            if (frame!=null && frame.shot()!=null) {
                var shot=frame.shot();
                double age=body.fledglingTime(1)-shot.time();
                if (shot.live(age)) {
                    double span=SpectralRibbons.front(shot,age)-shot.tail(age);
                    point=shot.at(shot.tail(age)+span*.66);
                    light=(int)Math.round(13*Math.sqrt(span/6));
                }
            }
            if (light<=0) continue;
            var pos = BlockPos.containing(point);
            if (!level.getChunkSource().hasChunk(pos.getX() >> 4, pos.getZ() >> 4) || level.getBlockState(pos).isSolidRender()) continue;
            sources.add(new Source(body.getId(), point, light, camera.distanceToSqr(point)));
        }

        // Retain slots by identity, even when two birds cross or swap distance order.
        if (sources.size() > LIMIT) sources.sort(Comparator.comparingDouble(Source::distance));
        int count = BodyLightTerrain.available() ? Math.min(LIMIT, sources.size()) : 0;
        active = count > 0;
        for (var slot : slots) {
            if (slot.id != 0 && find(slot.id, count) == null) {
                slot.id = 0;
                slot.dirty = 0;
                slot.track.clear();
            }
        }
        for (int i = 0; i < sources.size(); i++) {
            var source = sources.get(i);
            if (i >= count) {
                fallback.add(BlockPos.containing(source.center), source.strength);
                continue;
            }
            var slot = reserve(source.id);
            if (builder == null) builder = new BodyLightVolume.Builder();
            if (slot.track.move(builder, level.getChunkSource(), source.center, source.strength)) {
                slot.dirty |= 1 << slot.track.row();
            }
        }
        fallback.apply(engine);
    }

    private Source find(int id, int count) {
        for (int i = 0; i < count; i++) if (sources.get(i).id == id) return sources.get(i);
        return null;
    }

    private Slot reserve(int id) {
        for (var slot : slots) if (slot.id == id) return slot;
        for (var slot : slots) if (slot.id == 0) {
            slot.id = id;
            return slot;
        }
        var slot = new Slot(slots.size());
        slot.id = id;
        slots.add(slot);
        return slot;
    }

    /** Entity models and block entities such as chests use packed light instead of the terrain program. */
    public void extract(ClientLevel displayed, LevelRenderState state, float partial) {
        if (!active || level != displayed) return;
        var probe = new BlockPos.MutableBlockPos();
        for (var entity : state.entityRenderStates) {
            probe.set(entity.x, entity.y + entity.eyeHeight, entity.z);
            entity.lightCoords = illuminate(entity.lightCoords, probe, partial);
        }
        for (var block : state.blockEntityRenderStates) {
            block.lightCoords = illuminate(block.lightCoords, block.blockPos, partial);
        }
    }

    public int illuminate(int packed, BlockPos at, float partial) {
        int block = LightCoordsUtil.smoothBlock(packed);
        if (block >= 240) return packed;
        for (var slot : slots) if (slot.id != 0) block = Math.max(block, Math.round(16 * slot.track.cell(at, partial)));
        return LightCoordsUtil.smoothPack(block, LightCoordsUtil.smoothSky(packed));
    }

    public void beginFrame() {
        Minecraft client = Minecraft.getInstance();
        if (!active || level != client.level) return;
        if (terrain == null) terrain = new BodyLightTerrain(scene);
        if (scene == null || scene.beginFrame()) terrain.begin(slots, client.getDeltaTracker().getGameTimeDeltaPartialTick(false));
    }

    public BodyLightTerrain terrain() { return terrain; }

    public void endFrame() {
        if (terrain != null) terrain.end();
        if (scene != null) scene.endFrame();
    }

    public void close() {
        if (terrain != null) terrain.close();
        terrain = null;
        slots.clear();
        level = null;
    }
}
