package com.digicube.client.scenes;

import com.digicube.Constants;
import com.digicube.entity.CombatMarkState;
import com.digicube.fabric.client.render.BurnedVisuals;
import com.digicube.platform.Services;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.feature.CustomFeatureRenderer;
import net.minecraft.client.renderer.feature.ItemFeatureRenderer;
import net.minecraft.client.renderer.item.CuboidItemModelWrapper;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.resources.model.ModelBakery;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.sprite.SpriteGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

/** Bounded, synchronous render diagnostic; inert unless an explicit scene invokes it. */
final class ScreenFireDiagnostic {
    private ScreenFireDiagnostic() {}

    static boolean run(Minecraft minecraft) {
        ClientScenes.requirePresentationThread();
        try {
            verify(minecraft, BlockPos.containing(SceneWorld.X, SceneWorld.Y - 1, SceneWorld.Z),
                    row -> Constants.LOG.info("[client-screen-fire] case {}", row));
            Constants.LOG.info("[client-screen-fire] PASS cases=108 restoration_controls=2 gpu_draw=false");
            return true;
        } catch (RuntimeException failure) {
            Constants.LOG.error("[client-screen-fire] FAIL", failure);
            throw failure;
        }
    }

    private record Mark(String name, boolean onFire, float burn, boolean alive, Float cached,
                        boolean fireVisible, float observedBurn) {}
    private record View(String name, boolean first, boolean sleeping, boolean spectator, boolean hidden) {}
    record Row(String mark, String view, boolean blocked, boolean water, boolean activation,
               int fireLookups, int fireNodes, int fireVertices, int blockNodes, int waterNodes, int itemNodes,
               String submissionOrder, String fireGeometry) {}

    private static final List<Mark> MARKS = List.of(
            new Mark("ordinary", true, 0, true, null, true, 0),
            new Mark("positive", true, 1, true, null, false, 1),
            new Mark("last_quantum", true, 1F / CombatMarkState.BURN_UNITS, true, null, false,
                    1F / CombatMarkState.BURN_UNITS),
            new Mark("expired_still_on_fire", true, 0, true, null, true, 0),
            new Mark("expired_extinguished", false, 0, true, null, false, 0),
            new Mark("unlit_positive", false, 1, true, null, false, 1),
            new Mark("dead_cached", true, 0, false, 1F, false, 1),
            new Mark("dead_uncached", true, 0, false, null, true, 0),
            new Mark("dead_cached_unlit", false, 0, false, 1F, false, 0));
    private static final List<View> VIEWS = List.of(
            new View("first", true, false, false, false),
            new View("hidden", true, false, false, true),
            new View("third", false, false, false, false),
            new View("sleeping", true, true, false, false),
            new View("spectator", true, false, true, false),
            new View("spectator_hidden", true, false, true, true));

    /** Runs only against a frozen, loaded Fabric scenes world and returns after restoring all sampled state. */
    static void verify(Minecraft minecraft, BlockPos blockWitness, Consumer<Row> output) {
        require(minecraft.isSameThread(), "client thread required");
        LocalPlayer player = Objects.requireNonNull(minecraft.player, "local player required");
        require(minecraft.level != null && minecraft.level.tickRateManager().isFrozen(), "frozen world required");
        require(!player.isRemoved(), "removed player is unsupported");
        require(!SharedConstants.DEBUG_SHUFFLE_MODELS, "submission shuffling must be disabled");
        var block = minecraft.level.getBlockState(blockWitness);
        require(block.getRenderShape() != RenderShape.INVISIBLE && block.isViewBlocking(minecraft.level, blockWitness),
                "existing loaded opaque block witness required");
        var live = (ScreenEffectRenderer) read(field(GameRenderer.class, "screenEffectRenderer"), minecraft.gameRenderer);
        var sprites = (SpriteGetter) read(field(ScreenEffectRenderer.class, "sprites"), live);
        RenderType fireType = RenderTypes.fireScreenEffect(sprites.get(ModelBakery.FIRE_1).atlasLocation());
        RenderType blockType = RenderTypes.blockScreenEffect(minecraft.getModelManager().getBlockStateModelSet()
                .getParticleMaterial(block).sprite().atlasLocation());
        RenderType waterType = RenderTypes.blockScreenEffect(Identifier.withDefaultNamespace("textures/misc/underwater.png"));
        ItemStack item = new ItemStack(Items.TOTEM_OF_UNDYING);
        Object itemModel = minecraft.getModelManager().getItemModel(Objects.requireNonNull(item.get(DataComponents.ITEM_MODEL)));
        require(itemModel.getClass() == CuboidItemModelWrapper.class && !item.hasFoil()
                        && ((List<?>) read(field(CuboidItemModelWrapper.class, "tints"), itemModel)).isEmpty(),
                "active-item coverage requires the exact untinted, nonfoil cuboid model path");
        List<Row> rows = new ArrayList<>();
        try (State state = new State(minecraft, player)) {
            for (Mark mark : MARKS) {
                for (View view : VIEWS) {
                    // Both the isolated-fire case and a simultaneous BLOCK/WATER/item control case are required.
                    rows.add(run(minecraft, sprites, state, blockWitness, mark, view, false, false, false,
                            fireType, blockType, waterType));
                    rows.add(run(minecraft, sprites, state, blockWitness, mark, view, true, true, true,
                            fireType, blockType, waterType));
                }
            }
        }
        failureControls(minecraft, sprites, blockWitness, fireType, blockType, waterType);
        // Logging and the caller's render happen only after every live value has been restored.
        rows.forEach(output);
    }

