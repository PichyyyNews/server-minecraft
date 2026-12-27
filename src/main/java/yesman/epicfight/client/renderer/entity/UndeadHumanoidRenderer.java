package yesman.epicfight.client.renderer.entity;

import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.resources.ResourceLocation;
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.world.entity.UndeadMobEntity;

/**
 * Standard 64x64 player-UV humanoid renderer for the 3 Undead variants.
 * Epic Fight's PHumanoidRenderer<>(Meshes.BIPED) pulls textures directly from this renderer.
 */
public class UndeadHumanoidRenderer extends HumanoidMobRenderer<UndeadMobEntity, PlayerModel<UndeadMobEntity>> {
    private static final ResourceLocation TEX_SHAMBLER = EpicFightMod.identifier("textures/entity/undead/rotting_shambler.png");
    private static final ResourceLocation TEX_GHOUL = EpicFightMod.identifier("textures/entity/undead/feral_ghoul.png");
    private static final ResourceLocation TEX_CRAWLER = EpicFightMod.identifier("textures/entity/undead/wretched_crawler.png");

    public UndeadHumanoidRenderer(EntityRendererProvider.Context context) {
        super(context, new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER), false), 0.5F);
    }

    @Override
    public ResourceLocation getTextureLocation(UndeadMobEntity entity) {
        return switch (entity.getVariant()) {
            case SHAMBLER -> TEX_SHAMBLER;
            case GHOUL -> TEX_GHOUL;
            case CRAWLER -> TEX_CRAWLER;
        };
    }
}
