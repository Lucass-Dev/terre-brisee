package fr.terresbrisees.network;

import fr.terresbrisees.building.BuildingManager;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class ModNetwork {
    private ModNetwork() {}

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar r = event.registrar("1");
        r.playToClient(Payloads.Content.TYPE, Payloads.Content.CODEC);
        r.playToClient(Payloads.Sites.TYPE, Payloads.Sites.CODEC);
        r.playToServer(Payloads.Place.TYPE, Payloads.Place.CODEC, (p, ctx) -> {
            if (ctx.player() instanceof ServerPlayer player) {
                BuildingManager.place(player, p.building(), p.origin(), p.rotation());
            }
        });
        r.playToServer(Payloads.Validate.TYPE, Payloads.Validate.CODEC, (p, ctx) -> {
            if (ctx.player() instanceof ServerPlayer player) {
                BuildingManager.validate(player, p.building());
            }
        });
    }
}
