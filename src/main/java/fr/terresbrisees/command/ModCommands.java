package fr.terresbrisees.command;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import fr.terresbrisees.TerresBrisees;
import fr.terresbrisees.building.BuildingManager;
import fr.terresbrisees.building.Site;
import fr.terresbrisees.building.WorldState;
import fr.terresbrisees.data.ContentLoader;
import fr.terresbrisees.progression.ProgressionManager;
import java.util.function.BiFunction;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.IdentifierArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

public final class ModCommands {
    private ModCommands() {}

    public static void register(RegisterCommandsEvent event) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("terres_brisees")
                .then(Commands.literal("livre").executes(ctx -> {
                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                    boolean given = BuildingManager.giveBook(player);
                    reply(ctx.getSource(), given ? "book_given" : "book_already");
                    return given ? 1 : 0;
                }))
                .then(Commands.literal("etat").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(ctx -> {
                    WorldState state = BuildingManager.state();
                    if (state.sites.isEmpty()) {
                        reply(ctx.getSource(), "no_sites");
                        return 0;
                    }
                    for (Site s : state.sites.values()) {
                        ctx.getSource().sendSuccess(() -> Component.literal(BuildingManager.describe(s)), false);
                        if (!s.completed) {
                            reply(ctx.getSource(), "remaining", BuildingManager.materialsText(s));
                            reply(ctx.getSource(), "contributions", BuildingManager.contributionsText(s));
                        }
                    }
                    reply(ctx.getSource(), "storage", state.storage.used(), BuildingManager.storageCapacity(), BuildingManager.storageText());
                    reply(ctx.getSource(), "refunds", state.refunds.size(),
                            state.refunds.stream().mapToInt(r -> r.total()).sum());
                    return state.sites.size();
                }))
                .then(Commands.literal("progression").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(ctx -> {
                    reply(ctx.getSource(), "quests", ProgressionManager.describe());
                    reply(ctx.getSource(), "schematics", ProgressionManager.schematicsText());
                    reply(ctx.getSource(), "comforts", ProgressionManager.comfortsText());
                    return 1;
                }))
                .then(Commands.literal("activites").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .then(Commands.argument("joueur", net.minecraft.commands.arguments.EntityArgument.player()).executes(ctx -> {
                            ServerPlayer player = net.minecraft.commands.arguments.EntityArgument.getPlayer(ctx, "joueur");
                            ctx.getSource().sendSuccess(() -> Component.literal(fr.terresbrisees.activity.ActivityManager.describe(player)), false);
                            return 1;
                        })))
                .then(Commands.literal("ateliers").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .then(Commands.argument("joueur", net.minecraft.commands.arguments.EntityArgument.player()).executes(ctx -> {
                            ServerPlayer player = net.minecraft.commands.arguments.EntityArgument.getPlayer(ctx, "joueur");
                            ctx.getSource().sendSuccess(() -> Component.literal(fr.terresbrisees.workshop.WorkshopManager.describe(player)), false);
                            return 1;
                        })))
                .then(Commands.literal("monde").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(ctx -> {
                    ctx.getSource().sendSuccess(() -> Component.literal(fr.terresbrisees.expansion.ExpansionManager.describe()), false);
                    return 1;
                })
                        .then(Commands.literal("maree").then(Commands.argument("biome", com.mojang.brigadier.arguments.StringArgumentType.word()).executes(ctx -> {
                            fr.terresbrisees.expansion.ExpansionManager.startTide(TerresBrisees.id(com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "biome")));
                            return 1;
                        })))
                        .then(Commands.literal("defi").then(Commands.argument("defi", com.mojang.brigadier.arguments.StringArgumentType.word()).executes(ctx -> {
                            fr.terresbrisees.expansion.ExpansionManager.offer(com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "defi"));
                            return 1;
                        })))
                        .then(Commands.literal("murir").executes(ctx -> {
                            int n = fr.terresbrisees.expansion.Farming.ripen();
                            ctx.getSource().sendSuccess(() -> Component.literal(n + " bassin(s) ou mangeoire(s) prêt(s)"), false);
                            return n;
                        }))
                        .then(Commands.literal("confiance").then(Commands.argument("joueur", net.minecraft.commands.arguments.EntityArgument.player())
                                .then(Commands.argument("faction", com.mojang.brigadier.arguments.StringArgumentType.word())
                                        .then(Commands.argument("points", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1)).executes(ctx -> {
                                            fr.terresbrisees.expansion.ExpansionManager.trust(net.minecraft.commands.arguments.EntityArgument.getPlayer(ctx, "joueur"),
                                                    TerresBrisees.id(com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "faction")),
                                                    com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "points"));
                                            return 1;
                                        }))))))
                .then(Commands.literal("completion").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(ctx -> {
                    ctx.getSource().sendSuccess(() -> Component.literal(fr.terresbrisees.completion.CompletionManager.describe()), false);
                    return 1;
                }))
                .then(Commands.literal("succes").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(ctx -> {
                    ctx.getSource().sendSuccess(() -> Component.literal(fr.terresbrisees.completion.CompletionManager.describeAchievements("")), false);
                    return 1;
                }).then(Commands.argument("filtre", com.mojang.brigadier.arguments.StringArgumentType.word())
                        .suggests((ctx, b) -> SharedSuggestionProvider.suggest(fr.terresbrisees.data.CompletionLoader.get().achievements().keySet()
                                .stream().map(Identifier::getPath), b))
                        .executes(ctx -> {
                            String filter = com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "filtre");
                            ctx.getSource().sendSuccess(() -> Component.literal(fr.terresbrisees.completion.CompletionManager.describeAchievements(filter)), false);
                            return 1;
                        })))
                .then(Commands.literal("achever").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .then(Commands.argument("partie", com.mojang.brigadier.arguments.StringArgumentType.word())
                                .suggests((ctx, b) -> SharedSuggestionProvider.suggest(java.util.List.of("quetes", "boss", "salles", "musee", "succes", "familiers", "terroir", "monde", "epilogue", "vocations"), b))
                                .executes(ctx -> force(ctx.getSource(), com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "partie"), ""))
                                .then(Commands.literal("sauf").then(Commands.argument("element", com.mojang.brigadier.arguments.StringArgumentType.greedyString())
                                        .executes(ctx -> force(ctx.getSource(), com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "partie"),
                                                com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "element")))))))
                .then(Commands.literal("niveau").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .then(Commands.argument("batiment", IdentifierArgument.id())
                                .suggests((ctx, b) -> SharedSuggestionProvider.suggestResource(BuildingManager.state().sites.keySet(), b))
                                .then(Commands.argument("niveau", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1)).executes(ctx -> {
                                    int n = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "niveau");
                                    return run(ctx, (src, site) -> {
                                        if (!BuildingManager.setLevel(site, n)) {
                                            return fail(src, "bad_level", n);
                                        }
                                        src.sendSuccess(() -> Component.literal(BuildingManager.describe(site)), false);
                                        return 1;
                                    });
                                }))))
                .then(Commands.literal("eclats").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(ctx -> {
                    var s = BuildingManager.state().shards;
                    String got = s.obtained.stream().map(id -> id.getPath() + " (" + s.victories.getOrDefault(id, 0) + ")")
                            .collect(java.util.stream.Collectors.joining(", "));
                    reply(ctx.getSource(), "shards", s.obtained.size(), got.isEmpty() ? "aucun" : got);
                    for (var d : s.dungeons.values()) {
                        ctx.getSource().sendSuccess(() -> Component.literal(fr.terresbrisees.shard.DungeonManager.describe(d)), false);
                    }
                    return s.obtained.size();
                }))
                .then(Commands.literal("reinitialiser_donjon").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .then(Commands.argument("eclat", IdentifierArgument.id())
                                .suggests((ctx, b) -> SharedSuggestionProvider.suggestResource(ContentLoader.get().shards().keySet(), b))
                                .executes(ctx -> {
                                    Identifier id = IdentifierArgument.getId(ctx, "eclat");
                                    if (!ContentLoader.get().shards().containsKey(id) && id.getNamespace().equals(Identifier.DEFAULT_NAMESPACE)) {
                                        id = TerresBrisees.id(id.getPath());
                                    }
                                    var def = ContentLoader.get().shards().get(id);
                                    var d = BuildingManager.state().shards.dungeons.get(id);
                                    if (def == null || d == null) {
                                        return fail(ctx.getSource(), "unknown_shard", id.toString());
                                    }
                                    fr.terresbrisees.shard.DungeonManager.reset(def, d);
                                    ctx.getSource().sendSuccess(() -> Component.literal(fr.terresbrisees.shard.DungeonManager.describe(d)), false);
                                    return 1;
                                })))
                .then(Commands.literal("terminer_quete").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .then(Commands.argument("quete", IdentifierArgument.id())
                                .suggests((ctx, b) -> SharedSuggestionProvider.suggestResource(ContentLoader.get().quests().keySet(), b))
                                .executes(ctx -> {
                                    Identifier id = IdentifierArgument.getId(ctx, "quete");
                                    if (!ContentLoader.get().quests().containsKey(id) && id.getNamespace().equals(Identifier.DEFAULT_NAMESPACE)) {
                                        id = TerresBrisees.id(id.getPath());
                                    }
                                    if (!ProgressionManager.forceComplete(id)) {
                                        return fail(ctx.getSource(), "quest_unavailable", id.toString());
                                    }
                                    return 1;
                                })))
                .then(admin("deverrouiller", (src, s) -> {
                    if (!s.completed) {
                        return fail(src, "not_completed");
                    }
                    BuildingManager.setUnlocked(s, true);
                    reply(src, "unlocked", s.building.toString());
                    return 1;
                }))
                .then(admin("verrouiller", (src, s) -> {
                    if (!s.completed) {
                        return fail(src, "not_completed");
                    }
                    BuildingManager.setUnlocked(s, false);
                    reply(src, "locked", s.building.toString());
                    return 1;
                }))
                .then(admin("completer", (src, s) -> {
                    if (s.completed) {
                        return fail(src, "already_completed");
                    }
                    reply(src, "filled", BuildingManager.fill(s));
                    return 1;
                }))
                .then(admin("verifier_plan", (src, s) -> {
                    if (!s.completed) {
                        return fail(src, "not_completed");
                    }
                    var problems = BuildingManager.unsupported(s);
                    src.sendSuccess(() -> Component.literal(s.building + " niveau " + s.level + " : " + problems.size()
                            + " bloc(s) impossible(s) à poser" + (problems.isEmpty() ? "" : " : " + String.join(" ; ", problems))), false);
                    return 1;
                }))
                .then(admin("retirer", (src, s) -> {
                    BuildingManager.remove(s);
                    reply(src, "removed", s.building.toString());
                    return 1;
                }));
        SpawnCommands.attach(root);
        event.getDispatcher().register(root);
    }

    private static LiteralArgumentBuilder<CommandSourceStack> admin(String name, BiFunction<CommandSourceStack, Site, Integer> action) {
        return Commands.literal(name).requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.argument("batiment", IdentifierArgument.id())
                        .suggests((ctx, b) -> SharedSuggestionProvider.suggestResource(BuildingManager.state().sites.keySet(), b))
                        .executes(ctx -> run(ctx, action)));
    }

    private static int force(CommandSourceStack src, String part, String except) {
        if (!fr.terresbrisees.completion.CompletionManager.forcePart(part, except)) {
            return fail(src, "unknown_part", part);
        }
        src.sendSuccess(() -> Component.literal(fr.terresbrisees.completion.CompletionManager.describe()), false);
        return 1;
    }

    private static int run(CommandContext<CommandSourceStack> ctx, BiFunction<CommandSourceStack, Site, Integer> action) {
        Identifier id = IdentifierArgument.getId(ctx, "batiment");
        WorldState state = BuildingManager.state();
        Site site = state.sites.get(id);
        if (site == null && id.getNamespace().equals(Identifier.DEFAULT_NAMESPACE)) {
            site = state.sites.get(TerresBrisees.id(id.getPath()));
        }
        if (site == null) {
            return fail(ctx.getSource(), "unknown", id.toString());
        }
        return action.apply(ctx.getSource(), site);
    }

    private static void reply(CommandSourceStack src, String key, Object... args) {
        src.sendSuccess(() -> Component.translatable("command.terres_brisees." + key, args), false);
    }

    private static int fail(CommandSourceStack src, String key, Object... args) {
        src.sendFailure(Component.translatable("command.terres_brisees." + key, args));
        return 0;
    }
}
