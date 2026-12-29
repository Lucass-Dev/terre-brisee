package fr.terresbrisees.network;

import fr.terresbrisees.TerresBrisees;
import fr.terresbrisees.data.BookPage;
import fr.terresbrisees.data.BuildingDefinition;
import fr.terresbrisees.data.ComfortDefinition;
import fr.terresbrisees.data.ContentLoader;
import fr.terresbrisees.data.ProgressionDefinition;
import fr.terresbrisees.data.QuestDefinition;
import fr.terresbrisees.data.SchematicRef;
import fr.terresbrisees.progression.ProgressState;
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

    private static void writeCost(FriendlyByteBuf b, BuildingDefinition.Cost c) {
        writeItem(b, c.item());
        b.writeVarInt(c.count());
    }

    private static BuildingDefinition.Cost readCost(FriendlyByteBuf b) {
        return new BuildingDefinition.Cost(readItem(b), b.readVarInt());
    }

    private static void writeUnlock(FriendlyByteBuf b, BuildingDefinition.Unlock u) {
        b.writeEnum(u.kind());
        if (u.building() != null) {
            writeReq(b, u.building());
        }
        if (u.action() != null) {
            var a = u.action();
            b.writeEnum(a.kind());
            b.writeIdentifier(a.target());
            b.writeVarInt(a.count());
            writeList(b, a.requires(), Payloads::writeReq);
            b.writeUtf(a.hint());
        }
    }

    private static BuildingDefinition.Unlock readUnlock(FriendlyByteBuf b) {
        var kind = b.readEnum(BuildingDefinition.UnlockKind.class);
        return switch (kind) {
            case BUILDING -> new BuildingDefinition.Unlock(kind, readReq(b), null);
            case ACTION -> new BuildingDefinition.Unlock(kind, null, new BuildingDefinition.Action(
                    b.readEnum(BuildingDefinition.ActionKind.class), b.readIdentifier(), b.readVarInt(),
                    readList(b, Payloads::readReq), b.readUtf()));
            default -> new BuildingDefinition.Unlock(kind, null, null);
        };
    }

    private static void writeBuilding(FriendlyByteBuf b, BuildingDefinition d) {
        b.writeIdentifier(d.id());
        b.writeUtf(d.name());
        b.writeUtf(d.description());
        writeVec(b, d.footprint());
        b.writeVarInt(d.order());
        b.writeVarInt(d.maxLevel());
        writeList(b, d.stages(), (c, s) -> {
            c.writeUtf(s.name());
            c.writeVarInt(s.from());
            c.writeVarInt(s.to());
        });
        writeList(b, d.levels(), (buf, l) -> {
            buf.writeVarInt(l.level());
            buf.writeIdentifier(l.schematicId());
            writeUnlock(buf, l.unlock());
            writeList(buf, l.requires(), Payloads::writeReq);
            writeList(buf, l.cost(), Payloads::writeCost);
            writeList(buf, l.opensQuests(), FriendlyByteBuf::writeIdentifier);
        });
        b.writeBoolean(d.design() != null);
        if (d.design() != null) {
            b.writeVarInt(d.design().sink());
            b.writeBoolean(d.design().station() != null);
            if (d.design().station() != null) {
                b.writeBlockPos(d.design().station());
            }
            b.writeBoolean(d.design().legacy() != null);
            if (d.design().legacy() != null) {
                writeBuilding(b, d.design().legacy());
            }
            b.writeBoolean(d.monument() != null);
            if (d.monument() != null) {
                b.writeBlockPos(d.monument().entrance());
            }
        }
    }

    private static BuildingDefinition readBuilding(FriendlyByteBuf b) {
        Identifier id = b.readIdentifier();
        String name = b.readUtf();
        String desc = b.readUtf();
        Vec3i fp = readVec(b);
        int order = b.readVarInt(), max = b.readVarInt();
        var stages = readList(b, c -> new BuildingDefinition.Stage(c.readUtf(), c.readVarInt(), c.readVarInt()));
        List<BuildingDefinition.Level> levels = readList(b, buf -> new BuildingDefinition.Level(buf.readVarInt(),
                buf.readIdentifier(), SchematicRef.remote(), readUnlock(buf), readList(buf, Payloads::readReq),
                readList(buf, Payloads::readCost), readList(buf, FriendlyByteBuf::readIdentifier)));
        BuildingDefinition.Design design = null;
        if (b.readBoolean()) {
            int sink = b.readVarInt();
            BlockPos station = b.readBoolean() ? b.readBlockPos() : null;
            BuildingDefinition legacy = b.readBoolean() ? readBuilding(b) : null;
            BuildingDefinition.Monument monument = b.readBoolean() ? new BuildingDefinition.Monument(b.readBlockPos(), List.of()) : null;
            design = new BuildingDefinition.Design(sink, station, legacy, monument);
        }
        return new BuildingDefinition(id, name, desc, fp, order, max, stages, levels, design);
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
        b.writeBoolean(p.locked());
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
        return new BookPage(id, order, title, text, req, lvl, b.readBoolean());
    }

    private static void writeText(FriendlyByteBuf b, QuestDefinition.Text t) {
        b.writeUtf(t.key());
        writeList(b, t.args(), FriendlyByteBuf::writeUtf);
    }

    private static QuestDefinition.Text readText(FriendlyByteBuf b) {
        return new QuestDefinition.Text(b.readUtf(), readList(b, FriendlyByteBuf::readUtf));
    }

    private static void writeQuest(FriendlyByteBuf b, QuestDefinition q) {
        b.writeIdentifier(q.id());
        writeText(b, q.title());
        writeText(b, q.description());
        b.writeUtf(q.category());
        b.writeVarInt(q.order());
        b.writeBoolean(q.autoStart());
        writeList(b, q.requires(), Payloads::writeReq);
        writeList(b, q.after(), FriendlyByteBuf::writeIdentifier);
        writeList(b, q.objectives(), (c, o) -> {
            c.writeEnum(o.kind());
            c.writeUtf(o.target());
            c.writeVarInt(o.count());
        });
        writeList(b, q.rewards(), (c, r) -> {
            c.writeEnum(r.kind());
            c.writeIdentifier(r.target());
            c.writeVarInt(r.count());
        });
    }

    private static QuestDefinition readQuest(FriendlyByteBuf b) {
        return new QuestDefinition(b.readIdentifier(), readText(b), readText(b), b.readUtf(), b.readVarInt(), b.readBoolean(),
                readList(b, Payloads::readReq), readList(b, FriendlyByteBuf::readIdentifier),
                readList(b, c -> new QuestDefinition.Objective(c.readEnum(QuestDefinition.ObjectiveKind.class), c.readUtf(), c.readVarInt())),
                readList(b, c -> new QuestDefinition.Reward(c.readEnum(QuestDefinition.RewardKind.class), c.readIdentifier(), c.readVarInt())));
    }

    private static void writeComfort(FriendlyByteBuf b, ComfortDefinition d) {
        b.writeIdentifier(d.id());
        b.writeEnum(d.kind());
        b.writeUtf(d.name());
        b.writeUtf(d.description());
        b.writeIdentifier(d.building());
        b.writeIdentifier(d.destination());
        writeList(b, d.tiers(), (c, t) -> {
            c.writeVarInt(t.level());
            writeList(c, t.cost(), Payloads::writeCost);
            c.writeBoolean(t.requiresItem() != null);
            if (t.requiresItem() != null) {
                writeItem(c, t.requiresItem());
            }
            c.writeVarInt(t.cooldownSeconds());
        });
    }

    private static ComfortDefinition readComfort(FriendlyByteBuf b) {
        return new ComfortDefinition(b.readIdentifier(), b.readEnum(ComfortDefinition.Kind.class), b.readUtf(), b.readUtf(),
                b.readIdentifier(), b.readIdentifier(), readList(b, c -> new ComfortDefinition.Tier(c.readVarInt(),
                        readList(c, Payloads::readCost), c.readBoolean() ? readItem(c) : null, c.readVarInt())));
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
            writeList((FriendlyByteBuf) b, List.copyOf(p.content.quests().values()), Payloads::writeQuest);
            writeList((FriendlyByteBuf) b, p.content.comforts(), Payloads::writeComfort);
            ProgressionDefinition pr = p.content.progression();
            b.writeBoolean(pr != null);
            if (pr != null) {
                writeReq(b, pr.unlock());
                writeList((FriendlyByteBuf) b, pr.tracks(), FriendlyByteBuf::writeIdentifier);
                b.writeVarInt(pr.sliceSize());
            }
            writeList((FriendlyByteBuf) b, List.copyOf(p.content.shards().values()), (c, s) -> {
                c.writeIdentifier(s.id());
                c.writeEnum(s.color());
                c.writeIdentifier(s.biome());
                c.writeUtf(s.dungeon().name());
                c.writeUtf(s.boss().name());
            });
        }, b -> {
            FriendlyByteBuf f = b;
            Map<Identifier, BuildingDefinition> map = new LinkedHashMap<>();
            for (BuildingDefinition d : readList(f, Payloads::readBuilding)) {
                map.put(d.id(), d);
            }
            var pages = readList(f, Payloads::readPage);
            var move = new MoveCost(readItem(f), f.readVarInt(), f.readVarInt(), f.readVarInt(), f.readVarInt());
            var storage = readStorageDef(f);
            Map<Identifier, QuestDefinition> quests = new LinkedHashMap<>();
            for (QuestDefinition q : readList(f, Payloads::readQuest)) {
                quests.put(q.id(), q);
            }
            var comforts = readList(f, Payloads::readComfort);
            ProgressionDefinition pr = f.readBoolean()
                    ? new ProgressionDefinition(readReq(f), readList(f, FriendlyByteBuf::readIdentifier), f.readVarInt()) : null;
            Map<Identifier, fr.terresbrisees.data.ShardDefinition> shards = new LinkedHashMap<>();
            int n = f.readVarInt();
            for (int i = 0; i < n; i++) {
                Identifier id = f.readIdentifier();
                var color = f.readEnum(fr.terresbrisees.shard.ShardColor.class);
                Identifier biome = f.readIdentifier();
                String dungeon = f.readUtf(), boss = f.readUtf();
                shards.put(id, fr.terresbrisees.data.ShardDefinition.clientView(id, color, biome, dungeon, boss));
            }
            return new Content(new ContentLoader.Content(map, pages, move, storage, quests, comforts, pr, shards, List.of()));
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
            int done, int total, int removals, List<Material> remaining, List<Contributor> contributors, VoteView vote, boolean legacy) {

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
            b.writeBoolean(s.legacy);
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
            boolean legacy = b.readBoolean();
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
                    started, done, total, removals, remaining, contributors, vote, legacy);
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

    public record QuestView(Identifier id, ProgressState.Status status, List<Integer> progress) {
        public int get(int i) {
            return i < progress.size() ? progress.get(i) : 0;
        }
    }

    public record Progress(List<QuestView> quests, List<String> schematics, List<Identifier> pages,
            List<Identifier> comforts, Map<Identifier, Integer> cooldowns, Map<Identifier, Integer> shards) implements CustomPacketPayload {
        public static final Type<Progress> TYPE = Payloads.type("progress");
        public static final StreamCodec<RegistryFriendlyByteBuf, Progress> CODEC = codec((rb, p) -> {
            FriendlyByteBuf b = rb;
            writeList(b, p.quests, (c, q) -> {
                c.writeIdentifier(q.id());
                c.writeEnum(q.status());
                writeList(c, q.progress(), FriendlyByteBuf::writeVarInt);
            });
            writeList(b, p.schematics, FriendlyByteBuf::writeUtf);
            writeList(b, p.pages, FriendlyByteBuf::writeIdentifier);
            writeList(b, p.comforts, FriendlyByteBuf::writeIdentifier);
            writeList(b, List.copyOf(p.cooldowns.entrySet()), (c, e) -> {
                c.writeIdentifier(e.getKey());
                c.writeVarInt(e.getValue());
            });
            writeList(b, List.copyOf(p.shards.entrySet()), (c, e) -> {
                c.writeIdentifier(e.getKey());
                c.writeVarInt(e.getValue());
            });
        }, rb -> {
            FriendlyByteBuf b = rb;
            var quests = readList(b, c -> new QuestView(c.readIdentifier(), c.readEnum(ProgressState.Status.class),
                    readList(c, FriendlyByteBuf::readVarInt)));
            var schematics = readList(b, FriendlyByteBuf::readUtf);
            var pages = readList(b, FriendlyByteBuf::readIdentifier);
            var comforts = readList(b, FriendlyByteBuf::readIdentifier);
            Map<Identifier, Integer> cooldowns = new HashMap<>();
            int n = b.readVarInt();
            for (int i = 0; i < n; i++) {
                cooldowns.put(b.readIdentifier(), b.readVarInt());
            }
            Map<Identifier, Integer> shards = new HashMap<>();
            int m = b.readVarInt();
            for (int i = 0; i < m; i++) {
                shards.put(b.readIdentifier(), b.readVarInt());
            }
            return new Progress(quests, schematics, pages, comforts, cooldowns, shards);
        });

        @Override
        public Type<Progress> type() {
            return TYPE;
        }
    }

    public record RequestSchematic(Identifier building, int level, boolean legacy) implements CustomPacketPayload {
        public static final Type<RequestSchematic> TYPE = Payloads.type("request_schematic");
        public static final StreamCodec<RegistryFriendlyByteBuf, RequestSchematic> CODEC = codec((b, p) -> {
            b.writeIdentifier(p.building);
            b.writeVarInt(p.level);
            b.writeBoolean(p.legacy);
        }, b -> new RequestSchematic(b.readIdentifier(), b.readVarInt(), b.readBoolean()));

        @Override
        public Type<RequestSchematic> type() {
            return TYPE;
        }
    }

    /** One level's blocks, sent only when a client needs them. */
    public record SchematicData(Identifier building, int level, Schematic schematic, boolean legacy) implements CustomPacketPayload {
        public static final Type<SchematicData> TYPE = Payloads.type("schematic");
        public static final StreamCodec<RegistryFriendlyByteBuf, SchematicData> CODEC = codec((b, p) -> {
            b.writeIdentifier(p.building);
            b.writeVarInt(p.level);
            b.writeBoolean(p.legacy);
            writeVec(b, p.schematic.size());
            writeList((FriendlyByteBuf) b, p.schematic.blocks(), (c, e) -> {
                c.writeVarInt(e.pos().getX());
                c.writeVarInt(e.pos().getY());
                c.writeVarInt(e.pos().getZ());
                c.writeVarInt(Block.getId(e.state()));
            });
        }, b -> {
            Identifier id = b.readIdentifier();
            int level = b.readVarInt();
            boolean legacy = b.readBoolean();
            return new SchematicData(id, level, new Schematic(readVec(b),
                    readList((FriendlyByteBuf) b, c -> new Schematic.Entry(new BlockPos(c.readVarInt(), c.readVarInt(), c.readVarInt()),
                            Block.stateById(c.readVarInt())))), legacy);
        });

        @Override
        public Type<SchematicData> type() {
            return TYPE;
        }
    }

    public enum ProgressKind { ACCEPT, DELIVER, TELEPORT }

    public record ProgressAction(ProgressKind kind, Identifier id) implements CustomPacketPayload {
        public static final Type<ProgressAction> TYPE = Payloads.type("progress_action");
        public static final StreamCodec<RegistryFriendlyByteBuf, ProgressAction> CODEC = codec((b, p) -> {
            b.writeEnum(p.kind);
            b.writeIdentifier(p.id);
        }, b -> new ProgressAction(b.readEnum(ProgressKind.class), b.readIdentifier()));

        @Override
        public Type<ProgressAction> type() {
            return TYPE;
        }
    }

    // ------------------------------------------------------------------ activities

    public record ActivityContent(List<fr.terresbrisees.data.Activities.Source> sources) implements CustomPacketPayload {
        public static final Type<ActivityContent> TYPE = Payloads.type("activity_content");
        public static final StreamCodec<RegistryFriendlyByteBuf, ActivityContent> CODEC = codec((b, p) -> writeList(b, p.sources, (bb, s) -> {
            bb.writeUtf(s.kind());
            bb.writeIdentifier(s.id());
            bb.writeUtf(s.json(), 1 << 18);
        }), b -> new ActivityContent(readList(b, bb -> new fr.terresbrisees.data.Activities.Source(bb.readUtf(), bb.readIdentifier(),
                bb.readUtf(1 << 18)))));

        @Override
        public Type<ActivityContent> type() {
            return TYPE;
        }
    }

    private static void writeInts(FriendlyByteBuf b, Map<Identifier, Integer> m) {
        b.writeVarInt(m.size());
        m.forEach((k, v) -> {
            b.writeIdentifier(k);
            b.writeVarInt(v);
        });
    }

    private static Map<Identifier, Integer> readInts(FriendlyByteBuf b) {
        int n = b.readVarInt();
        Map<Identifier, Integer> m = new HashMap<>();
        for (int i = 0; i < n; i++) {
            m.put(b.readIdentifier(), b.readVarInt());
        }
        return m;
    }

    private static void writeOpt(FriendlyByteBuf b, Identifier id) {
        b.writeBoolean(id != null);
        if (id != null) {
            b.writeIdentifier(id);
        }
    }

    private static Identifier readOpt(FriendlyByteBuf b) {
        return b.readBoolean() ? b.readIdentifier() : null;
    }

    /** Cooldowns are seconds left when the view was sent. */
    public record ActivityView(Map<Identifier, Integer> reputation, Map<Identifier, Integer> requests,
            Map<Identifier, Integer> xp, Identifier contract, int kills, Map<Identifier, Integer> contractsDone,
            Map<Identifier, Integer> contractCooldowns, List<Identifier> activeBosses, Map<Identifier, Integer> victories,
            Map<Identifier, Integer> bossCooldowns, List<Identifier> vocations, boolean chosen,
            Map<Identifier, List<Integer>> quests) implements CustomPacketPayload {
        public static final ActivityView EMPTY = new ActivityView(Map.of(), Map.of(), Map.of(), null, 0, Map.of(), Map.of(),
                List.of(), Map.of(), Map.of(), List.of(), true, Map.of());
        public static final Type<ActivityView> TYPE = Payloads.type("activity_view");
        public static final StreamCodec<RegistryFriendlyByteBuf, ActivityView> CODEC = codec((b, p) -> {
            writeInts(b, p.reputation);
            writeInts(b, p.requests);
            writeInts(b, p.xp);
            writeOpt(b, p.contract);
            b.writeVarInt(p.kills);
            writeInts(b, p.contractsDone);
            writeInts(b, p.contractCooldowns);
            writeList(b, p.activeBosses, FriendlyByteBuf::writeIdentifier);
            writeInts(b, p.victories);
            writeInts(b, p.bossCooldowns);
            writeList(b, p.vocations, FriendlyByteBuf::writeIdentifier);
            b.writeBoolean(p.chosen);
            writeList(b, List.copyOf(p.quests.entrySet()), (bb, e) -> {
                bb.writeIdentifier(e.getKey());
                writeList(bb, e.getValue(), FriendlyByteBuf::writeVarInt);
            });
        }, b -> new ActivityView(readInts(b), readInts(b), readInts(b), readOpt(b), b.readVarInt(), readInts(b), readInts(b),
                readList(b, FriendlyByteBuf::readIdentifier), readInts(b), readInts(b), readList(b, FriendlyByteBuf::readIdentifier),
                b.readBoolean(), readList(b, bb -> Map.entry(bb.readIdentifier(), readList(bb, FriendlyByteBuf::readVarInt))).stream()
                        .collect(java.util.stream.Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue))));

        @Override
        public Type<ActivityView> type() {
            return TYPE;
        }
    }

    /** Opens the book on a faction, after the player talked to its representative. */
    public record OpenFaction(Identifier faction) implements CustomPacketPayload {
        public static final Type<OpenFaction> TYPE = Payloads.type("open_faction");
        public static final StreamCodec<RegistryFriendlyByteBuf, OpenFaction> CODEC = codec((b, p) -> b.writeIdentifier(p.faction),
                b -> new OpenFaction(b.readIdentifier()));

        @Override
        public Type<OpenFaction> type() {
            return TYPE;
        }
    }

    public enum ActivityKind { FULFILL, TRADE, ACCEPT_CONTRACT, ABANDON_CONTRACT, SUMMON_BOSS, START_VOCATION_QUEST, DELIVER_VOCATION }

    /** The starting choice of one class and one profession. An absent one was already held. */
    public record VocationChoice(Identifier classe, Identifier profession) implements CustomPacketPayload {
        public static final Type<VocationChoice> TYPE = Payloads.type("vocation_choice");
        public static final StreamCodec<RegistryFriendlyByteBuf, VocationChoice> CODEC = codec((b, p) -> {
            writeOpt(b, p.classe);
            writeOpt(b, p.profession);
        }, b -> new VocationChoice(readOpt(b), readOpt(b)));

        @Override
        public Type<VocationChoice> type() {
            return TYPE;
        }
    }

    public record ActivityAction(ActivityKind kind, Identifier id, int index) implements CustomPacketPayload {
        public static final Type<ActivityAction> TYPE = Payloads.type("activity_action");
        public static final StreamCodec<RegistryFriendlyByteBuf, ActivityAction> CODEC = codec((b, p) -> {
            b.writeEnum(p.kind);
            b.writeIdentifier(p.id);
            b.writeVarInt(p.index);
        }, b -> new ActivityAction(b.readEnum(ActivityKind.class), b.readIdentifier(), b.readVarInt()));

        @Override
        public Type<ActivityAction> type() {
            return TYPE;
        }
    }

    // ------------------------------------------------------------------ completion

    public record CompletionContent(List<fr.terresbrisees.data.Activities.Source> sources) implements CustomPacketPayload {
        public static final Type<CompletionContent> TYPE = Payloads.type("completion_content");
        public static final StreamCodec<RegistryFriendlyByteBuf, CompletionContent> CODEC = codec((b, p) -> writeList(b, p.sources, (bb, s) -> {
            bb.writeUtf(s.kind());
            bb.writeIdentifier(s.id());
            bb.writeUtf(s.json(), 1 << 18);
        }), b -> new CompletionContent(readList(b, bb -> new fr.terresbrisees.data.Activities.Source(bb.readUtf(), bb.readIdentifier(),
                bb.readUtf(1 << 18)))));

        @Override
        public Type<CompletionContent> type() {
            return TYPE;
        }
    }

    public record CompletionView(List<String> donations, List<Identifier> rooms, List<Identifier> achievements,
            Map<Identifier, Integer> progress, List<Identifier> bosses, fr.terresbrisees.completion.CompletionState.Finale finale,
            boolean secretEnding, List<fr.terresbrisees.completion.CompletionManager.Part> parts) implements CustomPacketPayload {
        public static final CompletionView EMPTY = new CompletionView(List.of(), List.of(), List.of(), Map.of(), List.of(),
                fr.terresbrisees.completion.CompletionState.Finale.LOCKED, false, List.of());
        public static final Type<CompletionView> TYPE = Payloads.type("completion_view");
        public static final StreamCodec<RegistryFriendlyByteBuf, CompletionView> CODEC = codec((b, p) -> {
            writeList(b, p.donations, FriendlyByteBuf::writeUtf);
            writeList(b, p.rooms, FriendlyByteBuf::writeIdentifier);
            writeList(b, p.achievements, FriendlyByteBuf::writeIdentifier);
            writeInts(b, p.progress);
            writeList(b, p.bosses, FriendlyByteBuf::writeIdentifier);
            b.writeEnum(p.finale);
            b.writeBoolean(p.secretEnding);
            writeList(b, p.parts, (bb, x) -> {
                bb.writeUtf(x.id());
                bb.writeVarInt(x.done());
                bb.writeVarInt(x.total());
            });
        }, b -> new CompletionView(readList(b, FriendlyByteBuf::readUtf), readList(b, FriendlyByteBuf::readIdentifier),
                readList(b, FriendlyByteBuf::readIdentifier), readInts(b), readList(b, FriendlyByteBuf::readIdentifier),
                b.readEnum(fr.terresbrisees.completion.CompletionState.Finale.class), b.readBoolean(),
                readList(b, bb -> new fr.terresbrisees.completion.CompletionManager.Part(bb.readUtf(), bb.readVarInt(), bb.readVarInt()))));

        @Override
        public Type<CompletionView> type() {
            return TYPE;
        }
    }

    public record ShowEnding(boolean secret) implements CustomPacketPayload {
        public static final Type<ShowEnding> TYPE = Payloads.type("show_ending");
        public static final StreamCodec<RegistryFriendlyByteBuf, ShowEnding> CODEC = codec((b, p) -> b.writeBoolean(p.secret),
                b -> new ShowEnding(b.readBoolean()));

        @Override
        public Type<ShowEnding> type() {
            return TYPE;
        }
    }

    // ------------------------------------------------------------------ workshops

    public record WorkshopContent(List<fr.terresbrisees.data.Activities.Source> sources) implements CustomPacketPayload {
        public static final Type<WorkshopContent> TYPE = Payloads.type("workshop_content");
        public static final StreamCodec<RegistryFriendlyByteBuf, WorkshopContent> CODEC = codec((b, p) -> writeList(b, p.sources, (bb, s) -> {
            bb.writeUtf(s.kind());
            bb.writeIdentifier(s.id());
            bb.writeUtf(s.json(), 1 << 18);
        }), b -> new WorkshopContent(readList(b, bb -> new fr.terresbrisees.data.Activities.Source(bb.readUtf(), bb.readIdentifier(),
                bb.readUtf(1 << 18)))));

        @Override
        public Type<WorkshopContent> type() {
            return TYPE;
        }
    }

    private static void writeStrInts(FriendlyByteBuf b, Map<String, Integer> m) {
        b.writeVarInt(m.size());
        m.forEach((k, v) -> {
            b.writeUtf(k);
            b.writeVarInt(v);
        });
    }

    private static Map<String, Integer> readStrInts(FriendlyByteBuf b) {
        int n = b.readVarInt();
        Map<String, Integer> m = new HashMap<>();
        for (int i = 0; i < n; i++) {
            m.put(b.readUtf(), b.readVarInt());
        }
        return m;
    }

    /** Cooldowns and growth are seconds left when the view was sent. Prices are keyed by service. */
    public record WorkshopView(List<String> research, List<Identifier> exhibited, int guards, int alarm, List<String> known,
            Map<String, Integer> cooldowns, Map<String, Integer> done, String attuned, Map<String, Integer> growing,
            Map<String, Integer> prices, Map<String, Integer> trends, long day) implements CustomPacketPayload {
        public static final WorkshopView EMPTY = new WorkshopView(List.of(), List.of(), 0, 0, List.of(), Map.of(), Map.of(), "",
                Map.of(), Map.of(), Map.of(), 0);
        public static final Type<WorkshopView> TYPE = Payloads.type("workshop_view");
        public static final StreamCodec<RegistryFriendlyByteBuf, WorkshopView> CODEC = codec((b, p) -> {
            writeList(b, p.research, FriendlyByteBuf::writeUtf);
            writeList(b, p.exhibited, FriendlyByteBuf::writeIdentifier);
            b.writeVarInt(p.guards);
            b.writeVarInt(p.alarm);
            writeList(b, p.known, FriendlyByteBuf::writeUtf);
            writeStrInts(b, p.cooldowns);
            writeStrInts(b, p.done);
            b.writeUtf(p.attuned);
            writeStrInts(b, p.growing);
            writeStrInts(b, p.prices);
            writeStrInts(b, p.trends);
            b.writeVarLong(p.day);
        }, b -> new WorkshopView(readList(b, FriendlyByteBuf::readUtf), readList(b, FriendlyByteBuf::readIdentifier), b.readVarInt(),
                b.readVarInt(), readList(b, FriendlyByteBuf::readUtf), readStrInts(b), readStrInts(b), b.readUtf(), readStrInts(b),
                readStrInts(b), readStrInts(b), b.readVarLong()));

        @Override
        public Type<WorkshopView> type() {
            return TYPE;
        }
    }

    /** The outcome of a workshop service, shown in the workshop screen. */
    public record WorkshopResult(Identifier workshop, net.minecraft.network.chat.Component text) implements CustomPacketPayload {
        public static final Type<WorkshopResult> TYPE = Payloads.type("workshop_result");
        public static final StreamCodec<RegistryFriendlyByteBuf, WorkshopResult> CODEC = codec((b, p) -> {
            b.writeIdentifier(p.workshop);
            net.minecraft.network.chat.ComponentSerialization.TRUSTED_STREAM_CODEC.encode(b, p.text);
        }, b -> new WorkshopResult(b.readIdentifier(), net.minecraft.network.chat.ComponentSerialization.TRUSTED_STREAM_CODEC.decode(b)));

        @Override
        public Type<WorkshopResult> type() {
            return TYPE;
        }
    }

    public record OpenWorkshop(Identifier workshop) implements CustomPacketPayload {
        public static final Type<OpenWorkshop> TYPE = Payloads.type("open_workshop");
        public static final StreamCodec<RegistryFriendlyByteBuf, OpenWorkshop> CODEC = codec((b, p) -> b.writeIdentifier(p.workshop),
                b -> new OpenWorkshop(b.readIdentifier()));

        @Override
        public Type<OpenWorkshop> type() {
            return TYPE;
        }
    }

    /** An empty service only asks for a fresh view. */
    public record WorkshopAction(Identifier workshop, String service) implements CustomPacketPayload {
        public static final Type<WorkshopAction> TYPE = Payloads.type("workshop_action");
        public static final StreamCodec<RegistryFriendlyByteBuf, WorkshopAction> CODEC = codec((b, p) -> {
            b.writeIdentifier(p.workshop);
            b.writeUtf(p.service, 256);
        }, b -> new WorkshopAction(b.readIdentifier(), b.readUtf(256)));

        @Override
        public Type<WorkshopAction> type() {
            return TYPE;
        }
    }

    /** The state of the expansion as JSON. A non-empty {@code open} names a screen to show. */
    public record ExpansionView(String json, String open) implements CustomPacketPayload {
        public static final Type<ExpansionView> TYPE = Payloads.type("expansion_view");
        public static final StreamCodec<RegistryFriendlyByteBuf, ExpansionView> CODEC = codec((b, p) -> {
            b.writeUtf(p.json, 1 << 18);
            b.writeUtf(p.open);
        }, b -> new ExpansionView(b.readUtf(1 << 18), b.readUtf()));

        @Override
        public Type<ExpansionView> type() {
            return TYPE;
        }
    }

    public record ExpansionAction(String action, String arg) implements CustomPacketPayload {
        public static final Type<ExpansionAction> TYPE = Payloads.type("expansion_action");
        public static final StreamCodec<RegistryFriendlyByteBuf, ExpansionAction> CODEC = codec((b, p) -> {
            b.writeUtf(p.action, 64);
            b.writeUtf(p.arg, 128);
        }, b -> new ExpansionAction(b.readUtf(64), b.readUtf(128)));

        @Override
        public Type<ExpansionAction> type() {
            return TYPE;
        }
    }

    public enum CompletionKind { DONATE, DONATE_ALL, ENTER_ARENA, LEAVE_ARENA }

    public record CompletionAction(CompletionKind kind, Identifier id, String entry) implements CustomPacketPayload {
        public static final Type<CompletionAction> TYPE = Payloads.type("completion_action");
        public static final StreamCodec<RegistryFriendlyByteBuf, CompletionAction> CODEC = codec((b, p) -> {
            b.writeEnum(p.kind);
            b.writeIdentifier(p.id);
            b.writeUtf(p.entry);
        }, b -> new CompletionAction(b.readEnum(CompletionKind.class), b.readIdentifier(), b.readUtf()));

        @Override
        public Type<CompletionAction> type() {
            return TYPE;
        }
    }
}
