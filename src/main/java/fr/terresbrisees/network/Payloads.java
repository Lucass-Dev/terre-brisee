package fr.terresbrisees.network;

import fr.terresbrisees.TerresBrisees;
import fr.terresbrisees.data.BookPage;
import fr.terresbrisees.data.BuildingDefinition;
import fr.terresbrisees.data.ContentLoader;
import fr.terresbrisees.data.Schematic;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;

public final class Payloads {
    private Payloads() {}

    private static <T> StreamCodec<RegistryFriendlyByteBuf, T> codec(BiConsumer<FriendlyByteBuf, T> w, Function<FriendlyByteBuf, T> r) {
        return StreamCodec.of(w::accept, r::apply);
    }

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> type(String name) {
        return new CustomPacketPayload.Type<>(TerresBrisees.id(name));
    }

    private static <T> void writeList(FriendlyByteBuf b, List<T> list, BiConsumer<FriendlyByteBuf, T> w) {
        b.writeVarInt(list.size());
        for (T t : list) {
            w.accept(b, t);
        }
    }

    private static <T> List<T> readList(FriendlyByteBuf b, Function<FriendlyByteBuf, T> r) {
        int n = b.readVarInt();
        List<T> list = new ArrayList<>(Math.min(n, 4096));
        for (int i = 0; i < n; i++) {
            list.add(r.apply(b));
        }
        return list;
    }

    private static void writeVec(FriendlyByteBuf b, Vec3i v) {
        b.writeVarInt(v.getX());
        b.writeVarInt(v.getY());
        b.writeVarInt(v.getZ());
    }

    private static Vec3i readVec(FriendlyByteBuf b) {
        return new Vec3i(b.readVarInt(), b.readVarInt(), b.readVarInt());
    }

    private static void writeItem(FriendlyByteBuf b, Item item) {
        b.writeIdentifier(BuiltInRegistries.ITEM.getKey(item));
    }

    private static Item readItem(FriendlyByteBuf b) {
        return BuiltInRegistries.ITEM.getValue(b.readIdentifier());
    }

    private static void writeBuilding(FriendlyByteBuf b, BuildingDefinition d) {
        b.writeIdentifier(d.id());
        b.writeUtf(d.name());
        b.writeUtf(d.description());
        writeVec(b, d.footprint());
        writeList(b, d.levels(), (buf, l) -> {
            buf.writeVarInt(l.level());
            buf.writeIdentifier(l.schematicId());
            buf.writeBoolean(l.unlockedAtStart());
            writeList(buf, l.cost(), (c, cost) -> {
                writeItem(c, cost.item());
                c.writeVarInt(cost.count());
            });
            writeList(buf, l.schematic().blocks(), (c, e) -> {
                c.writeBlockPos(e.pos());
                c.writeVarInt(Block.getId(e.state()));
            });
        });
    }

    private static BuildingDefinition readBuilding(FriendlyByteBuf b) {
        Identifier id = b.readIdentifier();
        String name = b.readUtf();
        String desc = b.readUtf();
        Vec3i fp = readVec(b);
        List<BuildingDefinition.Level> levels = readList(b, buf -> {
            int level = buf.readVarInt();
            Identifier sid = buf.readIdentifier();
            boolean start = buf.readBoolean();
            var cost = readList(buf, c -> new BuildingDefinition.Cost(readItem(c), c.readVarInt()));
            var blocks = readList(buf, c -> new Schematic.Entry(c.readBlockPos(), Block.stateById(c.readVarInt())));
            return new BuildingDefinition.Level(level, sid, new Schematic(fp, blocks), start, cost);
        });
        return new BuildingDefinition(id, name, desc, fp, levels);
    }

    private static void writePage(FriendlyByteBuf b, BookPage p) {
        b.writeIdentifier(p.id());
        b.writeVarInt(p.order());
        b.writeUtf(p.title());
        b.writeUtf(p.text());
        b.writeBoolean(p.requiredBuilding() != null);
        if (p.requiredBuilding() != null) {
            b.writeIdentifier(p.requiredBuilding());
            b.writeVarInt(p.requiredLevel());
        }
    }

    private static BookPage readPage(FriendlyByteBuf b) {
        Identifier id = b.readIdentifier();
        int order = b.readVarInt();
        String title = b.readUtf();
        String text = b.readUtf();
        Identifier req = null;
        int lvl = 0;
        if (b.readBoolean()) {
            req = b.readIdentifier();
            lvl = b.readVarInt();
        }
        return new BookPage(id, order, title, text, req, lvl);
    }

