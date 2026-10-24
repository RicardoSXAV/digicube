package com.digicube.neoforge.client;

import com.digicube.platform.services.IClientPlatformHelper;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;

/** NeoForge's client-only services, listed in {@code META-INF/services/}; only the client loads them. */
public final class NeoForgeClientPlatformHelper implements IClientPlatformHelper {

    @Override
    public InputConstants.Key boundKey(KeyMapping mapping) {
        // NeoForge patches KeyMapping with IKeyMappingExtension, whose getKey() is the key bound now.
        return mapping.getKey();
    }
}
