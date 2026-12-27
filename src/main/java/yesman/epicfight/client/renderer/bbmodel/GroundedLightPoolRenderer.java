package yesman.epicfight.client.renderer.bbmodel;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import yesman.epicfight.main.EpicFightMod;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/**
 * Zero-dependency AAA Grounded VFX Enhancer covering ALL 5 imported skill packs:
 *  - awakened_mage      (Fire / Ice / Lightning)
 *  - awakened_cleric    (Holy Gold)
 *  - awakened_warrior   (Crimson Flame / Impact)
 *  - bloodmoon_vampire  (Bloodmoon Crimson)
 *  - martial_artist     (Crimson Qi / Azure Wind / Golden Impact)
 *
 * Vanilla Epic Fight skills are completely untouched.
 *
 * Features (100% shader-safe, zero chunk rebuild lag):
 *  1. Surface-hugging colored light pools (height-attenuated, works indoors & outdoors)
 *  2. Soft dark contact shadows underneath domes, pillars, slams, spikes, and spins
 *  3. Expanding soft shockwave rings + breathing low ground mist
 *  4. Camera-facing air-glow halos (pseudo-bloom) on bright orbs, bells, and meteors
 *  5. Persistent fading scorch / frost / ozone / blood / holy after-glow ground decals
 *  6. Bouncing surface sparks / embers / ice shards / blood droplets / holy motes
 */
public final class GroundedLightPoolRenderer {
    private static final int MAX_DECALS = 48;
    private static final int MAX_SPARKS = 180;
    private static final List<GroundDecal> DECALS = new ArrayList<>();
    private static final List<BouncingSpark> SPARKS = new ArrayList<>();
    private static final Set<Integer> SPAWNED_DECAL_IDS = new HashSet<>();
    private static final Set<Integer> SPAWNED_SPARK_IDS = new HashSet<>();
    private static long lastSparkUpdateMs = 0L;

    private static ResourceLocation glowTexLoc;
    private static ResourceLocation ringTexLoc;
    private static ResourceLocation thinRingTexLoc;
    private static ResourceLocation mistTexLoc;
    private static RenderType vanillaGlowType;
    private static RenderType vanillaRingType;
    private static RenderType vanillaMistType;
    private static RenderType shaderGlowType;
    private static RenderType shaderThinRingType;
    private static long lastShaderCheckMs = 0L;
    private static boolean cachedShaderActive = false;

    private GroundedLightPoolRenderer() {}

    private static final class GroundDecal {
        final double x, y, z;
        final float radius;
        final int sr, sg, sb, sa; // contact stain / scorch color
        final int gr, gg, gb, ga; // lingering residual glow color
        final long startMs;
        final float durationSec;

