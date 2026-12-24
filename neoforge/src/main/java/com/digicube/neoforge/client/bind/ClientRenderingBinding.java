package com.digicube.neoforge.client.bind;

import com.digicube.Constants;
import com.digicube.client.HudPlacements;
import com.digicube.client.HudPlacements.Anchor;
import com.digicube.entity.DigimonEntity;
import com.digicube.fabric.client.AerialMountClient;
import com.digicube.fabric.client.ClientRegistrations;
import com.digicube.fabric.client.dev.DevClient;
import com.digicube.fabric.client.digivice.DigitamaVisuals;
import com.digicube.fabric.client.digivice.DigiviceLocator;
import com.digicube.fabric.client.digivice.RecallVisuals;
import com.digicube.fabric.client.party.PartyClient;
import com.digicube.fabric.client.party.RiderAttacks;
import com.digicube.fabric.client.party.RiderControls;
import com.digicube.fabric.client.render.BodyLightTerrain;
import com.digicube.fabric.client.render.BodyLights;
import com.digicube.fabric.client.render.BurnedVisuals;
import com.digicube.fabric.client.render.CombatMarkBadges;
import com.digicube.fabric.client.render.DroppedDigiviceRenderer;
import com.digicube.fabric.client.render.InkedVisuals;
import com.digicube.fabric.client.render.WetSurfaces;
import com.digicube.platform.Services;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.gui.GuiLayer;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.common.NeoForge;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.UnaryOperator;

/**
 * Fabric API {@code client.rendering.v1} on NeoForge: entity renderers, model layers, HUD elements and level
 * rendering ({@link com.digicube.neoforge.client.NeoForgeClientPlatformHelper} holds the render state data). Every
 * callback is the one the Fabric client registers, in its order.
 *
 * <p>Model layers and entity renderers go in from NeoForge's registration events, which read the species and the
 * {@code DC*} registries after they exist, before the first bake. HUD elements go in from
 * {@link RegisterGuiLayersEvent} right after the same vanilla layer as on Fabric, the last one nearest it. Fabric's
 * elements sit inside vanilla's own calls, so they are hidden with the HUD (F1) and, after the hotbar, in spectator
 * mode; NeoForge's added layers are not, so each one carries its anchor's condition. Level rendering runs where Fabric
 * runs it, from the client mixins {@code MixinLevelRenderer} and {@code MixinLevelExtractor} at the return of
 * {@code submitFeatures} and of {@code extract}: NeoForge's own events fire earlier, before the gizmos and the outline
 * clear.
 */
public final class ClientRenderingBinding {

    /** What {@code LevelRenderEvents.COLLECT_SUBMITS} hands a callback on Fabric. */
    @FunctionalInterface
    public interface CollectSubmits {
        void collect(LevelRenderState levelState, PoseStack poseStack, SubmitNodeCollector submitNodeCollector);
    }

    /** What runs once a frame's level is extracted. */
    @FunctionalInterface
    private interface EndExtraction {
        void extracted(ClientLevel level, LevelRenderState levelState, float partialTick);
    }

    /** The level submits, in registration order: the locator, the recall, the Digitama, the marks, wet surfaces. */
    private static final List<CollectSubmits> COLLECT_SUBMITS = new CopyOnWriteArrayList<>();
    /** The callbacks at the end of level extraction ({@code LevelExtractionEvents.END_EXTRACTION}): body lights, marks. */
    private static final List<EndExtraction> END_EXTRACTION = new CopyOnWriteArrayList<>();

    private ClientRenderingBinding() {}

    public static void init(IEventBus modBus, PartyClient party, DigiviceLocator locator, DevClient dev,
                            AerialMountClient aerialMount) {
        COLLECT_SUBMITS.add((levelState, poseStack, collector) -> locator.submit(poseStack, collector,
                levelState.cameraRenderState));
        COLLECT_SUBMITS.add((levelState, poseStack, collector) -> RecallVisuals.submit(poseStack, collector,
                levelState.cameraRenderState));
        COLLECT_SUBMITS.add((levelState, poseStack, collector) -> DigitamaVisuals.submit(poseStack, collector));
        // Asked frame by frame: the light's pipelines are made in the client's preparation, after this constructor.
        END_EXTRACTION.add((level, levelState, partialTick) -> {
            if (BodyLightTerrain.available()) BodyLights.get().extract(level, levelState, partialTick);
        });
        END_EXTRACTION.add((level, levelState, partialTick) -> CombatMarkBadges.extractRows(levelState));
        // Fabric's LevelRenderEvents.END_MAIN: this event is the last thing the main pass does.
        NeoForge.EVENT_BUS.addListener(RenderLevelStageEvent.AfterTranslucentParticles.class, event -> {
            if (BodyLightTerrain.available()) BodyLights.get().endFrame();
        });
        COLLECT_SUBMITS.add(CombatMarkBadges::submit);
        COLLECT_SUBMITS.add((levelState, poseStack, collector) -> WetSurfaces.submit(poseStack, collector,
                levelState.cameraRenderState));

        modBus.addListener(RegisterGuiLayersEvent.class, event -> {
            after(event, Anchor.CROSSHAIR, Constants.id("rider_aim"), (graphics, delta) -> RiderControls.reticle(graphics));
            replace(event, Anchor.MOUNT_HEALTH, vanilla ->
                    (graphics, delta) -> RiderAttacks.hud(graphics, delta, () -> vanilla.render(graphics, delta)));
            // Raised for the bubbles alone: the held item's name and the overlay message read the height after them.
            event.wrapLayer(VanillaGuiLayers.AIR_LEVEL, vanilla -> (graphics, delta) -> {
                var hud = Minecraft.getInstance().gui.hud;
                int height = omittedHeartsHeight();
                hud.rightHeight += height;
                vanilla.render(graphics, delta);
                hud.rightHeight -= height;
            });
            after(event, Anchor.HOTBAR, Constants.id("party"), party::draw);
            if (Services.PLATFORM.isDevelopmentEnvironment())
                after(event, Anchor.HOTBAR, Constants.id("dev_battle"), (graphics, delta) -> dev.drawBattle(graphics));
            after(event, Anchor.HOTBAR, Constants.id("aerial_mount"), aerialMount::draw);
            after(event, Anchor.MISC_OVERLAYS, Constants.id("inked_view"), (graphics, delta) -> InkedVisuals.screen(graphics, delta));
            after(event, Anchor.MISC_OVERLAYS, Constants.id("burned_view"), BurnedVisuals::screen);
        });
        modBus.addListener(EntityRenderersEvent.RegisterLayerDefinitions.class, event -> {
            for (var layer : ClientRegistrations.modelLayers())
                event.registerLayerDefinition(layer.location(), layer.definition());
        });
        modBus.addListener(EntityRenderersEvent.RegisterRenderers.class, event -> {
            for (var renderer : ClientRegistrations.entityRenderers(DroppedDigiviceRenderer::new)) renderer(event, renderer);
        });
    }