    /** Content definitions, sent on join and after /reload. */
    public record Content(ContentLoader.Content content) implements CustomPacketPayload {
        public static final Type<Content> TYPE = Payloads.type("content");
        public static final StreamCodec<RegistryFriendlyByteBuf, Content> CODEC = codec((b, p) -> {
            writeList(b, List.copyOf(p.content.buildings().values()), Payloads::writeBuilding);
            writeList(b, p.content.pages(), Payloads::writePage);
        }, b -> {
            Map<Identifier, BuildingDefinition> map = new LinkedHashMap<>();
            for (BuildingDefinition d : readList(b, Payloads::readBuilding)) {
                map.put(d.id(), d);
            }
            return new Content(new ContentLoader.Content(map, readList(b, Payloads::readPage)));
        });

        @Override
        public Type<Content> type() {
            return TYPE;
        }
    }

    public record Material(Item item, int count) {}

    public record SiteView(Identifier building, int level, ResourceKey<Level> dimension, BlockPos origin,
            Rotation rotation, UUID placer, String placerName, boolean completed, boolean unlocked, boolean started,
            int done, int total, List<Material> remaining) {

        public boolean ready() {
            return !completed && total > 0 && done == total;
        }

        static void write(FriendlyByteBuf b, SiteView s) {
            b.writeIdentifier(s.building);
            b.writeVarInt(s.level);
            b.writeIdentifier(s.dimension.identifier());
            b.writeBlockPos(s.origin);
            b.writeVarInt(s.rotation.ordinal());
            b.writeUUID(s.placer);
            b.writeUtf(s.placerName);
            b.writeBoolean(s.completed);
            b.writeBoolean(s.unlocked);
            b.writeBoolean(s.started);
            b.writeVarInt(s.done);
            b.writeVarInt(s.total);
            writeList(b, s.remaining, (c, m) -> {
                writeItem(c, m.item());
                c.writeVarInt(m.count());
            });
        }

        static SiteView read(FriendlyByteBuf b) {
            return new SiteView(b.readIdentifier(), b.readVarInt(),
                    ResourceKey.create(Registries.DIMENSION, b.readIdentifier()), b.readBlockPos(),
                    Rotation.values()[b.readVarInt()], b.readUUID(), b.readUtf(), b.readBoolean(), b.readBoolean(),
                    b.readBoolean(), b.readVarInt(), b.readVarInt(),
                    readList(b, c -> new Material(readItem(c), c.readVarInt())));
        }
    }

    /** Full list of sites on join, or only the changed ones afterwards. */
    public record Sites(boolean full, List<SiteView> sites, List<Identifier> removed) implements CustomPacketPayload {
        public static final Type<Sites> TYPE = Payloads.type("sites");
        public static final StreamCodec<RegistryFriendlyByteBuf, Sites> CODEC = codec((b, p) -> {
            b.writeBoolean(p.full);
            writeList(b, p.sites, SiteView::write);
            writeList(b, p.removed, FriendlyByteBuf::writeIdentifier);
        }, b -> new Sites(b.readBoolean(), readList(b, SiteView::read), readList(b, FriendlyByteBuf::readIdentifier)));

        @Override
        public Type<Sites> type() {
            return TYPE;
        }
    }

    public record Place(Identifier building, BlockPos origin, Rotation rotation) implements CustomPacketPayload {
        public static final Type<Place> TYPE = Payloads.type("place");
        public static final StreamCodec<RegistryFriendlyByteBuf, Place> CODEC = codec((b, p) -> {
            b.writeIdentifier(p.building);
            b.writeBlockPos(p.origin);
            b.writeVarInt(p.rotation.ordinal());
        }, b -> {
            Identifier id = b.readIdentifier();
            BlockPos pos = b.readBlockPos();
            int r = b.readVarInt();
            return new Place(id, pos, Rotation.values()[Math.floorMod(r, 4)]);
        });

        @Override
        public Type<Place> type() {
            return TYPE;
        }
    }

    public record Validate(Identifier building) implements CustomPacketPayload {
        public static final Type<Validate> TYPE = Payloads.type("validate");
        public static final StreamCodec<RegistryFriendlyByteBuf, Validate> CODEC = codec(
                (b, p) -> b.writeIdentifier(p.building), b -> new Validate(b.readIdentifier()));

        @Override
        public Type<Validate> type() {
            return TYPE;
        }
    }
}
