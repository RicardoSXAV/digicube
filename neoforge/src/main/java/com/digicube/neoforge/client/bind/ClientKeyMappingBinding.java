package com.digicube.neoforge.client.bind;

import com.digicube.fabric.client.party.PartyClient;
import com.digicube.fabric.client.party.RiderControls;
import net.minecraft.client.KeyMapping;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;

import java.util.function.UnaryOperator;

/** Fabric API {@code client.keymapping.v1} on NeoForge: DigiCube's key mappings and the keys bound to them. */
public final class ClientKeyMappingBinding {

    private ClientKeyMappingBinding() {}

    /**
     * Register the party keys, then the rider keys in the party's category, in Fabric's order. NeoForge takes key
     * mappings only while {@code Options} is built, just before it loads the saved bindings; Fabric folds the same keys
     * in at the start of that load. The shared code registers the category itself, so it is not registered here again.
     * The bound key is {@link com.digicube.neoforge.client.NeoForgeClientPlatformHelper#boundKey}.
     */
    public static void init(IEventBus modBus, PartyClient party) {
        modBus.addListener(RegisterKeyMappingsEvent.class, event -> {
            UnaryOperator<KeyMapping> register = key -> {
                event.register(key);
                return key;
            };
            var category = party.initKeys(register);
            RiderControls.initKeys(category, register);
        });
    }
}
