package fr.terresbrisees.command;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import fr.terresbrisees.TerresBrisees;
import fr.terresbrisees.building.BuildingManager;
import fr.terresbrisees.building.Site;
import fr.terresbrisees.data.BuildingDefinition;
import fr.terresbrisees.data.ContentLoader;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.IdentifierArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.commands.arguments.coordinates.Coordinates;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Testing commands that spawn finished buildings, open to operators and to players in creative mode. */
public final class SpawnCommands {
    /** Free blocks left between the player and the front of a building placed without coordinates. */
    private static final int GAP = 3;
    private static final UUID CONSOLE = new UUID(0L, 0L);
    /** Side the front of the building faces. Schematics face south when unrotated. */
    private static final List<Map.Entry<String, Rotation>> FRONTS = List.of(
            Map.entry("nord", Rotation.CLOCKWISE_180),
            Map.entry("est", Rotation.COUNTERCLOCKWISE_90),
            Map.entry("sud", Rotation.NONE),
            Map.entry("ouest", Rotation.CLOCKWISE_90));
    private static final Set<UUID> RESEND = new HashSet<>();

    private SpawnCommands() {}

    public static void register(IEventBus bus) {
        // The event fires before the game mode changes, so the command tree is resent on the next tick.
        bus.addListener((PlayerEvent.PlayerChangeGameModeEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p
                    && (e.getCurrentGameMode() == GameType.CREATIVE || e.getNewGameMode() == GameType.CREATIVE)) {
                RESEND.add(p.getUUID());
            }
        });
        bus.addListener((ServerTickEvent.Post e) -> {
            if (RESEND.isEmpty()) {
                return;
            }
            MinecraftServer server = e.getServer();
            for (UUID id : RESEND) {
                ServerPlayer p = server.getPlayerList().getPlayer(id);
                if (p != null && p.connection != null) {
                    server.getCommands().sendCommands(p);
                }
            }
            RESEND.clear();
        });
    }

    static boolean allowed(CommandSourceStack src) {
        if (Commands.hasPermission(Commands.LEVEL_GAMEMASTERS).test(src)) {
            return true;
        }
        ServerPlayer player = src.getPlayer();
        return player != null && player.isCreative();
    }

    static void attach(LiteralArgumentBuilder<CommandSourceStack> root) {
        RequiredArgumentBuilder<CommandSourceStack, Coordinates> position = Commands.argument("position", BlockPosArgument.blockPos())
                .executes(ctx -> spawn(ctx, BlockPosArgument.getSpawnablePos(ctx, "position"), Rotation.NONE));
        for (var front : FRONTS) {
            position.then(Commands.literal(front.getKey())
                    .executes(ctx -> spawn(ctx, BlockPosArgument.getSpawnablePos(ctx, "position"), front.getValue())));
        }
        root.then(Commands.literal("poser").requires(SpawnCommands::allowed)
                .then(Commands.argument("batiment", IdentifierArgument.id())
                        .suggests((ctx, b) -> SharedSuggestionProvider.suggest(
                                ContentLoader.get().buildings().keySet().stream().map(SpawnCommands::shortName), b))
                        .then(Commands.argument("niveau", IntegerArgumentType.integer(1))
                                .suggests((ctx, b) -> {
                                    BuildingDefinition def = definition(ctx);
                                    return SharedSuggestionProvider.suggest(def == null ? List.<String>of()
                                            : def.levels().stream().map(l -> Integer.toString(l.level())).toList(), b);
                                })
                                .executes(ctx -> spawn(ctx, null, null))
                                .then(position))));
        root.then(Commands.literal("batiments").requires(SpawnCommands::allowed).executes(ctx -> list(ctx.getSource())));
    }

    private static String shortName(Identifier id) {
        return id.getNamespace().equals(TerresBrisees.MOD_ID) ? id.getPath() : id.toString();
    }

    private static BuildingDefinition definition(CommandContext<CommandSourceStack> ctx) {
        Identifier id = IdentifierArgument.getId(ctx, "batiment");
        var all = ContentLoader.get().buildings();
        BuildingDefinition def = all.get(id);
        if (def == null && id.getNamespace().equals(Identifier.DEFAULT_NAMESPACE)) {
            def = all.get(TerresBrisees.id(id.getPath()));
        }
        return def;
    }

    private static String range(BuildingDefinition def) {
        List<String> parts = new ArrayList<>();
        List<BuildingDefinition.Level> levels = def.levels();
        for (int i = 0; i < levels.size(); i++) {
            int from = levels.get(i).level();
            while (i + 1 < levels.size() && levels.get(i + 1).level() == levels.get(i).level() + 1) {
                i++;
            }
            int to = levels.get(i).level();
            parts.add(from == to ? Integer.toString(from) : from + "-" + to);
        }
        return String.join(", ", parts);
    }

    private static int list(CommandSourceStack src) {
        if (!allowed(src) || BuildingManager.state() == null) {
            return fail(src, "spawn_forbidden");
        }
        List<BuildingDefinition> all = ContentLoader.get().buildings().values().stream()
                .sorted(Comparator.comparingInt(BuildingDefinition::order)).toList();
        reply(src, "spawn_list", all.size());
        for (BuildingDefinition def : all) {
            Site site = BuildingManager.state().sites.get(def.id());
            if (site == null) {
                reply(src, "spawn_entry", shortName(def.id()), Component.translatable(def.name()), range(def));
            } else {
                reply(src, "spawn_entry_placed", shortName(def.id()), Component.translatable(def.name()), range(def), site.level);
            }
        }
        return all.size();
    }

    private static int spawn(CommandContext<CommandSourceStack> ctx, BlockPos origin, Rotation rotation) {
        CommandSourceStack src = ctx.getSource();
        if (!allowed(src) || BuildingManager.state() == null) {
            return fail(src, "spawn_forbidden");
        }
        BuildingDefinition def = definition(ctx);
        if (def == null) {
            Identifier id = IdentifierArgument.getId(ctx, "batiment");
            return fail(src, "spawn_unknown", id.getNamespace().equals(Identifier.DEFAULT_NAMESPACE) ? id.getPath() : id.toString());
        }
        int target = IntegerArgumentType.getInteger(ctx, "niveau");
        if (def.level(target) == null) {
            return fail(src, "spawn_bad_level", target, shortName(def.id()), range(def));
        }
        ServerPlayer player = src.getPlayer();
        ServerLevel level = src.getLevel();
        Site existing = BuildingManager.state().sites.get(def.id());
        if (existing != null) {
            if (origin != null) {
                return fail(src, "spawn_exists", shortName(def.id()), target);
            }
            if (!existing.bound() || src.getServer().getLevel(existing.dimension) == null) {
                return fail(src, "bad_level", target);
            }
        } else {
            if (origin != null) {
                origin = origin.below(def.sink());
            } else {
                if (player == null) {
                    return fail(src, "spawn_needs_position", shortName(def.id()), target);
                }
                Direction facing = Direction.fromYRot(src.getRotation().y);
                rotation = switch (facing) {
                    case EAST -> Rotation.CLOCKWISE_90;
                    case SOUTH -> Rotation.CLOCKWISE_180;
                    case WEST -> Rotation.COUNTERCLOCKWISE_90;
                    default -> Rotation.NONE;
                };
                origin = inFront(BlockPos.containing(src.getPosition()).below(def.sink()), facing, BuildingManager.occupied(def, target, rotation));
            }
            Component problem = BuildingManager.locationProblem(level, def, origin, rotation, null);
            if (problem != null) {
                src.sendFailure(problem);
                return 0;
            }
        }
        Site site = BuildingManager.spawnCompleted(def, target, level, origin, rotation,
                player != null ? player.getUUID() : CONSOLE, player != null ? player.getScoreboardName() : "Serveur");
        reply(src, existing != null ? "spawn_rebuilt" : "spawn_done", Component.translatable(def.name()), target);
        src.sendSuccess(() -> Component.literal(BuildingManager.describe(site)), false);
        return 1;
    }

    /** Origin that puts the front of the occupied box a few blocks ahead of the player, centered on their view. */
    private static BlockPos inFront(BlockPos feet, Direction facing, BoundingBox used) {
        int cx = feet.getX() - (used.minX() + used.getXSpan() / 2);
        int cz = feet.getZ() - (used.minZ() + used.getZSpan() / 2);
        int ahead = GAP + 1;
        return switch (facing) {
            case EAST -> new BlockPos(feet.getX() + ahead - used.minX(), feet.getY(), cz);
            case WEST -> new BlockPos(feet.getX() - ahead - used.maxX(), feet.getY(), cz);
            case SOUTH -> new BlockPos(cx, feet.getY(), feet.getZ() + ahead - used.minZ());
            default -> new BlockPos(cx, feet.getY(), feet.getZ() - ahead - used.maxZ());
        };
    }

    private static void reply(CommandSourceStack src, String key, Object... args) {
        src.sendSuccess(() -> Component.translatable("command.terres_brisees." + key, args), false);
    }

    private static int fail(CommandSourceStack src, String key, Object... args) {
        src.sendFailure(Component.translatable("command.terres_brisees." + key, args));
        return 0;
    }
}
