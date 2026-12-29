package fr.terresbrisees.expansion;

import fr.terresbrisees.TerresBrisees;
import fr.terresbrisees.building.BuildingManager;
import fr.terresbrisees.building.Protection;
import fr.terresbrisees.data.BuildingDefinition.Cost;
import fr.terresbrisees.data.Expansion;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Adoption, growth, appearances and help of the familiars. */
public final class Familiars {
    private static final Map<UUID, Companion> LIVE = new HashMap<>();

    private Familiars() {}

    static void clear() {
        LIVE.clear();
    }

    static void adopt(ServerPlayer player, String id) {
        Expansion d = ExpansionManager.defs();
        Expansion.Familiar f = d.familiar(id);
        ExpansionState.Player p = ExpansionManager.state().player(player.getUUID());
        if (f == null) {
            return;
        }
        if (p.familiars.containsKey(id)) {
            ExpansionManager.error(player, "familiar_owned");
            return;
        }
        if (!ExpansionManager.met(f.requires())) {
            ExpansionManager.locked(player, f.requires());
            return;
        }
        if (!BuildingManager.pay(player, f.cost())) {
            return;
        }
        ExpansionState.Familiar mine = new ExpansionState.Familiar(id);
        p.familiars.put(id, mine);
        p.active = id;
        ExpansionManager.tell(player, "familiar_adopted", Component.translatable(f.name()));
        TerresBrisees.LOGGER.info("Familier adopté par {} : {}", player.getScoreboardName(), id);
        ExpansionManager.milestone("familier_" + id);
        unlockSkins(player, f, mine);
        ExpansionManager.dirty();
        keep(player);
    }

    static void summon(ServerPlayer player, String id) {
        ExpansionState.Player p = ExpansionManager.state().player(player.getUUID());
        if (id.isEmpty() || p.familiars.containsKey(id)) {
            p.active = id;
            ExpansionManager.dirty();
            keep(player);
        }
    }

    static void skin(ServerPlayer player, String arg) {
        String[] a = arg.split("/");
        if (a.length != 2) {
            return;
        }
        ExpansionState.Familiar mine = ExpansionManager.state().player(player.getUUID()).familiars.get(a[0]);
        if (mine == null || !mine.skins.contains(a[1])) {
            return;
        }
        mine.skin = a[1];
        ExpansionManager.dirty();
        TerresBrisees.LOGGER.info("Apparence du familier {} de {} : {}", a[0], player.getScoreboardName(), a[1]);
        keep(player);
    }

    static void buySkin(ServerPlayer player, String arg) {
        String[] a = arg.split("/");
        if (a.length != 2) {
            return;
        }
        Expansion.Familiar f = ExpansionManager.defs().familiar(a[0]);
        ExpansionState.Familiar mine = ExpansionManager.state().player(player.getUUID()).familiars.get(a[0]);
        Expansion.Skin s = f == null ? null : f.skin(a[1]);
        if (mine == null || s == null || !s.forSale() || mine.skins.contains(s.id())) {
            return;
        }
        if (!BuildingManager.pay(player, s.cost())) {
            return;
        }
        TerresBrisees.LOGGER.info("Apparence achetée par {} : {}/{} contre {}", player.getScoreboardName(), f.id(), s.id(),
                fr.terresbrisees.activity.ActivityManager.text(s.cost()));
        mine.skin = s.id();
        grant(player, f, mine, s);
        keep(player);
    }

    static void feed(ServerPlayer player, String id) {
        Expansion d = ExpansionManager.defs();
        ExpansionState.Familiar mine = ExpansionManager.state().player(player.getUUID()).familiars.get(id);
        Expansion.Familiar f = d.familiar(id);
        if (mine == null || f == null) {
            return;
        }
        if (BuildingManager.levelOf(d.menagerie()) < 1) {
            ExpansionManager.locked(player, new fr.terresbrisees.data.BuildingDefinition.Requirement(d.menagerie(), 1));
            return;
        }
        if (mine.level >= d.maxLevel()) {
            ExpansionManager.error(player, "familiar_max");
            return;
        }
        if (!BuildingManager.pay(player, List.of(new Cost(d.treat(), 1)))) {
            return;
        }
        int xp = 20 + BuildingManager.levelOf(d.menagerie());
        ExpansionManager.tell(player, "familiar_fed", Component.translatable(f.name()), xp);
        gain(player, f, mine, xp);
        ExpansionManager.count("x_friandise");
    }

