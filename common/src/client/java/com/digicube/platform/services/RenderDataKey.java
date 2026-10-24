package com.digicube.platform.services;

/**
 * A slot of per-frame data a render state carries beside vanilla's own fields: filled while the state is extracted
 * from its entity or level, read while it is drawn. Vanilla's render states hold no extra data, so each loader keeps it
 * its own way; a key comes from {@link IClientPlatformHelper#renderDataKey()} and each key is a slot of its own.
 *
 * <p>{@code state} is a render state that carries such data ({@link IClientPlatformHelper#carriesRenderData}): every
 * entity and level render state does.
 */
public interface RenderDataKey<T> {

    /** What {@code state} carries under this key this frame; null when nothing was set. */
    T get(Object state);

    /** Sets what {@code state} carries under this key this frame; null for nothing. */
    void set(Object state, T value);
}
