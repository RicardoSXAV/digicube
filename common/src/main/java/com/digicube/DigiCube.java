package com.digicube;

import com.digicube.digimon.DigimonSpeciesBootstrap;
import com.digicube.digimon.DigimonSpeciesRegistry;
import com.digicube.entity.DigimonEntity;
import com.digicube.platform.Services;
import com.digicube.registry.DCEntityTypes;
import com.digicube.registry.DCItems;
import com.digicube.registry.DCEffects;
import com.digicube.spawn.SpawnTables;
import com.digicube.starter.StarterSet;

/**
 * Shared entry point. Both loader modules call {@link #init()} from their own
 * entry point, so anything that is not loader-specific belongs here.
 *
 * <p>Nothing in this package may import Fabric or NeoForge classes. If you need
 * something from a loader, add a method to
 * {@link com.digicube.platform.services.IPlatformHelper} instead.
 */
public final class DigiCube {

    private DigiCube() {}

    public static void init() {
        DCEffects.init();
        com.digicube.registry.DCSounds.init();
        com.digicube.registry.DCParticles.init();
        Constants.LOG.info("Starting {} on {} ({} environment).",
                Constants.MOD_NAME,
                Services.PLATFORM.getPlatformName(),
                Services.PLATFORM.getEnvironmentName());

        com.digicube.registry.DCDataComponents.init();
        DCItems.init();
        DCEntityTypes.init();
        Services.PLATFORM.registerEntityAttributes(DCEntityTypes.DIGIMON, DigimonEntity.createAttributes());
        DigimonSpeciesBootstrap.registerBuiltIn();
        // Spawn tables reference species, so they load second.
        SpawnTables.registerBuiltIn();
        // So does the starter set.
        StarterSet.registerBuiltIn();
        com.digicube.dev.SpeciesPreviews.register();

        Constants.LOG.info("{} ready with {} species and {} wild spawn tables.",
                Constants.MOD_NAME, DigimonSpeciesRegistry.size(), SpawnTables.size());
    }
}
