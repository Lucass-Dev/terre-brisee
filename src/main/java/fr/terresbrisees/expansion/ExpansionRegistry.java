package fr.terresbrisees.expansion;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import fr.terresbrisees.workshop.WorkshopItem;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.Consumables;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.TransparentBlock;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/** The items, blocks and creatures of the 1.2.0 expansion, listed in terres_brisees_expansion.json. */
public final class ExpansionRegistry {
    public static final Map<String, DeferredItem<Item>> ITEMS = new LinkedHashMap<>();
    public static final Map<String, DeferredBlock<? extends Block>> BLOCKS = new LinkedHashMap<>();
    public static final Map<String, DeferredBlock<AdvancedCrop>> CROPS = new LinkedHashMap<>();
    public static final List<DeferredItem<? extends Item>> ALL = new ArrayList<>();
    public static final List<DeferredItem<BlockItem>> BLOCK_ITEMS = new ArrayList<>();
    public static DeferredHolder<EntityType<?>, EntityType<Companion>> FAMILIAR, CARAVAN, ALLY;

    private ExpansionRegistry() {}

    public static void register(DeferredRegister.Items items, DeferredRegister.Blocks blocks, DeferredRegister.Entities entities) {
        JsonObject root;
        try (var in = new InputStreamReader(Objects.requireNonNull(ExpansionRegistry.class.getResourceAsStream("/terres_brisees_expansion.json")),
                StandardCharsets.UTF_8)) {
            root = GsonHelper.parse(in);
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
        for (JsonElement el : root.getAsJsonArray("items")) {
            JsonObject o = el.getAsJsonObject();
            String id = GsonHelper.getAsString(o, "id");
            DeferredItem<Item> item = items.registerItem(id, p -> new ExpansionItem(id, p), p -> {
                if (o.has("food")) {
                    var f = o.getAsJsonArray("food");
                    FoodProperties food = new FoodProperties.Builder().nutrition(f.get(0).getAsInt()).saturationModifier(f.get(1).getAsFloat())
                            .alwaysEdible().build();
                    p = GsonHelper.getAsBoolean(o, "drink", false) ? p.stacksTo(16).food(food, Consumables.DEFAULT_DRINK) : p.food(food);
                }
                if (o.has("stack")) {
                    p = p.stacksTo(GsonHelper.getAsInt(o, "stack"));
                }
                return GsonHelper.getAsBoolean(o, "rare", false) ? p.rarity(Rarity.RARE) : p;
            });
            ITEMS.put(id, item);
            ALL.add(item);
        }
        for (JsonElement el : root.getAsJsonArray("blocks")) {
            JsonObject o = el.getAsJsonObject();
            String id = GsonHelper.getAsString(o, "id"), kind = GsonHelper.getAsString(o, "kind");
            DeferredBlock<? extends Block> b = switch (kind) {
                case "basin", "trough" -> blocks.registerBlock(id, p -> new FarmBlock(kind, p),
                        p -> p.mapColor(MapColor.WOOD).strength(1.5f).sound(SoundType.WOOD));
                case "glass" -> blocks.registerBlock(id, TransparentBlock::new, p -> p.mapColor(MapColor.COLOR_LIGHT_GREEN).strength(0.3f)
                        .sound(SoundType.GLASS).noOcclusion().isValidSpawn((s, l, pos, e) -> false).isRedstoneConductor((s, l, pos) -> false)
                        .isSuffocating((s, l, pos) -> false).isViewBlocking((s, l, pos) -> false));
                case "gate" -> blocks.registerBlock(id, RelayGate::new,
                        p -> p.mapColor(MapColor.COLOR_BLUE).strength(-1f, 3600000f).sound(SoundType.AMETHYST).lightLevel(s -> 15).noLootTable());
                case "canal" -> blocks.registerSimpleBlock(id, p -> p.mapColor(MapColor.STONE).strength(1.5f, 6f).sound(SoundType.STONE));
                default -> blocks.registerSimpleBlock(id, p -> p.mapColor(MapColor.DIRT).strength(0.6f).sound(SoundType.ROOTED_DIRT));
            };
            BLOCKS.put(id, b);
            BLOCK_ITEMS.add(items.registerSimpleBlockItem(b));
        }
        for (JsonElement el : root.getAsJsonArray("crops")) {
            JsonObject o = el.getAsJsonObject();
            String id = GsonHelper.getAsString(o, "id"), kind = GsonHelper.getAsString(o, "kind"), soil = GsonHelper.getAsString(o, "soil", "");
            DeferredBlock<AdvancedCrop> crop = blocks.registerBlock("culture_" + id, p -> new AdvancedCrop(id, kind, soil, p),
                    p -> p.mapColor(MapColor.PLANT).noCollision().randomTicks().instabreak().sound(SoundType.CROP).pushReaction(PushReaction.DESTROY));
            CROPS.put(id, crop);
            DeferredItem<Item> seed = items.registerItem("graines_" + id, p -> new BlockItem(crop.get(), p), Item.Properties::useItemDescriptionPrefix);
            ITEMS.put("graines_" + id, seed);
            ALL.add(seed);
        }
        FAMILIAR = entities.registerEntityType("familier", Companion::new, MobCategory.MISC,
                b -> b.sized(0.6f, 0.8f).fireImmune().noLootTable().noSave().clientTrackingRange(8));
        CARAVAN = entities.registerEntityType("caravane", Companion::new, MobCategory.MISC,
                b -> b.sized(1.4f, 1.4f).fireImmune().noLootTable().noSave().clientTrackingRange(10));
        ALLY = entities.registerEntityType("allie", Companion::new, MobCategory.MISC,
                b -> b.sized(1.2f, 2.6f).fireImmune().noLootTable().noSave().clientTrackingRange(10));
    }

    public static Item item(String id) {
        return ITEMS.get(id).get();
    }

    public static Block block(String id) {
        return BLOCKS.get(id).get();
    }

    /** Items with a behaviour of their own: drawn maps and fertilizer. */
    public static final class ExpansionItem extends WorkshopItem {
        private final String id;

        ExpansionItem(String id, Properties p) {
            super(p);
            this.id = id;
        }

        @Override
        public net.minecraft.world.InteractionResult use(net.minecraft.world.level.Level level, net.minecraft.world.entity.player.Player player,
                net.minecraft.world.InteractionHand hand) {
            if (id.equals("carte_dessinee") || id.equals("carte_stellaire")) {
                if (player instanceof net.minecraft.server.level.ServerPlayer sp) {
                    ExpansionManager.openMap(sp, id.equals("carte_stellaire"));
                }
                return net.minecraft.world.InteractionResult.SUCCESS;
            }
            return super.use(level, player, hand);
        }

        @Override
        public net.minecraft.world.InteractionResult useOn(net.minecraft.world.item.context.UseOnContext ctx) {
            if (id.equals("engrais")) {
                var level = ctx.getLevel();
                var pos = ctx.getClickedPos();
                var st = level.getBlockState(pos);
                if (st.getBlock() instanceof net.minecraft.world.level.block.CropBlock c && !c.isMaxAge(st)) {
                    if (level instanceof net.minecraft.server.level.ServerLevel sl) {
                        sl.setBlock(pos, c.getStateForAge(Math.min(c.getMaxAge(), c.getAge(st) + 4)), 2);
                        sl.sendParticles(net.minecraft.core.particles.ParticleTypes.HAPPY_VILLAGER, pos.getX() + 0.5, pos.getY() + 0.5,
                                pos.getZ() + 0.5, 8, 0.3, 0.3, 0.3, 0);
                        ctx.getItemInHand().consume(1, ctx.getPlayer());
                    }
                    return net.minecraft.world.InteractionResult.SUCCESS;
                }
            }
            return super.useOn(ctx);
        }
    }
}
