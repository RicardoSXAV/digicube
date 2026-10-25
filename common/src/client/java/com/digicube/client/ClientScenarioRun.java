package com.digicube.client;

import com.digicube.platform.Services;

/**
 * Whether this client runs a scenario unattended: a development run with {@code DIGICUBE_CLIENT_SCENARIO} set (the
 * client dump, the scenes). Such a run keeps out of the way of whoever uses the machine: its window stays hidden
 * ({@code MixinMinecraft}), its sound silent ({@code MixinLibrary}) and its frame rate at {@link #FRAMES_PER_SECOND}
 * ({@code MixinFramerateLimitTracker}).
 */
public final class ClientScenarioRun {

    /** At least one frame for each of the 20 ticks a second, so a check that reads frames sees every tick. */
    public static final int FRAMES_PER_SECOND = 30;

    private ClientScenarioRun() {}

    public static boolean active() {
        return Holder.ACTIVE;
    }

    /** Read once, on first use: the environment and the kind of run never change while the game runs. */
    private static final class Holder {
        private static final boolean ACTIVE = read();

        private static boolean read() {
            String scenario = System.getenv("DIGICUBE_CLIENT_SCENARIO");
            return scenario != null && !scenario.isBlank() && Services.PLATFORM.isDevelopmentEnvironment();
        }
    }
}
