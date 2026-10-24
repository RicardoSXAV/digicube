package com.digicube.platform;

import com.digicube.platform.services.IClientPlatformHelper;

/**
 * The client-only services, loaded as {@link Services} loads the common ones. Only shared client code reaches this
 * class, so a dedicated server never looks for its implementation.
 */
public final class ClientServices {

    public static final IClientPlatformHelper PLATFORM = Services.load(IClientPlatformHelper.class);

    private ClientServices() {}
}
