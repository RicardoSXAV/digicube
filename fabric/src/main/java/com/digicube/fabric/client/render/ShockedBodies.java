package com.digicube.fabric.client.render;

import com.digicube.entity.KineticProjectileEntity;
import com.digicube.entity.ShotStyle;
import com.digicube.platform.ClientServices;
import com.digicube.platform.services.RenderDataKey;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * A body an electric shot shocked (a direct hit, or a shocking ball's spark: the bodies {@link KineticProjectileEntity}
 * syncs as its bolts) crackles with lightning for {@link ShockCrackle#TICKS} ticks ({@link ShockCrackle}). Every client
 * sees the shots' bolts, so every client draws it ({@code MixinEntityRenderer} carries it in the body's render state,
 * {@code MixinEntityRenderDispatcher} draws it right after the body).
 */
public final class ShockedBodies {
    private ShockedBodies() {}

    public static final RenderDataKey<ShockCrackle.Shocked> SHOCKED = ClientServices.PLATFORM.renderDataKey();
    /** Game tick each body was last shocked, by entity id. */
    private static final Map<Integer, Long> SINCE = new HashMap<>();
    /** The (shot, body) bolts seen last tick: a new one is a new shock. */
    private static Set<Long> seen = new HashSet<>();
    private static ClientLevel lastLevel;

    public static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(ShockedBodies::tick);
    }

    private static void tick(Minecraft minecraft) {
        ClientLevel level = minecraft.level;
        if (level != lastLevel) { SINCE.clear(); seen.clear(); lastLevel = level; }
        if (level == null || minecraft.isPaused()) return;
        long now = level.getGameTime();
        SINCE.values().removeIf(at -> now - at > ShockCrackle.TICKS);
        Set<Long> bolts = new HashSet<>();
        for (Entity entity : level.entitiesForRendering()) {
            if (!(entity instanceof KineticProjectileEntity shot) || shot.definition() == null || shot.definition().shotStyle() != ShotStyle.ELECTRIC) continue;
            for (int body : shot.bolts().keySet()) {
                long key = (long) shot.getId() << 32 | body & 0xFFFFFFFFL;
                bolts.add(key);
                if (!seen.contains(key)) SINCE.put(body, now);
            }
        }
        seen = bolts;
    }

    /** {@code living}'s shock as drawn this frame, or null when it is not crackling. */
    public static ShockCrackle.Shocked shocked(LivingEntity living, float partial) {
        Long at = SINCE.get(living.getId());
        if (at == null) return null;
        float age = living.level().getGameTime() - at + partial;
        return age > ShockCrackle.TICKS ? null : new ShockCrackle.Shocked(age, living.getId());
    }
}
