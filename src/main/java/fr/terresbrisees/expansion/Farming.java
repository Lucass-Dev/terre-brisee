package fr.terresbrisees.expansion;

import fr.terresbrisees.TerresBrisees;
import fr.terresbrisees.data.BuildingDefinition.Cost;
import fr.terresbrisees.data.Expansion;
import java.util.Iterator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** Aquaculture basins, seasonal troughs, irrigation and greenhouse glass. */
public final class Farming {
    static final int BASIN_SECONDS = 90;
    static final int TROUGH_SECONDS = 90;

    private Farming() {}

    public static boolean irrigated(ServerLevel level, BlockPos pos) {
        Block canal = ExpansionRegistry.block("canal_irrigation");
        for (BlockPos p : BlockPos.betweenClosed(pos.offset(-4, -2, -4), pos.offset(4, 0, 4))) {
            if (level.getBlockState(p).is(canal)) {
                return true;
            }
        }
        return false;
    }

    public static boolean sheltered(ServerLevel level, BlockPos pos) {
        Block glass = ExpansionRegistry.block("verre_serre");
        for (int dy = 1; dy <= 8; dy++) {
            if (level.getBlockState(pos.above(dy)).is(glass)) {
                return true;
            }
        }
        return false;
    }

    public static boolean nearWater(ServerLevel level, BlockPos pos) {
        for (Direction d : Direction.values()) {
            if (level.getFluidState(pos.relative(d)).is(FluidTags.WATER)) {
                return true;
            }
        }
        return false;
    }

    private static Component name(Item i) {
        return new ItemStack(i).getHoverName();
    }

    static void use(ServerLevel level, BlockPos pos, String kind, ServerPlayer player, ItemStack held) {
        Expansion d = ExpansionManager.defs();
        ExpansionState s = ExpansionManager.state();
        if (s == null || !d.present()) {
            return;
        }
        var dim = level.dimension().identifier();
        ExpansionState.Plot plot = s.plot(dim, pos);
        long now = ExpansionManager.now();
        if (kind.equals("basin")) {
            if (plot == null) {
                Expansion.Fish fish = d.fish().stream().filter(f -> held.is(f.fry())).findFirst().orElse(null);
                if (fish == null) {
                    ExpansionManager.tell(player, "basin_empty");
                    return;
                }
                if (!nearWater(level, pos)) {
                    ExpansionManager.error(player, "basin_water");
                    return;
                }
                held.consume(1, player);
                s.plots.add(new ExpansionState.Plot(dim, pos, fish.id(), 0));
                show(level, pos, 1);
                ExpansionManager.tell(player, "basin_stocked", name(fish.product()));
                TerresBrisees.LOGGER.info("Bassin d’aquaculture en {} : {} relâche {}", pos.toShortString(), player.getScoreboardName(), fish.id());
                ExpansionManager.dirty();
                return;
            }
            Expansion.Fish fish = d.fish(plot.stock);
            if (fish == null) {
                s.plots.remove(plot);
                return;
            }
            if (plot.ready == 0) {
                if (!held.is(d.bait())) {
                    ExpansionManager.tell(player, "basin_hungry");
                    return;
                }
                if (!nearWater(level, pos)) {
                    ExpansionManager.error(player, "basin_water");
                    return;
                }
                held.consume(1, player);
                boolean home = dim.equals(fish.dimension());
                int t = home ? BASIN_SECONDS : BASIN_SECONDS * 2;
                plot.ready = now + t;
                show(level, pos, 1);
                ExpansionManager.tell(player, "basin_fed", t);
                ExpansionManager.dirty();
                return;
            }
            if (plot.ready > now) {
                ExpansionManager.tell(player, "basin_growing", plot.ready - now);
                return;
            }
            int n = 2 + level.getRandom().nextInt(2) + (dim.equals(fish.dimension()) ? 1 : 0);
            List<Cost> out = new java.util.ArrayList<>(List.of(new Cost(fish.product(), n)));
            if (level.getRandom().nextInt(5) == 0) {
                out.add(new Cost(fish.fry(), 1));
            }
            ExpansionManager.give(player, out);
            plot.ready = 0;
            show(level, pos, 1);
            level.sendParticles(ParticleTypes.SPLASH, pos.getX() + 0.5, pos.getY() + 1.1, pos.getZ() + 0.5, 20, 0.3, 0.1, 0.3, 0.1);
            ExpansionManager.count("x_bassin");
            ExpansionManager.tell(player, "basin_harvest", ExpansionManager.items(out));
            TerresBrisees.LOGGER.info("Récolte d’aquaculture de {} : {}", player.getScoreboardName(), fr.terresbrisees.activity.ActivityManager.text(out));
            return;
        }
        // Trough
        if (plot == null) {
            if (!held.is(d.fodder())) {
                ExpansionManager.tell(player, "trough_empty");
                return;
            }
            if (animals(level, pos) == 0) {
                ExpansionManager.error(player, "trough_no_animal");
                return;
            }
            held.consume(1, player);
            Expansion.Season season = ExpansionManager.seasonAt(level, pos);
            s.plots.add(new ExpansionState.Plot(dim, pos, season.id(), now + TROUGH_SECONDS));
            show(level, pos, 1);
            ExpansionManager.tell(player, "trough_fed", TROUGH_SECONDS);
            ExpansionManager.dirty();
            return;
        }
        if (plot.ready > now) {
            ExpansionManager.tell(player, "trough_growing", plot.ready - now);
            return;
        }
        int herd = animals(level, pos);
        if (herd == 0) {
            ExpansionManager.error(player, "trough_no_animal");
            return;
        }
        Expansion.Season season = d.season(plot.stock);
        if (season == null) {
            season = ExpansionManager.seasonAt(level, pos);
        }
        List<Cost> out = List.of(new Cost(season.livestock(), Math.min(6, 1 + herd)));
        ExpansionManager.give(player, out);
        s.plots.remove(plot);
        show(level, pos, 0);
        ExpansionManager.count("x_elevage");
        fr.terresbrisees.completion.AchievementProgress.best("s_troupeau", herd);
        ExpansionManager.tell(player, "trough_harvest", Component.translatable(season.name()), ExpansionManager.items(out));
        TerresBrisees.LOGGER.info("Récolte d’élevage de {} : {}", player.getScoreboardName(), fr.terresbrisees.activity.ActivityManager.text(out));
    }

