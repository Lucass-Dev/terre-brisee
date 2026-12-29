package fr.terresbrisees.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.QuadInstance;
import com.mojang.blaze3d.vertex.VertexConsumer;
import fr.terresbrisees.TerresBrisees;
import fr.terresbrisees.building.Site;
import fr.terresbrisees.data.BuildingDefinition;
import fr.terresbrisees.data.Schematic;
import fr.terresbrisees.network.Payloads;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.RandomSource;
import net.minecraft.util.context.ContextKey;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;

/** Draws translucent ghost blocks for missing schematic blocks. */
public final class SchematicRenderer {
    private static final int RANGE = 96;
    private static final int MAX_PREVIEW_FACES = 6000;
    private static final ContextKey<List<Ghost>> KEY = new ContextKey<>(TerresBrisees.id("ghosts"));
    private static final Direction[] DIRECTIONS = Direction.values();

    private record Face(float x, float y, float z, BakedQuad quad, int color) {}

    private record Ghost(BlockPos origin, BoundingBox bounds, List<Face> faces, List<BlockPos> fallback,
            List<BlockPos> wrong, int outline, Integer layerY) {}

    private record Model(List<BakedQuad>[] culled, List<BakedQuad> free, int[] tints) {}

    private static final Map<Identifier, Ghost> CACHE = new HashMap<>();
    private static final Map<BlockState, Model> MODELS = new IdentityHashMap<>();
    private static BlockStateModelSet modelSet;
    private static Ghost preview;
    private static String previewKey = "";
    private static int tick;
    private static int lastRevision = -1;
    private static int lastLayer = -1;

    private SchematicRenderer() {}