    /** Returns the active familiar of a player, or null. */
    static ExpansionState.Familiar active(ServerPlayer player) {
        ExpansionState.Player p = ExpansionManager.state().player(player.getUUID());
        return p.active.isEmpty() ? null : p.familiars.get(p.active);
    }

    static void gain(ServerPlayer player, Expansion.Familiar f, ExpansionState.Familiar mine, int xp) {
        int max = ExpansionManager.defs().maxLevel();
        if (mine.level >= max) {
            return;
        }
        mine.xp += fr.terresbrisees.activity.Vocations.familiarXp(player, xp);
        while (mine.level < max && mine.xp >= Expansion.xpFor(mine.level)) {
            mine.xp -= Expansion.xpFor(mine.level);
            mine.level++;
            ExpansionManager.tell(player, "familiar_level", Component.translatable(f.name()), mine.level);
            TerresBrisees.LOGGER.info("Familier {} de {} au niveau {}", f.id(), player.getScoreboardName(), mine.level);
        }
        if (mine.level >= max) {
            mine.xp = 0;
        }
        unlockSkins(player, f, mine);
        ExpansionManager.dirty();
        ExpansionManager.touch(player);
    }

    /** Appearances already unlocked stay unlocked, whatever rule granted them. */
    static void unlockSkins(ServerPlayer player, Expansion.Familiar f, ExpansionState.Familiar mine) {
        for (Expansion.Skin s : f.skins()) {
            if (mine.skins.contains(s.id()) || s.target() == null) {
                continue;
            }
            boolean ok = switch (s.unlock()) {
                case "quest" -> {
                    var q = ExpansionManager.world().progress.quests.get(s.target());
                    yield q != null && q.status == fr.terresbrisees.progression.ProgressState.Status.DONE;
                }
                case "achievement" -> fr.terresbrisees.completion.CompletionManager.earned(s.target());
                default -> false;
            };
            if (ok) {
                grant(player, f, mine, s);
            }
        }
    }

    private static void grant(ServerPlayer player, Expansion.Familiar f, ExpansionState.Familiar mine, Expansion.Skin s) {
        mine.skins.add(s.id());
        if (f.skin(mine.skin) == null) {
            mine.skin = s.id();
        }
        ExpansionManager.tell(player, "familiar_skin", Component.translatable(f.name()), Component.translatable(s.name()));
        TerresBrisees.LOGGER.info("Apparence débloquée pour {} : {}/{}", player.getScoreboardName(), f.id(), s.id());
        ExpansionManager.milestone("familier_" + f.id() + "_" + s.id());
        ExpansionManager.dirty();
        ExpansionManager.touch(player);
    }

    private static String texture(Expansion.Familiar f, ExpansionState.Familiar mine) {
        return f.texture(mine.skins.contains(mine.skin) ? f.skin(mine.skin) : null);
    }

    static boolean out(ServerPlayer player) {
        Companion c = LIVE.get(player.getUUID());
        return c != null && !c.isRemoved() && c.level() == player.level() && c.distanceTo(player) < 24;
    }

    /** Keeps the active familiar beside its owner. */
    static void keep(ServerPlayer player) {
        ExpansionState.Player p = ExpansionManager.state().players.get(player.getUUID());
        Companion c = LIVE.get(player.getUUID());
        ExpansionState.Familiar mine = p == null || p.active.isEmpty() ? null : p.familiars.get(p.active);
        Expansion.Familiar f = mine == null ? null : ExpansionManager.defs().familiar(mine.id);
        if (f == null || !player.isAlive() || player.isSpectator()) {
            if (c != null) {
                c.discard();
                LIVE.remove(player.getUUID());
            }
            return;
        }
        ServerLevel level = player.level();
        for (ExpansionState.Familiar o : p.familiars.values()) {
            Expansion.Familiar of = ExpansionManager.defs().familiar(o.id);
            if (of != null) {
                unlockSkins(player, of, o);
            }
        }
        if (c == null || c.isRemoved() || c.level() != level || !c.kind.equals(f.id())) {
            if (c != null) {
                c.discard();
            }
            c = ExpansionRegistry.FAMILIAR.get().create(level, EntitySpawnReason.EVENT);
            if (c == null) {
                return;
            }
            c.owner = player.getUUID();
            c.kind = f.id();
            c.snapTo(player.getX() + 1, player.getY() + (c.flying() ? 1.5 : 0), player.getZ() + 1, player.getYRot(), 0);
            c.setNoGravity(c.flying());
            c.setCustomName(Component.translatable(f.name()));
            c.look("familier_" + f.id(), texture(f, mine));
            level.addFreshEntity(c);
            LIVE.put(player.getUUID(), c);
        } else {
            c.look("familier_" + f.id(), texture(f, mine));
        }
    }

