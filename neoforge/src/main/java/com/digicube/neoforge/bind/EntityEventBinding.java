package com.digicube.neoforge.bind;

import com.digicube.digivice.Digivices;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.IEventBus;

/**
 * Fabric API {@code entity.event.v1} on NeoForge: a living entity about to die, and after it died
 * ({@code ServerLivingEntityEvents.ALLOW_DEATH} and {@code AFTER_DEATH}, bound in {@code FabricDigivices}).
 *
 * <p>NeoForge posts no event at either of Fabric's points, so two mixins call this class there, on the server only:
 * {@code MixinLivingEntityDeath} at {@code hurtServer}'s lethal check, before the totem of undying is tried
 * ({@code LivingDeathEvent} comes after the totem, at the head of {@code die}), and at the death broadcast of
 * {@code LivingEntity.die}; {@code MixinServerPlayerDeath} at the end of {@code ServerPlayer.die}, after the drops
 * are in the world ({@code LivingDropsEvent} comes before they are). There is nothing to subscribe on a bus.
 */
public final class EntityEventBinding {

    private EntityEventBinding() {}

    public static void init(IEventBus modBus) {
    }

    /**
     * {@code ALLOW_DEATH}: the entity is dead or dying at the end of {@code hurtServer}. As on Fabric, {@code false}
     * cancels the death (no totem, no {@code die}); the Digivice only takes its snapshot and lets it happen.
     */
    public static boolean allowDeath(LivingEntity entity, DamageSource source, float amount) {
        Digivices.beforeLivingDeath(entity);
        return true;
    }

    /** {@code AFTER_DEATH}: the entity died and its drops are out. */
    public static void afterDeath(LivingEntity entity, DamageSource source) {
        Digivices.afterLivingDeath(entity);
    }
}
