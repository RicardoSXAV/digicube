package com.digicube.dev;

import com.digicube.Constants;
import com.digicube.digimon.DigimonSpeciesBootstrap;
import com.digicube.digimon.DigimonSpeciesRegistry;
import com.digicube.platform.Services;

import java.util.List;

/**
 * Bodies that can be looked at before they are part of the game: a sheet and a model, registered in a development
 * environment alone and left out of the species catalog, so nothing spawns, scans or evolves into them. Play their clips
 * with {@link ClipViewer}. Headless scenarios and scene captures run on the catalog's species only.
 */
public final class SpeciesPreviews {
    private static final List<String> PREVIEWS = List.of("muchomon");

    private SpeciesPreviews() {}

    /** Registers the previews after the catalog and everything that checks it. */
    public static void register() {
        if (!Services.PLATFORM.isDevelopmentEnvironment() || System.getenv("DIGICUBE_SCENARIO") != null
                || System.getenv("DIGICUBE_CLIENT_SCENARIO") != null) return;
        for (String name : PREVIEWS) DigimonSpeciesRegistry.register(DigimonSpeciesBootstrap.bundled(Constants.id(name)));
        Constants.LOG.info("Registered {} species to preview.", PREVIEWS.size());
    }
}