    private static Row run(Minecraft minecraft, SpriteGetter sprites, State state, BlockPos blockWitness,
                           Mark mark, View view, boolean blocked, boolean water, boolean activation,
                           RenderType fireType, RenderType blockType, RenderType waterType) {
        state.stage(mark, view, blockWitness, blocked, water);
        require(state.player.isOnFire() == mark.onFire, "on-fire input did not reach the real player");
        require(state.player.isAlive() == mark.alive, "alive input did not reach the real player");
        require(state.player.isSpectator() == view.spectator, "spectator input did not reach the real player");
        require(state.player.isEyeInFluid(FluidTags.WATER) == water, "water input did not reach the real tracker");
        require(Float.compare(BurnedVisuals.burn(state.player), mark.observedBurn) == 0, "real Burn readout differs");
        int[] lookups = {0};
        ScreenEffectRenderer renderer = new ScreenEffectRenderer(minecraft, id -> {
            if (id.equals(ModelBakery.FIRE_1)) lookups[0]++;
            return sprites.get(id);
        });
        if (activation) renderer.displayItemActivation(new ItemStack(Items.TOTEM_OF_UNDYING), RandomSource.create(0L));
        TraceStorage storage = new TraceStorage(fireType, blockType, waterType, false);
        submit(renderer, view, storage, false);
        int[] counts = new int[5]; // Fire nodes, fire vertices, block nodes, water nodes, item nodes.
        List<String> geometry = new ArrayList<>();
        storage.drainPhases(phase -> phase.sortInto((node, strictlyOrdered) -> {
            if (node instanceof CustomFeatureRenderer.Submit custom) {
                Captured original = storage.custom.stream().filter(value -> value.callback == custom.customGeometryRenderer())
                        .findFirst().orElseThrow(() -> new IllegalStateException("custom callback was replaced"));
                require(original.pose.pose().equals(custom.pose().pose()) && original.type == custom.renderType(),
                        "custom pose or render type changed during delegation");
                if (custom.renderType() == fireType) {
                    counts[0]++;
                    Vertices vertices = new Vertices();
                    custom.customGeometryRenderer().render(custom.pose(), vertices);
                    counts[1] += vertices.count;
                    geometry.add(vertices.signature());
                } else if (custom.renderType() == blockType) counts[2]++;
                else if (custom.renderType() == waterType) counts[3]++;
                else throw new IllegalStateException("unexpected custom submission " + custom.renderType());
            } else if (node instanceof ItemFeatureRenderer.Submit) counts[4]++;
            else throw new IllegalStateException("unexpected feature submission " + node.getClass().getName());
        }));
        boolean overlay = view.first && !view.sleeping;
        int fire = overlay && !view.spectator && mark.fireVisible ? 1 : 0;
        int expectedBlock = overlay && blocked ? 1 : 0;
        int expectedWater = overlay && !view.spectator && water ? 1 : 0;
        require(lookups[0] == fire && counts[0] == fire && counts[1] == fire * 8,
                mark.name + "/" + view.name + " fire lookup/node/vertex mismatch");
        require(counts[2] == expectedBlock && counts[3] == expectedWater,
                mark.name + "/" + view.name + " independent block/water mismatch");
        require((counts[4] > 0) == (activation && !view.hidden), "independent item activation mismatch");
        List<String> expectedOrder = new ArrayList<>();
        if (expectedBlock > 0) expectedOrder.add("block");
        if (expectedWater > 0) expectedOrder.add("water");
        if (fire > 0) expectedOrder.add("fire");
        if (activation && !view.hidden) expectedOrder.add("item");
        require(storage.order.equals(expectedOrder), "actual collector submission order differs");
        return new Row(mark.name, view.name, blocked, water, activation,
                lookups[0], counts[0], counts[1], counts[2], counts[3], counts[4],
                String.join(">", storage.order), String.join("|", geometry));
    }

