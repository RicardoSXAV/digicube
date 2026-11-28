package com.digicube.neoforge.bind;

import com.digicube.Constants;
import com.digicube.mode.DigiCubeMode;
import com.digicube.mode.DigiCubeModes;
import com.digicube.neoforge.mixin.GameRuleCommandAccessor;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import com.mojang.brigadier.tree.LiteralCommandNode;
import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.jsonrpc.methods.GameRulesService;
import net.minecraft.server.jsonrpc.methods.InvalidParameterJsonRpcException;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.level.gamerules.GameRule;
import net.minecraft.world.level.gamerules.GameRuleCategory;
import net.minecraft.world.level.gamerules.GameRuleType;
import net.minecraft.world.level.gamerules.GameRuleTypeVisitor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.GameRuleChangedEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

import java.util.function.Function;

/**
 * Fabric API {@code gamerule.v1} on NeoForge: the {@code digicube:mode} game rule ({@code FabricModes} on Fabric) and
 * its change callback.
 *
 * <p>The rule is the one {@code GameRuleBuilder.forEnum(DigiCubeMode.UNSET).category(MISC)} builds: an {@code INT}
 * rule with no Brigadier argument, saved by its enum names and answering commands with the value's ordinal. NeoForge
 * has no enum rules, so the parts Fabric's game rule API adds for one are this module's mixins, each for this rule
 * only: {@code MixinGameRule} parses a value by its name, {@code MixinGameRuleCommandVisitor} gives {@code /gamerule}
 * one literal per value, {@code MixinGameRuleUpdate} states its type over the management protocol, and on the client
 * {@code MixinGameRuleListVisitor} lists it in the Game Rules screens as a button that cycles the values.
 */
public final class GameRuleBinding {
    /** The rule's values in their saved form, the enum names, as Fabric's enum rule saves them. */
    private static final Codec<DigiCubeMode> CODEC = Codec.STRING.comapFlatMap(GameRuleBinding::named, DigiCubeMode::name);
    private static GameRule<DigiCubeMode> rule;

    private GameRuleBinding() {}

    public static void init(IEventBus modBus) {
        modBus.addListener(RegisterEvent.class, event ->
                event.register(Registries.GAME_RULE, Constants.id("mode"), GameRuleBinding::build));
        // Posted last in MinecraftServer.onGameRuleChanged, where Fabric's change callback runs.
        NeoForge.EVENT_BUS.addListener(GameRuleChangedEvent.class, event ->
                event.runIfMatching(rule, value -> DigiCubeModes.ruleChanged(event.getServer(), value)));
    }

    /** {@code digicube:mode}: unset until Create World picks TAMER or CLASSIC. */
    public static GameRule<DigiCubeMode> rule() {
        if (rule == null) throw new IllegalStateException("The DigiCube Mode game rule is not registered");
        return rule;
    }

    /** Whether {@code candidate} is the registered {@code digicube:mode} rule. */
    public static boolean isModeRule(Object candidate) {
        return rule != null && candidate == rule;
    }

    private static GameRule<DigiCubeMode> build() {
        rule = new GameRule<>(GameRuleCategory.MISC, GameRuleType.INT, null, GameRuleBinding::visit, CODEC,
                DigiCubeMode::ordinal, DigiCubeMode.UNSET, FeatureFlagSet.of());
        return rule;
    }

    /** A visitor that lists the mode rule, as Fabric's enum visitors do; any other visitor passes it by. */
    public interface ModeVisitor {
        void digicube$visitMode(GameRule<DigiCubeMode> rule);
    }

    private static void visit(GameRuleTypeVisitor visitor, GameRule<DigiCubeMode> key) {
        if (visitor instanceof ModeVisitor mode) mode.digicube$visitMode(key);
    }

    private static DataResult<DigiCubeMode> named(String value) {
        try {
            return DataResult.success(DigiCubeMode.valueOf(value));
        } catch (IllegalArgumentException invalid) {
            return DataResult.error(() -> value + " is not a valid value for enum + " + DigiCubeMode.class);
        }
    }