    public static void clear() {
        CACHE.clear();
        MODELS.clear();
        preview = null;
        previewKey = "";
    }

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) {
            return;
        }
        BlockStateModelSet set = mc.getModelManager().getBlockStateModelSet();
        if (set != modelSet) {
            modelSet = set;
            clear();
        }
        tick++;
        if (tick % 5 == 0 || lastRevision != ClientState.revision || lastLayer != LayerBrowse.revision()) {
            lastRevision = ClientState.revision;
            lastLayer = LayerBrowse.revision();
            CACHE.clear();
            for (Payloads.SiteView s : ClientState.SITES.values()) {
                if (s.completed() || s.dimension() != level.dimension()) {
                    continue;
                }
                if (Placement.active() && Placement.definition() != null && Placement.definition().id().equals(s.building())) {
                    continue;
                }
                BuildingDefinition def = ClientState.building(s.building());
                if (def == null || def.level(s.level()) == null) {
                    continue;
                }
                if (s.origin().distSqr(mc.player.blockPosition()) > RANGE * RANGE) {
                    continue;
                }
                if (ClientState.schematic(def, def.level(s.level())) == null) {
                    continue;
                }
                CACHE.put(s.building(), build(level, def, def.level(s.level()), s.origin(), s.rotation(), false));
            }
        }
        BuildingDefinition def = Placement.definition();
        if (def != null && Placement.origin() != null && ClientState.schematic(def, Placement.level()) != null) {
            String key = def.id() + "|" + Placement.level().level() + "|" + Placement.origin().asLong() + "|" + Placement.rotation();
            if (!key.equals(previewKey)) {
                previewKey = key;
                preview = build(level, def, Placement.level(), Placement.origin(), Placement.rotation(), true);
            }
        } else {
            preview = null;
            previewKey = "";
        }
    }

    private static Ghost build(ClientLevel level, BuildingDefinition def, BuildingDefinition.Level lv,
            BlockPos origin, Rotation rotation, boolean isPreview) {
        List<Schematic.Entry> entries = lv.schematic().blocks();
        Integer layerY = isPreview ? null : LayerBrowse.filterY(def.id());
        List<BlockPos> positions = new ArrayList<>();
        List<BlockState> states = new ArrayList<>();
        List<BlockPos> wrong = new ArrayList<>();
        LongOpenHashSet opaque = new LongOpenHashSet();
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (Schematic.Entry e : entries) {
            BlockPos pos = origin.offset(Schematic.rotate(e.pos(), def.footprint(), rotation));
            BlockState state = e.state().rotate(rotation);
            if (layerY != null) {
                minX = Math.min(minX, pos.getX());
                minZ = Math.min(minZ, pos.getZ());
                maxX = Math.max(maxX, pos.getX());
                maxZ = Math.max(maxZ, pos.getZ());
                if (pos.getY() != layerY) {
                    continue;
                }
            }
            if (!isPreview) {
                BlockState actual = level.getBlockState(pos);
                if (Schematic.matches(state, actual)) {
                    continue;
                }
                if (!actual.canBeReplaced()) {
                    wrong.add(pos);
                    continue;
                }
            }
            positions.add(pos);
            states.add(state);
            if (state.isSolidRender()) {
                opaque.add(pos.asLong());
            }
        }
        List<Face> faces = new ArrayList<>();
        List<BlockPos> fallback = new ArrayList<>();
        int tint = isPreview ? 0x88B8F0FF : 0x90FFFFFF;
        for (int i = 0; i < positions.size(); i++) {
            BlockPos pos = positions.get(i);
            Model m = model(states.get(i));
            float x = pos.getX() - origin.getX(), y = pos.getY() - origin.getY(), z = pos.getZ() - origin.getZ();
            boolean any = !m.free().isEmpty();
            for (Direction d : DIRECTIONS) {
                List<BakedQuad> quads = m.culled()[d.ordinal()];
                any |= !quads.isEmpty();
                if (quads.isEmpty() || opaque.contains(pos.relative(d).asLong())) {
                    continue;
                }
                for (BakedQuad q : quads) {
                    faces.add(new Face(x, y, z, q, color(m, q, tint)));
                }
            }
            for (BakedQuad q : m.free()) {
                faces.add(new Face(x, y, z, q, color(m, q, tint)));
            }
            if (!any) {
                fallback.add(pos);
            }
        }
        if (isPreview && faces.size() > MAX_PREVIEW_FACES) {
            // A large building being moved is shown with a sample of its faces.
            int step = (faces.size() + MAX_PREVIEW_FACES - 1) / MAX_PREVIEW_FACES;
            List<Face> sample = new ArrayList<>(MAX_PREVIEW_FACES);
            for (int i = 0; i < faces.size(); i += step) {
                sample.add(faces.get(i));
            }
            faces = sample;
        }
        BoundingBox bounds = layerY != null && minX != Integer.MAX_VALUE
                ? new BoundingBox(minX, layerY, minZ, maxX, layerY, maxZ)
                : Site.boundsOf(origin, def.footprint(), rotation);
        return new Ghost(origin, bounds, faces, fallback, wrong,
                isPreview ? 0xFF7FE0FF : layerY != null ? 0xFF7FE0FF : 0xFFE8C060, layerY);
    }

    private static int color(Model m, BakedQuad q, int tint) {
        int idx = q.materialInfo().tintIndex();
        int base = idx >= 0 && idx < m.tints().length ? m.tints()[idx] : -1;
        float shade = switch (q.direction()) {
            case UP -> 1.0F;
            case DOWN -> 0.5F;
            case NORTH, SOUTH -> 0.8F;
            default -> 0.65F;
        };
        return ARGB.multiply(ARGB.scaleRGB(base, shade), tint);
    }

    @SuppressWarnings("unchecked")
    private static Model model(BlockState state) {
        return MODELS.computeIfAbsent(state, s -> {
            List<BlockStateModelPart> parts = new ArrayList<>();
            modelSet.get(s).collectParts(BlockAndTintGetter.EMPTY, BlockPos.ZERO, s, RandomSource.create(42L), parts);
            List<BakedQuad>[] culled = new List[DIRECTIONS.length];
            List<BakedQuad> free = new ArrayList<>();
            for (Direction d : DIRECTIONS) {
                culled[d.ordinal()] = new ArrayList<>();
                for (BlockStateModelPart p : parts) {
                    culled[d.ordinal()].addAll(p.getQuads(d));
                }
            }
            for (BlockStateModelPart p : parts) {
                free.addAll(p.getQuads(null));
            }
            List<BlockTintSource> sources = Minecraft.getInstance().getBlockColors().getTintSources(s);
            int[] tints = new int[sources.size()];
            for (int i = 0; i < tints.length; i++) {
                tints[i] = ARGB.opaque(sources.get(i).color(s));
            }
            return new Model(culled, free, tints);
        });
    }

    public static void extract(ExtractLevelRenderStateEvent event) {
        if (CACHE.isEmpty() && preview == null) {
            // The level render state can be reused: clear the previous frame's ghosts.
            event.getRenderState().setRenderData(KEY, List.of());
            return;
        }
        List<Ghost> ghosts = new ArrayList<>(CACHE.values());
        if (preview != null) {
            ghosts.add(preview);
        }
        event.getRenderState().setRenderData(KEY, ghosts);
    }

    public static void submit(SubmitCustomGeometryEvent event) {
        List<Ghost> ghosts = event.getLevelRenderState().getRenderData(KEY);
        if (ghosts == null) {
            return;
        }
        Vec3 cam = event.getLevelRenderState().cameraRenderState.pos;
        PoseStack stack = event.getPoseStack();
        SubmitNodeCollector out = event.getSubmitNodeCollector();
        for (Ghost g : ghosts) {
            stack.pushPose();
            stack.translate(g.origin().getX() - cam.x, g.origin().getY() - cam.y, g.origin().getZ() - cam.z);
            if (!g.faces().isEmpty()) {
                out.submitCustomGeometry(stack, RenderTypes.translucentMovingBlock(), (pose, buffer) -> {
                    PoseStack.Pose local = pose.copy();
                    QuadInstance quad = new QuadInstance();
                    quad.setLightCoords(LightCoordsUtil.FULL_BRIGHT);
                    quad.setOverlayCoords(OverlayTexture.NO_OVERLAY);
                    for (Face f : g.faces()) {
                        local.set(pose);
                        local.translate(f.x(), f.y(), f.z());
                        quad.setColor(f.color());
                        buffer.putBakedQuad(local, f.quad(), quad);
                    }
                });
            }
            if (!g.fallback().isEmpty() || !g.wrong().isEmpty()) {
                out.submitCustomGeometry(stack, RenderTypes.debugQuads(), (pose, buffer) -> {
                    for (BlockPos p : g.fallback()) {
                        box(pose, buffer, p.subtract(g.origin()), 0.1F, 0x60FFE0A0);
                    }
                    for (BlockPos p : g.wrong()) {
                        box(pose, buffer, p.subtract(g.origin()), -0.01F, 0x70FF3030);
                    }
                });
            }
            out.submitCustomGeometry(stack, RenderTypes.lines(), (pose, buffer) -> {
                BoundingBox b = g.bounds();
                if (g.layerY() != null) {
                    float x0 = b.minX() - g.origin().getX(), z0 = b.minZ() - g.origin().getZ();
                    float x1 = b.maxX() + 1 - g.origin().getX(), z1 = b.maxZ() + 1 - g.origin().getZ();
                    float y0 = g.layerY() - g.origin().getY(), y1 = y0 + 1;
                    outline(pose, buffer, x0, y0, z0, x1, y1, z1, g.outline());
                } else {
                    outline(pose, buffer, b.getXSpan(), b.getYSpan(), b.getZSpan(), g.outline());
                }
            });
            stack.popPose();
        }
    }

    private static void box(PoseStack.Pose pose, VertexConsumer v, net.minecraft.core.Vec3i p, float inset, int c) {
        float x0 = p.getX() + inset, y0 = p.getY() + inset, z0 = p.getZ() + inset;
        float x1 = p.getX() + 1 - inset, y1 = p.getY() + 1 - inset, z1 = p.getZ() + 1 - inset;
        quad(pose, v, c, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1);
        quad(pose, v, c, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0);
        quad(pose, v, c, x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0);
        quad(pose, v, c, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1);
        quad(pose, v, c, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0);
        quad(pose, v, c, x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1);
    }

    private static void quad(PoseStack.Pose pose, VertexConsumer v, int c, float... p) {
        for (int i = 0; i < 12; i += 3) {
            v.addVertex(pose, p[i], p[i + 1], p[i + 2]).setColor(c);
        }
    }

    private static void outline(PoseStack.Pose pose, VertexConsumer v, float x, float y, float z, int c) {
        outline(pose, v, 0, 0, 0, x, y, z, c);
    }

    private static void outline(PoseStack.Pose pose, VertexConsumer v, float x0, float y0, float z0, float x1, float y1, float z1, int c) {
        for (float h : new float[] {y0, y1}) {
            line(pose, v, c, x0, h, z0, x1, h, z0);
            line(pose, v, c, x1, h, z0, x1, h, z1);
            line(pose, v, c, x1, h, z1, x0, h, z1);
            line(pose, v, c, x0, h, z1, x0, h, z0);
        }
        line(pose, v, c, x0, y0, z0, x0, y1, z0);
        line(pose, v, c, x1, y0, z0, x1, y1, z0);
        line(pose, v, c, x1, y0, z1, x1, y1, z1);
        line(pose, v, c, x0, y0, z1, x0, y1, z1);
    }

    private static void line(PoseStack.Pose pose, VertexConsumer v, int c, float x0, float y0, float z0, float x1, float y1, float z1) {
        float nx = x1 - x0, ny = y1 - y0, nz = z1 - z0;
        float len = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        nx /= len;
        ny /= len;
        nz /= len;
        v.addVertex(pose, x0, y0, z0).setColor(c).setNormal(pose, nx, ny, nz).setLineWidth(2.0F);
        v.addVertex(pose, x1, y1, z1).setColor(c).setNormal(pose, nx, ny, nz).setLineWidth(2.0F);
    }
}
