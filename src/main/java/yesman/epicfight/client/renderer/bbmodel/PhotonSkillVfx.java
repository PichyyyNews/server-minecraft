package yesman.epicfight.client.renderer.bbmodel;

import com.lowdragmc.lowdraglib2.math.GradientColor;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.fx.FXData;
import com.lowdragmc.photon.client.fx.FXRuntime;
import com.lowdragmc.photon.client.fx.IEffectExecutor;
import com.lowdragmc.photon.client.gameobject.IFXObject;
import com.lowdragmc.photon.client.gameobject.emitter.beam.BeamConfig;
import com.lowdragmc.photon.client.gameobject.emitter.beam.BeamEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.data.EmissionSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.MaterialSetting;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.BlendMode;
import com.lowdragmc.photon.client.gameobject.emitter.data.material.TextureMaterial;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.NumberFunction3;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.RandomConstant;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.color.Gradient;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.Curve;
import com.lowdragmc.photon.client.gameobject.emitter.data.number.curve.ECBCurves;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.Circle;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.Cone;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.Hemisphere;
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.Sphere;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleConfig;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleRendererSetting;
import com.lowdragmc.photon.client.gameobject.emitter.trail.TrailConfig;
import com.lowdragmc.photon.client.gameobject.emitter.trail.TrailEmitter;
import com.lowdragmc.photon.client.gameobject.light.LightConfig;
import com.lowdragmc.photon.client.gameobject.light.LightObject;
import com.mojang.blaze3d.platform.GlStateManager;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;

import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Professional AAA 3-Layer Contrast Photon 2 VFX engine for ALL 6 MMO skill packs.
 * Every single texture was visually audited (NO '+' star spikes, NO rainbow flowmaps, NO raw spritesheets):
 *  - Custom per-element silhouettes in `epicfight:textures/vfx/`:
 *      ember_tear, ice_shard, electric_bolt, holy_mote, blood_drop, wind_wisp, ground_scorch, soft_puff
 *  - Verified Photon textures:
 *      kila/trail (feathered comet ribbon), particle/kila_tail (wavy lightning ribbon/beam),
 *      kila/gradient_radial (zero-edge ground glow), particle/ring (razor-thin shockwave),
 *      kila/rune_circle (Horizontal floor sigil), kila/slash (crescent melee slash arc), kila/glow (soft orbs)
 *  - 3-Layer Contrast: Alpha-Blend grounding shadow & mist + Silky Additive floor light/ring + 24-36 element silhouettes
 *  - Entity-following magic circles, charges, and buffs (`followEntityId`)
 */
public final class PhotonSkillVfx {
    // Audited Photon textures
    private static final ResourceLocation TEX_GLOW = ResourceLocation.fromNamespaceAndPath("photon", "textures/kila/glow.png");
    private static final ResourceLocation TEX_RADIAL = ResourceLocation.fromNamespaceAndPath("photon", "textures/kila/gradient_radial.png");
    private static final ResourceLocation TEX_TRAIL = ResourceLocation.fromNamespaceAndPath("photon", "textures/kila/trail.png");
    private static final ResourceLocation TEX_WAVE_TRAIL = ResourceLocation.fromNamespaceAndPath("photon", "textures/particle/kila_tail.png");
    private static final ResourceLocation TEX_LASER = ResourceLocation.fromNamespaceAndPath("photon", "textures/particle/laser.png");
    private static final ResourceLocation TEX_THIN_RING = ResourceLocation.fromNamespaceAndPath("photon", "textures/particle/ring.png");
    private static final ResourceLocation TEX_RUNE = ResourceLocation.fromNamespaceAndPath("photon", "textures/kila/rune_circle.png");
    private static final ResourceLocation TEX_SLASH = ResourceLocation.fromNamespaceAndPath("photon", "textures/kila/slash.png");

    // Custom high-craft element textures in assets/epicfight/textures/vfx/
    private static final ResourceLocation TEX_EMBER = ResourceLocation.fromNamespaceAndPath("epicfight", "textures/vfx/ember_tear.png");
    private static final ResourceLocation TEX_ICE = ResourceLocation.fromNamespaceAndPath("epicfight", "textures/vfx/ice_shard.png");
    private static final ResourceLocation TEX_BOLT = ResourceLocation.fromNamespaceAndPath("epicfight", "textures/vfx/electric_bolt.png");
    private static final ResourceLocation TEX_HOLY = ResourceLocation.fromNamespaceAndPath("epicfight", "textures/vfx/holy_mote.png");
    private static final ResourceLocation TEX_BLOOD = ResourceLocation.fromNamespaceAndPath("epicfight", "textures/vfx/blood_drop.png");
    private static final ResourceLocation TEX_WIND = ResourceLocation.fromNamespaceAndPath("epicfight", "textures/vfx/wind_wisp.png");
    private static final ResourceLocation TEX_SCORCH = ResourceLocation.fromNamespaceAndPath("epicfight", "textures/vfx/ground_scorch.png");
    private static final ResourceLocation TEX_PUFF = ResourceLocation.fromNamespaceAndPath("epicfight", "textures/vfx/soft_puff.png");

    public enum Theme {
        FIRE(0xFFD870, 0xFF6A14, 0xBB1800, 0xFF7A20, 0x160A06, 0x281812, 1.0F, 0.90F, 0.74F, TEX_EMBER, TEX_TRAIL, TEX_TRAIL, true),
        ICE(0xE8FAFF, 0x4FD4FF, 0x1664CC, 0x62D6FF, 0x0A1828, 0x1E3648, 0.82F, 0.96F, 1.0F, TEX_ICE, TEX_TRAIL, TEX_LASER, false),
        THUNDER(0xF0D8FF, 0xA844FF, 0x4E12B8, 0xA44EFF, 0x120A24, 0x221636, 0.92F, 0.82F, 1.0F, TEX_BOLT, TEX_WAVE_TRAIL, TEX_WAVE_TRAIL, false),
        ARCANE(0xB8F0FF, 0x7A44FF, 0x321288, 0x7C66FF, 0x140A26, 0x22183A, 0.84F, 0.86F, 1.0F, TEX_HOLY, TEX_TRAIL, TEX_LASER, false),
        HOLY(0xFFF6CC, 0xFFCA48, 0xCC7E08, 0xFFD46B, 0x1C1408, 0x302614, 1.0F, 0.95F, 0.78F, TEX_HOLY, TEX_TRAIL, TEX_TRAIL, false),
        EMERALD(0xE4FFA0, 0x48CC28, 0x127814, 0x6CE044, 0x0A180E, 0x162C1A, 0.82F, 1.0F, 0.76F, TEX_WIND, TEX_TRAIL, TEX_TRAIL, false),
        BLOOD(0xFF8894, 0xCC1424, 0x5A040C, 0xD82030, 0x1E0406, 0x2A0A0E, 1.0F, 0.72F, 0.76F, TEX_BLOOD, TEX_TRAIL, TEX_TRAIL, true),
        WIND(0xE0FFFF, 0x55DDEE, 0x147898, 0x6AE8F5, 0x0A181E, 0x1A2E36, 0.84F, 0.96F, 1.0F, TEX_WIND, TEX_TRAIL, TEX_TRAIL, false),
        HEAL(0xFFF9C8, 0xAEFF42, 0x2FA818, 0xA6F85C, 0x0C1A0C, 0x1B2E1B, 0.88F, 1.0F, 0.78F, TEX_HOLY, TEX_TRAIL, TEX_TRAIL, false);

        final int coreRgb, midRgb, deepRgb, lightRgb, scorchRgb, puffRgb;
        final float tintR, tintG, tintB;
        final ResourceLocation elemTex;
        final ResourceLocation ribbonTex;
        final ResourceLocation beamTex;
        final boolean stretchElem;

        Theme(int coreRgb, int midRgb, int deepRgb, int lightRgb, int scorchRgb, int puffRgb,
              float tintR, float tintG, float tintB,
              ResourceLocation elemTex, ResourceLocation ribbonTex, ResourceLocation beamTex, boolean stretchElem) {
            this.coreRgb = coreRgb;
            this.midRgb = midRgb;
            this.deepRgb = deepRgb;
            this.lightRgb = lightRgb;
            this.scorchRgb = scorchRgb;
            this.puffRgb = puffRgb;
            this.tintR = tintR;
            this.tintG = tintG;
            this.tintB = tintB;
            this.elemTex = elemTex;
            this.ribbonTex = ribbonTex;
            this.beamTex = beamTex;
            this.stretchElem = stretchElem;
        }

        int argb(int alpha, int rgb) {
            return ((alpha & 0xFF) << 24) | (rgb & 0x00FFFFFF);
        }

        static Theme parse(String name, Theme fallback) {
            if (name == null || name.isEmpty()) return fallback;
            try {
                return Theme.valueOf(name.toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                return fallback;
            }
        }
    }

    /** Per-projectile ribbon & silhouette profile matched to each .bbmodel's exact size and color. */
    public enum TailSpec {
        GLACIAL_SPIKE(Theme.ICE, 0.24F, 12, 0.56F, 0.16F, 1.45F),
        METEOR(Theme.FIRE, 0.72F, 18, 1.80F, 0.28F, 3.0F),
        FIREBLAST_BEAM(Theme.FIRE, 0.60F, 14, 1.35F, 0.24F, 2.5F),
        HOLY_WAVE(Theme.HOLY, 0.52F, 14, 1.05F, 0.20F, 2.0F),
        CROSS_WAVE(Theme.HOLY, 0.48F, 14, 1.00F, 0.20F, 1.9F),
        ARROW_EMERALD(Theme.EMERALD, 0.10F, 10, 0.30F, 0.13F, 1.05F),
        ARROW_FIRE(Theme.FIRE, 0.15F, 12, 0.38F, 0.16F, 1.35F),
        SHOT_OF_DESTRUCTION(Theme.FIRE, 0.44F, 16, 1.15F, 0.22F, 2.2F),
        BLOOD_NEEDLE(Theme.BLOOD, 0.08F, 9, 0.24F, 0.12F, 0.95F),
        DEFAULT_ARCANE(Theme.ARCANE, 0.24F, 12, 0.56F, 0.16F, 1.35F);

