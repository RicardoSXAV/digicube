package com.digicube.neoforge.client.bind;

import com.digicube.fabric.client.ClientRegistrations;
import com.digicube.fabric.client.render.BurnParticle;
import com.digicube.fabric.client.render.InkParticle;
import com.digicube.fabric.client.render.PixelPlaneParticle;
import net.minecraft.core.particles.ParticleOptions;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;

import java.util.List;

/**
 * Fabric API {@code client.particle.v1} on NeoForge: particle providers. The Fabric module hands each particle class's
 * {@code providers()} to {@code ParticleProviderRegistry}, which applies them once the particle resources exist;
 * NeoForge asks for them in {@link RegisterParticleProvidersEvent}, posted right after it builds the particle
 * resources and before the first resource reload loads their sprites. Each provider is made from the sprite set its
 * particle definition names, in the order the Fabric client entry point registers them.
 */
public final class ClientParticleBinding {

    private ClientParticleBinding() {}

    public static void init(IEventBus modBus) {
        modBus.addListener(RegisterParticleProvidersEvent.class, ClientParticleBinding::registerProviders);
    }

    private static void registerProviders(RegisterParticleProvidersEvent event) {
        particleProviders(event, PixelPlaneParticle.providers());
        particleProviders(event, InkParticle.providers());
        particleProviders(event, BurnParticle.providers());
    }

    private static void particleProviders(RegisterParticleProvidersEvent event,
                                          List<? extends ClientRegistrations.Provider<?>> providers) {
        for (var provider : providers) particleProvider(event, provider);
    }

    private static <T extends ParticleOptions> void particleProvider(RegisterParticleProvidersEvent event,
                                                                   ClientRegistrations.Provider<T> provider) {
        event.registerSpriteSet(provider.type(), sprites -> provider.provider().apply(sprites));
    }
}
