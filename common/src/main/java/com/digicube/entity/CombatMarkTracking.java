package com.digicube.entity;

/**
 * Server-side pending changes to the two packed marks. Like dirty entity data, a change remains pending even if
 * another change restores the previous value before sending. Pairing reads it without consuming it; the ordinary
 * tracker consumes it where it packs dirty entity data. This keeps movement cadence independent of the mark store.
 */
public interface CombatMarkTracking {
    boolean digicube$marksDirty();

    void digicube$clearMarksDirty();
}
