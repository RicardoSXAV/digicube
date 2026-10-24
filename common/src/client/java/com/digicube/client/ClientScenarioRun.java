package com.digicube.client;

import com.digicube.platform.Services;

/**
 * Whether this client runs a scenario unattended: a development run with {@code DIGICUBE_CLIENT_SCENARIO} set (the
 * client dump, the scenes). Such a run keeps its window hidden ({@code MixinMinecraft}) and its sound silent
 * ({@code MixinLibrary}), so it never takes the focus, the mouse or the speakers of whoever uses the machine.
 */
public final class ClientScenarioRun {

    private ClientScenarioRun() {}

    public static boolean active() {
        String scenario = System.getenv("DIGICUBE_CLIENT_SCENARIO");
        return scenario != null && !scenario.isBlank() && Services.PLATFORM.isDevelopmentEnvironment();
    }
}
