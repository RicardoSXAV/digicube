package com.digicube.neoforge.entity;

/** What {@code MixinPathfindingContext} adds to every {@code PathfindingContext}: whom its path types are read for. */
public interface DigimonPathContext {

    /** Whether that creature is a Digimon. */
    boolean digicube$forDigimon();
}
