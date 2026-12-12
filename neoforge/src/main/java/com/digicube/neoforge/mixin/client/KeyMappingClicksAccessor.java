package com.digicube.neoforge.mixin.client;

import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** A key's presses not yet consumed, read without consuming them, as Fabric's pre-attack check reads them. */
@Mixin(KeyMapping.class)
public interface KeyMappingClicksAccessor {
    @Accessor("clickCount")
    int digicube$clickCount();
}