    static void step(ServerLevel level, Companion c, ServerPlayer player) {
        ExpansionState.Familiar mine = active(player);
        Expansion.Familiar f = mine == null ? null : ExpansionManager.defs().familiar(mine.id);
        if (f == null || !f.id().equals(c.kind) || LIVE.get(player.getUUID()) != c) {
            c.discard();
            return;
        }
        int lv = mine.level;
        Mob target = null;
        if (f.kind().equals("combat")) {
            target = level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(8 + lv / 2), m -> m instanceof Enemy && m.isAlive())
                    .stream().min(Comparator.comparingDouble(m -> m.distanceToSqr(player))).orElse(null);
        }
        if (target != null) {
            c.follow(target.position(), 1.5, 1.4);
            c.getLookControl().setLookAt(target);
            if (c.distanceTo(target) < 2.5 + target.getBbWidth() / 2 && c.timer % 20 == 0) {
                c.act();
                if (target.hurtServer(level, level.damageSources().playerAttack(player), 2 + lv * 0.6f)) {
                    gain(player, f, mine, 1);
                }
            }
        } else {
            Vec3 side = player.position().add(c.flying() ? new Vec3(1.2, 1.6, 0.8) : new Vec3(1, 0, 1));
            c.follow(side, c.flying() ? 0.4 : 2.0, 1.2);
            if (c.getNavigation().isDone() && !c.flying()) {
                c.getLookControl().setLookAt(player);
            }
        }
        if (c.timer % 40 != 0) {
            return;
        }
        int cycle = c.timer / 40;
        switch (f.kind()) {
            case "harvest" -> {
                if (cycle % Math.max(1, 4 - lv / 3) == 0) {
                    harvest(level, c, player, f, mine);
                }
            }
            case "scout" -> {
                int r = 12 + lv * 2;
                List<Mob> mobs = level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(r), m -> m instanceof Enemy && m.isAlive());
                for (Mob m : mobs) {
                    m.addEffect(new MobEffectInstance(MobEffects.GLOWING, 60, 0, true, false));
                }
                if (!mobs.isEmpty() && cycle % 5 == 0) {
                    gain(player, f, mine, 1);
                }
                if (cycle % 10 == 0) {
                    BlockPos chest = ExpansionManager.nearestChest(level, player.blockPosition(), 24 + lv * 2);
                    if (chest != null) {
                        player.sendOverlayMessage(ExpansionManager.msg("familiar_chest", Component.translatable(f.name()), chest.getX(), chest.getY(),
                                chest.getZ()));
                        level.sendParticles(ParticleTypes.END_ROD, chest.getX() + 0.5, chest.getY() + 1.5, chest.getZ() + 0.5, 20, 0.2, 0.8, 0.2, 0.01);
                        gain(player, f, mine, 3);
                    }
                }
            }
            case "combat" -> {
                if (lv >= 5 && target != null) {
                    buff(player, MobEffects.RESISTANCE, 0);
                }
            }
            case "water" -> {
                if (player.isInWater()) {
                    buff(player, MobEffects.WATER_BREATHING, 0);
                    buff(player, MobEffects.DOLPHINS_GRACE, lv >= 6 ? 1 : 0);
                    if (cycle % 5 == 0) {
                        gain(player, f, mine, 2);
                    }
                    if (cycle % Math.max(10, 30 - lv * 2) == 0) {
                        Identifier biome = ExpansionManager.biome(level, player.blockPosition());
                        Item catchItem = ExpansionManager.defs().fish().stream().filter(x -> x.biomes().contains(biome)).map(Expansion.Fish::product)
                                .findFirst().orElse(Items.COD);
                        found(player, f, mine, catchItem, 1 + lv / 5);
                    }
                }
            }
            case "dimension" -> {
                var dim = level.dimension();
                if (dim == Level.NETHER) {
                    buff(player, MobEffects.FIRE_RESISTANCE, 0);
                } else if (dim == Level.END) {
                    buff(player, MobEffects.SLOW_FALLING, 0);
                } else if (dim.identifier().equals(TerresBrisees.id("paradis"))) {
                    buff(player, MobEffects.SLOW_FALLING, 0);
                    buff(player, MobEffects.SPEED, 0);
                } else if (dim.identifier().equals(TerresBrisees.id("enfers"))) {
                    buff(player, MobEffects.NIGHT_VISION, 0);
                    buff(player, MobEffects.FIRE_RESISTANCE, 0);
                } else {
                    buff(player, MobEffects.SPEED, 0);
                }
                if (cycle % 10 == 0) {
                    gain(player, f, mine, 2);
                }
                if (dim != Level.OVERWORLD && cycle % Math.max(15, 40 - lv * 2) == 0) {
                    String crop = dim == Level.NETHER ? "poivre_infernal" : dim == Level.END ? "fruit_du_vide"
                            : dim.identifier().equals(TerresBrisees.id("paradis")) ? "lys_celeste" : "spore_abyssale";
                    found(player, f, mine, ExpansionRegistry.item(crop), 1);
                }
            }
            default -> {}
        }
    }

    private static void buff(ServerPlayer p, Holder<MobEffect> e, int amp) {
        MobEffectInstance cur = p.getEffect(e);
        if (cur == null || cur.getDuration() < 240) {
            p.addEffect(new MobEffectInstance(e, 300, amp, true, false, true));
        }
    }

    private static void found(ServerPlayer player, Expansion.Familiar f, ExpansionState.Familiar mine, Item item, int n) {
        List<Cost> out = List.of(new Cost(item, n));
        ExpansionManager.give(player, out);
        player.sendOverlayMessage(ExpansionManager.msg("familiar_found", Component.translatable(f.name()), ExpansionManager.items(out)));
        gain(player, f, mine, 4);
    }

    private static void harvest(ServerLevel level, Companion c, ServerPlayer player, Expansion.Familiar f, ExpansionState.Familiar mine) {
        int r = 3 + mine.level / 3;
        BlockPos at = player.blockPosition();
        int done = 0;
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-r, -2, -r), at.offset(r, 2, r))) {
            BlockState st = level.getBlockState(p);
            if (!(st.getBlock() instanceof CropBlock crop) || !crop.isMaxAge(st) || Protection.isLocked(level, p)) {
                continue;
            }
            BlockPos pos = p.immutable();
            List<ItemStack> drops = Block.getDrops(st, level, pos, null, player, ItemStack.EMPTY);
            boolean seed = false;
            Item seedItem = st.getCloneItemStack(level, pos, false).getItem();
            for (ItemStack d : drops) {
                if (!seed && d.is(seedItem)) {
                    d.shrink(1);
                    seed = true;
                }
                if (!d.isEmpty()) {
                    player.getInventory().placeItemBackInInventory(d.copy());
                    ExpansionManager.obtained(d.getItem());
                }
            }
            level.setBlock(pos, crop.getStateForAge(0), 2);
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 5, 0.3, 0.3, 0.3, 0);
            ExpansionManager.harvested(player, level, pos, st);
            if (crop instanceof fr.terresbrisees.workshop.BrokenCrop) {
                fr.terresbrisees.completion.AchievementProgress.count("harvest");
            }
            if (++done >= 1 + mine.level / 4) {
                break;
            }
        }
        if (done > 0) {
            c.act();
            gain(player, f, mine, 2 * done);
            TerresBrisees.LOGGER.info("Le glaneur de {} récolte {} culture(s)", player.getScoreboardName(), done);
        }
    }
}