        final Theme theme;
        final float headWidth;
        final int timeTicks;
        final float glowSize;
        final float elemSize;
        final float lightIntensity;

        TailSpec(Theme theme, float headWidth, int timeTicks, float glowSize, float elemSize, float lightIntensity) {
            this.theme = theme;
            this.headWidth = headWidth;
            this.timeTicks = timeTicks;
            this.glowSize = glowSize;
            this.elemSize = elemSize;
            this.lightIntensity = lightIntensity;
        }
    }

    private enum Archetype {
        BURST,
        SLASH_SPARK,
        PILLAR,
        RUNE_RING,
        CHARGE,
        BUFF_AURA,
        AURA
    }

    private static final Map<Theme, EnumMap<Archetype, FX>> CACHE = new EnumMap<>(Theme.class);
    private static final Map<TailSpec, FX> TAIL_CACHE = new EnumMap<>(TailSpec.class);
    private static final Map<String, FXRuntime> ACTIVE_FLIGHTS = new ConcurrentHashMap<>();
    private static final Map<String, Long> LAST_PLAY_MS = new ConcurrentHashMap<>();

    private PhotonSkillVfx() {}

    private static boolean allowThrottled(String bucket, long minIntervalMs) {
        long now = System.currentTimeMillis();
        Long prev = LAST_PLAY_MS.get(bucket);
        if (prev != null && now - prev < minIntervalMs) {
            return false;
        }
        LAST_PLAY_MS.put(bucket, now);
        if (LAST_PLAY_MS.size() > 256) {
            LAST_PLAY_MS.clear();
        }
        return true;
    }

    private static MaterialSetting additiveMat(ResourceLocation tex, Theme theme, float hdrIntensity) {
        TextureMaterial tm = new TextureMaterial(tex);
        tm.setHdr(new HDRColor(theme.tintR, theme.tintG, theme.tintB, 1.0F, hdrIntensity));
        MaterialSetting ms = new MaterialSetting(tm);
        ms.setBlend(new BlendMode(
                GlStateManager.SourceFactor.SRC_ALPHA,
                GlStateManager.DestFactor.ONE,
                BlendMode.BlendFuc.ADD
        ));
        ms.setDepthMask(false);
        ms.setCull(false);
        return ms;
    }

    private static MaterialSetting alphaMat(ResourceLocation tex) {
        TextureMaterial tm = new TextureMaterial(tex);
        tm.setHdr(new HDRColor(1.0F, 1.0F, 1.0F, 1.0F, 1.0F));
        MaterialSetting ms = new MaterialSetting(tm);
        ms.setBlend(new BlendMode(
                GlStateManager.SourceFactor.SRC_ALPHA,
                GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                BlendMode.BlendFuc.ADD
        ));
        ms.setDepthMask(false);
        ms.setCull(false);
        return ms;
    }

    private static void enableFloorBounce(ParticleConfig cfg, float gravity, float bounceChance, float bounceRate) {
        cfg.physics.setEnable(true);
        cfg.physics.setGravity(NumberFunction.constant(gravity));
        cfg.physics.setHasCollision(true);
        cfg.physics.collision.setBlocks(true);
        cfg.physics.setBounceChance(NumberFunction.constant(bounceChance));
        cfg.physics.setBounceRate(NumberFunction.constant(bounceRate));
        cfg.physics.setBounceSpreadRate(NumberFunction.constant(0.25F));
        cfg.physics.setCollidedFriction(NumberFunction.constant(0.35F));
    }

    private static void enableOrganicNoise(ParticleConfig cfg, float strength, float frequency) {
        cfg.noise.setEnable(true);
        cfg.noise.setStrength(new NumberFunction3(strength, strength * 0.7F, strength));
        cfg.noise.setFrequency(frequency);
        cfg.noise.setDamping(true);
    }

    private static void applyElementRenderer(ParticleConfig cfg, Theme t, float hdr) {
        if (t.stretchElem) {
            cfg.renderer.setRenderMode(ParticleRendererSetting.Mode.StretchedBillboard);
            cfg.renderer.setVelocityScale(0.38F);
            cfg.renderer.setLengthScale(1.8F);
        } else {
            cfg.setStartRotation(new NumberFunction3(NumberFunction.constant(0.0F), NumberFunction.constant(0.0F), new RandomConstant(0.0F, 360.0F)));
            cfg.rotationOverLifetime.setEnable(true);
            cfg.rotationOverLifetime.setRoll(new RandomConstant(-2.5F, 2.5F));
        }
        cfg.renderer.setMaterials(List.of(additiveMat(t.elemTex, t, hdr)));
    }

    private static Curve tailToHeadTaperCurve(float headWidth) {
        return new Curve(
                0.0F, headWidth, 0.0F, headWidth, "Trail", "Width",
                new ECBCurves(0.0F, 0.0F, 0.35F, 0.14F, 0.75F, 0.72F, 1.0F, 1.0F)
        );
    }

    private static Curve linearCurve(float minBound, float maxBound, float startVal, float endVal) {
        float lower = Math.min(startVal, endVal);
        float upper = Math.max(startVal, endVal);
        float y0 = startVal <= endVal ? 0.0F : 1.0F;
        float y1 = startVal <= endVal ? 1.0F : 0.0F;
        return new Curve(
                minBound, maxBound, lower, upper, "Lifetime", "Scale",
                new ECBCurves(0.0F, y0, 0.33F, y0 + (y1 - y0) * 0.33F, 0.66F, y0 + (y1 - y0) * 0.66F, 1.0F, y1)
        );
    }

    private static FX getOrBuildTail(TailSpec spec) {
        return TAIL_CACHE.computeIfAbsent(spec, PhotonSkillVfx::buildTailFx);
    }

    private static FX getOrBuild(Theme theme, Archetype type) {
        EnumMap<Archetype, FX> map = CACHE.computeIfAbsent(theme, k -> new EnumMap<>(Archetype.class));
        return map.computeIfAbsent(type, k -> switch (type) {
            case BURST -> buildBurstFx(theme);
            case SLASH_SPARK -> buildSlashSparkFx(theme);
            case PILLAR -> buildPillarFx(theme);
            case RUNE_RING -> buildGroundRuneFx(theme);
            case CHARGE -> buildChargeFx(theme);
            case BUFF_AURA -> buildBuffAuraFx(theme);
            case AURA -> buildAuraFx(theme);
        });
    }