    /** {@link GameRule#deserialize} for the mode rule: a value is read by its enum name. */
    public static DataResult<DigiCubeMode> deserialize(String value) {
        try {
            return DataResult.success(DigiCubeMode.valueOf(value));
        } catch (IllegalArgumentException invalid) {
            return DataResult.error(() -> "Failed to parse rule of value " + value + " for rule of type " + DigiCubeMode.class);
        }
    }

    /** The value after {@code value} in declaration order, wrapping round: what a press of the editor's button sets. */
    public static DigiCubeMode cycle(DigiCubeMode value) {
        DigiCubeMode[] values = DigiCubeMode.values();
        return values[(value.ordinal() + 1) % values.length];
    }

    /**
     * The rule's {@code /gamerule} children, in place of vanilla's {@code value} argument: the bare literal queries,
     * and one literal per value, in declaration order, sets it.
     */
    public static void registerCommand(LiteralArgumentBuilder<CommandSourceStack> base) {
        GameRule<DigiCubeMode> mode = rule();
        String name = mode.toString();
        base.then(Commands.literal(name).executes(context -> GameRuleCommandAccessor.digicube$queryRule(context.getSource(), mode)));
        LiteralCommandNode<CommandSourceStack> node = Commands.literal(name).build();
        for (DigiCubeMode value : DigiCubeMode.values()) {
            node.addChild(Commands.literal(value.toString()).executes(context -> set(context, value, mode)).build());
        }
        base.then(node);
    }

    private static int set(CommandContext<CommandSourceStack> context, DigiCubeMode value, GameRule<DigiCubeMode> mode)
            throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        try {
            source.getLevel().getGameRules().set(mode, value, source.getServer());
        } catch (IllegalArgumentException invalid) {
            throw new SimpleCommandExceptionType(Component.literal(invalid.getMessage())).create();
        }
        source.sendSuccess(() -> Component.translatable("commands.gamerule.set", mode.id(), mode.serialize(value)), true);
        return mode.getCommandResult(value);
    }

    /** The types Fabric's game rule API states over the management protocol for its own kinds of rule. */
    private enum ManagedType implements StringRepresentable {
        DOUBLE("fabric:double"), ENUM("fabric:enum");

        static final Codec<ManagedType> CODEC = StringRepresentable.fromEnum(ManagedType::values);
        private final String name;

        ManagedType(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    /**
     * The management protocol's typed form of the mode rule: written with the enum type Fabric states for it, and read
     * either with that type or with vanilla's form ({@code vanilla}).
     */
    public static <S extends GameRulesService.GameRuleUpdate<DigiCubeMode>> MapCodec<GameRulesService.GameRuleUpdate<DigiCubeMode>>
            managedCodec(MapCodec<S> vanilla) {
        GameRule<DigiCubeMode> mode = rule();
        MapCodec<GameRulesService.GameRuleUpdate<DigiCubeMode>> stated = RecordCodecBuilder.mapCodec(i -> i.group(
                ManagedType.CODEC.fieldOf("type").forGetter(update -> ManagedType.ENUM),
                mode.valueCodec().fieldOf("value").forGetter(GameRulesService.GameRuleUpdate::value)
        ).apply(i, (type, value) -> {
            if (type != ManagedType.ENUM) {
                throw new InvalidParameterJsonRpcException("Stated type \"" + type + "\" mismatches with actual type \""
                        + ManagedType.ENUM + "\" of gamerule \"" + mode.id() + "\"");
            }
            return new GameRulesService.GameRuleUpdate<>(mode, value);
        }));
        Function<Either<GameRulesService.GameRuleUpdate<DigiCubeMode>, S>, GameRulesService.GameRuleUpdate<DigiCubeMode>> read =
                either -> either.map(update -> update, update -> update);
        return Codec.mapEither(stated, vanilla).xmap(read, Either::left);
    }
}
