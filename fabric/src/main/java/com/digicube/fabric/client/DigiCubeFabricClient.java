package com.digicube.fabric.client;

import com.digicube.Constants;
import com.digicube.fabric.client.dev.DevClient;
import com.digicube.fabric.client.evolution.EvolutionAudio;
import com.digicube.fabric.client.party.PartyClient;
import com.digicube.fabric.client.starter.StarterClient;
import com.digicube.fabric.client.model.GabumonModel;
import com.digicube.fabric.client.model.GomamonModel;
import com.digicube.fabric.client.model.KoromonModel;
import com.digicube.fabric.client.model.TsunomonModel;
import com.digicube.fabric.client.model.BubbleBlowModel;
import com.digicube.fabric.client.model.MarchingFishesModel;
import com.digicube.fabric.client.render.MarchingFishesRenderer;
import com.digicube.fabric.client.model.BlueBlasterModel;
import com.digicube.fabric.client.render.BubbleBlowRenderer;
import com.digicube.fabric.client.render.DigimonRenderer;
import com.digicube.fabric.client.render.PepperBreathRenderer;
import com.digicube.fabric.client.render.BreathAudio;
import com.digicube.fabric.client.render.HoofBeats;
import com.digicube.fabric.client.render.PawFalls;
import com.digicube.fabric.client.render.ShotAudio;
import com.digicube.fabric.client.render.SpinAudio;
import com.digicube.fabric.client.render.Stomps;
import com.digicube.fabric.client.render.SwimWake;
import com.digicube.fabric.client.render.WetSurfaces;
import com.digicube.registry.DCEntityTypes;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;

/**
 * Fabric client-only entry point. Renderers, key bindings, screens, model layers and
 * the shared client code's event handlers are registered here -- never from
 * {@link com.digicube.fabric.DigiCubeFabric}, which also runs on dedicated servers
 * where client classes do not exist.
 */
