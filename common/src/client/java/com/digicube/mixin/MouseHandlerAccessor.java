package com.digicube.mixin;

import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Parks the pointer for a scene capture ({@link com.digicube.client.scenes.SceneFrame}): vanilla has no setter. */
@Mixin(MouseHandler.class)
public interface MouseHandlerAccessor {

    @Accessor("xpos")
    void digicube$setXpos(double xpos);

    @Accessor("ypos")
    void digicube$setYpos(double ypos);
}