    private static void submit(ScreenEffectRenderer renderer, View view, TraceStorage storage, boolean failAfter) {
        var lights = RenderSystem.getShaderLights();
        try {
            renderer.submit(view.first, view.sleeping, .5F, storage, view.hidden);
            if (failAfter) throw new ProbeFailure();
        } finally {
            // The actual item path changes this exact reference; no lighting buffer is created or written here.
            RenderSystem.setShaderLights(lights);
            require(RenderSystem.getShaderLights() == lights, "shader lights were not restored by identity");
        }
    }

    private static void failureControls(Minecraft minecraft, SpriteGetter sprites, BlockPos witness,
                                        RenderType fireType, RenderType blockType, RenderType waterType) {
        for (int fault = 0; fault < 2; fault++) {
            var lights = RenderSystem.getShaderLights();
            boolean caught = false;
            TraceStorage storage = new TraceStorage(fireType, blockType, waterType, fault == 0);
            try (State state = new State(minecraft, minecraft.player)) {
                View view = new View("failure", false, false, false, false);
                state.stage(MARKS.get(1), view, witness, false, false);
                ScreenEffectRenderer renderer = new ScreenEffectRenderer(minecraft, sprites);
                renderer.displayItemActivation(new ItemStack(Items.TOTEM_OF_UNDYING), RandomSource.create(0L));
                submit(renderer, view, storage, fault == 1);
            } catch (ProbeFailure expected) {
                require(expected.getSuppressed().length == 0, "state restoration failed during injected failure");
                caught = true;
            }
            require(caught && storage.order.equals(List.of("item")), "injected failure missed actual item submission");
            require(RenderSystem.getShaderLights() == lights, "failure changed the shader-lights reference");
        }
    }

    private static final class ProbeFailure extends RuntimeException {}
    private record Captured(PoseStack.Pose pose, RenderType type, SubmitNodeCollector.CustomGeometryRenderer callback) {}

    /** Records invocation order before delegating every original argument into a private real storage. */
    private static final class TraceStorage extends SubmitNodeStorage {
        final List<String> order = new ArrayList<>();
        final List<Captured> custom = new ArrayList<>();
        final RenderType fireType, blockType, waterType;
        final boolean failInItem;
        TraceStorage(RenderType fireType, RenderType blockType, RenderType waterType, boolean failInItem) {
            this.fireType = fireType;
            this.blockType = blockType;
            this.waterType = waterType;
            this.failInItem = failInItem;
        }
        @Override public void submitCustomGeometry(PoseStack pose, RenderType type,
                                                    SubmitNodeCollector.CustomGeometryRenderer callback) {
            order.add(type == fireType ? "fire" : type == blockType ? "block" : type == waterType ? "water" : "unknown");
            custom.add(new Captured(pose.last().copy(), type, callback));
            super.submitCustomGeometry(pose, type, callback);
        }
        @Override public void submitItem(PoseStack pose, ItemDisplayContext context, int light, int overlay,
                                          int outline, int[] tints, List<BakedQuad> quads, ItemStackRenderState.FoilType foil) {
            order.add("item");
            super.submitItem(pose, context, light, overlay, outline, tints, quads, foil);
            if (failInItem) throw new ProbeFailure();
        }
    }

