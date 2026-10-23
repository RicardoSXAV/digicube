package com.digicube.dev;

import com.digicube.Constants;
import com.digicube.command.DigiCubeCommands;
import com.digicube.digimon.AuthoredAttacks;
import com.digicube.digimon.BreathAttacks;
import com.digicube.digimon.CompoundAttacks;
import com.digicube.digimon.DigimonAttack;
import com.digicube.digimon.DigimonDrops;
import com.digicube.digimon.DigimonFamilies;
import com.digicube.digimon.DigimonSpecies;
import com.digicube.digimon.DigimonSpeciesRegistry;
import com.digicube.digimon.DigimonVoices;
import com.digicube.digimon.FireballMuzzles;
import com.digicube.digimon.KineticAttacks;
import com.digicube.digimon.PounceAttacks;
import com.digicube.digimon.RushAttacks;
import com.digicube.digimon.SpinAttacks;
import com.digicube.digimon.ThrownAttacks;
import com.digicube.digimon.WhipAttacks;
import com.digicube.digimon.WingCasts;
import com.digicube.registry.DCPayloads;
import com.digicube.spawn.SpawnTables;
import com.digicube.starter.StarterSet;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.tree.ArgumentCommandNode;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.TypedDataComponent;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.level.gamerules.GameRule;
import net.minecraft.advancements.Advancement;
import net.minecraft.world.item.crafting.Recipe;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * {@code DIGICUBE_SCENARIO=dump}: everything DigiCube registers and loads, written as one canonical JSON
 * ({@value #FILE} in the server's directory) so two builds, on Fabric and another loader, compare line by line.
 *
 * <p>It holds DigiCube's entry in every registry with its properties (items with their components, entity types with
 * their size and attributes, effects, sounds, particles, data components, damage types, loot tables), the tags that
 * name or hold one, the Creative tab contents, the command trees, the payload types, the recipes and advancements,
 * and every table loaded from {@code data/digicube}: species, attacks with each table's entry, families, spawn
 * tables, starters, voices and drops. The verdict line carries the file's SHA-256. Nothing here calls a loader.
 */
public final class DumpScenario {

    public static final String FILE = "digicube_dump.json";
    private static boolean done;

    private DumpScenario() {}

    public static void tick(ServerLevel level) {
        if (done || level != level.getServer().overworld()) return;
        done = true;
        MinecraftServer server = level.getServer();
        String verdict;
        try {
            byte[] bytes = DumpJson.write(build(server)).getBytes(StandardCharsets.UTF_8);
            Path file = server.getServerDirectory().resolve(FILE);
            Files.write(file, bytes);
            Constants.LOG.info("[scenario] dump wrote {} ({} bytes)", file.toAbsolutePath().normalize(), bytes.length);
            verdict = "PASS dump " + DumpJson.sha256(bytes);
        } catch (IOException | RuntimeException failure) {
            Constants.LOG.error("[scenario] dump failed", failure);
            verdict = "FAIL dump " + failure;
        }
        Constants.LOG.info("[scenario] {}", verdict);
        server.halt(false);
    }

    /** The whole dump; its keys are sorted when written. */
    public static JsonObject build(MinecraftServer server) {
        RegistryAccess access = server.registryAccess();
        DynamicOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, access);
        DumpJson json = new DumpJson();
        JsonObject root = new JsonObject();
        root.addProperty("format", 1);
        root.add("registries", registries(access, ops, json));
        root.add("tags", tags(access));
        root.add("creative_tabs", creativeTabs(server, ops));
        root.add("commands", commands(server));
        root.add("payloads", payloads());
        root.add("recipes", recipes(server, ops));
        root.add("advancements", advancements(server, ops));
        root.add("data", data(server, json));
        return root;
    }

    // --- registries ---------------------------------------------------------------------------------------------

    private static JsonObject registries(RegistryAccess access, DynamicOps<JsonElement> ops, DumpJson json) {
        Map<ResourceKey<?>, Codec<?>> codecs = dataCodecs();
        JsonObject registries = new JsonObject();
        access.registries().forEach(entry -> {
            JsonObject entries = entries(entry, codecs, ops, json);
            if (!entries.isEmpty()) registries.add(entry.key().identifier().toString(), entries);
        });
        return registries;
    }

    private static <T> JsonObject entries(RegistryAccess.RegistryEntry<T> entry, Map<ResourceKey<?>, Codec<?>> codecs,
                                          DynamicOps<JsonElement> ops, DumpJson json) {
        ResourceKey<? extends Registry<T>> key = entry.key();
        Registry<T> registry = entry.value();
        boolean builtIn = BuiltInRegistries.REGISTRY.containsKey(key.identifier());
        @SuppressWarnings("unchecked") Codec<T> codec = (Codec<T>) codecs.get(key);
        JsonObject entries = new JsonObject();
        registry.listElements().filter(holder -> ours(holder.key().identifier())).forEach(holder -> {
            T value = holder.value();
            JsonElement described;
            if (builtIn) described = builtIn(value, ops);
            else if (codec != null) described = encode(codec, value, ops);
            else described = json.of(value);
            entries.add(holder.key().identifier().toString(), described);
        });
        return entries;
    }

    /** The element codecs of the registries loaded from data, so a damage type or a loot table dumps as its file reads. */
    private static Map<ResourceKey<?>, Codec<?>> dataCodecs() {
        Map<ResourceKey<?>, Codec<?>> codecs = new HashMap<>();
        Stream.of(RegistryDataLoader.WORLDGEN_REGISTRIES, RegistryDataLoader.DIMENSION_REGISTRIES, RegistryDataLoader.SYNCHRONIZED_REGISTRIES)
                .flatMap(List::stream).forEach(data -> codecs.put(data.key(), data.elementCodec()));
        codecs.put(Registries.LOOT_TABLE, LootTable.DIRECT_CODEC);
        return codecs;
    }

    private static JsonObject builtIn(Object value, DynamicOps<JsonElement> ops) {
        JsonObject described = new JsonObject();
        described.addProperty("class", value.getClass().getName());
        switch (value) {
            case Item item -> {
                JsonObject components = new JsonObject();
                for (TypedDataComponent<?> component : item.components())
                    components.add(String.valueOf(BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(component.type())),
                            component.encodeValue(ops).mapOrElse(v -> v, error -> new JsonPrimitive("<not encodable>")));
                described.add("components", components);
            }
            case EntityType<?> type -> entityType(described, type);
            case MobEffect effect -> {
                described.addProperty("category", effect.getCategory().name());
                described.addProperty("color", effect.getColor());
                described.addProperty("beneficial", effect.isBeneficial());
            }
            case SoundEvent sound -> {
                described.addProperty("location", sound.location().toString());
                described.addProperty("fixed_range", sound.fixedRange().map(String::valueOf).orElse("variable"));
            }
            case ParticleType<?> particle -> described.addProperty("override_limiter", particle.getOverrideLimiter());
            case DataComponentType<?> component -> {
                described.addProperty("persistent", !component.isTransient());
                described.addProperty("ignore_swap_animation", component.ignoreSwapAnimation());
            }
            case CreativeModeTab tab -> {
                described.addProperty("title", tab.getDisplayName().getString());
                described.addProperty("type", tab.getType().name());
            }
            case GameRule<?> rule -> gameRule(described, rule);
            default -> { }
        }
        return described;
    }

    /** A game rule as the loader built it: where it is listed, its type and argument, its value and default. */
    private static <T> void gameRule(JsonObject described, GameRule<T> rule) {
        described.addProperty("category", rule.category().id().toString());
        described.addProperty("type", rule.gameRuleType().name());
        // Null for a rule whose loader parses its value itself (Fabric's enum rules).
        described.addProperty("argument", rule.argument() == null ? "<none>" : rule.argument().getClass().getName());
        described.addProperty("value_class", rule.valueClass().getName());
        described.addProperty("default", rule.serialize(rule.defaultValue()));
        JsonArray features = new JsonArray();
        FeatureFlags.REGISTRY.toNames(rule.requiredFeatures()).stream().map(Identifier::toString).sorted().forEach(features::add);
        described.add("required_features", features);
    }

    @SuppressWarnings("unchecked")
    private static void entityType(JsonObject described, EntityType<?> type) {
        described.addProperty("category", type.getCategory().name());
        var dimensions = type.getDimensions();
        described.addProperty("width", dimensions.width());
        described.addProperty("height", dimensions.height());
        described.addProperty("eye_height", dimensions.eyeHeight());
        described.addProperty("fixed", dimensions.fixed());
        described.addProperty("fire_immune", type.fireImmune());
        described.addProperty("can_summon", type.canSummon());
        described.addProperty("can_serialize", type.canSerialize());
        described.addProperty("can_spawn_far_from_player", type.canSpawnFarFromPlayer());
        described.addProperty("client_tracking_range", type.clientTrackingRange());
        described.addProperty("update_interval", type.updateInterval());
        described.addProperty("track_deltas", type.trackDeltas());
        described.addProperty("loot_table", type.getDefaultLootTable().map(ResourceKey::toString).orElse("none"));
        if (DefaultAttributes.hasSupplier(type)) {
            AttributeSupplier supplier = DefaultAttributes.getSupplier((EntityType<? extends LivingEntity>) type);
            JsonObject attributes = new JsonObject();
            BuiltInRegistries.ATTRIBUTE.listElements().filter(supplier::hasAttribute).forEach(attribute ->
                    attributes.addProperty(attribute.key().identifier().toString(), supplier.getBaseValue(attribute)));
            described.add("attributes", attributes);
        }
    }

    // --- tags ---------------------------------------------------------------------------------------------------

    /** Every tag named by DigiCube or holding one of its entries, with its members sorted. */
    private static JsonObject tags(RegistryAccess access) {
        JsonObject tags = new JsonObject();
        access.registries().forEach(entry -> {
            JsonObject named = new JsonObject();
            entry.value().getTags().forEach(tag -> {
                List<String> members = tag.stream().map(DumpScenario::holderId).sorted().toList();
                if (!ours(tag.key().location()) && members.stream().noneMatch(id -> id.startsWith(Constants.MOD_ID + ":"))) return;
                JsonArray array = new JsonArray();
                members.forEach(array::add);
                named.add(tag.key().location().toString(), array);
            });
            if (!named.isEmpty()) tags.add(entry.key().identifier().toString(), named);
        });
        return tags;
    }

    private static String holderId(Holder<?> holder) {
        return holder.unwrapKey().map(key -> key.identifier().toString()).orElse("<direct>");
    }

    // --- creative tabs ------------------------------------------------------------------------------------------

    /**
     * Each Creative tab's DigiCube stacks, built as an operator in this world sees them: DigiCube's own tabs whole,
     * any other category tab as each DigiCube stack with the stack it follows.
     */
    private static JsonObject creativeTabs(MinecraftServer server, DynamicOps<JsonElement> ops) {
        CreativeModeTabs.tryRebuildTabContents(server.getWorldData().enabledFeatures(), true, server.registryAccess());
        JsonObject tabs = new JsonObject();
        for (CreativeModeTab tab : CreativeModeTabs.allTabs()) {
            if (tab.getType() != CreativeModeTab.Type.CATEGORY) continue;
            Identifier id = BuiltInRegistries.CREATIVE_MODE_TAB.getKey(tab);
            boolean own = id != null && ours(id);
            JsonArray stacks = new JsonArray();
            ItemStack previous = ItemStack.EMPTY;
            for (ItemStack stack : tab.getDisplayItems()) {
                if (own) {
                    stacks.add(stack(stack, ops));
                } else if (ours(BuiltInRegistries.ITEM.getKey(stack.getItem()))) {
                    JsonObject placed = new JsonObject();
                    placed.add("after", previous.isEmpty() ? new JsonPrimitive("<first>") : stack(previous, ops));
                    placed.add("stack", stack(stack, ops));
                    stacks.add(placed);
                }
                previous = stack;
            }
            if (!stacks.isEmpty()) tabs.add(String.valueOf(id), stacks);
        }
        return tabs;
    }

    private static JsonElement stack(ItemStack stack, DynamicOps<JsonElement> ops) {
        return encode(ItemStack.CODEC, stack, ops);
    }

    // --- commands and payloads ----------------------------------------------------------------------------------

    /** The tree of each root command DigiCube declares, as the server's dispatcher holds it. */
    private static JsonObject commands(MinecraftServer server) {
        CommandDispatcher<CommandSourceStack> declared = new CommandDispatcher<>();
        DigiCubeCommands.register(declared);
        CommandNode<CommandSourceStack> registered = server.getCommands().getDispatcher().getRoot();
        JsonObject commands = new JsonObject();
        for (CommandNode<CommandSourceStack> root : declared.getRoot().getChildren()) {
            CommandNode<CommandSourceStack> node = registered.getChild(root.getName());
            commands.add(root.getName(), node == null ? new JsonPrimitive("<not registered>") : node(node));
        }
        return commands;
    }

    private static JsonObject node(CommandNode<CommandSourceStack> node) {
        JsonObject described = new JsonObject();
        described.addProperty("kind", node instanceof LiteralCommandNode ? "literal"
                : node instanceof ArgumentCommandNode<?, ?> ? "argument" : node.getClass().getName());
        if (node instanceof ArgumentCommandNode<?, ?> argument)
            described.addProperty("argument", argument.getType().getClass().getName());
        described.addProperty("executes", node.getCommand() != null);
        if (node.getRedirect() != null) described.addProperty("redirect", node.getRedirect().getName());
        JsonObject children = new JsonObject();
        node.getChildren().stream().sorted(Comparator.comparing(CommandNode::getName))
                .forEach(child -> children.add(child.getName(), node(child)));
        if (!children.isEmpty()) described.add("children", children);
        return described;
    }

    private static JsonObject payloads() {
        JsonObject payloads = new JsonObject();
        payloads.add("clientbound", payloadIds(DCPayloads.CLIENTBOUND));
        payloads.add("serverbound", payloadIds(DCPayloads.SERVERBOUND));
        return payloads;
    }

    private static JsonArray payloadIds(List<DCPayloads.Entry<?>> entries) {
        JsonArray ids = new JsonArray();
        entries.forEach(entry -> ids.add(entry.type().id().toString()));
        return ids;
    }

    // --- recipes and advancements -------------------------------------------------------------------------------

    private static JsonObject recipes(MinecraftServer server, DynamicOps<JsonElement> ops) {
        JsonObject recipes = new JsonObject();
        server.getRecipeManager().getRecipes().stream().filter(holder -> ours(holder.id().identifier()))
                .forEach(holder -> recipes.add(holder.id().identifier().toString(), encode(Recipe.CODEC, holder.value(), ops)));
        return recipes;
    }

    private static JsonObject advancements(MinecraftServer server, DynamicOps<JsonElement> ops) {
        JsonObject advancements = new JsonObject();
        server.getAdvancements().getAllAdvancements().stream().filter(holder -> ours(holder.id()))
                .forEach(holder -> advancements.add(holder.id().toString(), encode(Advancement.CODEC, holder.value(), ops)));
        return advancements;
    }

    // --- data/digicube tables -----------------------------------------------------------------------------------

    private static JsonObject data(MinecraftServer server, DumpJson json) {
        JsonObject data = new JsonObject();
        JsonObject species = new JsonObject();
        JsonObject voices = new JsonObject();
        JsonObject drops = new JsonObject();
        Map<Identifier, DigimonAttack> attacks = new LinkedHashMap<>();
        for (DigimonSpecies one : DigimonSpeciesRegistry.all()) {
            JsonObject sheet = json.of(one).getAsJsonObject();
            JsonArray named = new JsonArray();
            one.attacks().forEach(attack -> named.add(attack.id().toString()));
            sheet.add("attacks", named);
            species.add(one.id().toString(), sheet);
            voices.add(one.id().toString(), json.of(DigimonVoices.of(one.id())));
            drops.add(one.id().toString(), json.of(DigimonDrops.table(server, one)));
            for (DigimonAttack attack : one.attacks()) attacks.putIfAbsent(attack.id(), attack);
        }
        for (DigimonAttack attack : ThrownAttacks.attacks()) attacks.putIfAbsent(attack.id(), attack);
        data.add("species", species);
        data.add("voices", voices);
        data.add("drops", drops);
        data.add("attacks", attacks(attacks, json));
        data.add("authored_attacks_unlisted", unlisted(AuthoredAttacks.all(), attacks, json));
        data.add("compound_attacks_unlisted", unlisted(CompoundAttacks.all(), attacks, json));
        data.add("kinetic_attacks_unlisted", unlisted(KineticAttacks.all(), attacks, json));
        data.add("thrown_returning_unlisted", unlisted(ThrownAttacks.returning(), attacks, json));
        data.add("thrown_charged_unlisted", unlisted(ThrownAttacks.charged(), attacks, json));
        JsonObject families = new JsonObject();
        for (Identifier family : DigimonFamilies.all()) families.add(family.toString(), json.of(DigimonFamilies.members(family)));
        data.add("families", families);
        data.add("family_order", json.of(DigimonFamilies.all()));
        data.add("spawn_tables", json.of(SpawnTables.all()));
        data.add("starters", json.of(StarterSet.get()));
        return data;
    }

    /** Each attack any species or thrown table names, with the entry every attack table holds for it. */
    private static JsonObject attacks(Map<Identifier, DigimonAttack> attacks, DumpJson json) {
        JsonObject described = new JsonObject();
        attacks.forEach((id, attack) -> {
            Map<String, Object> tables = new TreeMap<>();
            tables.put("attack", attack);
            tables.put("authored", AuthoredAttacks.get(id));
            tables.put("breath", BreathAttacks.get(attack));
            tables.put("compound", CompoundAttacks.get(id));
            tables.put("kinetic", KineticAttacks.get(id));
            tables.put("pounce", PounceAttacks.get(attack));
            tables.put("rush", RushAttacks.get(attack));
            tables.put("spin", SpinAttacks.get(attack));
            tables.put("whip", WhipAttacks.get(id));
            tables.put("wing", WingCasts.mode(attack));
            tables.put("thrown_returning", ThrownAttacks.returning(attack));
            tables.put("thrown_charged", ThrownAttacks.charged(attack));
            tables.put("fireball_muzzle", FireballMuzzles.get(attack));
            tables.values().removeIf(value -> value == null);
            described.add(id.toString(), json.of(tables));
        });
        return described;
    }

    /**
     * The entries of an attack table that no listed attack reaches (a compound move's forms, say), keyed by their
     * attack's id; the others are already under {@code attacks}.
     */
    private static JsonObject unlisted(Iterable<?> entries, Map<Identifier, DigimonAttack> listed, DumpJson json) {
        JsonObject described = new JsonObject();
        List<JsonElement> all = new ArrayList<>();
        for (Object entry : entries) all.add(json.of(entry));
        all.sort(Comparator.comparing(JsonElement::toString));
        for (int i = 0; i < all.size(); i++) {
            JsonElement element = all.get(i);
            String id = attackId(element);
            if (id != null && listed.containsKey(Identifier.parse(id))) continue;
            described.add(id != null ? id : "#" + i, element);
        }
        return described;
    }

    private static String attackId(JsonElement entry) {
        if (!entry.isJsonObject() || !entry.getAsJsonObject().has("attack")) return null;
        JsonElement attack = entry.getAsJsonObject().get("attack");
        if (!attack.isJsonObject() || !attack.getAsJsonObject().has("id")) return null;
        JsonElement id = attack.getAsJsonObject().get("id");
        return id.isJsonPrimitive() ? id.getAsString() : null;
    }

    // --- helpers ------------------------------------------------------------------------------------------------

    private static boolean ours(Identifier id) {
        return id != null && id.getNamespace().equals(Constants.MOD_ID);
    }

    private static <T> JsonElement encode(Codec<T> codec, T value, DynamicOps<JsonElement> ops) {
        DataResult<JsonElement> result = codec.encodeStart(ops, value);
        return result.mapOrElse(v -> v, error -> new JsonPrimitive("<not encodable: " + error.message() + ">"));
    }

}
