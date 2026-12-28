package fr.terresbrisees.client;

import com.geckolib.constant.dataticket.DataTicket;
import com.geckolib.model.DefaultedEntityGeoModel;
import com.geckolib.renderer.GeoEntityRenderer;
import com.geckolib.renderer.base.GeoRenderState;
import fr.terresbrisees.TerresBrisees;
import fr.terresbrisees.shard.ShardBoss;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;

/** Renders the generic shard boss with the model and texture named by its shard definition. */
public final class ShardBossRenderer {
    private static final DataTicket<Identifier> MODEL = DataTicket.create("terres_brisees_boss_model", Identifier.class);
    private static final DataTicket<Identifier> TEXTURE = DataTicket.create("terres_brisees_boss_texture", Identifier.class);

    private ShardBossRenderer() {}

    public static GeoEntityRenderer<ShardBoss, LivingEntityRenderState> create(EntityRendererProvider.Context ctx) {
        return new GeoEntityRenderer<>(ctx, new Model());
    }

    private static final class Model extends DefaultedEntityGeoModel<ShardBoss> {
        Model() {
            super(TerresBrisees.id("gardien_vert"));
        }

        @Override
        public void addAdditionalStateData(ShardBoss boss, Object related, GeoRenderState state) {
            state.addGeckolibData(MODEL, buildFormattedModelPath(boss.model()));
            state.addGeckolibData(TEXTURE, buildFormattedTexturePath(boss.texture()));
        }

        @Override
        public Identifier getModelResource(GeoRenderState state) {
            return state.getOrDefaultGeckolibData(MODEL, super.getModelResource(state));
        }

        @Override
        public Identifier getTextureResource(GeoRenderState state) {
            return state.getOrDefaultGeckolibData(TEXTURE, super.getTextureResource(state));
        }

        @Override
        public Identifier getAnimationResource(ShardBoss boss) {
            return buildFormattedAnimationPath(boss.model());
        }
    }
}
