package com.digicube.fabric.client;

import com.digicube.platform.services.IClientPlatformHelper;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;

/** Fabric's client-only services, listed in {@code META-INF/services/}; only the client loads them. */
public final class FabricClientPlatformHelper implements IClientPlatformHelper {

    @Override
    public InputConstants.Key boundKey(KeyMapping mapping) {
        return KeyMappingHelper.getBoundKeyOf(mapping);
    }
}
