package fr.terresbrisees.client;

import com.mojang.blaze3d.platform.InputConstants;
import fr.terresbrisees.TerresBrisees;
import fr.terresbrisees.book.AdventureBookItem;
import fr.terresbrisees.client.ui.BookScreen;
import fr.terresbrisees.network.Payloads;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

@Mod(value = TerresBrisees.MOD_ID, dist = Dist.CLIENT)
public final class TerresBriseesClient {
    private static final KeyMapping.Category CATEGORY = new KeyMapping.Category(TerresBrisees.id("main"));
    public static final KeyMapping TOGGLE_HUD = key("toggle_hud", GLFW.GLFW_KEY_H);
    public static final KeyMapping NEXT_SITE = key("next_site", GLFW.GLFW_KEY_J);
    public static final KeyMapping ROTATE = key("rotate", GLFW.GLFW_KEY_R);
    public static final KeyMapping LAYER_MODE = key("layer_mode", GLFW.GLFW_KEY_K);
    public static final KeyMapping LAYER_UP = key("layer_up", GLFW.GLFW_KEY_PAGE_UP);
    public static final KeyMapping LAYER_DOWN = key("layer_down", GLFW.GLFW_KEY_PAGE_DOWN);

    private static KeyMapping key(String name, int code) {
        return new KeyMapping("key.terres_brisees." + name, KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, code, CATEGORY);
    }

    public TerresBriseesClient(IEventBus modBus) {
        AdventureBookItem.clientOpener = () -> Minecraft.getInstance().setScreen(new BookScreen());
        fr.terresbrisees.workshop.WorkshopItem.clientDefs = () -> ClientState.workshops;
        modBus.addListener(TerresBriseesClient::payloads);
        modBus.addListener(TerresBriseesClient::keys);
        modBus.addListener(TerresBriseesClient::layers);
        modBus.addListener((net.neoforged.neoforge.client.event.EntityRenderersEvent.RegisterRenderers e) ->
                {
                    e.registerEntityRenderer(TerresBrisees.SHARD_BOSS.get(), ShardBossRenderer::create);
                    e.registerEntityRenderer(TerresBrisees.OPTIONAL_BOSS.get(), ShardBossRenderer::create);
                    e.registerEntityRenderer(TerresBrisees.FINAL_BOSS.get(), ShardBossRenderer::create);
                    e.registerEntityRenderer(fr.terresbrisees.expansion.ExpansionRegistry.FAMILIAR.get(), CompanionRenderer::create);
                    e.registerEntityRenderer(fr.terresbrisees.expansion.ExpansionRegistry.CARAVAN.get(), CompanionRenderer::create);
                    e.registerEntityRenderer(fr.terresbrisees.expansion.ExpansionRegistry.ALLY.get(), CompanionRenderer::create);
                    for (var type : fr.terresbrisees.wildlife.Wildlife.TYPES.values()) {
                        e.registerEntityRenderer(type.get(), WildMobRenderer::create);
                    }
                });
        IEventBus bus = NeoForge.EVENT_BUS;
        bus.addListener(TerresBriseesClient::tick);
        bus.addListener(TerresBriseesClient::interact);
        bus.addListener(TerresBriseesClient::scroll);
        bus.addListener(TerresBriseesClient::logout);
        bus.addListener(SchematicRenderer::extract);
        bus.addListener(SchematicRenderer::submit);
    }

    private static void payloads(RegisterClientPayloadHandlersEvent event) {
        event.register(Payloads.Content.TYPE, (p, ctx) -> ClientState.setContent(p.content()));
        event.register(Payloads.Sites.TYPE, (p, ctx) -> ClientState.apply(p));
        event.register(Payloads.StorageView.TYPE, (p, ctx) -> ClientState.setStorage(p));
        event.register(Payloads.Progress.TYPE, (p, ctx) -> ClientState.setProgress(p));
        event.register(Payloads.SchematicData.TYPE, (p, ctx) -> ClientState.setSchematic(p));
        event.register(Payloads.ActivityContent.TYPE, (p, ctx) -> ClientState.setActivities(p));
        event.register(Payloads.ActivityView.TYPE, (p, ctx) -> ClientState.setActivity(p));
        event.register(Payloads.OpenFaction.TYPE, (p, ctx) -> Minecraft.getInstance().setScreen(BookScreen.faction(p.faction())));
        event.register(Payloads.CompletionContent.TYPE, (p, ctx) -> ClientState.setCompletion(p));
        event.register(Payloads.CompletionView.TYPE, (p, ctx) -> ClientState.setCompleted(p));
        event.register(Payloads.ShowEnding.TYPE, (p, ctx) -> {
            Minecraft mc = Minecraft.getInstance();
            if (ClientState.completion.finale() != null) {
                mc.setScreen(new fr.terresbrisees.client.ui.EndingScreen(p.secret(), mc.screen instanceof fr.terresbrisees.client.ui.CompletionScreen ? mc.screen : null));
            }
        });
        event.register(Payloads.WorkshopContent.TYPE, (p, ctx) -> ClientState.setWorkshops(p));
        event.register(Payloads.WorkshopView.TYPE, (p, ctx) -> ClientState.setWorkshop(p));
        event.register(Payloads.WorkshopResult.TYPE, (p, ctx) -> ClientState.RESULTS.put(p.workshop(), p.text()));
        event.register(Payloads.OpenWorkshop.TYPE, (p, ctx) -> Minecraft.getInstance().setScreen(
                new fr.terresbrisees.client.ui.WorkshopScreen(null, p.workshop())));
        event.register(Payloads.ExpansionView.TYPE, (p, ctx) -> ExpansionClient.receive(p));
        event.register(Payloads.Refunds.TYPE, (p, ctx) -> ClientState.setRefunds(p.refunds()));
    }