    private static final class State implements AutoCloseable {
        final LocalPlayer player;
        final List<Saved> values = new ArrayList<>();
        final Slot<Byte> flags;
        /** The player's two mark readouts as this client holds them ({@link com.digicube.entity.CombatMarkStore}). */
        final int marks, marks2;
        final Slot<Float> health;
        final Map<Integer, Float> last;
        final boolean hadLast;
        final Float oldLast;
        final Object waterTracker;
        final Field eyesInside;
        final PlayerInfo playerInfo;
        final Field gameMode = field(PlayerInfo.class, "gameMode");
        final Field position = field(Entity.class, "position");
        final Field fireTicks = field(Entity.class, "remainingFireTicks");
        final Vec3 originalPosition;
        final boolean originalDirty;
        final boolean originalNoPhysics;

        @SuppressWarnings("unchecked")
        State(Minecraft minecraft, LocalPlayer player) {
            this.player = player;
            // Discover and validate every field before the first mutation.
            flags = slot(player, Entity.class, "DATA_SHARED_FLAGS_ID");
            marks = ((CombatMarkState) player).digicube$marks();
            marks2 = ((CombatMarkState) player).digicube$marks2();
            health = slot(player, LivingEntity.class, "DATA_HEALTH_ID");
            originalDirty = player.getEntityData().isDirty();
            originalNoPhysics = player.noPhysics;
            last = (Map<Integer, Float>) read(field(BurnedVisuals.class, "LAST"), null);
            hadLast = last.containsKey(player.getId());
            oldLast = last.get(player.getId());
            Object fluid = read(field(Entity.class, "fluidInteraction"), player);
            Map<?, ?> trackers = (Map<?, ?>) read(field(fluid.getClass(), "trackerByFluid"), fluid);
            waterTracker = Objects.requireNonNull(trackers.get(FluidTags.WATER), "water tracker required");
            eyesInside = field(waterTracker.getClass(), "eyesInside");
            Field cachedInfo = field(AbstractClientPlayer.class, "playerInfo");
            PlayerInfo cached = (PlayerInfo) read(cachedInfo, player);
            playerInfo = cached != null ? cached : Objects.requireNonNull(minecraft.getConnection(), "connection required")
                    .getPlayerInfo(player.getUUID());
            require(playerInfo != null, "player info required");
            save(cachedInfo, player);
            save(gameMode, playerInfo);
            save(position, player);
            save(fireTicks, player);
            save(eyesInside, waterTracker);
            originalPosition = (Vec3) read(position, player);
            write(cachedInfo, player, playerInfo);
        }

        void save(Field field, Object owner) { values.add(new Saved(field, owner, read(field, owner))); }

        void stage(Mark mark, View view, BlockPos witness, boolean blocked, boolean water) {
            flags.item.setValue((byte) ((flags.original & ~1) | (mark.onFire ? 1 : 0)));
            Services.PLATFORM.combatMarks().set(player, marks, (marks2 & ~(CombatMarkState.BURN_UNITS << 8))
                    | CombatMarkState.pack2(0, false, mark.burn));
            health.item.setValue(mark.alive ? Math.max(1F, health.original) : 0F);
            write(fireTicks, player, 0); // Client synchronized flag, without remaining-fire fallback.
            write(gameMode, playerInfo, view.spectator ? GameType.SPECTATOR : GameType.SURVIVAL);
            write(eyesInside, waterTracker, water);
            // No movement API or tick runs while only the position read by this renderer is staged.
            write(position, player, blocked ? new Vec3(witness.getX() + .5,
                    witness.getY() + .5 - player.getEyeHeight(), witness.getZ() + .5) : originalPosition);
            player.noPhysics = !blocked;
            if (mark.cached == null) last.remove(player.getId());
            else last.put(player.getId(), mark.cached);
        }

