package com.digicube.neoforge.client;

import net.minecraft.util.context.ContextKey;

/**
 * DigiCube's own per-frame data on an entity render state, put on every {@code EntityRenderState} by
 * {@code MixinEntityRenderState}. It stays apart from NeoForge's render data because NeoForge clears that after
 * vanilla's extraction ({@code RenderStateExtensions.onUpdateEntityRenderState}), where the shared hooks have already
 * filled it ({@code EntityRenderHooks.extract}); what is kept here lives as long as the state, as on Fabric.
 */
public interface EntityRenderData {

    /** What this state carries under {@code key}; null when nothing was set. */
    <T> T digicube$getRenderData(ContextKey<T> key);

    /** Sets what this state carries under {@code key}; null for nothing. */
    <T> void digicube$setRenderData(ContextKey<T> key, T value);
}
