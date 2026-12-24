package com.digicube.fabric.client;

import com.digicube.digimon.AuthoredAttacks;
import com.digicube.digimon.DigimonSpeciesRegistry;
import com.digicube.digimon.KineticAttacks;
import com.digicube.digimon.PounceAttacks;
import com.digicube.digimon.ThrownAttacks;
import com.digicube.digivice.DroppedDigivice;
import com.digicube.fabric.client.model.BlueBlasterModel;
import com.digicube.fabric.client.model.BubbleBlowModel;
import com.digicube.fabric.client.model.GabumonModel;
import com.digicube.fabric.client.model.GomamonModel;
import com.digicube.fabric.client.model.KoromonModel;
import com.digicube.fabric.client.model.MarchingFishesModel;
import com.digicube.fabric.client.model.NativeEffectModel;
import com.digicube.fabric.client.model.NativeFlyingMountModel;
import com.digicube.fabric.client.model.NativeGroundModel;
import com.digicube.fabric.client.model.TsunomonModel;
import com.digicube.fabric.client.render.BubbleBlowRenderer;
import com.digicube.fabric.client.render.DigimonRenderer;
import com.digicube.fabric.client.render.KineticProjectileRenderer;
import com.digicube.fabric.client.render.MarchingFishesRenderer;
import com.digicube.fabric.client.render.PepperBreathRenderer;
import com.digicube.fabric.client.render.TectonicWaveRenderer;
import com.digicube.fabric.client.render.ThrownPropRenderer;
import com.digicube.fabric.client.render.VolleyMissileRenderer;
import com.digicube.registry.DCEntityTypes;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * What DigiCube's client registers, as ordered lists that a loader's client entry point hands to its own registries
 * in order: every model layer and what builds it, and the renderer of each DigiCube entity type. Each particle class
 * lists its own providers ({@code providers()} on {@code PixelPlaneParticle}, {@code InkParticle} and
 * {@code BurnParticle}) as {@link Provider}s.
 */
public final class ClientRegistrations {

    /** A model layer and what builds its geometry, asked for when the layer is baked. */
    public record Layer(ModelLayerLocation location, Supplier<LayerDefinition> definition) {}

    /** The renderer an entity type is drawn with. */
    public record Renderer<E extends Entity>(EntityType<? extends E> type, EntityRendererProvider<E> provider) {}

    /** A particle type's provider, made from the sprites its particle definition names. */
    public record Provider<T extends ParticleOptions>(ParticleType<T> type, Function<SpriteSet, ParticleProvider<T>> provider) {}

    private ClientRegistrations() {}

    /**
     * Every model layer, in registration order: the catalog's ground models; the shared flying-mount model for each
     * flyer the catalog does not draw; the fixed Gabumon, Gomamon, Koromon, Tsunomon, Bubble Blow and Marching Fishes
     * models; the effect meshes of casters, of authored moves and of pounce impacts; the Blue Blaster; the meshes of
     * kinetic projectiles and of thrown weapons.
     */
    public static List<Layer> modelLayers() {
        List<Layer> layers = new ArrayList<>();
        for (var definition : NativeGroundModel.definitions().values()) {
            layers.add(new Layer(definition.layer(), definition::createLayer));
        }
        for (var species : DigimonSpeciesRegistry.all()) {
            // a flyer with a catalog model (and its own flight block) is drawn by it; the shared flying model is the rest's
            if (species.body().mount().map(m -> m.flight()!=null).orElse(false)
                    && !NativeGroundModel.definitions().containsKey(species.id())) {
                var id=species.id();
                layers.add(new Layer(new ModelLayerLocation(id,"main"), () -> NativeFlyingMountModel.createLayer(id)));
            }
        }
        layers.add(new Layer(GabumonModel.LAYER, GabumonModel::createBodyLayer));
        layers.add(new Layer(GomamonModel.LAYER, GomamonModel::createBodyLayer));
        layers.add(new Layer(KoromonModel.LAYER, KoromonModel::createBodyLayer));
        layers.add(new Layer(TsunomonModel.LAYER, TsunomonModel::createBodyLayer));
        layers.add(new Layer(BubbleBlowModel.LAYER, BubbleBlowModel::createBodyLayer));
        layers.add(new Layer(MarchingFishesModel.LAYER, MarchingFishesModel::createBodyLayer));
        var casterEffects = new LinkedHashSet<>(List.of("rock_punch_fx", "tectonic_fist_fx"));
        for (var definition : NativeGroundModel.definitions().values())
            casterEffects.addAll(definition.effectModels());
        for (String effect : casterEffects) layers.add(effect(effect));
        // A move's forms share one effect model: one layer each.
        var authoredEffects = new LinkedHashSet<String>();
        for(var definition:AuthoredAttacks.all()) if(definition.effect()!=null) authoredEffects.add(definition.effect());
        // A pounce's impact is an effect model too (a breath's flame is laid from its mesh's boxes, no layer).
        for (var attack : PounceAttacks.attacks()) {
            String impact = PounceAttacks.get(attack).impact();
            if (!impact.isEmpty()) authoredEffects.add(impact);
        }
        authoredEffects.removeAll(casterEffects);
        for (String effect : authoredEffects) layers.add(effect(effect));
        layers.add(new Layer(BlueBlasterModel.LAYER, BlueBlasterModel::createBodyLayer));
        for (var definition : KineticAttacks.all()) if (definition.projectile() != null) layers.add(effect(definition.projectile()));
        String boneMesh = boneMesh(), icicleMesh = icicleMesh();
        for (String name : new String[]{boneMesh, icicleMesh}) if (name != null) layers.add(effect(name));
        return layers;
    }

