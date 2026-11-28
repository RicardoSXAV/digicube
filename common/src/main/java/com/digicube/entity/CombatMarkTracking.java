package com.digicube.entity;

/**
 * Server-side pending changes to the two packed marks. Like dirty entity data, a change remains pending even if
 * another change restores the previous value before sending. Pairing reads it without consuming it; the ordinary
 * tracker consumes it where it packs dirty entity data. This keeps movement cadence independent of the mark store.
 */
public interface CombatMarkTracking {
    boolean digicube$marksDirty();

    void digicube$clearMarksDirty();

    /**
     * The tracker's ordinary send, right after it prepares the body's entity data: both readouts as they are now go to
     * the loader's {@link CombatMarkStore}. Pairing never calls it: a client that starts tracking the body gets the
     * readouts last sent here from the loader's start-tracking sync, after the spawn packet, as vanilla's pairing gives it
     * the entity data last sent.
     */
    void digicube$sendMarks();
}
