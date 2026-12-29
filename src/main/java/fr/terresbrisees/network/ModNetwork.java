package fr.terresbrisees.network;

import fr.terresbrisees.building.BuildingManager;
import fr.terresbrisees.progression.ProgressionManager;
import java.util.function.BiConsumer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class ModNetwork {
    private ModNetwork() {}

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar r = event.registrar("11");
        r.playToClient(Payloads.ExpansionView.TYPE, Payloads.ExpansionView.CODEC);
        toServer(r, Payloads.ExpansionAction.TYPE, Payloads.ExpansionAction.CODEC, fr.terresbrisees.expansion.ExpansionManager::handle);
        r.playToClient(Payloads.WorkshopContent.TYPE, Payloads.WorkshopContent.CODEC);
        r.playToClient(Payloads.WorkshopView.TYPE, Payloads.WorkshopView.CODEC);
        r.playToClient(Payloads.WorkshopResult.TYPE, Payloads.WorkshopResult.CODEC);
        r.playToClient(Payloads.OpenWorkshop.TYPE, Payloads.OpenWorkshop.CODEC);
        toServer(r, Payloads.WorkshopAction.TYPE, Payloads.WorkshopAction.CODEC, fr.terresbrisees.workshop.WorkshopManager::handle);
        r.playToClient(Payloads.Content.TYPE, Payloads.Content.CODEC);
        r.playToClient(Payloads.Sites.TYPE, Payloads.Sites.CODEC);
        r.playToClient(Payloads.StorageView.TYPE, Payloads.StorageView.CODEC);
        r.playToClient(Payloads.Refunds.TYPE, Payloads.Refunds.CODEC);
        r.playToClient(Payloads.Progress.TYPE, Payloads.Progress.CODEC);
        r.playToClient(Payloads.SchematicData.TYPE, Payloads.SchematicData.CODEC);
        r.playToClient(Payloads.ActivityContent.TYPE, Payloads.ActivityContent.CODEC);
        r.playToClient(Payloads.ActivityView.TYPE, Payloads.ActivityView.CODEC);
        r.playToClient(Payloads.OpenFaction.TYPE, Payloads.OpenFaction.CODEC);
        r.playToClient(Payloads.CompletionContent.TYPE, Payloads.CompletionContent.CODEC);
        r.playToClient(Payloads.CompletionView.TYPE, Payloads.CompletionView.CODEC);
        r.playToClient(Payloads.ShowEnding.TYPE, Payloads.ShowEnding.CODEC);
        toServer(r, Payloads.CompletionAction.TYPE, Payloads.CompletionAction.CODEC, fr.terresbrisees.completion.CompletionManager::handle);
        toServer(r, Payloads.ActivityAction.TYPE, Payloads.ActivityAction.CODEC, fr.terresbrisees.activity.ActivityManager::handle);
        toServer(r, Payloads.VocationChoice.TYPE, Payloads.VocationChoice.CODEC, fr.terresbrisees.activity.Vocations::choose);
        toServer(r, Payloads.RequestSchematic.TYPE, Payloads.RequestSchematic.CODEC,
                (pl, p) -> BuildingManager.sendSchematic(pl, p.building(), p.level(), p.legacy()));
        toServer(r, Payloads.ProgressAction.TYPE, Payloads.ProgressAction.CODEC, (pl, p) -> {
            switch (p.kind()) {
                case ACCEPT -> ProgressionManager.accept(pl, p.id());
                case DELIVER -> ProgressionManager.deliver(pl, p.id());
                case TELEPORT -> ProgressionManager.teleport(pl, p.id());
            }
        });
        toServer(r, Payloads.Place.TYPE, Payloads.Place.CODEC, (pl, p) -> BuildingManager.place(pl, p.building(), p.origin(), p.rotation()));
        toServer(r, Payloads.Move.TYPE, Payloads.Move.CODEC, (pl, p) -> BuildingManager.move(pl, p.building(), p.origin(), p.rotation()));
        toServer(r, Payloads.Action.TYPE, Payloads.Action.CODEC, BuildingManager::handle);
        toServer(r, Payloads.ClaimRefund.TYPE, Payloads.ClaimRefund.CODEC, (pl, p) -> BuildingManager.claim(pl, p.id(), p.toStorage()));
        toServer(r, Payloads.Deposit.TYPE, Payloads.Deposit.CODEC, (pl, p) -> BuildingManager.deposit(pl, p.slot()));
        toServer(r, Payloads.Withdraw.TYPE, Payloads.Withdraw.CODEC, (pl, p) -> BuildingManager.withdraw(pl, p.index(), p.expected(), p.amount()));
    }

    private static <T extends CustomPacketPayload> void toServer(PayloadRegistrar r, CustomPacketPayload.Type<T> type,
            StreamCodec<RegistryFriendlyByteBuf, T> codec, BiConsumer<ServerPlayer, T> handler) {
        r.playToServer(type, codec, (p, ctx) -> {
            if (ctx.player() instanceof ServerPlayer player) {
                handler.accept(player, p);
            }
        });
    }
}