public class DigiCubeFabricClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        com.digicube.fabric.client.evolution.EvolutionRenderType.GRID.pipeline();
        com.digicube.fabric.client.render.SolidGlow.pipeline();
        var evolutionAudio = new EvolutionAudio();
        ClientTickEvents.END_CLIENT_TICK.register(evolutionAudio::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> evolutionAudio.clear(client));
        var breathAudio = new BreathAudio();
        ClientTickEvents.END_CLIENT_TICK.register(breathAudio::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> breathAudio.clear(client));
        PartyClient party = new PartyClient();
        party.init();
        new StarterClient().init();
        com.digicube.fabric.client.mode.ModeSection.init();
        com.digicube.fabric.client.mode.ModeScreenShots.init();
        new com.digicube.fabric.client.digivice.DigiviceLocator().init();
        com.digicube.fabric.client.digivice.RecallVisuals.init();
        com.digicube.fabric.client.digivice.DigitamaVisuals.init(party::openEgg);
        com.digicube.fabric.client.digivice.DigiviceCursor.init();
        new DevClient().init();
        new AerialMountClient().init();
        ClientTickEvents.END_CLIENT_TICK.register(FlightFeel::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> FlightFeel.clear(client));
        com.digicube.fabric.client.render.PixelPlaneParticle.register();
        com.digicube.fabric.client.render.InkParticle.register();
        com.digicube.fabric.client.render.InkedVisuals.init();
        com.digicube.fabric.client.render.BurnParticle.register();
        com.digicube.fabric.client.render.BurnedVisuals.init();
        com.digicube.fabric.client.render.ShockedBodies.init();
        var shotAudio = new ShotAudio();
        ClientTickEvents.END_CLIENT_TICK.register(shotAudio::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> shotAudio.clear(client));
        for (var definition : com.digicube.fabric.client.model.NativeGroundModel.definitions().values()) {
            ModelLayerRegistry.registerModelLayer(definition.layer(), definition::createLayer);
        }
        for (var species : com.digicube.digimon.DigimonSpeciesRegistry.all()) {
            // a flyer with a catalog model (and its own flight block) is drawn by it; the shared flying model is the rest's
            if (species.body().mount().map(m -> m.flight()!=null).orElse(false)
                    && !com.digicube.fabric.client.model.NativeGroundModel.definitions().containsKey(species.id())) {
                var id=species.id();
                ModelLayerRegistry.registerModelLayer(new net.minecraft.client.model.geom.ModelLayerLocation(id,"main"),
                        () -> com.digicube.fabric.client.model.NativeFlyingMountModel.createLayer(id));
            }
        }
        com.digicube.fabric.client.render.CombatMarkBadges.init();
        ClientTickEvents.END_CLIENT_TICK.register(HoofBeats::tick);
        ClientTickEvents.END_CLIENT_TICK.register(Stomps::tick);
        ClientTickEvents.END_CLIENT_TICK.register(PawFalls::tick);
        ClientTickEvents.END_CLIENT_TICK.register(SwimWake::tick);
        ClientTickEvents.END_CLIENT_TICK.register(WetSurfaces::tick);
        LevelRenderEvents.COLLECT_SUBMITS.register(context -> WetSurfaces.submit(context.poseStack(), context.submitNodeCollector(),
                context.levelState().cameraRenderState));
        ClientTickEvents.END_CLIENT_TICK.register(SpinAudio::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> SpinAudio.clear(client));
        ModelLayerRegistry.registerModelLayer(GabumonModel.LAYER, GabumonModel::createBodyLayer);
        ModelLayerRegistry.registerModelLayer(GomamonModel.LAYER, GomamonModel::createBodyLayer);
        ModelLayerRegistry.registerModelLayer(KoromonModel.LAYER, KoromonModel::createBodyLayer);
        ModelLayerRegistry.registerModelLayer(TsunomonModel.LAYER, TsunomonModel::createBodyLayer);
        ModelLayerRegistry.registerModelLayer(BubbleBlowModel.LAYER, BubbleBlowModel::createBodyLayer);
        ModelLayerRegistry.registerModelLayer(MarchingFishesModel.LAYER, MarchingFishesModel::createBodyLayer);
        var casterEffects = new java.util.LinkedHashSet<>(java.util.List.of("rock_punch_fx", "tectonic_fist_fx"));
        for (var definition : com.digicube.fabric.client.model.NativeGroundModel.definitions().values())
            if (definition.attackEffects() != null) casterEffects.add(definition.attackEffects().effect());
        for (String effect : casterEffects) {
            ModelLayerRegistry.registerModelLayer(com.digicube.fabric.client.model.NativeEffectModel.layer(effect),
                    () -> com.digicube.fabric.client.model.NativeEffectModel.createLayer(effect));
        }
        // A move's forms share one effect model: one layer each.
        var authoredEffects = new java.util.LinkedHashSet<String>();
        for(var definition:com.digicube.digimon.AuthoredAttacks.all()) if(definition.effect()!=null) authoredEffects.add(definition.effect());
        // A pounce's impact is an effect model too (a breath's flame is laid from its mesh's boxes, no layer).
        for (var attack : com.digicube.digimon.PounceAttacks.attacks()) {
            String impact = com.digicube.digimon.PounceAttacks.get(attack).impact();
            if (!impact.isEmpty()) authoredEffects.add(impact);
        }
        authoredEffects.removeAll(casterEffects);
        for (String effect : authoredEffects) {
            ModelLayerRegistry.registerModelLayer(com.digicube.fabric.client.model.NativeEffectModel.layer(effect),
                    () -> com.digicube.fabric.client.model.NativeEffectModel.createLayer(effect));
        }
        ModelLayerRegistry.registerModelLayer(BlueBlasterModel.LAYER, BlueBlasterModel::createBodyLayer);
        EntityRendererRegistry.register(DCEntityTypes.DIGIMON, DigimonRenderer::new);
        EntityRendererRegistry.register(DCEntityTypes.DROPPED_DIGIVICE, com.digicube.fabric.client.render.DroppedDigiviceRenderer::new);
        EntityRendererRegistry.register(DCEntityTypes.PEPPER_BREATH, PepperBreathRenderer::new);
        EntityRendererRegistry.register(DCEntityTypes.BUBBLE_BLOW, BubbleBlowRenderer::new);
        for (var definition : com.digicube.digimon.KineticAttacks.all()) if (definition.projectile() != null) {
            String name = definition.projectile();
            ModelLayerRegistry.registerModelLayer(com.digicube.fabric.client.model.NativeEffectModel.layer(name),
                    () -> com.digicube.fabric.client.model.NativeEffectModel.createLayer(name));
        }
        EntityRendererRegistry.register(DCEntityTypes.KINETIC_PROJECTILE, com.digicube.fabric.client.render.KineticProjectileRenderer::new);
        // Thrown weapons: one mesh each (every species shares the entity types; today only Mojyamon throws).
        var boneMesh = com.digicube.digimon.ThrownAttacks.returning().stream().findFirst().map(com.digicube.digimon.ThrownAttacks.Returning::projectile).orElse(null);
        var icicleMesh = com.digicube.digimon.ThrownAttacks.charged().stream().findFirst().map(com.digicube.digimon.ThrownAttacks.Charged::projectile).orElse(null);
        for (String name : new String[]{boneMesh, icicleMesh}) if (name != null)
            ModelLayerRegistry.registerModelLayer(com.digicube.fabric.client.model.NativeEffectModel.layer(name),
                    () -> com.digicube.fabric.client.model.NativeEffectModel.createLayer(name));
        if (boneMesh != null) EntityRendererRegistry.register(DCEntityTypes.BOOMERANG, com.digicube.fabric.client.render.ThrownPropRenderer.bone(boneMesh));
        if (icicleMesh != null) EntityRendererRegistry.register(DCEntityTypes.ICICLE, com.digicube.fabric.client.render.ThrownPropRenderer.icicle(icicleMesh));
        EntityRendererRegistry.register(DCEntityTypes.MARCHING_FISHES, MarchingFishesRenderer::new);
        EntityRendererRegistry.register(DCEntityTypes.VOLLEY_MISSILE, com.digicube.fabric.client.render.VolleyMissileRenderer::new);
        EntityRendererRegistry.register(DCEntityTypes.TECTONIC_WAVE, com.digicube.fabric.client.render.TectonicWaveRenderer::new);

        Constants.LOG.info("DigiCube client initialised.");
    }
}
