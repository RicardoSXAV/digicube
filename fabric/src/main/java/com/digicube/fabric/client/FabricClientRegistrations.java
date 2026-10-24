package com.digicube.fabric.client;

import com.digicube.digivice.DroppedDigivice;
import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.entity.Entity;

import java.util.List;

/** Registers the client's lists ({@link ClientRegistrations}) with Fabric, each entry in its list's order. */
final class FabricClientRegistrations {

    private FabricClientRegistrations() {}

    static void modelLayers() {
        for (var layer : ClientRegistrations.modelLayers())
            ModelLayerRegistry.registerModelLayer(layer.location(), layer.definition()::get);
    }

    static void entityRenderers(EntityRendererProvider<DroppedDigivice> droppedDigivice) {
        for (var renderer : ClientRegistrations.entityRenderers(droppedDigivice)) renderer(renderer);
    }

    static void particleProviders(List<? extends ClientRegistrations.Provider<?>> providers) {
        for (var provider : providers) particleProvider(provider);
    }

    private static <E extends Entity> void renderer(ClientRegistrations.Renderer<E> renderer) {
        EntityRendererRegistry.register(renderer.type(), renderer.provider());
    }

    private static <T extends ParticleOptions> void particleProvider(ClientRegistrations.Provider<T> provider) {
        ParticleProviderRegistry.getInstance().register(provider.type(), sprites -> provider.provider().apply(sprites));
    }
}