    /** Run by {@code MixinLevelRenderer} at the return of {@code submitFeatures}, where Fabric collects submits. */
    public static void collectSubmits(LevelRenderState levelState, PoseStack poseStack, SubmitNodeCollector collector) {
        for (var callback : COLLECT_SUBMITS) callback.collect(levelState, poseStack, collector);
    }

    /** Run by {@code MixinLevelExtractor} at the return of {@code extract}, where Fabric ends the extraction. */
    public static void endExtraction(ClientLevel level, LevelRenderState levelState, float partialTick) {
        for (var callback : END_EXTRACTION) callback.extracted(level, levelState, partialTick);
    }

    /** Run by {@code MixinChunkSectionsToRender} before the opaque terrain, where Fabric starts the main pass. */
    public static void startMain() {
        if (BodyLightTerrain.available()) BodyLights.get().beginFrame();
    }

    /** Draws {@code layer} right after the vanilla layer {@code anchor}, when Fabric would, and records it. */
    private static void after(RegisterGuiLayersEvent event, Anchor anchor, Identifier id, GuiLayer layer) {
        event.registerAbove(vanilla(anchor), id, (graphics, delta) -> {
            if (shown(anchor)) layer.render(graphics, delta);
        });
        HudPlacements.after(anchor, id);
    }

    /** Puts what {@code replacer} makes of the vanilla layer {@code anchor} in its place, and records it. */
    private static void replace(RegisterGuiLayersEvent event, Anchor anchor, UnaryOperator<GuiLayer> replacer) {
        event.wrapLayer(vanilla(anchor), vanilla -> {
            GuiLayer replaced = replacer.apply(vanilla);
            return (graphics, delta) -> {
                if (shown(anchor)) replaced.render(graphics, delta);
            };
        });
        HudPlacements.replacing(anchor);
    }

    /**
     * Whether vanilla draws {@code anchor} on Fabric this frame: none of them with the HUD hidden, and the item hotbar
     * (Fabric's hotbar element) not in spectator mode, where NeoForge's hotbar layer draws the spectator bar instead.
     */
    private static boolean shown(Anchor anchor) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.gui.hud.isHidden()) return false;
        return anchor != Anchor.HOTBAR || minecraft.gameMode.getPlayerMode() != GameType.SPECTATOR;
    }

    /**
     * The height of the mount hearts {@link RiderAttacks#hud} leaves out for a Digimon. Vanilla puts the air bubbles
     * above the mount's heart rows, drawn or not; NeoForge's {@code Hud} counts a row only as it draws it. The hearts
     * are those of {@code Hud.getVehicleMaxHearts}: the camera player's vehicle, at most 30, ten to a row of 10 units.
     */
    private static int omittedHeartsHeight() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || !(minecraft.player.getVehicle() instanceof DigimonEntity)
                || !(minecraft.getCameraEntity() instanceof Player player)
                || !(player.getVehicle() instanceof LivingEntity vehicle) || !vehicle.showVehicleHealth()) return 0;
        int hearts = Math.min((int) (vehicle.getMaxHealth() + 0.5F) / 2, 30);
        return (int) Math.ceil(hearts / 10.0) * 10;
    }

    private static Identifier vanilla(Anchor anchor) {
        return switch (anchor) {
            case CROSSHAIR -> VanillaGuiLayers.CROSSHAIR;
            case HOTBAR -> VanillaGuiLayers.HOTBAR;
            case MISC_OVERLAYS -> VanillaGuiLayers.CAMERA_OVERLAYS;
            case MOUNT_HEALTH -> VanillaGuiLayers.VEHICLE_HEALTH;
        };
    }

    private static <E extends Entity> void renderer(EntityRenderersEvent.RegisterRenderers event,
                                                    ClientRegistrations.Renderer<E> renderer) {
        event.registerEntityRenderer(renderer.type(), renderer.provider());
    }
}
