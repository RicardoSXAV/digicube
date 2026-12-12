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
 *
 * <p>As Fabric's {@code register(type, builder)} does, a registration builds the builder at once, and a later one for
 * the same type replaces it; the type's defaults are installed when the event comes, each type once (a second
 * {@code put} of a type throws there). Fabric's registry takes a registration at any time, and NeoForge reads the
 * defaults only in that event, so one after it fails here rather than leave the type without attributes.
 */
public final class ObjectBuilderBinding {
    private static final Map<EntityType<? extends LivingEntity>, AttributeSupplier> DEFAULT_ATTRIBUTES =
            new LinkedHashMap<>();
    private static boolean created;

    private ObjectBuilderBinding() {}

    public static void init(IEventBus modBus) {
        modBus.addListener(EntityAttributeCreationEvent.class, ObjectBuilderBinding::createAttributes);
    }

    /** Keeps a type's default attributes until NeoForge asks for them. */
    public static void registerDefaultAttributes(EntityType<? extends LivingEntity> type, AttributeSupplier.Builder attributes) {
        if (created) throw new IllegalStateException("Default attributes registered after NeoForge created them: " + type);
        DEFAULT_ATTRIBUTES.put(type, attributes.build());
    }

    private static void createAttributes(EntityAttributeCreationEvent event) {
        created = true;
        DEFAULT_ATTRIBUTES.forEach(event::put);
    }
}
