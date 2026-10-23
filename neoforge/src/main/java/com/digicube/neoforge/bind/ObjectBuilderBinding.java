package com.digicube.neoforge.bind;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Fabric API {@code object.builder.v1} on NeoForge: an entity type's default attributes, which the Fabric module
 * hands to {@code FabricDefaultAttributeRegistry}. NeoForge takes them from {@link EntityAttributeCreationEvent},
 * posted right after the register events in which {@code DigiCube.init()} registers them.
 */
public final class ObjectBuilderBinding {
    private static final Map<EntityType<? extends LivingEntity>, AttributeSupplier.Builder> DEFAULT_ATTRIBUTES =
            new LinkedHashMap<>();

    private ObjectBuilderBinding() {}

    public static void init(IEventBus modBus) {
        modBus.addListener(EntityAttributeCreationEvent.class, ObjectBuilderBinding::createAttributes);
    }

    /** Keeps a type's default attributes until NeoForge asks for them. */
    public static void registerDefaultAttributes(EntityType<? extends LivingEntity> type, AttributeSupplier.Builder attributes) {
        DEFAULT_ATTRIBUTES.put(type, attributes);
    }

    private static void createAttributes(EntityAttributeCreationEvent event) {
        DEFAULT_ATTRIBUTES.forEach((type, attributes) -> event.put(type, attributes.build()));
    }
}
