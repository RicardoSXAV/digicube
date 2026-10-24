package com.digicube.platform.services;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;

/**
 * The client half of {@link IPlatformHelper}: things only a client does that every mod loader can do, but each does
 * differently.
 *
 * <p>Shared client code calls these through {@link com.digicube.platform.ClientServices#PLATFORM}; each loader module
 * ships its own implementation, declared in its {@code META-INF/services/} like the common one. Only a client ever
 * loads it.
 */
public interface IClientPlatformHelper {

    /** The key {@code mapping} is bound to now, as set in Controls; vanilla has no getter for it. */
    InputConstants.Key boundKey(KeyMapping mapping);
}