    /** Silky feathered comet ribbon (kila/trail.png or wavy kila_tail.png) + zero-edge radial aura + element silhouettes. */
    private static FX buildTailFx(TailSpec spec) {
        Theme t = spec.theme;
        TrailConfig ribbonCfg = new TrailConfig();
        ribbonCfg.setLooping(true);
        ribbonCfg.setDuration(100);
        ribbonCfg.setTime(spec.timeTicks);
        ribbonCfg.setMaxLength(0.0F);
        ribbonCfg.setLengthFade(0.0F);
        ribbonCfg.setMinVertexDistance(0.04F);
        ribbonCfg.setWidthOverTrail(tailToHeadTaperCurve(spec.headWidth));
        ribbonCfg.setColorOverTrail(new Gradient(new GradientColor(
                t.argb(0x00, 0x000000),
                t.argb(0x64, t.deepRgb),
                t.argb(0xAA, t.midRgb),
                t.argb(0xD2, t.coreRgb)
        )));
        ribbonCfg.renderer.setMaterials(List.of(additiveMat(t.ribbonTex, t, 1.04F)));
        TrailEmitter ribbon = new TrailEmitter(ribbonCfg);

        ParticleConfig glowCfg = new ParticleConfig();
        glowCfg.setLooping(true);
        glowCfg.setDuration(100);
        glowCfg.setSimulationSpace(ParticleConfig.Space.World);
        glowCfg.setStartLifetime(new RandomConstant(4, 7));
        glowCfg.setStartSpeed(NumberFunction.constant(0.02F));
        glowCfg.setStartSize(new NumberFunction3(spec.glowSize, spec.glowSize, spec.glowSize));
        glowCfg.setStartColor(NumberFunction.color(t.argb(0x46, t.midRgb)));
        glowCfg.setMaxParticles(10);
        glowCfg.emission.setEnable(true);
        glowCfg.emission.setEmissionRate(NumberFunction.constant(0.55F));
        glowCfg.colorOverLifetime.setEnable(true);
        glowCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0x54, t.coreRgb),
                t.argb(0x30, t.midRgb),
                t.argb(0x00, t.deepRgb)
        )));
        glowCfg.renderer.setMaterials(List.of(additiveMat(TEX_RADIAL, t, 0.88F)));
        ParticleEmitter glow = new ParticleEmitter(glowCfg);

        ParticleConfig elemCfg = new ParticleConfig();
        elemCfg.setLooping(true);
        elemCfg.setDuration(100);
        elemCfg.setSimulationSpace(ParticleConfig.Space.World);
        elemCfg.setStartLifetime(new RandomConstant(9, 16));
        elemCfg.setStartSpeed(new RandomConstant(0.04F, 0.13F));
        float minS = spec.elemSize * 0.72F;
        float maxS = spec.elemSize * 1.28F;
        elemCfg.setStartSize(new NumberFunction3(new RandomConstant(minS, maxS), new RandomConstant(minS, maxS), NumberFunction.constant(spec.elemSize)));
        elemCfg.setStartColor(NumberFunction.color(t.argb(0xE0, t.coreRgb)));
        elemCfg.setMaxParticles(42);
        elemCfg.emission.setEnable(true);
        elemCfg.emission.setEmissionRate(NumberFunction.constant(spec == TailSpec.METEOR || spec == TailSpec.SHOT_OF_DESTRUCTION ? 2.6F : 1.5F));
        Sphere shape = new Sphere();
        shape.setRadius(Math.max(0.12F, spec.headWidth * 0.72F));
        elemCfg.shape.setEnable(true);
        elemCfg.shape.setShape(shape);
        elemCfg.colorOverLifetime.setEnable(true);
        elemCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0xEE, t.coreRgb),
                t.argb(0xB8, t.midRgb),
                t.argb(0x00, t.deepRgb)
        )));
        applyElementRenderer(elemCfg, t, 1.16F);
        enableFloorBounce(elemCfg, 0.04F, 0.7F, 0.45F);
        enableOrganicNoise(elemCfg, 0.03F, 1.8F);
        ParticleEmitter elems = new ParticleEmitter(elemCfg);

        LightObject light = new LightObject();
        light.config.setType(LightConfig.Type.Point);
        light.config.setLooping(true);
        light.config.setLifetime(100);
        light.config.setColor(NumberFunction.color(t.argb(0xFF, t.lightRgb)));
        light.config.setIntensity(NumberFunction.constant(spec.lightIntensity));
        light.config.setRange(NumberFunction.constant(Math.max(5.5F, spec.lightIntensity * 4.2F)));

        FX fx = new FX();
        fx.getFxData().objects().addAll(new FXData(List.of(ribbon, glow, elems, light)).objects());
        return fx;
    }

    /** 3-Layer AAA Grounded Explosion/Slam: Dark Scorch & Mist -> Zero-Edge Floor Glow & Thin Ring -> Custom Element Silhouettes. */
    private static FX buildBurstFx(Theme t) {
        // Layer 1a: Dark grounding shadow/scorch flat on floor (Alpha Blend — eliminates floating!)
        ParticleConfig scorchCfg = new ParticleConfig();
        scorchCfg.setLooping(false);
        scorchCfg.setDuration(38);
        scorchCfg.setSimulationSpace(ParticleConfig.Space.World);
        scorchCfg.setStartLifetime(NumberFunction.constant(32));
        scorchCfg.setStartSpeed(NumberFunction.constant(0.0F));
        scorchCfg.setStartSize(new NumberFunction3(3.4F, 3.4F, 3.4F));
        scorchCfg.setStartColor(NumberFunction.color(t.argb(0x6E, t.scorchRgb)));
        scorchCfg.setMaxParticles(2);
        scorchCfg.emission.setEnable(true);
        scorchCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst scB = new EmissionSetting.Burst();
        scB.time = 0.0F;
        scB.setCount(NumberFunction.constant(1));
        scorchCfg.emission.setBursts(List.of(scB));
        scorchCfg.colorOverLifetime.setEnable(true);
        scorchCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0x70, t.scorchRgb),
                t.argb(0x52, t.scorchRgb),
                t.argb(0x00, t.scorchRgb)
        )));
        scorchCfg.renderer.setRenderMode(ParticleRendererSetting.Mode.Horizontal);
        scorchCfg.renderer.setMaterials(List.of(alphaMat(TEX_SCORCH)));
        ParticleEmitter scorch = new ParticleEmitter(scorchCfg);

        // Layer 1b: Subtle Alpha-Blend billowing mist/smoke puffs (8 puffs — depth & contrast!)
        ParticleConfig puffCfg = new ParticleConfig();
        puffCfg.setLooping(false);
        puffCfg.setDuration(34);
        puffCfg.setSimulationSpace(ParticleConfig.Space.World);
        puffCfg.setStartLifetime(new RandomConstant(16, 28));
        puffCfg.setStartSpeed(new RandomConstant(0.14F, 0.34F));
        puffCfg.setStartSize(new NumberFunction3(new RandomConstant(0.80F, 1.40F), new RandomConstant(0.80F, 1.40F), NumberFunction.constant(1.10F)));
        puffCfg.setStartRotation(new NumberFunction3(NumberFunction.constant(0.0F), NumberFunction.constant(0.0F), new RandomConstant(0.0F, 360.0F)));
        puffCfg.setStartColor(NumberFunction.color(t.argb(0x48, t.puffRgb)));
        puffCfg.setMaxParticles(12);
        puffCfg.emission.setEnable(true);
        puffCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst pfB = new EmissionSetting.Burst();
        pfB.time = 0.0F;
        pfB.setCount(NumberFunction.constant(8));
        puffCfg.emission.setBursts(List.of(pfB));
        Hemisphere pfHemi = new Hemisphere();
        pfHemi.setRadius(0.38F);
        puffCfg.shape.setEnable(true);
        puffCfg.shape.setShape(pfHemi);
        puffCfg.sizeOverLifetime.setEnable(true);
        Curve pfGrow = linearCurve(0.0F, 2.2F, 0.85F, 1.85F);
        puffCfg.sizeOverLifetime.setSize(new NumberFunction3(pfGrow, pfGrow, pfGrow));
        puffCfg.colorOverLifetime.setEnable(true);
        puffCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0x4C, t.puffRgb),
                t.argb(0x32, t.puffRgb),
                t.argb(0x00, t.puffRgb)
        )));
        puffCfg.renderer.setMaterials(List.of(alphaMat(TEX_PUFF)));
        enableOrganicNoise(puffCfg, 0.045F, 1.4F);
        ParticleEmitter smoke = new ParticleEmitter(puffCfg);

        // Layer 2a: Zero-edge silky Horizontal floor glow (gradient_radial.png!)
        ParticleConfig floorCfg = new ParticleConfig();
        floorCfg.setLooping(false);
        floorCfg.setDuration(24);
        floorCfg.setSimulationSpace(ParticleConfig.Space.World);
        floorCfg.setStartLifetime(NumberFunction.constant(18));
        floorCfg.setStartSpeed(NumberFunction.constant(0.0F));
        floorCfg.setStartSize(new NumberFunction3(3.5F, 3.5F, 3.5F));
        floorCfg.setStartColor(NumberFunction.color(t.argb(0x74, t.midRgb)));
        floorCfg.setMaxParticles(2);
        floorCfg.emission.setEnable(true);
        floorCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst fgB = new EmissionSetting.Burst();
        fgB.time = 0.0F;
        fgB.setCount(NumberFunction.constant(1));
        floorCfg.emission.setBursts(List.of(fgB));
        floorCfg.sizeOverLifetime.setEnable(true);
        Curve fgExp = linearCurve(0.0F, 2.0F, 0.75F, 1.65F);
        floorCfg.sizeOverLifetime.setSize(new NumberFunction3(fgExp, fgExp, fgExp));
        floorCfg.colorOverLifetime.setEnable(true);
        floorCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0x7A, t.coreRgb),
                t.argb(0x46, t.midRgb),
                t.argb(0x00, t.deepRgb)
        )));
        floorCfg.renderer.setRenderMode(ParticleRendererSetting.Mode.Horizontal);
        floorCfg.renderer.setMaterials(List.of(additiveMat(TEX_RADIAL, t, 0.78F)));
        ParticleEmitter floorGlow = new ParticleEmitter(floorCfg);

        // Layer 2b: Razor-thin Horizontal shockwave ring (particle/ring.png — sleek, never clunky!)
        ParticleConfig ringCfg = new ParticleConfig();
        ringCfg.setLooping(false);
        ringCfg.setDuration(18);
        ringCfg.setSimulationSpace(ParticleConfig.Space.World);
        ringCfg.setStartLifetime(NumberFunction.constant(12));
        ringCfg.setStartSpeed(NumberFunction.constant(0.0F));
        ringCfg.setStartSize(new NumberFunction3(1.0F, 1.0F, 1.0F));
        ringCfg.setStartColor(NumberFunction.color(t.argb(0xB4, t.coreRgb)));
        ringCfg.setMaxParticles(2);
        ringCfg.emission.setEnable(true);
        ringCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst rb = new EmissionSetting.Burst();
        rb.time = 0.0F;
        rb.setCount(NumberFunction.constant(1));
        ringCfg.emission.setBursts(List.of(rb));
        ringCfg.sizeOverLifetime.setEnable(true);
        Curve rExp = linearCurve(0.0F, 6.0F, 0.75F, 5.4F);
        ringCfg.sizeOverLifetime.setSize(new NumberFunction3(rExp, rExp, rExp));
        ringCfg.colorOverLifetime.setEnable(true);
        ringCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0xB8, t.coreRgb),
                t.argb(0x56, t.midRgb),
                t.argb(0x00, 0x000000)
        )));
        ringCfg.renderer.setRenderMode(ParticleRendererSetting.Mode.Horizontal);
        ringCfg.renderer.setMaterials(List.of(additiveMat(TEX_THIN_RING, t, 0.92F)));
        ParticleEmitter groundShockwave = new ParticleEmitter(ringCfg);

        // Layer 2c: Controlled soft core pop (glow.png, 1 particle, zero white-out)
        ParticleConfig flashCfg = new ParticleConfig();
        flashCfg.setLooping(false);
        flashCfg.setDuration(14);
        flashCfg.setSimulationSpace(ParticleConfig.Space.World);
        flashCfg.setStartLifetime(NumberFunction.constant(8));
        flashCfg.setStartSpeed(NumberFunction.constant(0.0F));
        flashCfg.setStartSize(new NumberFunction3(1.45F, 1.45F, 1.45F));
        flashCfg.setStartColor(NumberFunction.color(t.argb(0x80, t.coreRgb)));
        flashCfg.setMaxParticles(2);
        flashCfg.emission.setEnable(true);
        flashCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst fb = new EmissionSetting.Burst();
        fb.time = 0.0F;
        fb.setCount(NumberFunction.constant(1));
        flashCfg.emission.setBursts(List.of(fb));
        flashCfg.sizeOverLifetime.setEnable(true);
        Curve fExp = linearCurve(0.0F, 3.0F, 0.65F, 2.5F);
        flashCfg.sizeOverLifetime.setSize(new NumberFunction3(fExp, fExp, fExp));
        flashCfg.colorOverLifetime.setEnable(true);
        flashCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0x82, t.coreRgb),
                t.argb(0x4C, t.midRgb),
                t.argb(0x00, t.deepRgb)
        )));
        flashCfg.renderer.setMaterials(List.of(additiveMat(TEX_GLOW, t, 0.74F)));
        ParticleEmitter flash = new ParticleEmitter(flashCfg);

        // Layer 3a: 10 soft billowing orbs
        ParticleConfig orbCfg = new ParticleConfig();
        orbCfg.setLooping(false);
        orbCfg.setDuration(26);
        orbCfg.setSimulationSpace(ParticleConfig.Space.World);
        orbCfg.setStartLifetime(new RandomConstant(11, 20));
        orbCfg.setStartSpeed(new RandomConstant(0.22F, 0.64F));
        orbCfg.setStartSize(new NumberFunction3(new RandomConstant(0.36F, 0.70F), new RandomConstant(0.36F, 0.70F), NumberFunction.constant(0.52F)));
        orbCfg.setStartColor(NumberFunction.color(t.argb(0x62, t.midRgb)));
        orbCfg.setMaxParticles(16);
        orbCfg.emission.setEnable(true);
        orbCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst ob = new EmissionSetting.Burst();
        ob.time = 0.0F;
        ob.setCount(NumberFunction.constant(10));
        orbCfg.emission.setBursts(List.of(ob));
        Hemisphere orbHemi = new Hemisphere();
        orbHemi.setRadius(0.26F);
        orbCfg.shape.setEnable(true);
        orbCfg.shape.setShape(orbHemi);
        orbCfg.sizeOverLifetime.setEnable(true);
        Curve oShrink = linearCurve(0.0F, 1.3F, 1.15F, 0.15F);
        orbCfg.sizeOverLifetime.setSize(new NumberFunction3(oShrink, oShrink, oShrink));
        orbCfg.colorOverLifetime.setEnable(true);
        orbCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0x66, t.coreRgb),
                t.argb(0x3C, t.midRgb),
                t.argb(0x00, t.deepRgb)
        )));
        orbCfg.renderer.setMaterials(List.of(additiveMat(TEX_GLOW, t, 0.66F)));
        ParticleEmitter orbs = new ParticleEmitter(orbCfg);

        // Layer 3b: 32 custom element silhouettes (embers / ice shards / lightning bolts / blood drops / wind wisps / holy motes)
        ParticleConfig elemCfg = new ParticleConfig();
        elemCfg.setLooping(false);
        elemCfg.setDuration(40);
        elemCfg.setSimulationSpace(ParticleConfig.Space.World);
        elemCfg.setStartLifetime(new RandomConstant(16, 32));
        elemCfg.setStartSpeed(new RandomConstant(0.38F, 0.98F));
        elemCfg.setStartSize(new NumberFunction3(new RandomConstant(0.16F, 0.32F), new RandomConstant(0.16F, 0.32F), NumberFunction.constant(0.24F)));
        elemCfg.setStartColor(NumberFunction.color(t.argb(0xF0, t.coreRgb)));
        elemCfg.setMaxParticles(48);
        elemCfg.emission.setEnable(true);
        elemCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst eb = new EmissionSetting.Burst();
        eb.time = 0.0F;
        eb.setCount(NumberFunction.constant(32));
        elemCfg.emission.setBursts(List.of(eb));
        Hemisphere elemHemi = new Hemisphere();
        elemHemi.setRadius(0.28F);
        elemCfg.shape.setEnable(true);
        elemCfg.shape.setShape(elemHemi);
        elemCfg.colorOverLifetime.setEnable(true);
        elemCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0xF6, t.coreRgb),
                t.argb(0xC2, t.midRgb),
                t.argb(0x00, t.deepRgb)
        )));
        applyElementRenderer(elemCfg, t, 1.12F);
        enableFloorBounce(elemCfg, t == Theme.HOLY || t == Theme.HEAL ? 0.03F : 0.08F, 0.82F, 0.50F);
        ParticleEmitter elems = new ParticleEmitter(elemCfg);

        LightObject light = new LightObject();
        light.config.setType(LightConfig.Type.Point);
        light.config.setLooping(false);
        light.config.setLifetime(20);
        light.config.setColor(NumberFunction.color(t.argb(0xFF, t.lightRgb)));
        light.config.setIntensity(NumberFunction.constant(2.35F));
        light.config.setRange(NumberFunction.constant(14.0F));

        FX fx = new FX();
        fx.getFxData().objects().addAll(new FXData(List.of(scorch, smoke, floorGlow, groundShockwave, flash, orbs, elems, light)).objects());
        return fx;
    }

    /** Crisp melee/impact finisher: Crescent `kila/slash.png` flash + subtle smoke puff + 26 bouncing custom element silhouettes! */
    private static FX buildSlashSparkFx(Theme t) {
        // 1. Crisp Crescent Slash Arc (kila/slash.png) rotating fast for authentic RPG hit feel!
        ParticleConfig slashCfg = new ParticleConfig();
        slashCfg.setLooping(false);
        slashCfg.setDuration(12);
        slashCfg.setSimulationSpace(ParticleConfig.Space.World);
        slashCfg.setStartLifetime(NumberFunction.constant(7));
        slashCfg.setStartSpeed(NumberFunction.constant(0.0F));
        slashCfg.setStartSize(new NumberFunction3(1.55F, 1.55F, 1.55F));
        slashCfg.setStartRotation(new NumberFunction3(NumberFunction.constant(0.0F), NumberFunction.constant(0.0F), new RandomConstant(0.0F, 360.0F)));
        slashCfg.setStartColor(NumberFunction.color(t.argb(0xB8, t.coreRgb)));
        slashCfg.setMaxParticles(2);
        slashCfg.emission.setEnable(true);
        slashCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst sb1 = new EmissionSetting.Burst();
        sb1.time = 0.0F;
        sb1.setCount(NumberFunction.constant(1));
        slashCfg.emission.setBursts(List.of(sb1));
        slashCfg.rotationOverLifetime.setEnable(true);
        slashCfg.rotationOverLifetime.setRoll(NumberFunction.constant(6.0F));
        slashCfg.sizeOverLifetime.setEnable(true);
        Curve slExp = linearCurve(0.0F, 2.0F, 0.75F, 1.45F);
        slashCfg.sizeOverLifetime.setSize(new NumberFunction3(slExp, slExp, slExp));
        slashCfg.colorOverLifetime.setEnable(true);
        slashCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0xC0, t.coreRgb),
                t.argb(0x70, t.midRgb),
                t.argb(0x00, t.deepRgb)
        )));
        slashCfg.renderer.setMaterials(List.of(additiveMat(TEX_SLASH, t, 0.92F)));
        ParticleEmitter slashArc = new ParticleEmitter(slashCfg);

        // 2. Subtle Alpha-Blend impact dust/mist puffs (5 puffs)
        ParticleConfig puffCfg = new ParticleConfig();
        puffCfg.setLooping(false);
        puffCfg.setDuration(20);
        puffCfg.setSimulationSpace(ParticleConfig.Space.World);
        puffCfg.setStartLifetime(new RandomConstant(10, 18));
        puffCfg.setStartSpeed(new RandomConstant(0.08F, 0.22F));
        puffCfg.setStartSize(new NumberFunction3(new RandomConstant(0.55F, 0.95F), new RandomConstant(0.55F, 0.95F), NumberFunction.constant(0.75F)));
        puffCfg.setStartRotation(new NumberFunction3(NumberFunction.constant(0.0F), NumberFunction.constant(0.0F), new RandomConstant(0.0F, 360.0F)));
        puffCfg.setStartColor(NumberFunction.color(t.argb(0x3C, t.puffRgb)));
        puffCfg.setMaxParticles(8);
        puffCfg.emission.setEnable(true);
        puffCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst pfB = new EmissionSetting.Burst();
        pfB.time = 0.0F;
        pfB.setCount(NumberFunction.constant(5));
        puffCfg.emission.setBursts(List.of(pfB));
        Sphere ps = new Sphere();
        ps.setRadius(0.26F);
        puffCfg.shape.setEnable(true);
        puffCfg.shape.setShape(ps);
        puffCfg.colorOverLifetime.setEnable(true);
        puffCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0x40, t.puffRgb),
                t.argb(0x22, t.puffRgb),
                t.argb(0x00, t.puffRgb)
        )));
        puffCfg.renderer.setMaterials(List.of(alphaMat(TEX_PUFF)));
        ParticleEmitter puffs = new ParticleEmitter(puffCfg);

        // 3. 24 Bouncing Custom Element Silhouettes (varied sizes, crisp RPG scatter!)
        ParticleConfig elemCfg = new ParticleConfig();
        elemCfg.setLooping(false);
        elemCfg.setDuration(28);
        elemCfg.setSimulationSpace(ParticleConfig.Space.World);
        elemCfg.setStartLifetime(new RandomConstant(12, 24));
        elemCfg.setStartSpeed(new RandomConstant(0.30F, 0.80F));
        elemCfg.setStartSize(new NumberFunction3(new RandomConstant(0.14F, 0.28F), new RandomConstant(0.14F, 0.28F), NumberFunction.constant(0.21F)));
        elemCfg.setStartColor(NumberFunction.color(t.argb(0xEA, t.coreRgb)));
        elemCfg.setMaxParticles(36);
        elemCfg.emission.setEnable(true);
        elemCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst eb = new EmissionSetting.Burst();
        eb.time = 0.0F;
        eb.setCount(NumberFunction.constant(24));
        elemCfg.emission.setBursts(List.of(eb));
        Hemisphere hemi = new Hemisphere();
        hemi.setRadius(0.24F);
        elemCfg.shape.setEnable(true);
        elemCfg.shape.setShape(hemi);
        elemCfg.colorOverLifetime.setEnable(true);
        elemCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0xF2, t.coreRgb),
                t.argb(0xBC, t.midRgb),
                t.argb(0x00, t.deepRgb)
        )));
        applyElementRenderer(elemCfg, t, 1.12F);
        enableFloorBounce(elemCfg, 0.07F, 0.80F, 0.48F);
        ParticleEmitter elems = new ParticleEmitter(elemCfg);

        LightObject light = new LightObject();
        light.config.setType(LightConfig.Type.Point);
        light.config.setLooping(false);
        light.config.setLifetime(10);
        light.config.setColor(NumberFunction.color(t.argb(0xFF, t.lightRgb)));
        light.config.setIntensity(NumberFunction.constant(1.55F));
        light.config.setRange(NumberFunction.constant(8.5F));

        FX fx = new FX();
        fx.getFxData().objects().addAll(new FXData(List.of(slashArc, puffs, elems, light)).objects());
        return fx;
    }

    /** Vertical Sky Pillar: Dark Ground Shadow + Silky Floor Glow + Spinning Horizontal Rune + Theme-Matched 3D Beam + Rising Element Silhouettes. */
    private static FX buildPillarFx(Theme t) {
        ParticleConfig scorchCfg = new ParticleConfig();
        scorchCfg.setLooping(false);
        scorchCfg.setDuration(36);
        scorchCfg.setSimulationSpace(ParticleConfig.Space.World);
        scorchCfg.setStartLifetime(NumberFunction.constant(30));
        scorchCfg.setStartSpeed(NumberFunction.constant(0.0F));
        scorchCfg.setStartSize(new NumberFunction3(3.6F, 3.6F, 3.6F));
        scorchCfg.setStartColor(NumberFunction.color(t.argb(0x5E, t.scorchRgb)));
        scorchCfg.setMaxParticles(2);
        scorchCfg.emission.setEnable(true);
        scorchCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst scB = new EmissionSetting.Burst();
        scB.time = 0.0F;
        scB.setCount(NumberFunction.constant(1));
        scorchCfg.emission.setBursts(List.of(scB));
        scorchCfg.colorOverLifetime.setEnable(true);
        scorchCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0x60, t.scorchRgb),
                t.argb(0x42, t.scorchRgb),
                t.argb(0x00, t.scorchRgb)
        )));
        scorchCfg.renderer.setRenderMode(ParticleRendererSetting.Mode.Horizontal);
        scorchCfg.renderer.setMaterials(List.of(alphaMat(TEX_SCORCH)));
        ParticleEmitter scorch = new ParticleEmitter(scorchCfg);

        ParticleConfig floorCfg = new ParticleConfig();
        floorCfg.setLooping(false);
        floorCfg.setDuration(30);
        floorCfg.setSimulationSpace(ParticleConfig.Space.World);
        floorCfg.setStartLifetime(NumberFunction.constant(24));
        floorCfg.setStartSpeed(NumberFunction.constant(0.0F));
        floorCfg.setStartSize(new NumberFunction3(3.8F, 3.8F, 3.8F));
        floorCfg.setStartColor(NumberFunction.color(t.argb(0x70, t.midRgb)));
        floorCfg.setMaxParticles(2);
        floorCfg.emission.setEnable(true);
        floorCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst fgB = new EmissionSetting.Burst();
        fgB.time = 0.0F;
        fgB.setCount(NumberFunction.constant(1));
        floorCfg.emission.setBursts(List.of(fgB));
        floorCfg.colorOverLifetime.setEnable(true);
        floorCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0x7A, t.coreRgb),
                t.argb(0x44, t.midRgb),
                t.argb(0x00, t.deepRgb)
        )));
        floorCfg.renderer.setRenderMode(ParticleRendererSetting.Mode.Horizontal);
        floorCfg.renderer.setMaterials(List.of(additiveMat(TEX_RADIAL, t, 0.78F)));
        ParticleEmitter floorGlow = new ParticleEmitter(floorCfg);

        BeamConfig beamCfg = new BeamConfig();
        beamCfg.setLooping(false);
        beamCfg.setDuration(15);
        beamCfg.getEnd().set(0.0F, 14.0F, 0.0F);
        beamCfg.setWidth(linearCurve(0.0F, 1.15F, 1.05F, 0.06F));
        beamCfg.setColor(new Gradient(new GradientColor(
                t.argb(0xD4, t.coreRgb),
                t.argb(0x80, t.midRgb),
                t.argb(0x00, t.deepRgb)
        )));
        beamCfg.renderer.setMaterials(List.of(additiveMat(t.beamTex, t, 1.02F)));
        BeamEmitter beam = new BeamEmitter(beamCfg);

        ParticleConfig runeCfg = new ParticleConfig();
        runeCfg.setLooping(false);
        runeCfg.setDuration(32);
        runeCfg.setSimulationSpace(ParticleConfig.Space.World);
        runeCfg.setStartLifetime(NumberFunction.constant(28));
        runeCfg.setStartSpeed(NumberFunction.constant(0.0F));
        runeCfg.setStartSize(new NumberFunction3(3.4F, 3.4F, 3.4F));
        runeCfg.setStartColor(NumberFunction.color(t.argb(0x9C, t.coreRgb)));
        runeCfg.setMaxParticles(2);
        runeCfg.emission.setEnable(true);
        runeCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst rb = new EmissionSetting.Burst();
        rb.time = 0.0F;
        rb.setCount(NumberFunction.constant(1));
        runeCfg.emission.setBursts(List.of(rb));
        runeCfg.rotationOverLifetime.setEnable(true);
        runeCfg.rotationOverLifetime.setRoll(NumberFunction.constant(1.1F));
        runeCfg.colorOverLifetime.setEnable(true);
        runeCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0xAC, t.coreRgb),
                t.argb(0x70, t.midRgb),
                t.argb(0x00, t.deepRgb)
        )));
        runeCfg.renderer.setRenderMode(ParticleRendererSetting.Mode.Horizontal);
        runeCfg.renderer.setMaterials(List.of(additiveMat(TEX_RUNE, t, 0.88F)));
        ParticleEmitter rune = new ParticleEmitter(runeCfg);

        ParticleConfig riseCfg = new ParticleConfig();
        riseCfg.setLooping(false);
        riseCfg.setDuration(34);
        riseCfg.setSimulationSpace(ParticleConfig.Space.World);
        riseCfg.setStartLifetime(new RandomConstant(16, 28));
        riseCfg.setStartSpeed(new RandomConstant(0.20F, 0.52F));
        riseCfg.setStartSize(new NumberFunction3(new RandomConstant(0.16F, 0.30F), new RandomConstant(0.16F, 0.30F), NumberFunction.constant(0.22F)));
        riseCfg.setStartColor(NumberFunction.color(t.argb(0xDC, t.coreRgb)));
        riseCfg.setMaxParticles(40);
        riseCfg.emission.setEnable(true);
        riseCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst riseB = new EmissionSetting.Burst();
        riseB.time = 0.0F;
        riseB.setCount(NumberFunction.constant(28));
        riseCfg.emission.setBursts(List.of(riseB));
        Cone cone = new Cone();
        cone.setRadius(1.0F);
        cone.setAngle(20.0F);
        riseCfg.shape.setEnable(true);
        riseCfg.shape.setShape(cone);
        riseCfg.shape.setRotation(new NumberFunction3(NumberFunction.constant(-90.0F), NumberFunction.constant(0.0F), NumberFunction.constant(0.0F)));
        riseCfg.colorOverLifetime.setEnable(true);
        riseCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0xE8, t.coreRgb),
                t.argb(0x90, t.midRgb),
                t.argb(0x00, t.deepRgb)
        )));
        applyElementRenderer(riseCfg, t, 1.08F);
        enableOrganicNoise(riseCfg, 0.045F, 2.0F);
        ParticleEmitter rising = new ParticleEmitter(riseCfg);

        LightObject light = new LightObject();
        light.config.setType(LightConfig.Type.Point);
        light.config.setLooping(false);
        light.config.setLifetime(24);
        light.config.setColor(NumberFunction.color(t.argb(0xFF, t.lightRgb)));
        light.config.setIntensity(NumberFunction.constant(2.4F));
        light.config.setRange(NumberFunction.constant(13.5F));

        FX fx = new FX();
        fx.getFxData().objects().addAll(new FXData(List.of(scorch, floorGlow, beam, rune, rising, light)).objects());
        return fx;
    }

    /** Grounded spinning Horizontal rune circle (`rune_circle.png`) + silky radial glow + gentle rim element motes (follows player!). */
    private static FX buildGroundRuneFx(Theme t) {
        ParticleConfig floorCfg = new ParticleConfig();
        floorCfg.setLooping(false);
        floorCfg.setDuration(28);
        floorCfg.setSimulationSpace(ParticleConfig.Space.World);
        floorCfg.setStartLifetime(NumberFunction.constant(22));
        floorCfg.setStartSpeed(NumberFunction.constant(0.0F));
        floorCfg.setStartSize(new NumberFunction3(2.8F, 2.8F, 2.8F));
        floorCfg.setStartColor(NumberFunction.color(t.argb(0x52, t.midRgb)));
        floorCfg.setMaxParticles(2);
        floorCfg.emission.setEnable(true);
        floorCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst fgB = new EmissionSetting.Burst();
        fgB.time = 0.0F;
        fgB.setCount(NumberFunction.constant(1));
        floorCfg.emission.setBursts(List.of(fgB));
        floorCfg.colorOverLifetime.setEnable(true);
        floorCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0x5A, t.coreRgb),
                t.argb(0x32, t.midRgb),
                t.argb(0x00, t.deepRgb)
        )));
        floorCfg.renderer.setRenderMode(ParticleRendererSetting.Mode.Horizontal);
        floorCfg.renderer.setMaterials(List.of(additiveMat(TEX_RADIAL, t, 0.72F)));
        ParticleEmitter floorGlow = new ParticleEmitter(floorCfg);

        ParticleConfig runeCfg = new ParticleConfig();
        runeCfg.setLooping(false);
        runeCfg.setDuration(28);
        runeCfg.setSimulationSpace(ParticleConfig.Space.World);
        runeCfg.setStartLifetime(NumberFunction.constant(24));
        runeCfg.setStartSpeed(NumberFunction.constant(0.0F));
        runeCfg.setStartSize(new NumberFunction3(2.9F, 2.9F, 2.9F));
        runeCfg.setStartColor(NumberFunction.color(t.argb(0x8C, t.coreRgb)));
        runeCfg.setMaxParticles(2);
        runeCfg.emission.setEnable(true);
        runeCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst rb = new EmissionSetting.Burst();
        rb.time = 0.0F;
        rb.setCount(NumberFunction.constant(1));
        runeCfg.emission.setBursts(List.of(rb));
        runeCfg.rotationOverLifetime.setEnable(true);
        runeCfg.rotationOverLifetime.setRoll(NumberFunction.constant(1.0F));
        runeCfg.colorOverLifetime.setEnable(true);
        runeCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0x94, t.coreRgb),
                t.argb(0x5E, t.midRgb),
                t.argb(0x00, t.deepRgb)
        )));
        runeCfg.renderer.setRenderMode(ParticleRendererSetting.Mode.Horizontal);
        runeCfg.renderer.setMaterials(List.of(additiveMat(TEX_RUNE, t, 0.80F)));
        ParticleEmitter rune = new ParticleEmitter(runeCfg);

        ParticleConfig rimCfg = new ParticleConfig();
        rimCfg.setLooping(false);
        rimCfg.setDuration(26);
        rimCfg.setSimulationSpace(ParticleConfig.Space.World);
        rimCfg.setStartLifetime(new RandomConstant(12, 22));
        rimCfg.setStartSpeed(new RandomConstant(0.04F, 0.12F));
        rimCfg.setStartSize(new NumberFunction3(new RandomConstant(0.13F, 0.24F), new RandomConstant(0.13F, 0.24F), NumberFunction.constant(0.18F)));
        rimCfg.setGravityModifier(NumberFunction.constant(-0.08F));
        rimCfg.setStartColor(NumberFunction.color(t.argb(0xC0, t.coreRgb)));
        rimCfg.setMaxParticles(24);
        rimCfg.emission.setEnable(true);
        rimCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst mb = new EmissionSetting.Burst();
        mb.time = 0.0F;
        mb.setCount(NumberFunction.constant(16));
        rimCfg.emission.setBursts(List.of(mb));
        Circle circle = new Circle();
        circle.setRadius(1.25F);
        circle.setRadiusThickness(0.18F);
        rimCfg.shape.setEnable(true);
        rimCfg.shape.setShape(circle);
        rimCfg.colorOverLifetime.setEnable(true);
        rimCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0xCE, t.coreRgb),
                t.argb(0x6E, t.midRgb),
                t.argb(0x00, t.deepRgb)
        )));
        applyElementRenderer(rimCfg, t, 0.94F);
        enableOrganicNoise(rimCfg, 0.035F, 1.6F);
        ParticleEmitter rimMotes = new ParticleEmitter(rimCfg);

        LightObject light = new LightObject();
        light.config.setType(LightConfig.Type.Point);
        light.config.setLooping(false);
        light.config.setLifetime(20);
        light.config.setColor(NumberFunction.color(t.argb(0xFF, t.lightRgb)));
        light.config.setIntensity(NumberFunction.constant(1.45F));
        light.config.setRange(NumberFunction.constant(8.5F));

        FX fx = new FX();
        fx.getFxData().objects().addAll(new FXData(List.of(floorGlow, rune, rimMotes, light)).objects());
        return fx;
    }

    /** Clean inward-converging energy charge (NO rainbow flowmap! Uses razor-thin imploding ring + gathering element silhouettes). */
    private static FX buildChargeFx(Theme t) {
        ParticleConfig implCfg = new ParticleConfig();
        implCfg.setLooping(false);
        implCfg.setDuration(20);
        implCfg.setSimulationSpace(ParticleConfig.Space.World);
        implCfg.setStartLifetime(NumberFunction.constant(14));
        implCfg.setStartSpeed(NumberFunction.constant(0.0F));
        implCfg.setStartSize(new NumberFunction3(2.2F, 2.2F, 2.2F));
        implCfg.setStartColor(NumberFunction.color(t.argb(0x82, t.coreRgb)));
        implCfg.setMaxParticles(2);
        implCfg.emission.setEnable(true);
        implCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst cb = new EmissionSetting.Burst();
        cb.time = 0.0F;
        cb.setCount(NumberFunction.constant(1));
        implCfg.emission.setBursts(List.of(cb));
        implCfg.sizeOverLifetime.setEnable(true);
        Curve shrink = linearCurve(0.0F, 2.2F, 1.55F, 0.25F);
        implCfg.sizeOverLifetime.setSize(new NumberFunction3(shrink, shrink, shrink));
        implCfg.colorOverLifetime.setEnable(true);
        implCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0x28, t.deepRgb),
                t.argb(0x7A, t.midRgb),
                t.argb(0xA4, t.coreRgb)
        )));
        implCfg.renderer.setRenderMode(ParticleRendererSetting.Mode.Horizontal);
        implCfg.renderer.setMaterials(List.of(additiveMat(TEX_THIN_RING, t, 0.88F)));
        ParticleEmitter implosion = new ParticleEmitter(implCfg);

        ParticleConfig pullCfg = new ParticleConfig();
        pullCfg.setLooping(false);
        pullCfg.setDuration(22);
        pullCfg.setSimulationSpace(ParticleConfig.Space.World);
        pullCfg.setStartLifetime(new RandomConstant(10, 16));
        pullCfg.setStartSpeed(new RandomConstant(-0.32F, -0.16F));
        pullCfg.setStartSize(new NumberFunction3(new RandomConstant(0.14F, 0.26F), new RandomConstant(0.14F, 0.26F), NumberFunction.constant(0.20F)));
        pullCfg.setStartColor(NumberFunction.color(t.argb(0xDC, t.coreRgb)));
        pullCfg.setMaxParticles(30);
        pullCfg.emission.setEnable(true);
        pullCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst ob = new EmissionSetting.Burst();
        ob.time = 0.0F;
        ob.setCount(NumberFunction.constant(22));
        pullCfg.emission.setBursts(List.of(ob));
        Sphere shape = new Sphere();
        shape.setRadius(1.70F);
        pullCfg.shape.setEnable(true);
        pullCfg.shape.setShape(shape);
        pullCfg.colorOverLifetime.setEnable(true);
        pullCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0x38, t.deepRgb),
                t.argb(0xC2, t.midRgb),
                t.argb(0xEE, t.coreRgb)
        )));
        applyElementRenderer(pullCfg, t, 1.02F);
        ParticleEmitter gather = new ParticleEmitter(pullCfg);

        LightObject light = new LightObject();
        light.config.setType(LightConfig.Type.Point);
        light.config.setLooping(false);
        light.config.setLifetime(18);
        light.config.setColor(NumberFunction.color(t.argb(0xFF, t.lightRgb)));
        light.config.setIntensity(NumberFunction.constant(1.65F));
        light.config.setRange(NumberFunction.constant(9.0F));

        FX fx = new FX();
        fx.getFxData().objects().addAll(new FXData(List.of(implosion, gather, light)).objects());
        return fx;
    }

    /** Subtle on-activation buff aura: silky floor glow at feet + 16 gentle drifting element silhouettes (follows player!). */
    private static FX buildBuffAuraFx(Theme t) {
        ParticleConfig floorCfg = new ParticleConfig();
        floorCfg.setLooping(false);
        floorCfg.setDuration(24);
        floorCfg.setSimulationSpace(ParticleConfig.Space.World);
        floorCfg.setStartLifetime(NumberFunction.constant(18));
        floorCfg.setStartSpeed(NumberFunction.constant(0.0F));
        floorCfg.setStartSize(new NumberFunction3(2.2F, 2.2F, 2.2F));
        floorCfg.setStartColor(NumberFunction.color(t.argb(0x4E, t.midRgb)));
        floorCfg.setMaxParticles(2);
        floorCfg.emission.setEnable(true);
        floorCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst fgB = new EmissionSetting.Burst();
        fgB.time = 0.0F;
        fgB.setCount(NumberFunction.constant(1));
        floorCfg.emission.setBursts(List.of(fgB));
        floorCfg.colorOverLifetime.setEnable(true);
        floorCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0x56, t.coreRgb),
                t.argb(0x30, t.midRgb),
                t.argb(0x00, t.deepRgb)
        )));
        floorCfg.renderer.setRenderMode(ParticleRendererSetting.Mode.Horizontal);
        floorCfg.renderer.setMaterials(List.of(additiveMat(TEX_RADIAL, t, 0.72F)));
        ParticleEmitter floorGlow = new ParticleEmitter(floorCfg);

        ParticleConfig moteCfg = new ParticleConfig();
        moteCfg.setLooping(false);
        moteCfg.setDuration(24);
        moteCfg.setSimulationSpace(ParticleConfig.Space.World);
        moteCfg.setStartLifetime(new RandomConstant(14, 24));
        moteCfg.setStartSpeed(new RandomConstant(0.03F, 0.09F));
        moteCfg.setStartSize(new NumberFunction3(new RandomConstant(0.13F, 0.24F), new RandomConstant(0.13F, 0.24F), NumberFunction.constant(0.18F)));
        moteCfg.setGravityModifier(NumberFunction.constant(-0.08F));
        moteCfg.setStartColor(NumberFunction.color(t.argb(0xB4, t.coreRgb)));
        moteCfg.setMaxParticles(24);
        moteCfg.emission.setEnable(true);
        moteCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst mb = new EmissionSetting.Burst();
        mb.time = 0.0F;
        mb.setCount(NumberFunction.constant(16));
        moteCfg.emission.setBursts(List.of(mb));
        Circle c = new Circle();
        c.setRadius(0.80F);
        moteCfg.shape.setEnable(true);
        moteCfg.shape.setShape(c);
        moteCfg.colorOverLifetime.setEnable(true);
        moteCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0xC8, t.coreRgb),
                t.argb(0x68, t.midRgb),
                t.argb(0x00, t.deepRgb)
        )));
        applyElementRenderer(moteCfg, t, 0.90F);
        enableOrganicNoise(moteCfg, 0.04F, 1.8F);
        ParticleEmitter motes = new ParticleEmitter(moteCfg);

        LightObject light = new LightObject();
        light.config.setType(LightConfig.Type.Point);
        light.config.setLooping(false);
        light.config.setLifetime(18);
        light.config.setColor(NumberFunction.color(t.argb(0xFF, t.lightRgb)));
        light.config.setIntensity(NumberFunction.constant(1.20F));
        light.config.setRange(NumberFunction.constant(6.8F));

        FX fx = new FX();
        fx.getFxData().objects().addAll(new FXData(List.of(floorGlow, motes, light)).objects());
        return fx;
    }

    /** Delicate organic ambient motes for orbiting orbs, grimoires, and frost cages. */
    private static FX buildAuraFx(Theme t) {
        ParticleConfig moteCfg = new ParticleConfig();
        moteCfg.setLooping(false);
        moteCfg.setDuration(24);
        moteCfg.setSimulationSpace(ParticleConfig.Space.World);
        moteCfg.setStartLifetime(new RandomConstant(14, 24));
        moteCfg.setStartSpeed(new RandomConstant(0.04F, 0.11F));
        moteCfg.setStartSize(new NumberFunction3(new RandomConstant(0.12F, 0.22F), new RandomConstant(0.12F, 0.22F), NumberFunction.constant(0.16F)));
        moteCfg.setStartColor(NumberFunction.color(t.argb(0xA4, t.coreRgb)));
        moteCfg.setMaxParticles(16);
        moteCfg.emission.setEnable(true);
        moteCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst mb = new EmissionSetting.Burst();
        mb.time = 0.0F;
        mb.setCount(NumberFunction.constant(10));
        moteCfg.emission.setBursts(List.of(mb));
        Sphere shape = new Sphere();
        shape.setRadius(0.82F);
        moteCfg.shape.setEnable(true);
        moteCfg.shape.setShape(shape);
        moteCfg.colorOverLifetime.setEnable(true);
        moteCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0xBE, t.coreRgb),
                t.argb(0x60, t.midRgb),
                t.argb(0x00, t.deepRgb)
        )));
        applyElementRenderer(moteCfg, t, 0.86F);
        enableOrganicNoise(moteCfg, 0.04F, 1.5F);
        ParticleEmitter motes = new ParticleEmitter(moteCfg);

        FX fx = new FX();
        fx.getFxData().objects().addAll(new FXData(List.of(motes)).objects());
        return fx;
    }

    /** Routes any played .bbmodel or ma_vfx/ effect across all 6 skill packs with entity-follow & frequency control. */
    public static void onVfxPlay(String modelPath, String animation, String effectKey,
                                 double x, double y, double z, boolean hasVelocity, int followEntityId) {
        if (modelPath == null || modelPath.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;

        if (modelPath.startsWith("ma_vfx/photon_")) {
            handleDirectPhotonCommand(modelPath.substring("ma_vfx/photon_".length()), effectKey, x, y, z, followEntityId);
            return;
        }

        if (modelPath.contains("awakened_mage/fireball.bbmodel")) {
            if (effectKey != null && !effectKey.isEmpty()) {
                PhotonFireballVfx.startFlight(effectKey, x, y, z);
            }
            return;
        }
        if (modelPath.contains("awakened_mage/fireball_explosion")) {
            if ("animation".equals(animation)) {
                PhotonFireballVfx.spawnExplosion(x, y, z);
            }
            return;
        }

        if (modelPath.contains("awakened_mage/thunder_strike") && !"animation2".equals(animation)) return;

        // ---- 1. AWAKENED MAGE ----
        if (modelPath.contains("awakened_mage/")) {
            if (modelPath.contains("glacial_spike") || modelPath.contains("cryo_prison") || modelPath.contains("hailpiercer")) {
                if (hasVelocity && effectKey != null && !effectKey.isEmpty()) {
                    startTail(TailSpec.GLACIAL_SPIKE, effectKey, x, y, z);
                } else if (modelPath.contains("cryo_prison.bbmodel")) {
                    spawnOneShot(Theme.ICE, Archetype.RUNE_RING, x, y + 0.05D, z, followEntityId, true);
                } else if (!modelPath.contains("cryo_prison_cage") && allowThrottled("am_ice", 160L)) {
                    spawnOneShot(Theme.ICE, Archetype.SLASH_SPARK, x, y, z, followEntityId, false);
                }
            } else if (modelPath.contains("thunder_")) {
                if (modelPath.contains("explosion")) {
                    spawnOneShot(Theme.THUNDER, Archetype.BURST, x, y, z, -1, false);
                } else if (modelPath.contains("teleport")) {
                    spawnOneShot(Theme.THUNDER, Archetype.SLASH_SPARK, x, y, z, followEntityId, false);
                } else if (ThreadLocalRandom.current().nextFloat() < 0.45F || allowThrottled("am_bolt", 220L)) {
                    spawnOneShot(Theme.THUNDER, Archetype.PILLAR, x, y, z, -1, true);
                }
            } else if (modelPath.contains("meteor_of_doom_cross")) {
                spawnOneShot(Theme.FIRE, Archetype.BURST, x, y, z, -1, false);
            } else if (modelPath.contains("meteor_of_doom")) {
                if (hasVelocity && effectKey != null && !effectKey.isEmpty()) {
                    startTail(TailSpec.METEOR, effectKey, x, y, z);
                } else {
                    spawnOneShot(Theme.FIRE, Archetype.CHARGE, x, y, z, followEntityId, true);
                }
            } else if (modelPath.contains("big_fireball_charge")) {
                spawnOneShot(Theme.FIRE, Archetype.CHARGE, x, y + 0.06D, z, followEntityId, true);
            } else if (modelPath.contains("magic_fire_circle")) {
                if (allowThrottled("am_fcircle", 220L)) {
                    spawnOneShot(Theme.FIRE, Archetype.RUNE_RING, x, y, z, followEntityId, true);
                }
            } else if (modelPath.contains("earthquake_rupture") || modelPath.contains("vfx_rubbles")) {
                if (allowThrottled("am_quake", 180L)) {
                    spawnOneShot(Theme.THUNDER, Archetype.BURST, x, y, z, -1, false);
                }
            }
            return;
        }

        // ---- 2. AWAKENED CLERIC ----
        if (modelPath.contains("awakened_cleric/")) {
            if ("holy_wave".equals(animation) && effectKey != null && !effectKey.isEmpty()) {
                startTail(TailSpec.HOLY_WAVE, effectKey, x, y, z);
            } else if ("x_shape_wave".equals(animation) && effectKey != null && !effectKey.isEmpty()) {
                startTail(TailSpec.CROSS_WAVE, effectKey, x, y, z);
            } else if ("holy_explosion".equals(animation) || "holy_ground_smash".equals(animation)) {
                spawnOneShot(Theme.HOLY, Archetype.BURST, x, y, z, -1, false);
            } else if ("holy_bash".equals(animation) || "bell_hit".equals(animation)) {
                spawnOneShot(Theme.HOLY, Archetype.SLASH_SPARK, x, y, z, followEntityId, false);
            } else if (modelPath.contains("sanctuary_beam") || "holy_spiritual_cross_spawn".equals(animation)) {
                spawnOneShot(Theme.HOLY, Archetype.PILLAR, x, y, z, -1, true);
            } else if ("divine_sigil".equals(animation) || "bell_spawn".equals(animation)
                    || ("on".equals(animation) && modelPath.contains("divine_revelation"))) {
                spawnOneShot(Theme.HOLY, Archetype.RUNE_RING, x, y + 0.05D, z, followEntityId, true);
            }
            return;
        }

        // ---- 3. AWAKENED ARCHER ----
        if (modelPath.contains("awakened_archer/")) {
            if (modelPath.contains("vfx_shot_of_destruction") && effectKey != null && !effectKey.isEmpty()) {
                startTail(TailSpec.SHOT_OF_DESTRUCTION, effectKey, x, y, z);
            } else if (modelPath.contains("vfx_awakened_arrow.bbmodel") && effectKey != null && !effectKey.isEmpty()) {
                startTail("shoot2".equals(animation) ? TailSpec.ARROW_FIRE : TailSpec.ARROW_EMERALD, effectKey, x, y, z);
            } else if ("shoot_impact".equals(animation)) {
                spawnOneShot(Theme.FIRE, Archetype.BURST, x, y, z, -1, false);
            } else if (modelPath.contains("shot_charging")) {
                spawnOneShot(Theme.FIRE, Archetype.CHARGE, x, y + 0.08D, z, followEntityId, true);
            } else if (modelPath.contains("vfx_first_hit_impact")) {
                spawnOneShot(Theme.EMERALD, Archetype.SLASH_SPARK, x, y, z, followEntityId, false);
            } else if (modelPath.contains("piercing_skyfall") && !"firing_multiple_arrows".equals(animation)) {
                if (ThreadLocalRandom.current().nextFloat() < 0.35F) {
                    spawnOneShot(Theme.EMERALD, Archetype.SLASH_SPARK, x, y + 0.1D, z, -1, false);
                }
            }
            return;
        }

        // ---- 4. AWAKENED WARRIOR ----
        if (modelPath.contains("awakened_warrior/")) {
            if ("floor_crack".equals(animation) || "sword_stomp".equals(animation) || "strike".equals(animation)
                    || modelPath.contains("earthquake_rupture")) {
                if (allowThrottled("aw_slam", 180L)) {
                    spawnOneShot(Theme.BLOOD, Archetype.BURST, x, y, z, -1, false);
                }
            } else if ("charge".equals(animation) || "charge_sword".equals(animation)) {
                spawnOneShot(Theme.BLOOD, Archetype.CHARGE, x, y + 0.05D, z, followEntityId, true);
            } else if (modelPath.contains("bloodbound_barrier")) {
                spawnOneShot(Theme.BLOOD, Archetype.BUFF_AURA, x, y + 0.15D, z, followEntityId, true);
            } else if ("spin_loop".equals(animation) || "pierce".equals(animation) || "slash_up2".equals(animation)) {
                spawnOneShot(Theme.BLOOD, Archetype.SLASH_SPARK, x, y + 0.8D, z, followEntityId, false);
            }
            return;
        }

        // ---- 5. BLOODMOON VAMPIRE ----
        if (modelPath.contains("bloodmoon_vampire/")) {
            if ("shooting".equals(animation) && effectKey != null && !effectKey.isEmpty()) {
                startTail(TailSpec.BLOOD_NEEDLE, effectKey, x, y, z);
            } else if (modelPath.contains("blood_rupture") || modelPath.contains("blood_meteor")
                    || (animation != null && animation.contains("bigslash"))) {
                spawnOneShot(Theme.BLOOD, Archetype.BURST, x, y, z, -1, false);
            } else if (modelPath.contains("blood_transform")) {
                spawnOneShot(Theme.BLOOD, Archetype.PILLAR, x, y, z, followEntityId, true);
            } else if (modelPath.contains("blood_impact") && allowThrottled("bv_imp", 180L)) {
                spawnOneShot(Theme.BLOOD, Archetype.SLASH_SPARK, x, y, z, -1, false);
            } else if (modelPath.contains("grimoire")) {
                spawnOneShot(Theme.BLOOD, Archetype.AURA, x, y, z, followEntityId, false);
            }
            return;
        }

        // ---- 6. MARTIAL ARTIST (ma_vfx/*) ----
        if (modelPath.startsWith("ma_vfx/")) {
            Theme theme;
            if (modelPath.contains("evasion") || modelPath.contains("wind") || modelPath.contains("agile") || modelPath.contains("cyan")) {
                theme = Theme.WIND;
            } else if (modelPath.contains("dragon") || modelPath.contains("gold") || modelPath.contains("earth")) {
                theme = Theme.HOLY;
            } else if (modelPath.contains("ice") || modelPath.contains("frost")) {
                theme = Theme.ICE;
            } else {
                theme = Theme.FIRE;
            }
            if (modelPath.contains("slam") || modelPath.contains("diving") || modelPath.contains("rupture") || modelPath.contains("explode")) {
                spawnOneShot(theme, Archetype.BURST, x, y, z, -1, false);
            } else if (modelPath.contains("evasion")) {
                spawnOneShot(theme, Archetype.BUFF_AURA, x, y + 0.1D, z, followEntityId, true);
            } else if (allowThrottled("ma_hit", 160L)) {
                spawnOneShot(theme, Archetype.SLASH_SPARK, x, y + 0.6D, z, -1, false);
            }
        }
    }

    private static void handleDirectPhotonCommand(String cmd, String effectKey, double x, double y, double z, int followEntityId) {
        if ("fireball_explosion".equals(cmd)) {
            PhotonFireballVfx.spawnExplosion(x, y, z);
            return;
        }
        if (cmd.startsWith("tail_")) {
            String specName = cmd.substring("tail_".length()).toUpperCase(Locale.ROOT);
            TailSpec spec;
            try {
                spec = TailSpec.valueOf(specName);
            } catch (IllegalArgumentException ignored) {
                spec = TailSpec.DEFAULT_ARCANE;
            }
            if (effectKey != null && !effectKey.isEmpty()) {
                startTail(spec, effectKey, x, y, z);
            }
            return;
        }
        String[] parts = cmd.split("_", 2);
        String archStr = parts[0].toLowerCase(Locale.ROOT);
        Theme theme = parts.length > 1 ? Theme.parse(parts[1], Theme.ARCANE) : Theme.ARCANE;
        Archetype type = switch (archStr) {
            case "ring" -> Archetype.RUNE_RING;
            case "charge" -> Archetype.CHARGE;
            case "buff" -> Archetype.BUFF_AURA;
            case "burst" -> Archetype.BURST;
            case "slash" -> Archetype.SLASH_SPARK;
            case "pillar" -> Archetype.PILLAR;
            default -> Archetype.AURA;
        };
        long cd = (type == Archetype.RUNE_RING) ? 550L : (type == Archetype.CHARGE ? 450L : (type == Archetype.BUFF_AURA ? 380L : 180L));
        if (!allowThrottled("cmd_" + cmd, cd)) {
            return;
        }
        boolean floorAnchor = (type == Archetype.RUNE_RING || type == Archetype.CHARGE || type == Archetype.BUFF_AURA || type == Archetype.PILLAR);
        spawnOneShot(theme, type, x, y, z, followEntityId, floorAnchor);
    }

    public static void startTail(TailSpec spec, String effectKey, double x, double y, double z) {
        Minecraft mc = Minecraft.getInstance();
        Level level = mc.level;
        if (level == null || effectKey == null || effectKey.isEmpty()) return;

        stopFlight(effectKey);

        FXRuntime runtime = getOrBuildTail(spec).createRuntime();
        runtime.getRoot().updatePos(new Vector3f((float) x, (float) y, (float) z));
        Vector3d lastPos = new Vector3d(x, y, z);
        IEffectExecutor executor = new IEffectExecutor() {
            @Override
            public Level getLevel() {
                return Minecraft.getInstance().level;
            }

            @Override
            public void updateFXObjectTick(IFXObject fxObject) {
                if (fxObject == runtime.getRoot() && BbModelVfxClient.getLivePosition(effectKey, lastPos)) {
                    fxObject.updatePos(new Vector3f((float) lastPos.x, (float) lastPos.y, (float) lastPos.z));
                }
            }

            @Override
            public void updateFXObjectFrame(IFXObject fxObject, float partialTick) {
                if (fxObject == runtime.getRoot() && BbModelVfxClient.getLivePosition(effectKey, lastPos)) {
                    fxObject.updatePos(new Vector3f((float) lastPos.x, (float) lastPos.y, (float) lastPos.z));
                }
            }

            @Override
            public boolean sampleRootWorldPose(IFXObject fxObject, float partialTick, Vector3d outPos, Quaternionf outRot) {
                BbModelVfxClient.getLivePosition(effectKey, lastPos);
                outPos.set(lastPos);
                outRot.identity();
                return true;
            }
        };
        ACTIVE_FLIGHTS.put(effectKey, runtime);
        runtime.emit(executor);
    }

    public static void stopFlight(String effectKey) {
        if (effectKey == null || effectKey.isEmpty()) return;
        FXRuntime prev = ACTIVE_FLIGHTS.remove(effectKey);
        if (prev != null && !prev.isDestroyed()) {
            prev.destroy(false);
        }
    }

    private static void spawnOneShot(Theme theme, Archetype type, double x, double y, double z,
                                     int followEntityId, boolean floorAnchor) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;

        FXRuntime runtime = getOrBuild(theme, type).createRuntime();
        runtime.getRoot().updatePos(new Vector3f((float) x, (float) y, (float) z));
        IEffectExecutor executor = new IEffectExecutor() {
            @Override
            public Level getLevel() {
                return Minecraft.getInstance().level;
            }

            @Override
            public void updateFXObjectTick(IFXObject fxObject) {
                if (followEntityId >= 0 && fxObject == runtime.getRoot()) {
                    Level lvl = Minecraft.getInstance().level;
                    if (lvl != null) {
                        var ent = lvl.getEntity(followEntityId);
                        if (ent != null) {
                            double fy = floorAnchor ? ent.getY() + 0.06D : ent.getY() + ent.getBbHeight() * 0.5D;
                            fxObject.updatePos(new Vector3f((float) ent.getX(), (float) fy, (float) ent.getZ()));
                        }
                    }
                }
            }

            @Override
            public void updateFXObjectFrame(IFXObject fxObject, float partialTick) {
                if (followEntityId >= 0 && fxObject == runtime.getRoot()) {
                    Level lvl = Minecraft.getInstance().level;
                    if (lvl != null) {
                        var ent = lvl.getEntity(followEntityId);
                        if (ent != null) {
                            double fx = ent.xo + (ent.getX() - ent.xo) * partialTick;
                            double fz = ent.zo + (ent.getZ() - ent.zo) * partialTick;
                            double baseY = ent.yo + (ent.getY() - ent.yo) * partialTick;
                            double fy = floorAnchor ? baseY + 0.06D : baseY + ent.getBbHeight() * 0.5D;
                            fxObject.updatePos(new Vector3f((float) fx, (float) fy, (float) fz));
                        }
                    }
                }
            }

            @Override
            public boolean sampleRootWorldPose(IFXObject fxObject, float partialTick, Vector3d outPos, Quaternionf outRot) {
                if (followEntityId >= 0) {
                    Level lvl = Minecraft.getInstance().level;
                    if (lvl != null) {
                        var ent = lvl.getEntity(followEntityId);
                        if (ent != null) {
                            double fx = ent.xo + (ent.getX() - ent.xo) * partialTick;
                            double fz = ent.zo + (ent.getZ() - ent.zo) * partialTick;
                            double baseY = ent.yo + (ent.getY() - ent.yo) * partialTick;
                            double fy = floorAnchor ? baseY + 0.06D : baseY + ent.getBbHeight() * 0.5D;
                            outPos.set(fx, fy, fz);
                            outRot.identity();
                            return true;
                        }
                    }
                }
                outPos.set(x, y, z);
                outRot.identity();
                return true;
            }
        };
        runtime.emit(executor);
    }
}