    /**
     * The renderer of each DigiCube entity type, in registration order. The dropped Digivice's renderer reads the
     * recall from loader-side client code, so the loader passes it in.
     */
    public static List<Renderer<?>> entityRenderers(EntityRendererProvider<DroppedDigivice> droppedDigivice) {
        List<Renderer<?>> renderers = new ArrayList<>();
        renderers.add(renderer(DCEntityTypes.DIGIMON, DigimonRenderer::new));
        renderers.add(renderer(DCEntityTypes.DROPPED_DIGIVICE, droppedDigivice));
        renderers.add(renderer(DCEntityTypes.PEPPER_BREATH, PepperBreathRenderer::new));
        renderers.add(renderer(DCEntityTypes.BUBBLE_BLOW, BubbleBlowRenderer::new));
        renderers.add(renderer(DCEntityTypes.FIRE_FEATHER, com.digicube.fabric.client.render.FireFeatherRenderer::new));
        renderers.add(renderer(DCEntityTypes.KINETIC_PROJECTILE, KineticProjectileRenderer::new));
        // Thrown weapons: one mesh each (every species shares the entity types; today only Mojyamon throws).
        String boneMesh = boneMesh(), icicleMesh = icicleMesh();
        if (boneMesh != null) renderers.add(renderer(DCEntityTypes.BOOMERANG, ThrownPropRenderer.bone(boneMesh)));
        if (icicleMesh != null) renderers.add(renderer(DCEntityTypes.ICICLE, ThrownPropRenderer.icicle(icicleMesh)));
        renderers.add(renderer(DCEntityTypes.MARCHING_FISHES, MarchingFishesRenderer::new));
        renderers.add(renderer(DCEntityTypes.VOLLEY_MISSILE, VolleyMissileRenderer::new));
        renderers.add(renderer(DCEntityTypes.TECTONIC_WAVE, TectonicWaveRenderer::new));
        return renderers;
    }

    private static Layer effect(String name) {
        return new Layer(NativeEffectModel.layer(name), () -> NativeEffectModel.createLayer(name));
    }

    private static <E extends Entity> Renderer<E> renderer(EntityType<? extends E> type, EntityRendererProvider<E> provider) {
        return new Renderer<>(type, provider);
    }

    /** The returning thrown weapon's mesh (the first, as every species shares the entity type), or null. */
    private static String boneMesh() {
        return ThrownAttacks.returning().stream().findFirst().map(ThrownAttacks.Returning::projectile).orElse(null);
    }

    /** The charged thrown weapon's mesh (the first, as every species shares the entity type), or null. */
    private static String icicleMesh() {
        return ThrownAttacks.charged().stream().findFirst().map(ThrownAttacks.Charged::projectile).orElse(null);
    }
}