        @Override public void close() {
            // Field handles have already been made accessible; restore all fields even if one restoration fails.
            RuntimeException failure = null;
            for (int i = values.size() - 1; i >= 0; i--) {
                Saved saved = values.get(i);
                try { write(saved.field, saved.owner, saved.value); }
                catch (RuntimeException problem) { if (failure == null) failure = problem; else failure.addSuppressed(problem); }
            }
            flags.restore();
            Services.PLATFORM.combatMarks().set(player, marks, marks2);
            health.restore();
            player.noPhysics = originalNoPhysics;
            if (hadLast) last.put(player.getId(), oldLast); else last.remove(player.getId());
            if (failure != null) throw failure;
            flags.verify();
            require(((CombatMarkState) player).digicube$marks() == marks
                    && ((CombatMarkState) player).digicube$marks2() == marks2, "mark readout restoration failed");
            health.verify();
            require(player.getEntityData().isDirty() == originalDirty, "aggregate entity-data dirtiness changed");
            require(player.noPhysics == originalNoPhysics, "noPhysics restoration failed");
            require(last.containsKey(player.getId()) == hadLast && Objects.equals(last.get(player.getId()), oldLast),
                    "cached Burn restoration failed");
            for (Saved saved : values)
                require(Objects.equals(read(saved.field, saved.owner), saved.value), "field restoration failed: " + saved.field);
        }
    }

    private record Saved(Field field, Object owner, Object value) {}

    private static final class Slot<T> {
        final SynchedEntityData.DataItem<T> item;
        final T original;
        final boolean dirty;
        Slot(SynchedEntityData.DataItem<T> item) {
            this.item = item;
            original = item.getValue();
            dirty = item.isDirty();
        }
        void restore() {
            item.setValue(original);
        }
        void verify() {
            require(Objects.equals(item.getValue(), original), "data-item value restoration failed");
            require(item.isDirty() == dirty, "data-item dirtiness changed");
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> Slot<T> slot(LocalPlayer player, Class<?> owner, String name) {
        EntityDataAccessor<T> accessor = (EntityDataAccessor<T>) read(field(owner, name), null);
        var items = (SynchedEntityData.DataItem<?>[]) read(field(SynchedEntityData.class, "itemsById"), player.getEntityData());
        var item = (SynchedEntityData.DataItem<T>) items[accessor.id()];
        require(item.getAccessor().equals(accessor), "tracked field identity differs: " + name);
        return new Slot<>(item);
    }

    /** Executes vanilla custom geometry on the CPU; no GPU buffer, render pass or collector is shared. */
    private static final class Vertices implements VertexConsumer {
        int count;
        final List<Vertex> values = new ArrayList<>();
        private static final class Vertex {
            final float x, y, z;
            float u, v;
            int color;
            Vertex(float x, float y, float z) { this.x = x; this.y = y; this.z = z; }
            String signature() {
                return Float.toHexString(x) + "," + Float.toHexString(y) + "," + Float.toHexString(z) + ","
                        + Float.toHexString(u) + "," + Float.toHexString(v) + "," + Integer.toHexString(color);
            }
        }
        public VertexConsumer addVertex(float x, float y, float z) {
            require(Float.isFinite(x) && Float.isFinite(y) && Float.isFinite(z), "nonfinite fire vertex");
            count++;
            values.add(new Vertex(x, y, z));
            return this;
        }
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            return setColor(alpha << 24 | red << 16 | green << 8 | blue);
        }
        public VertexConsumer setColor(int color) { values.getLast().color = color; return this; }
        public VertexConsumer setUv(float u, float v) {
            require(Float.isFinite(u) && Float.isFinite(v), "nonfinite fire UV");
            values.getLast().u = u; values.getLast().v = v; return this;
        }
        public VertexConsumer setUv1(int u, int v) { throw new IllegalStateException("unexpected overlay data"); }
        public VertexConsumer setUv2(int u, int v) { throw new IllegalStateException("unexpected light data"); }
        public VertexConsumer setNormal(float x, float y, float z) { throw new IllegalStateException("unexpected normal"); }
        public VertexConsumer setLineWidth(float width) { throw new IllegalStateException("unexpected line width"); }
        String signature() { return String.join(";", values.stream().map(Vertex::signature).toList()); }
    }

    private static Field field(Class<?> owner, String name) {
        try {
            Field field = owner.getDeclaredField(name);
            field.setAccessible(true);
            return field;
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("diagnostic field unavailable: " + owner.getName() + "." + name, failure);
        }
    }
    private static Object read(Field field, Object owner) {
        try { return field.get(owner); }
        catch (IllegalAccessException failure) { throw new IllegalStateException(failure); }
    }
    private static void write(Field field, Object owner, Object value) {
        try { field.set(owner, value); }
        catch (IllegalAccessException failure) { throw new IllegalStateException(failure); }
    }
    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