    private static int animals(ServerLevel level, BlockPos pos) {
        return level.getEntitiesOfClass(Animal.class, new AABB(pos).inflate(6), Animal::isAlive).size();
    }

    private static void show(ServerLevel level, BlockPos pos, int v) {
        BlockState st = level.getBlockState(pos);
        if (st.getBlock() instanceof FarmBlock && st.getValue(FarmBlock.STATE) != v) {
            level.setBlock(pos, st.setValue(FarmBlock.STATE, v), Block.UPDATE_CLIENTS);
        }
    }

    static void removed(ServerLevel level, BlockPos pos) {
        ExpansionState s = ExpansionManager.state();
        if (s == null) {
            return;
        }
        ExpansionState.Plot plot = s.plot(level.dimension().identifier(), pos);
        if (plot == null) {
            return;
        }
        s.plots.remove(plot);
        Expansion.Fish fish = ExpansionManager.defs().fish(plot.stock);
        if (fish != null) {
            Block.popResource(level, pos, new ItemStack(fish.fry()));
        }
        ExpansionManager.dirty();
    }

    static void tick() {
        ExpansionState s = ExpansionManager.state();
        long now = ExpansionManager.now();
        for (Iterator<ExpansionState.Plot> it = s.plots.iterator(); it.hasNext(); ) {
            ExpansionState.Plot p = it.next();
            ServerLevel level = ExpansionManager.server().getLevel(ResourceKey.create(Registries.DIMENSION, p.dimension));
            if (level == null || !level.isLoaded(p.pos)) {
                continue;
            }
            if (!(level.getBlockState(p.pos).getBlock() instanceof FarmBlock)) {
                it.remove();
                ExpansionManager.dirty();
                continue;
            }
            if (p.ready > 0 && p.ready <= now) {
                show(level, p.pos, 2);
            }
        }
    }

    /** Makes every basin and trough ready at once, for testing. */
    public static int ripen() {
        int n = 0;
        for (ExpansionState.Plot p : ExpansionManager.state().plots) {
            if (p.ready > 0) {
                p.ready = 1;
                n++;
            }
        }
        tick();
        ExpansionManager.dirty();
        return n;
    }
}
