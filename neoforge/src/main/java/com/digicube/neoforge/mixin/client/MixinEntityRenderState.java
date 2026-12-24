package com.digicube.neoforge.mixin.client;

import com.digicube.neoforge.client.EntityRenderData;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.util.context.ContextKey;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

import java.util.Map;

/**
 * Gives every entity render state a map of DigiCube's own ({@link EntityRenderData}), made when something is first
 * kept: most bodies carry nothing. The renderer makes a new state for each body each frame, so nothing clears it.
 */
@Mixin(EntityRenderState.class)
public abstract class MixinEntityRenderState implements EntityRenderData {

    @Unique
    private Map<ContextKey<?>, Object> digicube$renderData;

    @Override
    @SuppressWarnings("unchecked")
    public <T> T digicube$getRenderData(ContextKey<T> key) {
        return digicube$renderData == null ? null : (T) digicube$renderData.get(key);
    }

    @Override
    public <T> void digicube$setRenderData(ContextKey<T> key, T value) {
        if (value == null) {
            if (digicube$renderData != null) digicube$renderData.remove(key);
            return;
        }
        if (digicube$renderData == null) digicube$renderData = new Reference2ObjectOpenHashMap<>();
        digicube$renderData.put(key, value);
    }
}