        GroundDecal(double x, double y, double z, float radius,
                    int sr, int sg, int sb, int sa,
                    int gr, int gg, int gb, int ga,
                    float durationSec) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.radius = radius;
            this.sr = sr; this.sg = sg; this.sb = sb; this.sa = sa;
            this.gr = gr; this.gg = gg; this.gb = gb; this.ga = ga;
            this.startMs = System.currentTimeMillis();
            this.durationSec = durationSec;
        }
    }

    private static final class BouncingSpark {
        double x, y, z;
        double vx, vy, vz;
        final float size;
        final int r, g, b;
        final float gravity;
        final float restitution;
        float ageSec = 0.0F;
        final float lifeSec;

        BouncingSpark(double x, double y, double z, double vx, double vy, double vz,
                      float size, int r, int g, int b, float gravity, float restitution, float lifeSec) {
            this.x = x; this.y = y; this.z = z;
            this.vx = vx; this.vy = vy; this.vz = vz;
            this.size = size;
            this.r = r; this.g = g; this.b = b;
            this.gravity = gravity;
            this.restitution = restitution;
            this.lifeSec = lifeSec;
        }
    }

    private record Profile(
            float radius,
            int r, int g, int b, int glowAlpha,
            int sr, int sg, int sb, int shadowAlpha,
            boolean ring, float ringExpandSpeed,
            boolean mist,
            boolean airHalo, float haloRadius, int haloAlpha,
            boolean leaveDecal, float decalSec,
            boolean heightFade
    ) {}

    private static void ensureResources() {
        if (glowTexLoc != null) return;
        int size = 128;

        // 1. Smooth Gaussian radial glow (pure white RGB with smooth alpha for standard entityTranslucentEmissive)
        NativeImage glowImg = new NativeImage(size, size, false);
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                float dx = (x + 0.5F) / size * 2.0F - 1.0F;
                float dy = (y + 0.5F) / size * 2.0F - 1.0F;
                float d = (float) Math.sqrt(dx * dx + dy * dy);
                if (d >= 1.0F) {
                    glowImg.setPixelRGBA(x, y, 0);
                    continue;
                }
                float falloff = (float) Math.exp(-3.4D * d * d) * (1.0F - d * d);
                int a = Mth.clamp((int) (falloff * 255.0F), 0, 255);
                glowImg.setPixelRGBA(x, y, (a << 24) | 0x00FFFFFF);
            }
        }
        glowTexLoc = EpicFightMod.identifier("vfx_ground_glow_radial");
        Minecraft.getInstance().getTextureManager().register(glowTexLoc, new DynamicTexture(glowImg));

        // 2. Soft expanding shockwave / base rim ring
        NativeImage ringImg = new NativeImage(size, size, false);
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                float dx = (x + 0.5F) / size * 2.0F - 1.0F;
                float dy = (y + 0.5F) / size * 2.0F - 1.0F;
                float d = (float) Math.sqrt(dx * dx + dy * dy);
                float distToRim = Math.abs(d - 0.78F);
                float band = (float) Math.exp(-Math.pow(distToRim / 0.11F, 2.0D));
                int a = d < 0.99F ? Mth.clamp((int) (band * 255.0F), 0, 255) : 0;
                ringImg.setPixelRGBA(x, y, (a << 24) | 0x00FFFFFF);
            }
        }
        ringTexLoc = EpicFightMod.identifier("vfx_ground_ring_soft");
        Minecraft.getInstance().getTextureManager().register(ringTexLoc, new DynamicTexture(ringImg));

        // 2.5 Thin crisp shockwave ring for Iris Shaders (no solid center disc -> zero bloom blob!)
        NativeImage thinRingImg = new NativeImage(size, size, false);
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                float dx = (x + 0.5F) / size * 2.0F - 1.0F;
                float dy = (y + 0.5F) / size * 2.0F - 1.0F;
                float d = (float) Math.sqrt(dx * dx + dy * dy);
                float distToRim = Math.abs(d - 0.86F);
                float band = (float) Math.exp(-Math.pow(distToRim / 0.042F, 2.0D));
                int a = d < 0.99F ? Mth.clamp((int) (band * 255.0F), 0, 255) : 0;
                thinRingImg.setPixelRGBA(x, y, (a << 24) | 0x00FFFFFF);
            }
        }
        thinRingTexLoc = EpicFightMod.identifier("vfx_ground_thin_ring_shader");
        Minecraft.getInstance().getTextureManager().register(thinRingTexLoc, new DynamicTexture(thinRingImg));

        // 3. Soft wispy mottled ground mist texture
        NativeImage mistImg = new NativeImage(size, size, false);
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                float dx = (x + 0.5F) / size * 2.0F - 1.0F;
                float dy = (y + 0.5F) / size * 2.0F - 1.0F;
                float d = (float) Math.sqrt(dx * dx + dy * dy);
                if (d >= 1.0F) {
                    mistImg.setPixelRGBA(x, y, 0);
                    continue;
                }
                float ang = (float) Math.atan2(dy, dx);
                float wave = 0.68F + 0.18F * Mth.sin(ang * 3.0F + d * 4.5F) + 0.14F * Mth.cos(ang * 5.0F - d * 3.2F);
                float radial = (1.0F - d * d) * (float) Math.exp(-1.5D * d * d);
                int a = Mth.clamp((int) (radial * wave * 255.0F), 0, 255);
                mistImg.setPixelRGBA(x, y, (a << 24) | 0x00FFFFFF);
            }
        }
        mistTexLoc = EpicFightMod.identifier("vfx_ground_mist_wisp");
        Minecraft.getInstance().getTextureManager().register(mistTexLoc, new DynamicTexture(mistImg));

        // Classic Vanilla Additive RenderTypes (silky-smooth, zero banding)
        vanillaGlowType = createAdditiveType("vfx_ground_pool_additive", glowTexLoc);
        vanillaRingType = createAdditiveType("vfx_ground_ring_additive", ringTexLoc);
        vanillaMistType = createAdditiveType("vfx_ground_mist_additive", mistTexLoc);

        // Iris Shaderpack-safe RenderTypes (thin ring + halos only; no 2D flat disc blobs!)
        shaderGlowType = RenderType.beaconBeam(glowTexLoc, true);
        shaderThinRingType = RenderType.beaconBeam(thinRingTexLoc, true);
    }

    private static boolean isShaderActive() {
        long now = System.currentTimeMillis();
        if (now - lastShaderCheckMs > 500L) {
            lastShaderCheckMs = now;
            try {
                Class<?> cls = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                Object api = cls.getMethod("getInstance").invoke(null);
                cachedShaderActive = (boolean) cls.getMethod("isShaderPackInUse").invoke(api);
            } catch (Throwable ignored) {
                cachedShaderActive = false;
            }
        }
        return cachedShaderActive;
    }

    private static RenderType glowType() { return isShaderActive() ? shaderGlowType : vanillaGlowType; }
    private static RenderType ringType() { return isShaderActive() ? shaderThinRingType : vanillaRingType; }
    private static RenderType mistType() { return vanillaMistType; }

    private static RenderType createAdditiveType(String name, ResourceLocation tex) {
        RenderStateShard.TransparencyStateShard additive = new RenderStateShard.TransparencyStateShard(
                name + "_blend",
                () -> {
                    RenderSystem.enableBlend();
                    RenderSystem.blendFuncSeparate(
                            GlStateManager.SourceFactor.SRC_ALPHA,
                            GlStateManager.DestFactor.ONE,
                            GlStateManager.SourceFactor.ONE,
                            GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA
                    );
                },
                () -> {
                    RenderSystem.disableBlend();
                    RenderSystem.defaultBlendFunc();
                }
        );
        return RenderType.create(
                EpicFightMod.prefix(name),
                DefaultVertexFormat.NEW_ENTITY,
                VertexFormat.Mode.QUADS,
                256,
                false,
                true,
                RenderType.CompositeState.builder()
                        .setShaderState(RenderStateShard.RENDERTYPE_ENTITY_TRANSLUCENT_EMISSIVE_SHADER)
                        .setTextureState(new RenderStateShard.TextureStateShard(tex, false, false))
                        .setTransparencyState(additive)
                        .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                        .setCullState(RenderStateShard.NO_CULL)
                        .setDepthTestState(RenderStateShard.LEQUAL_DEPTH_TEST)
                        .setLightmapState(RenderStateShard.LIGHTMAP)
                        .setOverlayState(RenderStateShard.OVERLAY)
                        .createCompositeState(false)
        );
    }

    /** Matches every imported pack .bbmodel to its elemental grounding profile (returns null for non-pack / excluded). */
    private static Profile profileFor(String path) {
        if (path.contains("bbmodels/awakened_archer/")) {
            if (path.contains("vfx_shot_of_destruction")) {
                return new Profile(3.5F, 200, 255, 110, 115, 16, 26, 12, 68, true, 2.5F, true, true, 2.0F, 74, true, 2.4F, true);
            }
            if (path.contains("vfx_sod_rubble")) {
                return new Profile(2.2F, 165, 240, 88, 68, 16, 20, 14, 72, false, 0.0F, true, false, 0.0F, 0, true, 1.8F, true);
            }
            if (path.contains("vfx_shot_charging")) {
                return new Profile(2.5F, 210, 255, 108, 96, 14, 24, 10, 48, true, 1.3F, true, true, 1.6F, 64, false, 0.0F, true);
            }
            if (path.contains("piercing_skyfall")) {
                // Sweet-spot emerald impact pool & subtle ring: clearly grounded without stacking into a giant green blob
                return new Profile(1.85F, 182, 255, 122, 64, 12, 20, 12, 26, true, 1.4F, false, false, 0.0F, 0, false, 0.0F, true);
            }
            if (path.contains("vfx_volley_of_arrow")) {
                return new Profile(2.8F, 195, 255, 115, 88, 12, 22, 10, 46, true, 1.5F, false, false, 0.0F, 0, false, 0.0F, true);
            }
            if (path.contains("vfx_first_hit_impact")) {
                return new Profile(1.9F, 228, 255, 132, 98, 14, 24, 10, 36, true, 2.0F, false, true, 1.15F, 64, false, 0.0F, true);
            }
            if (path.contains("vfx_awakened_arrow")) {
                return new Profile(1.25F, 198, 255, 112, 64, 10, 16, 10, 0, false, 0.0F, false, true, 0.90F, 50, false, 0.0F, true);
            }
            if (path.contains("quick_dash_vfx") || path.contains("evasive_shot")) {
                return new Profile(2.0F, 170, 245, 120, 68, 12, 18, 14, 44, true, 1.6F, true, false, 0.0F, 0, false, 0.0F, false);
            }
            return new Profile(1.75F, 190, 255, 115, 68, 12, 18, 10, 34, false, 0.0F, false, false, 0.0F, 0, false, 0.0F, false);
        }
        if (path.contains("bbmodels/awakened_mage/")) {
            if (path.contains("fireball_explosion")) {
                return new Profile(4.6F, 255, 130, 38, 170, 18, 10, 6, 95, true, 5.0F, false, false, 0.0F, 0, true, 2.6F, true);
            }
            if (path.contains("fireball.bbmodel")) {
                return new Profile(2.4F, 255, 142, 36, 150, 20, 10, 6, 0, false, 0.0F, false, true, 1.7F, 92, false, 0.0F, true);
            }
            if (path.contains("big_fireball_charge")) {
                return new Profile(3.8F, 255, 150, 40, 140, 20, 10, 6, 85, true, 0.8F, true, true, 2.2F, 72, false, 0.0F, true);
            }
            if (path.contains("magic_fire_circle")) {
                return new Profile(1.9F, 255, 128, 32, 95, 18, 10, 6, 0, false, 0.0F, false, true, 1.35F, 52, false, 0.0F, true);
            }
            if (path.contains("meteor_of_doom_cross")) {
                return new Profile(8.8F, 255, 105, 24, 155, 16, 8, 5, 130, true, 2.4F, true, false, 0.0F, 0, true, 5.0F, false);
            }
            if (path.contains("meteor_of_doom.bbmodel")) {
                return new Profile(4.2F, 255, 120, 28, 145, 18, 8, 5, 65, false, 0.0F, false, true, 2.8F, 88, false, 0.0F, true);
            }
            if (path.contains("cryo_prison.bbmodel")) {
                return new Profile(6.6F, 56, 198, 255, 120, 8, 22, 42, 112, true, 0.5F, true, false, 0.0F, 0, true, 4.0F, false);
            }
            if (path.contains("cryo_prison_cage")) {
                return new Profile(1.45F, 64, 206, 255, 95, 8, 22, 40, 90, false, 0.0F, false, false, 0.0F, 0, false, 0.0F, false);
            }
            if (path.contains("glacial_spike")) {
                return new Profile(3.6F, 72, 212, 255, 105, 10, 26, 46, 75, true, 2.2F, true, false, 0.0F, 0, false, 0.0F, true);
            }
            if (path.contains("hailpiercer_inhale")) {
                return new Profile(4.2F, 88, 220, 255, 100, 8, 20, 38, 60, false, 0.0F, true, false, 0.0F, 0, false, 0.0F, false);
            }
            if (path.contains("hailpiercer.bbmodel")) {
                return new Profile(4.4F, 68, 206, 255, 115, 8, 22, 42, 95, true, 1.6F, true, false, 0.0F, 0, true, 2.8F, false);
            }
            if (path.contains("thunder_strike")) {
                return new Profile(4.6F, 185, 112, 255, 165, 14, 8, 26, 110, true, 3.8F, false, true, 2.0F, 70, true, 2.4F, false);
            }
            if (path.contains("thunder_explosion")) {
                return new Profile(5.0F, 192, 128, 255, 160, 14, 8, 24, 95, true, 4.4F, false, false, 0.0F, 0, true, 2.2F, true);
            }
            if (path.contains("thunder_teleport")) {
                return new Profile(2.9F, 182, 110, 255, 130, 12, 8, 22, 70, true, 2.6F, false, false, 0.0F, 0, false, 0.0F, false);
            }
            if (path.contains("vfx_earthquake_rupture") || path.contains("vfx_rubbles")) {
                return new Profile(3.6F, 155, 100, 235, 55, 12, 10, 16, 105, false, 0.0F, false, false, 0.0F, 0, false, 0.0F, false);
            }
            return null;
        }

        if (path.contains("bbmodels/awakened_cleric/")) {
            // Skip player back/body attachments
            if (path.contains("wings") || path.contains("shield")) return null;
            if (path.contains("divine_cathedral")) {
                return new Profile(6.4F, 255, 226, 110, 108, 36, 28, 12, 82, true, 0.4F, true, true, 2.4F, 52, true, 3.2F, false);
            }
            if (path.contains("sanctuary_beam")) {
                return new Profile(5.6F, 255, 236, 142, 125, 38, 30, 12, 75, true, 0.6F, true, false, 0.0F, 0, true, 3.0F, false);
            }
            if (path.contains("bell_of_absolution")) {
                return new Profile(3.4F, 255, 218, 92, 115, 30, 22, 10, 92, true, 1.1F, false, true, 1.8F, 64, false, 0.0F, true);
            }
            if (path.contains("cruciform_judgment")) {
                return new Profile(4.8F, 255, 224, 102, 145, 32, 24, 10, 88, true, 3.2F, false, true, 1.9F, 68, true, 2.6F, true);
            }
            if (path.contains("divine_revelation")) {
                return new Profile(3.2F, 255, 232, 130, 120, 28, 22, 10, 58, false, 0.0F, false, true, 1.5F, 52, false, 0.0F, true);
            }
            if (path.contains("orbs_of_benediction")) {
                return new Profile(1.75F, 255, 228, 120, 105, 26, 20, 10, 48, false, 0.0F, false, true, 1.05F, 72, false, 0.0F, true);
            }
            if (path.contains("sacred_combo")) {
                return new Profile(3.0F, 255, 214, 96, 100, 26, 20, 10, 62, true, 2.0F, false, false, 0.0F, 0, false, 0.0F, true);
            }
            return null;
        }

        if (path.contains("bbmodels/awakened_warrior/")) {
            if (path.contains("bloodbound_barrier")) {
                return new Profile(2.4F, 225, 48, 38, 90, 26, 8, 8, 70, true, 0.5F, false, false, 0.0F, 0, false, 0.0F, false);
            }
            if (path.contains("strike_of_fury")) {
                return new Profile(4.6F, 255, 88, 34, 135, 26, 8, 6, 105, true, 2.6F, true, false, 0.0F, 0, true, 3.2F, true);
            }
            if (path.contains("berserker_leap")) {
                return new Profile(4.8F, 255, 92, 30, 135, 24, 10, 6, 115, true, 3.2F, true, false, 0.0F, 0, true, 3.0F, true);
            }
            if (path.contains("relentless_whirlwind")) {
                return new Profile(4.2F, 255, 104, 34, 120, 26, 10, 6, 82, true, 1.4F, true, false, 0.0F, 0, false, 0.0F, false);
            }
            if (path.contains("vicious_strike_charge")) {
                return new Profile(2.6F, 245, 62, 36, 105, 24, 8, 8, 65, true, 0.8F, false, false, 0.0F, 0, false, 0.0F, true);
            }
            if (path.contains("vicious_strike")) {
                return new Profile(4.2F, 255, 76, 32, 130, 24, 8, 6, 98, true, 2.8F, false, false, 0.0F, 0, true, 2.6F, true);
            }
            if (path.contains("brutal_combo")) {
                return new Profile(3.6F, 255, 92, 36, 115, 22, 10, 8, 80, true, 2.2F, false, false, 0.0F, 0, false, 0.0F, true);
            }
            if (path.contains("vfx_earthquake_rupture") || path.contains("vfx_rubbles")) {
                return new Profile(4.2F, 255, 84, 28, 70, 18, 10, 8, 115, false, 0.0F, false, false, 0.0F, 0, false, 0.0F, false);
            }
            return null;
        }

        if (path.contains("bbmodels/bloodmoon_vampire/")) {
            if (path.contains("vfx_blood_meteor")) {
                return new Profile(6.2F, 225, 26, 48, 145, 26, 4, 8, 128, true, 2.8F, true, true, 2.6F, 82, true, 4.2F, true);
            }
            if (path.contains("vfx_blood_rupture")) {
                return new Profile(5.2F, 208, 18, 38, 125, 32, 4, 8, 125, true, 1.8F, true, false, 0.0F, 0, true, 3.8F, false);
            }
            if (path.contains("vfx_blood_spike_b")) {
                return new Profile(4.2F, 215, 20, 42, 115, 28, 4, 8, 112, true, 2.2F, true, false, 0.0F, 0, true, 3.2F, false);
            }
            if (path.contains("vfx_blood_spike_m") || path.contains("vfx_blood_spike_s")) {
                return new Profile(2.8F, 210, 22, 44, 100, 26, 4, 8, 92, true, 1.6F, false, false, 0.0F, 0, true, 2.2F, false);
            }
            if (path.contains("vfx_blood_impact")) {
                return new Profile(2.4F, 230, 28, 48, 110, 24, 4, 8, 65, true, 3.0F, false, false, 0.0F, 0, false, 0.0F, true);
            }
            if (path.contains("vfx_blood_transform")) {
                return new Profile(4.0F, 220, 20, 45, 115, 24, 4, 8, 95, true, 1.2F, true, false, 0.0F, 0, false, 0.0F, false);
            }
            if (path.contains("vfx_bloodborne_scythe") || path.contains("vfx_bloodmoon_slash")
                    || path.contains("vfx_bloodmoon_thrust") || path.contains("vfx_bloodmoon_dash")
                    || path.contains("vfx_bloodborne_dagger")) {
                return new Profile(3.2F, 215, 22, 42, 95, 22, 4, 8, 72, true, 1.8F, false, false, 0.0F, 0, false, 0.0F, true);
            }
            if (path.contains("vfx_bloodborne_grimoire")) {
                return new Profile(2.6F, 215, 24, 48, 95, 20, 4, 8, 62, false, 0.0F, false, true, 1.3F, 52, false, 0.0F, true);
            }
            if (path.contains("vfx_bloodborne_needle") || path.contains("vfx_blood_bat")) {
                return new Profile(1.6F, 215, 22, 42, 75, 20, 4, 8, 0, false, 0.0F, false, true, 0.85F, 48, false, 0.0F, true);
            }
            return null;
        }

        if (path.startsWith("ma_vfx/")) {
            if (path.contains("palm_slam")) {
                return new Profile(5.6F, 255, 138, 36, 158, 24, 10, 6, 128, true, 3.6F, true, true, 2.2F, 65, true, 3.6F, false);
            }
            if (path.contains("dive_slam")) {
                return new Profile(4.8F, 72, 174, 255, 142, 10, 20, 38, 114, true, 3.2F, true, false, 0.0F, 0, true, 3.0F, false);
            }
            if (path.contains("multi_fin")) {
                return new Profile(4.5F, 185, 112, 255, 148, 18, 10, 28, 108, true, 3.4F, true, true, 2.0F, 62, true, 3.0F, false);
            }
            if (path.contains("evasion")) {
                return new Profile(2.4F, 185, 226, 255, 92, 14, 18, 24, 52, true, 2.2F, true, false, 0.0F, 0, false, 0.0F, true);
            }
            if (path.contains("blue_") || path.contains("agile_dash")) {
                return new Profile(2.9F, 76, 174, 255, 122, 10, 18, 36, 68, true, 2.8F, false, false, 0.0F, 0, false, 0.0F, true);
            }
            // red_strike / uppercut
            return new Profile(2.9F, 255, 78, 44, 124, 26, 8, 8, 68, true, 2.8F, false, false, 0.0F, 0, false, 0.0F, true);
        }

        return null;
    }

    private static double findGroundY(Minecraft mc, double x, double y, double z, double maxDrop) {
        if (mc.level == null || mc.player == null) return Double.NaN;
        Vec3 from = new Vec3(x, y + 1.2D, z);
        Vec3 to = new Vec3(x, y - maxDrop, z);
        BlockHitResult hit = mc.level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
        return hit.getType() == HitResult.Type.BLOCK ? hit.getLocation().y : Double.NaN;
    }

    private static void maybeSpawnDecal(int instanceToken, Profile p, double wx, double gy, double wz) {
        if (!p.leaveDecal || p.decalSec <= 0.1F) return;
        if (!SPAWNED_DECAL_IDS.add(instanceToken)) return;
        synchronized (DECALS) {
            if (DECALS.size() >= MAX_DECALS) {
                DECALS.remove(0);
            }
            DECALS.add(new GroundDecal(
                    wx, gy, wz, p.radius * 0.88F,
                    p.sr, p.sg, p.sb, Math.max(40, (int) (p.shadowAlpha * 0.85F)),
                    p.r, p.g, p.b, Math.max(30, (int) (p.glowAlpha * 0.55F)),
                    p.decalSec
            ));
        }
        if (SPAWNED_DECAL_IDS.size() > 512) {
            SPAWNED_DECAL_IDS.clear();
        }
    }

    private static void maybeSpawnSparks(int instanceToken, String path, Profile p, double wx, double gy, double wz) {
        if (!SPAWNED_SPARK_IDS.add(instanceToken)) return;
        // Skip passive loops/shields/wings — burst sparks on impacts, slashes, leaps, ruptures & casts
        if (path.contains("idle") || path.contains("barrier") || path.contains("orbs_of_benediction")
                || path.contains("magic_fire_circle") || path.contains("grimoire") || path.contains("evasion_pool")) {
            return;
        }
        int baseCount = p.leaveDecal ? 14 : (p.ring ? 9 : 4);
        int count = isShaderActive() ? Math.round(baseCount * 1.6F) : baseCount;
        boolean isIce = path.contains("glacial") || path.contains("cryo") || path.contains("hailpiercer") || path.contains("diving_strike_rupture");
        boolean isHoly = path.contains("awakened_cleric");
        boolean isThunder = path.contains("thunder");
        boolean isBlood = path.contains("bloodmoon_vampire");

        int sr = p.r, sg = p.g, sb = p.b;
        float gravity = isHoly ? 4.2F : (isThunder ? 11.5F : (isIce ? 14.5F : (isBlood ? 15.0F : 12.0F)));
        float rest = isIce ? 0.54F : (isBlood ? 0.28F : (isHoly ? 0.35F : 0.48F));
        float baseSize = isThunder ? 0.085F : (isIce ? 0.095F : (isBlood ? 0.082F : 0.09F));
        float baseLife = isHoly ? 1.15F : (isThunder ? 0.55F : 0.85F);

        synchronized (SPARKS) {
            for (int i = 0; i < count; i++) {
                if (SPARKS.size() >= MAX_SPARKS) {
                    SPARKS.remove(0);
                }
                double hash = ((instanceToken * 31 + i * 17) & 0xFFFF) / 65535.0D;
                double ang = (Math.PI * 2.0D * i / count) + (hash - 0.5D) * 0.55D;
                double spd = (p.leaveDecal ? 2.4D : 1.7D) + ((i * 37) % 10) * 0.22D;
                double vy = (isHoly ? 2.4D : (isThunder ? 3.2D : 2.8D)) + ((i * 23) % 7) * 0.45D;
                double sy = gy + 0.14D + ((i * 13) % 5) * 0.08D;
                int cr = Math.min(255, sr + ((i & 1) == 0 ? 35 : 0));
                int cg = Math.min(255, sg + ((i & 1) == 0 ? 35 : 0));
                int cb = Math.min(255, sb + ((i & 1) == 0 ? 35 : 0));
                SPARKS.add(new BouncingSpark(
                        wx + Math.cos(ang) * 0.25D, sy, wz + Math.sin(ang) * 0.25D,
                        Math.cos(ang) * spd, vy, Math.sin(ang) * spd,
                        baseSize * (0.8F + (i % 3) * 0.22F),
                        cr, cg, cb, gravity, rest,
                        baseLife * (0.72F + (i % 4) * 0.16F)
                ));
            }
        }
        if (SPAWNED_SPARK_IDS.size() > 512) {
            SPAWNED_SPARK_IDS.clear();
        }
    }

    /** Renders grounded layers for one active imported-pack .bbmodel instance. */
    public static void renderForInstance(PoseStack ps, MultiBufferSource buf, Camera camera,
                                         String modelPath, int instanceToken,
                                         double wx, double wy, double wz,
                                         float elapsedSec, float brightness) {
        if (brightness <= 0.02F) return;
        Profile p = profileFor(modelPath);
        if (p == null) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        ensureResources();
        Vec3 cam = camera.getPosition();

        // 1. Subtle air-glow halo (pseudo-bloom) centered right on bright orbs / projectiles / bells
        if (p.airHalo && p.haloAlpha > 0) {
            float flicker = 0.90F + 0.10F * Mth.sin(elapsedSec * 22.0F);
            drawBillboardHalo(ps, buf, camera.rotation(),
                    wx - cam.x, wy - cam.y, wz - cam.z,
                    p.haloRadius * flicker, p.r, p.g, p.b, (int) (p.haloAlpha * brightness));
        }

        // 2. Find exact surface directly below (works both outdoors and inside caves/dungeons!)
        double gy = findGroundY(mc, wx, wy, wz, p.heightFade ? 12.0D : 6.0D);
        if (Double.isNaN(gy)) {
            if (p.heightFade) return;
            gy = wy;
        }
        double h = Math.max(0.0D, wy - gy);
        float hFade = p.heightFade ? (float) (1.0D / (1.0D + h * 0.25D)) : 1.0F;
        float fadeIn = Mth.clamp(elapsedSec / 0.14F, 0.0F, 1.0F);
        float breath = 0.91F + 0.09F * Mth.sin(elapsedSec * 5.2F);
        float alpha = brightness * hFade * fadeIn;

        maybeSpawnDecal(instanceToken, p, wx, gy, wz);
        maybeSpawnSparks(instanceToken, modelPath, p, wx, gy, wz);

        boolean shaderOn = isShaderActive();

        // 3. Dark contact shadow anchoring mass to the floor
        if (p.shadowAlpha > 0) {
            int shA = shaderOn ? Math.round(p.shadowAlpha * alpha * 0.28F) : (int) (p.shadowAlpha * alpha);
            drawGroundQuad(ps, buf, RenderType.entityTranslucent(glowTexLoc),
                    wx - cam.x, gy + 0.016D - cam.y, wz - cam.z,
                    p.radius * 0.86F, p.sr, p.sg, p.sb, shA);
        }

        if (shaderOn) {
            // Photon 2 now handles radiant rings, sparks, ribbons & dynamic lights for all 6 skill packs;
            // keep only the grounded contact shadow when Photon is active so visuals never double-stack!
            if (PhotonVfxCompat.isAvailable() && (modelPath.contains("fireball")
                    || modelPath.contains("awakened_")
                    || modelPath.contains("bloodmoon_vampire")
                    || modelPath.startsWith("ma_vfx/"))) {
                return;
            }
            // Shader-Native VFX mode: skip 2D flat disc glow/mist (which shader bloom turns into solid plates),
            // emit smaller thin shockwave rim + crisp elemental surface dust motes that shader bloom lights up naturally!
            if (p.ring) {
                float ringR = (p.radius * 0.55F + Math.min(p.radius * 0.65F, elapsedSec * p.ringExpandSpeed)) * 0.78F;
                float ringFade = p.ringExpandSpeed >= 2.0F
                        ? Mth.clamp(1.0F - elapsedSec / 0.85F, 0.0F, 1.0F)
                        : 0.78F;
                drawGroundQuad(ps, buf, shaderThinRingType,
                        wx - cam.x, gy + 0.036D - cam.y, wz - cam.z,
                        ringR, Math.min(255, p.r + 35), Math.min(255, p.g + 35), Math.min(255, p.b + 35),
                        Math.round(p.glowAlpha * 0.36F * ringFade * alpha));
            }
            if ((mc.level.getGameTime() & 1L) == 0L && mc.level.random.nextFloat() < 0.65F) {
                double ang = mc.level.random.nextDouble() * Math.PI * 2.0D;
                double dist = Math.sqrt(mc.level.random.nextDouble()) * p.radius * 0.82D;
                double sx = wx + Math.cos(ang) * dist;
                double sz = wz + Math.sin(ang) * dist;
                mc.level.addParticle(
                        new net.minecraft.core.particles.DustParticleOptions(
                                new Vector3f(p.r / 255.0F, p.g / 255.0F, p.b / 255.0F), 1.15F),
                        sx, gy + 0.10D + mc.level.random.nextDouble() * 0.18D, sz,
                        (mc.level.random.nextDouble() - 0.5D) * 0.03D,
                        0.02D + mc.level.random.nextDouble() * 0.04D,
                        (mc.level.random.nextDouble() - 0.5D) * 0.03D
                );
            }
        } else {
            // 4. Colored surface light pool
            float poolR = p.radius * (p.heightFade ? (float) (1.0D + Math.min(0.65D, h * 0.08D)) : 1.0F) * breath;
            drawGroundQuad(ps, buf, glowType(),
                    wx - cam.x, gy + 0.028D - cam.y, wz - cam.z,
                    poolR, p.r, p.g, p.b, (int) (p.glowAlpha * alpha));

            // 5. Low-altitude atmospheric ground mist (frost / heat / holy / blood haze)
            if (p.mist) {
                float mistRot = elapsedSec * 12.0F;
                drawRotatedGroundQuad(ps, buf, mistType(),
                        wx - cam.x, gy + 0.065D - cam.y, wz - cam.z,
                        p.radius * 0.96F * breath, mistRot,
                        p.r, p.g, p.b, (int) (p.glowAlpha * 0.50F * alpha));
            }

            // 6. Soft expanding shockwave / rim ring
            if (p.ring) {
                float ringR = p.radius * 0.62F + Math.min(p.radius * 0.85F, elapsedSec * p.ringExpandSpeed);
                float ringFade = p.ringExpandSpeed >= 2.0F
                        ? Mth.clamp(1.0F - elapsedSec / 0.85F, 0.0F, 1.0F)
                        : 0.78F;
                drawGroundQuad(ps, buf, ringType(),
                        wx - cam.x, gy + 0.036D - cam.y, wz - cam.z,
                        ringR, Math.min(255, p.r + 35), Math.min(255, p.g + 35), Math.min(255, p.b + 35),
                        (int) (p.glowAlpha * 0.78F * ringFade * alpha));
            }
        }
    }

    /** Renders persistent fading scorch / frost / ozone / blood / holy after-glow decals AND bouncing surface sparks. */
    public static void renderPersistentDecals(PoseStack ps, MultiBufferSource buf, Camera camera) {
        ensureResources();
        Vec3 cam = camera.getPosition();
        long now = System.currentTimeMillis();

        if (!DECALS.isEmpty()) {
            boolean shaderOn = isShaderActive();
            synchronized (DECALS) {
                Iterator<GroundDecal> it = DECALS.iterator();
                while (it.hasNext()) {
                    GroundDecal d = it.next();
                    float age = (now - d.startMs) / 1000.0F;
                    if (age >= d.durationSec) {
                        it.remove();
                        continue;
                    }
                    if (shaderOn) continue; // Skip flat 2D decals in shader mode; bouncing sparks carry the aftermath!
                    float fade = Mth.clamp(1.0F - (age / d.durationSec), 0.0F, 1.0F);
                    float ease = fade * fade;
                    // Surface scorch / frost / stain persists slightly longer than residual glow
                    drawGroundQuad(ps, buf, RenderType.entityTranslucent(glowTexLoc),
                            d.x - cam.x, d.y + 0.012D - cam.y, d.z - cam.z,
                            d.radius, d.sr, d.sg, d.sb, (int) (d.sa * fade));
                    float glowFade = Mth.clamp(1.0F - (age / (d.durationSec * 0.65F)), 0.0F, 1.0F);
                    if (glowFade > 0.02F) {
                        drawGroundQuad(ps, buf, glowType(),
                                d.x - cam.x, d.y + 0.022D - cam.y, d.z - cam.z,
                                d.radius * 0.78F, d.gr, d.gg, d.gb, (int) (d.ga * glowFade * ease));
                    }
                }
            }
        }

        // Update & draw bouncing surface sparks / embers / ice shards / blood droplets / holy motes
        float dt = lastSparkUpdateMs == 0L ? 0.016F : Mth.clamp((now - lastSparkUpdateMs) / 1000.0F, 0.001F, 0.05F);
        lastSparkUpdateMs = now;
        if (!SPARKS.isEmpty()) {
            Minecraft mc = Minecraft.getInstance();
            Quaternionf camRot = camera.rotation();
            synchronized (SPARKS) {
                Iterator<BouncingSpark> it = SPARKS.iterator();
                while (it.hasNext()) {
                    BouncingSpark s = it.next();
                    s.ageSec += dt;
                    if (s.ageSec >= s.lifeSec) {
                        it.remove();
                        continue;
                    }
                    s.vy -= s.gravity * dt;
                    s.vx *= (1.0D - 1.2D * dt);
                    s.vz *= (1.0D - 1.2D * dt);
                    s.x += s.vx * dt;
                    s.y += s.vy * dt;
                    s.z += s.vz * dt;
                    double gy = findGroundY(mc, s.x, s.y + 0.35D, s.z, 2.2D);
                    if (!Double.isNaN(gy) && s.y <= gy + 0.05D) {
                        s.y = gy + 0.05D;
                        if (s.vy < -0.25D) {
                            s.vy = -s.vy * s.restitution;
                            s.vx *= 0.74D;
                            s.vz *= 0.74D;
                        } else {
                            s.vy = 0.0D;
                            s.vx *= 0.85D;
                            s.vz *= 0.85D;
                        }
                    }
                    float lifeFade = Mth.clamp(1.0F - (s.ageSec / s.lifeSec), 0.0F, 1.0F);
                    float size = s.size * (0.55F + 0.65F * lifeFade);
                    int alpha = (int) (235.0F * lifeFade * lifeFade);
                    drawBillboardHalo(ps, buf, camRot, s.x - cam.x, s.y - cam.y, s.z - cam.z, size, s.r, s.g, s.b, alpha);
                }
            }
        }
    }

    private static void drawGroundQuad(PoseStack ps, MultiBufferSource buf, RenderType rt,
                                       double rx, double ry, double rz, float radius,
                                       int r, int g, int b, int a) {
        if (a <= 2) return;
        ps.pushPose();
        ps.translate(rx, ry, rz);
        emitGroundVerts(ps, buf.getBuffer(rt), radius, r, g, b, a);
        ps.popPose();
    }

    private static void drawRotatedGroundQuad(PoseStack ps, MultiBufferSource buf, RenderType rt,
                                              double rx, double ry, double rz, float radius, float yawDeg,
                                              int r, int g, int b, int a) {
        if (a <= 2) return;
        ps.pushPose();
        ps.translate(rx, ry, rz);
        ps.mulPose(com.mojang.math.Axis.YP.rotationDegrees(yawDeg));
        emitGroundVerts(ps, buf.getBuffer(rt), radius, r, g, b, a);
        ps.popPose();
    }

    private static void emitGroundVerts(PoseStack ps, VertexConsumer vc, float radius, int r, int g, int b, int a) {
        PoseStack.Pose pose = ps.last();
        Matrix4f mat = pose.pose();
        Vector3f n = pose.transformNormal(0.0F, 1.0F, 0.0F, new Vector3f());
        // Counter-clockwise when viewed from above (+Y) so backface-culled RenderTypes (e.g. beaconBeam) remain visible!
        vc.addVertex(mat, -radius, 0.0F, -radius).setColor(r, g, b, a).setUv(0.0F, 0.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(n.x, n.y, n.z);
        vc.addVertex(mat, -radius, 0.0F, radius).setColor(r, g, b, a).setUv(0.0F, 1.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(n.x, n.y, n.z);
        vc.addVertex(mat, radius, 0.0F, radius).setColor(r, g, b, a).setUv(1.0F, 1.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(n.x, n.y, n.z);
        vc.addVertex(mat, radius, 0.0F, -radius).setColor(r, g, b, a).setUv(1.0F, 0.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(n.x, n.y, n.z);
    }

    private static void drawBillboardHalo(PoseStack ps, MultiBufferSource buf, Quaternionf camRot,
                                          double rx, double ry, double rz, float radius,
                                          int r, int g, int b, int a) {
        int effA = isShaderActive() ? Math.round(a * 0.65F) : a;
        if (effA <= 2) return;
        ps.pushPose();
        ps.translate(rx, ry, rz);
        ps.mulPose(camRot);
        PoseStack.Pose pose = ps.last();
        Matrix4f mat = pose.pose();
        Vector3f n = pose.transformNormal(0.0F, 0.0F, 1.0F, new Vector3f());
        VertexConsumer vc = buf.getBuffer(glowType());
        vc.addVertex(mat, -radius, radius, 0.0F).setColor(r, g, b, effA).setUv(0.0F, 0.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(n.x, n.y, n.z);
        vc.addVertex(mat, -radius, -radius, 0.0F).setColor(r, g, b, effA).setUv(0.0F, 1.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(n.x, n.y, n.z);
        vc.addVertex(mat, radius, -radius, 0.0F).setColor(r, g, b, effA).setUv(1.0F, 1.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(n.x, n.y, n.z);
        vc.addVertex(mat, radius, radius, 0.0F).setColor(r, g, b, effA).setUv(1.0F, 0.0F)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(n.x, n.y, n.z);
        ps.popPose();
    }
}