    private static void keys(RegisterKeyMappingsEvent event) {
        event.registerCategory(CATEGORY);
        event.register(TOGGLE_HUD);
        event.register(NEXT_SITE);
        event.register(ROTATE);
        event.register(LAYER_MODE);
        event.register(LAYER_UP);
        event.register(LAYER_DOWN);
    }

    private static void layers(RegisterGuiLayersEvent event) {
        event.registerAboveAll(TerresBrisees.id("expansion"), ExpansionClient::hud);
        event.registerAboveAll(TerresBrisees.id("materials"), MaterialHud::render);
        event.registerAboveAll(TerresBrisees.id("layers"), LayerHud::render);
    }

    private static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        while (TOGGLE_HUD.consumeClick()) {
            HudPreferences.toggleVisible();
            mc.player.sendOverlayMessage(Component.translatable(HudPreferences.visible() ? "hud.terres_brisees.shown" : "hud.terres_brisees.hidden"));
        }
        while (NEXT_SITE.consumeClick()) {
            var sites = MaterialHud.activeSites();
            if (sites.isEmpty()) {
                mc.player.sendOverlayMessage(Component.translatable("hud.terres_brisees.no_sites"));
                continue;
            }
            var lone = HudPreferences.cycle(sites);
            mc.player.sendOverlayMessage(lone == null ? Component.translatable("hud.terres_brisees.follow_all")
                    : Component.translatable("hud.terres_brisees.follow_one", ClientState.name(lone)));
        }
        while (ROTATE.consumeClick()) {
            if (Placement.active()) {
                Placement.rotate();
            }
        }
        while (LAYER_MODE.consumeClick()) {
            if (!Placement.active()) {
                LayerBrowse.toggle();
            }
        }
        while (LAYER_UP.consumeClick()) {
            if (LayerBrowse.active() && !Placement.active()) {
                LayerBrowse.shift(1);
            }
        }
        while (LAYER_DOWN.consumeClick()) {
            if (LayerBrowse.active() && !Placement.active()) {
                LayerBrowse.shift(-1);
            }
        }
        if (swallowed != null && !swallowed.isDown()) {
            swallowed = null;
        }
        if (Placement.active()) {
            Placement.update();
        }
        LayerBrowse.tick();
        SchematicRenderer.tick();
        if (!choiceShown && mc.screen == null && !ClientState.activity.chosen() && !ClientState.activities.vocations().isEmpty()
                && !mc.player.isSpectator()) {
            choiceShown = true;
            mc.setScreen(new fr.terresbrisees.client.ui.VocationStartScreen(null));
        }
    }

    /** The starting choice opens by itself once per connection; afterwards the book reopens it. */
    private static boolean choiceShown;

    /** Swallows a still-held button after placement ends, so the book does not reopen. */
    private static KeyMapping swallowed;

    private static void interact(InputEvent.InteractionKeyMappingTriggered event) {
        if (swallowed != null && event.getKeyMapping() == swallowed) {
            event.setCanceled(true);
            event.setSwingHand(false);
            return;
        }
        if (!Placement.active()) {
            return;
        }
        event.setCanceled(true);
        event.setSwingHand(false);
        if (event.isUseItem()) {
            Placement.confirm();
        } else if (event.isAttack()) {
            Placement.cancel();
        }
        if (!Placement.active()) {
            swallowed = event.getKeyMapping();
        }
    }

    private static void scroll(InputEvent.MouseScrollingEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (Placement.active() && mc.player != null && mc.screen == null && mc.player.isShiftKeyDown()) {
            Placement.shiftHeight(event.getScrollDeltaY() > 0 ? 1 : -1);
            event.setCanceled(true);
        } else if (LayerBrowse.active() && mc.player != null && mc.screen == null && mc.player.isShiftKeyDown()) {
            LayerBrowse.shift(event.getScrollDeltaY() > 0 ? 1 : -1);
            event.setCanceled(true);
        }
    }

    private static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientState.clear();
        choiceShown = false;
        ExpansionClient.clear();
        Placement.cancel();
        LayerBrowse.clear();
        SchematicRenderer.clear();
    }
}
