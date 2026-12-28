package fr.terresbrisees.client;

import com.geckolib.constant.dataticket.DataTicket;
import com.geckolib.model.DefaultedEntityGeoModel;
import com.geckolib.renderer.GeoEntityRenderer;
import com.geckolib.renderer.base.GeoRenderState;
import fr.terresbrisees.TerresBrisees;
import fr.terresbrisees.wildlife.WildMob;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;

/** Renders a wild creature with the model named by its kind. */
public final class WildMobRenderer {
    private static final DataTicket<Identifier> MODEL = DataTicket.create("terres_brisees_wild_model", Identifier.class);
    private static final DataTicket<Identifier> TEXTURE = DataTicket.create("terres_brisees_wild_texture", Identifier.class);

    private WildMobRenderer() {}

    public static GeoEntityRenderer<WildMob, LivingEntityRenderState> create(EntityRendererProvider.Context ctx) {
        return new GeoEntityRenderer<>(ctx, new Model());
    }

    private static final class Model extends DefaultedEntityGeoModel<WildMob> {
        Model() {
            super(TerresBrisees.id("cerf_des_brumes"));
        }

        @Override
        public void addAdditionalStateData(WildMob mob, Object related, GeoRenderState state) {
            state.addGeckolibData(MODEL, buildFormattedModelPath(mob.model()));
            state.addGeckolibData(TEXTURE, buildFormattedTexturePath(mob.model()));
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
        public Identifier getAnimationResource(WildMob mob) {
            return buildFormattedAnimationPath(mob.model());
        }
    }
}
