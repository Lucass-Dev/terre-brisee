package fr.terresbrisees.client;

import fr.terresbrisees.building.BuildingManager;
import fr.terresbrisees.client.ui.ConfirmScreen;
import fr.terresbrisees.data.BuildingDefinition;
import fr.terresbrisees.data.Schematic;
import fr.terresbrisees.network.Payloads;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/** Local preview shown while a player chooses where to put a schematic. */
public final class Placement {
    private static Identifier building;
    private static Rotation rotation = Rotation.NONE;
    private static BlockPos origin;
    private static int heightOffset;
    private static boolean moving;

    private Placement() {}

    public static void start(Identifier id) {
        start(id, false);
    }

    public static void start(Identifier id, boolean move) {
        building = id;
        moving = move;
        heightOffset = 0;
        Payloads.SiteView existing = ClientState.SITES.get(id);
        if (existing != null) {
            rotation = existing.rotation();
        } else {
            // Face the player: the schematic's south side looks back at them.
            var player = Minecraft.getInstance().player;
            rotation = switch (player.getDirection()) {
                case NORTH -> Rotation.NONE;
                case EAST -> Rotation.CLOCKWISE_90;
                case SOUTH -> Rotation.CLOCKWISE_180;
                default -> Rotation.COUNTERCLOCKWISE_90;
            };
        }
        update();
    }

    public static boolean active() {
        return building != null;
    }

    public static BuildingDefinition definition() {
        return building == null ? null : moving ? ClientState.plan(building) : ClientState.building(building);
    }

    public static BlockPos origin() {
        return origin;
    }

    public static Rotation rotation() {
        return rotation;
    }

    public static void rotate() {
        rotation = rotation.getRotated(Rotation.CLOCKWISE_90);
        update();
    }

    public static void shiftHeight(int delta) {
        heightOffset = Math.clamp(heightOffset + delta, -8, 8);
        update();
    }

    public static void cancel() {
        building = null;
        origin = null;
    }

    public static boolean moving() {
        return moving;
    }

    public static BuildingDefinition.Level level() {
        BuildingDefinition def = definition();
        Payloads.SiteView s = ClientState.SITES.get(building);
        BuildingDefinition.Level lv = moving && s != null ? def.level(s.level()) : null;
        return lv == null ? def.first() : lv;
    }

    public static int movePrice() {
        Payloads.SiteView s = ClientState.SITES.get(building);
        if (s == null || origin == null) {
            return 0;
        }
        return ClientState.content.moveCost().amount(s.level(), BuildingManager.distance(s.origin(), origin));
    }

    public static void confirm() {
        update();
        if (building == null || origin == null) {
            return;
        }
        if (moving) {
            Payloads.Move move = new Payloads.Move(building, origin, rotation);
            Component msg = Component.translatable("gui.terres_brisees.confirm_move", ClientState.name(building),
                    movePrice(), new ItemStack(ClientState.content.moveCost().item()).getHoverName());
            cancel();
            Minecraft.getInstance().setScreen(new ConfirmScreen(null, Component.translatable("gui.terres_brisees.confirm_move_title"),
                    msg, Component.translatable("gui.terres_brisees.confirm"), () -> ClientPacketDistributor.sendToServer(move)));
            return;
        }
        ClientPacketDistributor.sendToServer(new Payloads.Place(building, origin, rotation));
        cancel();
    }

    public static void update() {
        Minecraft mc = Minecraft.getInstance();
        BuildingDefinition def = definition();
        if (def == null || mc.player == null || mc.level == null) {
            cancel();
            return;
        }
        HitResult hit = mc.player.pick(48, 1.0F, false);
        if (!(hit instanceof BlockHitResult blockHit) || hit.getType() != HitResult.Type.BLOCK) {
            origin = null;
            return;
        }
        BlockPos target = blockHit.getBlockPos();
        if (!mc.level.getBlockState(target).canBeReplaced()) {
            target = target.relative(blockHit.getDirection());
        }
        // The targeted block is the middle of the near edge, so the building extends away from the player.
        Vec3i size = Schematic.rotatedSize(def.footprint(), rotation);
        int ox = -size.getX() / 2, oz = -size.getZ() / 2;
        switch (mc.player.getDirection()) {
            case NORTH -> oz = -(size.getZ() - 1);
            case SOUTH -> oz = 0;
            case EAST -> ox = 0;
            case WEST -> ox = -(size.getX() - 1);
            default -> {}
        }
        origin = target.offset(ox, heightOffset - def.sink(), oz);
    }
}
