package fr.terresbrisees.network;

import fr.terresbrisees.TerresBrisees;
import fr.terresbrisees.data.BookPage;
import fr.terresbrisees.data.BuildingDefinition;
import fr.terresbrisees.data.ContentLoader;
import fr.terresbrisees.data.MoveCost;
import fr.terresbrisees.data.Schematic;
import fr.terresbrisees.data.StorageDefinition;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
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
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;

public final class Payloads {
    private Payloads() {}

    private static <T> StreamCodec<RegistryFriendlyByteBuf, T> codec(BiConsumer<RegistryFriendlyByteBuf, T> w,
            Function<RegistryFriendlyByteBuf, T> r) {
        return StreamCodec.of(w::accept, r::apply);
    }

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> type(String name) {
        return new CustomPacketPayload.Type<>(TerresBrisees.id(name));
    }

    private static <B extends FriendlyByteBuf, T> void writeList(B b, List<T> list, BiConsumer<B, T> w) {
        b.writeVarInt(list.size());
        for (T t : list) {
            w.accept(b, t);
        }
    }

    private static <B extends FriendlyByteBuf, T> List<T> readList(B b, Function<B, T> r) {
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

    private static Rotation readRotation(FriendlyByteBuf b) {
        return Rotation.values()[Math.floorMod(b.readVarInt(), 4)];
    }

    private static void writeReq(FriendlyByteBuf b, BuildingDefinition.Requirement r) {
        b.writeIdentifier(r.building());
        b.writeVarInt(r.level());
    }

    private static BuildingDefinition.Requirement readReq(FriendlyByteBuf b) {
        return new BuildingDefinition.Requirement(b.readIdentifier(), b.readVarInt());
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
            buf.writeBoolean(l.unlock() != null);
            if (l.unlock() != null) {
                writeReq(buf, l.unlock());
            }
            writeList(buf, l.requires(), Payloads::writeReq);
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
            var unlock = buf.readBoolean() ? readReq(buf) : null;
            var requires = readList(buf, Payloads::readReq);
            var cost = readList(buf, c -> new BuildingDefinition.Cost(readItem(c), c.readVarInt()));
            var blocks = readList(buf, c -> new Schematic.Entry(c.readBlockPos(), Block.stateById(c.readVarInt())));
            return new BuildingDefinition.Level(level, sid, new Schematic(fp, blocks), start, unlock, requires, cost);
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

    private static void writeStorageDef(FriendlyByteBuf b, StorageDefinition s) {
        b.writeBoolean(s != null);
        if (s == null) {
            return;
        }
        b.writeIdentifier(s.building());
        writeList(b, List.copyOf(s.capacity().entrySet()), (c, e) -> {
            c.writeVarInt(e.getKey());
            c.writeVarInt(e.getValue());
        });
        writeList(b, s.categories(), (c, cat) -> {
            c.writeUtf(cat.id());
            c.writeUtf(cat.name());
            writeItem(c, cat.icon());
            writeList(c, cat.tags(), (d, t) -> d.writeIdentifier(t.location()));
            writeList(c, List.copyOf(cat.items()), Payloads::writeItem);
        });
    }

    private static StorageDefinition readStorageDef(FriendlyByteBuf b) {
        if (!b.readBoolean()) {
            return null;
        }
        Identifier building = b.readIdentifier();
        Map<Integer, Integer> capacity = new HashMap<>();
        int n = b.readVarInt();
        for (int i = 0; i < n; i++) {
            capacity.put(b.readVarInt(), b.readVarInt());
        }
        var cats = readList(b, c -> new StorageDefinition.Category(c.readUtf(), c.readUtf(), readItem(c),
                readList(c, d -> TagKey.create(Registries.ITEM, d.readIdentifier())),
                new HashSet<>(readList(c, Payloads::readItem))));
        return new StorageDefinition(building, capacity, cats);
    }

    /** Content definitions, sent on join and after /reload. */
    public record Content(ContentLoader.Content content) implements CustomPacketPayload {
        public static final Type<Content> TYPE = Payloads.type("content");
        public static final StreamCodec<RegistryFriendlyByteBuf, Content> CODEC = codec((b, p) -> {
            writeList((FriendlyByteBuf) b, List.copyOf(p.content.buildings().values()), Payloads::writeBuilding);
            writeList((FriendlyByteBuf) b, p.content.pages(), Payloads::writePage);
            MoveCost m = p.content.moveCost();
            writeItem(b, m.item());
            b.writeVarInt(m.base());
            b.writeVarInt(m.perLevel());
            b.writeVarInt(m.per16Blocks());
            b.writeVarInt(m.max());
            writeStorageDef(b, p.content.storage());
        }, b -> {
            FriendlyByteBuf f = b;
            Map<Identifier, BuildingDefinition> map = new LinkedHashMap<>();
            for (BuildingDefinition d : readList(f, Payloads::readBuilding)) {
                map.put(d.id(), d);
            }
            var pages = readList(f, Payloads::readPage);
            var move = new MoveCost(readItem(f), f.readVarInt(), f.readVarInt(), f.readVarInt(), f.readVarInt());
            return new Content(new ContentLoader.Content(map, pages, move, readStorageDef(f)));
        });

        @Override
        public Type<Content> type() {
            return TYPE;
        }
    }

    public record Material(Item item, int count) {
        static void write(FriendlyByteBuf b, Material m) {
            writeItem(b, m.item());
            b.writeVarInt(m.count());
        }

        static Material read(FriendlyByteBuf b) {
            return new Material(readItem(b), b.readVarInt());
        }
    }

    public record Contributor(UUID player, String name, int blocks) {}

    public record VoteView(String initiator, int yes, int no, int needed, int secondsLeft, Map<UUID, Boolean> ballots) {}

    public record SiteView(Identifier building, int level, int previousLevel, ResourceKey<Level> dimension, BlockPos origin,
            Rotation rotation, UUID placer, String placerName, boolean completed, boolean unlocked, boolean started,
            int done, int total, int removals, List<Material> remaining, List<Contributor> contributors, VoteView vote) {

        public boolean ready() {
            return !completed && total > 0 && done == total;
        }

        public int effectiveLevel() {
            return completed ? level : previousLevel;
        }

        static void write(FriendlyByteBuf b, SiteView s) {
            b.writeIdentifier(s.building);
            b.writeVarInt(s.level);
            b.writeVarInt(s.previousLevel);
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
            b.writeVarInt(s.removals);
            writeList(b, s.remaining, Material::write);
            writeList(b, s.contributors, (c, k) -> {
                c.writeUUID(k.player());
                c.writeUtf(k.name());
                c.writeVarInt(k.blocks());
            });
            b.writeBoolean(s.vote != null);
            if (s.vote != null) {
                b.writeUtf(s.vote.initiator());
                b.writeVarInt(s.vote.yes());
                b.writeVarInt(s.vote.no());
                b.writeVarInt(s.vote.needed());
                b.writeVarInt(s.vote.secondsLeft());
                writeList(b, List.copyOf(s.vote.ballots().entrySet()), (c, e) -> {
                    c.writeUUID(e.getKey());
                    c.writeBoolean(e.getValue());
                });
            }
        }

        static SiteView read(FriendlyByteBuf b) {
            Identifier building = b.readIdentifier();
            int level = b.readVarInt(), prev = b.readVarInt();
            ResourceKey<Level> dim = ResourceKey.create(Registries.DIMENSION, b.readIdentifier());
            BlockPos origin = b.readBlockPos();
            Rotation rot = readRotation(b);
            UUID placer = b.readUUID();
            String placerName = b.readUtf();
            boolean completed = b.readBoolean(), unlocked = b.readBoolean(), started = b.readBoolean();
            int done = b.readVarInt(), total = b.readVarInt(), removals = b.readVarInt();
            var remaining = readList(b, Material::read);
            var contributors = readList(b, c -> new Contributor(c.readUUID(), c.readUtf(), c.readVarInt()));
            VoteView vote = null;
            if (b.readBoolean()) {
                String initiator = b.readUtf();
                int yes = b.readVarInt(), no = b.readVarInt(), needed = b.readVarInt(), left = b.readVarInt();
                Map<UUID, Boolean> ballots = new HashMap<>();
                int n = b.readVarInt();
                for (int i = 0; i < n; i++) {
                    ballots.put(b.readUUID(), b.readBoolean());
                }
                vote = new VoteView(initiator, yes, no, needed, left, ballots);
            }
            return new SiteView(building, level, prev, dim, origin, rot, placer, placerName, completed, unlocked,
                    started, done, total, removals, remaining, contributors, vote);
        }
    }

    /** Full list of sites on join, or only the changed ones afterwards. */
    public record Sites(boolean full, List<SiteView> sites, List<Identifier> removed) implements CustomPacketPayload {
        public static final Type<Sites> TYPE = Payloads.type("sites");
        public static final StreamCodec<RegistryFriendlyByteBuf, Sites> CODEC = codec((b, p) -> {
            b.writeBoolean(p.full);
            writeList((FriendlyByteBuf) b, p.sites, SiteView::write);
            writeList((FriendlyByteBuf) b, p.removed, FriendlyByteBuf::writeIdentifier);
        }, b -> new Sites(b.readBoolean(), readList((FriendlyByteBuf) b, SiteView::read),
                readList((FriendlyByteBuf) b, FriendlyByteBuf::readIdentifier)));

        @Override
        public Type<Sites> type() {
            return TYPE;
        }
    }

    public record Stack(ItemStack template, int count) {
        static void write(RegistryFriendlyByteBuf b, Stack s) {
            ItemStack.STREAM_CODEC.encode(b, s.template);
            b.writeVarInt(s.count);
        }

        static Stack read(RegistryFriendlyByteBuf b) {
            return new Stack(ItemStack.STREAM_CODEC.decode(b), b.readVarInt());
        }
    }

    public record Stored(String category, Stack stack) {}

    public record StorageView(int used, int capacity, List<Stored> entries) implements CustomPacketPayload {
        public static final Type<StorageView> TYPE = Payloads.type("storage");
        public static final StreamCodec<RegistryFriendlyByteBuf, StorageView> CODEC = codec((b, p) -> {
            b.writeVarInt(p.used);
            b.writeVarInt(p.capacity);
            writeList(b, p.entries, (c, e) -> {
                c.writeUtf(e.category());
                Stack.write(c, e.stack());
            });
        }, b -> new StorageView(b.readVarInt(), b.readVarInt(), readList(b, c -> new Stored(c.readUtf(), Stack.read(c)))));

        @Override
        public Type<StorageView> type() {
            return TYPE;
        }
    }

    public record RefundView(int id, Identifier building, boolean surplus, List<Stack> lines) {}

    public record Refunds(List<RefundView> refunds) implements CustomPacketPayload {
        public static final Type<Refunds> TYPE = Payloads.type("refunds");
        public static final StreamCodec<RegistryFriendlyByteBuf, Refunds> CODEC = codec(
                (b, p) -> writeList(b, p.refunds, (c, r) -> {
                    c.writeVarInt(r.id());
                    c.writeIdentifier(r.building());
                    c.writeBoolean(r.surplus());
                    writeList(c, r.lines(), Stack::write);
                }),
                b -> new Refunds(readList(b, c -> new RefundView(c.readVarInt(), c.readIdentifier(), c.readBoolean(),
                        readList(c, Stack::read)))));

        @Override
        public Type<Refunds> type() {
            return TYPE;
        }
    }

    public record Place(Identifier building, BlockPos origin, Rotation rotation) implements CustomPacketPayload {
        public static final Type<Place> TYPE = Payloads.type("place");
        public static final StreamCodec<RegistryFriendlyByteBuf, Place> CODEC = codec((b, p) -> {
            b.writeIdentifier(p.building);
            b.writeBlockPos(p.origin);
            b.writeVarInt(p.rotation.ordinal());
        }, b -> new Place(b.readIdentifier(), b.readBlockPos(), readRotation(b)));

        @Override
        public Type<Place> type() {
            return TYPE;
        }
    }

    public record Move(Identifier building, BlockPos origin, Rotation rotation) implements CustomPacketPayload {
        public static final Type<Move> TYPE = Payloads.type("move");
        public static final StreamCodec<RegistryFriendlyByteBuf, Move> CODEC = codec((b, p) -> {
            b.writeIdentifier(p.building);
            b.writeBlockPos(p.origin);
            b.writeVarInt(p.rotation.ordinal());
        }, b -> new Move(b.readIdentifier(), b.readBlockPos(), readRotation(b)));

        @Override
        public Type<Move> type() {
            return TYPE;
        }
    }

    public enum ActionKind { VALIDATE, UPGRADE, CANCEL, VOTE_YES, VOTE_NO }

    public record Action(ActionKind kind, Identifier building) implements CustomPacketPayload {
        public static final Type<Action> TYPE = Payloads.type("action");
        public static final StreamCodec<RegistryFriendlyByteBuf, Action> CODEC = codec((b, p) -> {
            b.writeEnum(p.kind);
            b.writeIdentifier(p.building);
        }, b -> new Action(b.readEnum(ActionKind.class), b.readIdentifier()));

        @Override
        public Type<Action> type() {
            return TYPE;
        }
    }

    public record ClaimRefund(int id, boolean toStorage) implements CustomPacketPayload {
        public static final Type<ClaimRefund> TYPE = Payloads.type("claim_refund");
        public static final StreamCodec<RegistryFriendlyByteBuf, ClaimRefund> CODEC = codec((b, p) -> {
            b.writeVarInt(p.id);
            b.writeBoolean(p.toStorage);
        }, b -> new ClaimRefund(b.readVarInt(), b.readBoolean()));

        @Override
        public Type<ClaimRefund> type() {
            return TYPE;
        }
    }

    /** Deposits the given inventory slot, or every non-hotbar slot when slot is -1. */
    public record Deposit(int slot) implements CustomPacketPayload {
        public static final Type<Deposit> TYPE = Payloads.type("deposit");
        public static final StreamCodec<RegistryFriendlyByteBuf, Deposit> CODEC = codec(
                (b, p) -> b.writeInt(p.slot), b -> new Deposit(b.readInt()));

        @Override
        public Type<Deposit> type() {
            return TYPE;
        }
    }

    public record Withdraw(int index, ItemStack expected, int amount) implements CustomPacketPayload {
        public static final Type<Withdraw> TYPE = Payloads.type("withdraw");
        public static final StreamCodec<RegistryFriendlyByteBuf, Withdraw> CODEC = codec((b, p) -> {
            b.writeVarInt(p.index);
            ItemStack.STREAM_CODEC.encode(b, p.expected);
            b.writeVarInt(p.amount);
        }, b -> new Withdraw(b.readVarInt(), ItemStack.STREAM_CODEC.decode(b), b.readVarInt()));

        @Override
        public Type<Withdraw> type() {
            return TYPE;
        }
    }
}
