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
 * Unified, grounded, multi-technique Photon 2 VFX engine for ALL 6 MMO skill packs.
 * Features real Photon 2.2.14 capabilities so models NEVER look floaty or repetitive:
 *  - Horizontal render mode for ground rune circles (`rune_circle.png`) & shockwave rings (`ring.png`)
 *  - StretchedBillboard for kinetic sparks (`spark.png`), wind streaks, blood droplets & ice shards
 *  - Physics CollisionSetting so sparks/shards physically bounce off blocks & floors
 *  - Hemisphere / Circle / Cone shapes so bursts spray UPWARD off the ground instead of clipping underneath
 *  - NoiseSetting turbulence for organic swirling wisps & RotationOverLifetime spinning ground runes
 *  - Volumetric 3D BeamEmitter (`laser.png`) for vertical sky beams (Thunder Strike / Sanctuary Beam / Cathedral)
 *  - Category-based frequency control (buffs on-cast, slashes on big hits, ~35% on arrow rain / lightning barrage)
 */
public final class PhotonSkillVfx {
    private static final ResourceLocation TEX_GLOW = ResourceLocation.fromNamespaceAndPath("photon", "textures/kila/glow.png");
    private static final ResourceLocation TEX_RIBBON = ResourceLocation.fromNamespaceAndPath("photon", "textures/kila/gradient_linear.png");
    private static final ResourceLocation TEX_RING = ResourceLocation.fromNamespaceAndPath("photon", "textures/kila/ring.png");
    private static final ResourceLocation TEX_RUNE = ResourceLocation.fromNamespaceAndPath("photon", "textures/kila/rune_circle.png");
    private static final ResourceLocation TEX_SPARK = ResourceLocation.fromNamespaceAndPath("photon", "textures/kila/spark.png");
    private static final ResourceLocation TEX_SWIRL = ResourceLocation.fromNamespaceAndPath("photon", "textures/kila/flow_swirl.png");
    private static final ResourceLocation TEX_LASER = ResourceLocation.fromNamespaceAndPath("photon", "textures/particle/laser.png");
    private static final ResourceLocation TEX_SOFT = ResourceLocation.fromNamespaceAndPath("photon", "textures/kila/soft_circle.png");

    public enum Theme {
        FIRE(0xFFD870, 0xFF6A14, 0xBB1800, 0xFF7A20, 1.0F, 0.90F, 0.75F),
        ICE(0xE8FAFF, 0x4FD4FF, 0x1664CC, 0x62D6FF, 0.80F, 0.96F, 1.0F),
        THUNDER(0xF0D8FF, 0xA844FF, 0x4E12B8, 0xA44EFF, 0.92F, 0.82F, 1.0F),
        ARCANE(0xB8F0FF, 0x7A44FF, 0x321288, 0x7C66FF, 0.82F, 0.86F, 1.0F),
        HOLY(0xFFF6CC, 0xFFCA48, 0xCC7E08, 0xFFD46B, 1.0F, 0.95F, 0.78F),
        EMERALD(0xE4FFA0, 0x48CC28, 0x127814, 0x6CE044, 0.82F, 1.0F, 0.76F),
        BLOOD(0xFF8894, 0xCC1424, 0x5A040C, 0xD82030, 1.0F, 0.72F, 0.76F),
        WIND(0xE0FFFF, 0x55DDEE, 0x147898, 0x6AE8F5, 0.84F, 0.96F, 1.0F),
        HEAL(0xFFF9C8, 0xAEFF42, 0x2FA818, 0xA6F85C, 0.88F, 1.0F, 0.78F);

        final int coreRgb;
        final int midRgb;
        final int deepRgb;
        final int lightRgb;
        final float tintR, tintG, tintB;

        Theme(int coreRgb, int midRgb, int deepRgb, int lightRgb, float tintR, float tintG, float tintB) {
            this.coreRgb = coreRgb;
            this.midRgb = midRgb;
            this.deepRgb = deepRgb;
            this.lightRgb = lightRgb;
            this.tintR = tintR;
            this.tintG = tintG;
            this.tintB = tintB;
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

    /** Tailored ribbon & mote profile matched to each projectile .bbmodel's exact size and color. */
    public enum TailSpec {
        GLACIAL_SPIKE(Theme.ICE, 0.22F, 12, 0.48F, 0.10F, 1.45F),
        METEOR(Theme.FIRE, 0.68F, 18, 1.65F, 0.20F, 3.0F),
        FIREBLAST_BEAM(Theme.FIRE, 0.56F, 14, 1.25F, 0.17F, 2.5F),
        HOLY_WAVE(Theme.HOLY, 0.48F, 14, 0.95F, 0.14F, 2.0F),
        CROSS_WAVE(Theme.HOLY, 0.44F, 14, 0.90F, 0.14F, 1.9F),
        ARROW_EMERALD(Theme.EMERALD, 0.09F, 10, 0.26F, 0.08F, 1.05F),
        ARROW_FIRE(Theme.FIRE, 0.13F, 12, 0.34F, 0.10F, 1.35F),
        SHOT_OF_DESTRUCTION(Theme.FIRE, 0.40F, 16, 1.05F, 0.15F, 2.2F),
        BLOOD_NEEDLE(Theme.BLOOD, 0.07F, 9, 0.22F, 0.07F, 0.95F),
        DEFAULT_ARCANE(Theme.ARCANE, 0.22F, 12, 0.48F, 0.10F, 1.35F);

        final Theme theme;
        final float headWidth;
        final int timeTicks;
        final float glowSize;
        final float sparkSize;
        final float lightIntensity;

        TailSpec(Theme theme, float headWidth, int timeTicks, float glowSize, float sparkSize, float lightIntensity) {
            this.theme = theme;
            this.headWidth = headWidth;
            this.timeTicks = timeTicks;
            this.glowSize = glowSize;
            this.sparkSize = sparkSize;
            this.lightIntensity = lightIntensity;
        }
    }

    private enum Archetype {
        /** Major explosions/slams ONLY: grounded Horizontal shockwave + upward Hemisphere burst + bouncing StretchedBillboard sparks. */
        BURST,
        /** Big melee/slash/arrow finishers: directional StretchedBillboard sparks with block collision bounce + subtle glow (NO ring.png!). */
        SLASH_SPARK,
        /** Sky beams / Thunder Strike / Sanctuary Beam / Cathedral: real 3D BeamEmitter + grounded Horizontal rune circle + rising wisps. */
        PILLAR,
        /** Ground rune circle / magic sigil: Horizontal spinning `rune_circle.png` + subtle organic noise motes (NO camera-facing donut!). */
        RUNE_RING,
        /** Skill charges: inward-converging StretchedBillboard streaks + Horizontal spinning `flow_swirl.png`. */
        CHARGE,
        /** Activation-only buff / shield aura: organic Noise-turbulent rising motes (NO ring spam!). */
        BUFF_AURA,
        /** Subtle ambient swirl for grimoires, orbs, fire circles, frost cages. */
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

    /** Enables real block collision + bounce so sparks/shards/droplets physically hit and bounce off the floor. */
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

    /** Enables subtle organic 3D turbulence so wisps & embers drift naturally instead of stiff straight lines. */
    private static void enableOrganicNoise(ParticleConfig cfg, float strength, float frequency) {
        cfg.noise.setEnable(true);
        cfg.noise.setStrength(new NumberFunction3(strength, strength * 0.7F, strength));
        cfg.noise.setFrequency(frequency);
        cfg.noise.setDamping(true);
    }

    /** Photon Trail samples t=0 at the oldest tail vertex and t=1 at the newest head vertex. */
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

    /** Per-projectile sleek tapered ribbon + soft core glow + stretched trailing sparks + dynamic light. */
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
                t.argb(0x62, t.deepRgb),
                t.argb(0xA6, t.midRgb),
                t.argb(0xCC, t.coreRgb)
        )));
        ribbonCfg.renderer.setMaterials(List.of(additiveMat(TEX_RIBBON, t, 1.02F)));
        TrailEmitter ribbon = new TrailEmitter(ribbonCfg);

        ParticleConfig glowCfg = new ParticleConfig();
        glowCfg.setLooping(true);
        glowCfg.setDuration(100);
        glowCfg.setSimulationSpace(ParticleConfig.Space.World);
        glowCfg.setStartLifetime(new RandomConstant(4, 7));
        glowCfg.setStartSpeed(NumberFunction.constant(0.02F));
        glowCfg.setStartSize(new NumberFunction3(spec.glowSize, spec.glowSize, spec.glowSize));
        glowCfg.setStartColor(NumberFunction.color(t.argb(0x40, t.midRgb)));
        glowCfg.setMaxParticles(10);
        glowCfg.emission.setEnable(true);
        glowCfg.emission.setEmissionRate(NumberFunction.constant(0.5F));
        glowCfg.colorOverLifetime.setEnable(true);
        glowCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0x50, t.coreRgb),
                t.argb(0x2E, t.midRgb),
                t.argb(0x00, t.deepRgb)
        )));
        glowCfg.renderer.setMaterials(List.of(additiveMat(TEX_SOFT, t, 0.85F)));
        ParticleEmitter glow = new ParticleEmitter(glowCfg);

        ParticleConfig sparkCfg = new ParticleConfig();
        sparkCfg.setLooping(true);
        sparkCfg.setDuration(100);
        sparkCfg.setSimulationSpace(ParticleConfig.Space.World);
        sparkCfg.setStartLifetime(new RandomConstant(8, 15));
        sparkCfg.setStartSpeed(new RandomConstant(0.05F, 0.14F));
        float minS = spec.sparkSize * 1.45F;
        float maxS = spec.sparkSize * 2.55F;
        sparkCfg.setStartSize(new NumberFunction3(new RandomConstant(minS, maxS), new RandomConstant(minS, maxS), NumberFunction.constant(spec.sparkSize * 2.0F)));
        sparkCfg.setStartColor(NumberFunction.color(t.argb(0xE8, t.coreRgb)));
        sparkCfg.setMaxParticles(48);
        sparkCfg.emission.setEnable(true);
        sparkCfg.emission.setEmissionRate(NumberFunction.constant(spec == TailSpec.METEOR || spec == TailSpec.SHOT_OF_DESTRUCTION ? 3.2F : 1.8F));
        Sphere sparkShape = new Sphere();
        sparkShape.setRadius(Math.max(0.12F, spec.headWidth * 0.75F));
        sparkCfg.shape.setEnable(true);
        sparkCfg.shape.setShape(sparkShape);
        sparkCfg.colorOverLifetime.setEnable(true);
        sparkCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0xF5, t.coreRgb),
                t.argb(0xC0, t.midRgb),
                t.argb(0x00, t.deepRgb)
        )));
        sparkCfg.renderer.setRenderMode(ParticleRendererSetting.Mode.StretchedBillboard);
        sparkCfg.renderer.setVelocityScale(0.45F);
        sparkCfg.renderer.setLengthScale(2.4F);
        sparkCfg.renderer.setMaterials(List.of(additiveMat(TEX_SPARK, t, 1.28F)));
        enableFloorBounce(sparkCfg, 0.04F, 0.7F, 0.45F);
        enableOrganicNoise(sparkCfg, 0.025F, 1.8F);
        ParticleEmitter sparks = new ParticleEmitter(sparkCfg);

        LightObject light = new LightObject();
        light.config.setType(LightConfig.Type.Point);
        light.config.setLooping(true);
        light.config.setLifetime(100);
        light.config.setColor(NumberFunction.color(t.argb(0xFF, t.lightRgb)));
        light.config.setIntensity(NumberFunction.constant(spec.lightIntensity));
        light.config.setRange(NumberFunction.constant(Math.max(5.5F, spec.lightIntensity * 4.2F)));

        FX fx = new FX();
        fx.getFxData().objects().addAll(new FXData(List.of(ribbon, glow, sparks, light)).objects());
        return fx;
    }

    /** Major explosions & slams ONLY: grounded Horizontal shockwave ring + upward Hemisphere glow + bouncing StretchedBillboard sparks. */
    private static FX buildBurstFx(Theme t) {
        // 1. Grounded HORIZONTAL floor glow pool (anchors explosion & .bbmodel firmly to the ground!)
        ParticleConfig floorGlowCfg = new ParticleConfig();
        floorGlowCfg.setLooping(false);
        floorGlowCfg.setDuration(26);
        floorGlowCfg.setSimulationSpace(ParticleConfig.Space.World);
        floorGlowCfg.setStartLifetime(NumberFunction.constant(22));
        floorGlowCfg.setStartSpeed(NumberFunction.constant(0.0F));
        floorGlowCfg.setStartSize(new NumberFunction3(3.4F, 3.4F, 3.4F));
        floorGlowCfg.setStartColor(NumberFunction.color(t.argb(0x7C, t.midRgb)));
        floorGlowCfg.setMaxParticles(2);
        floorGlowCfg.emission.setEnable(true);
        floorGlowCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst fgb = new EmissionSetting.Burst();
        fgb.time = 0.0F;
        fgb.setCount(NumberFunction.constant(1));
        floorGlowCfg.emission.setBursts(List.of(fgb));
        floorGlowCfg.sizeOverLifetime.setEnable(true);
        Curve fgExp = linearCurve(0.0F, 2.2F, 0.7F, 1.9F);
        floorGlowCfg.sizeOverLifetime.setSize(new NumberFunction3(fgExp, fgExp, fgExp));
        floorGlowCfg.colorOverLifetime.setEnable(true);
        floorGlowCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0x88, t.coreRgb),
                t.argb(0x52, t.midRgb),
                t.argb(0x00, t.deepRgb)
        )));
        floorGlowCfg.renderer.setRenderMode(ParticleRendererSetting.Mode.Horizontal);
        floorGlowCfg.renderer.setMaterials(List.of(additiveMat(TEX_SOFT, t, 0.85F)));
        ParticleEmitter floorGlow = new ParticleEmitter(floorGlowCfg);

        // 2. Soft central core flash (controlled alpha so center never blows out white)
        ParticleConfig flashCfg = new ParticleConfig();
        flashCfg.setLooping(false);
        flashCfg.setDuration(18);
        flashCfg.setSimulationSpace(ParticleConfig.Space.World);
        flashCfg.setStartLifetime(NumberFunction.constant(10));
        flashCfg.setStartSpeed(NumberFunction.constant(0.0F));
        flashCfg.setStartSize(new NumberFunction3(1.6F, 1.6F, 1.6F));
        flashCfg.setStartColor(NumberFunction.color(t.argb(0x8E, t.coreRgb)));
        flashCfg.setMaxParticles(2);
        flashCfg.emission.setEnable(true);
        flashCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst fb = new EmissionSetting.Burst();
        fb.time = 0.0F;
        fb.setCount(NumberFunction.constant(1));
        flashCfg.emission.setBursts(List.of(fb));
        flashCfg.sizeOverLifetime.setEnable(true);
        Curve fExp = linearCurve(0.0F, 3.8F, 0.65F, 3.2F);
        flashCfg.sizeOverLifetime.setSize(new NumberFunction3(fExp, fExp, fExp));
        flashCfg.colorOverLifetime.setEnable(true);
        flashCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0x90, t.coreRgb),
                t.argb(0x56, t.midRgb),
                t.argb(0x00, t.deepRgb)
        )));
        flashCfg.renderer.setMaterials(List.of(additiveMat(TEX_GLOW, t, 0.78F)));
        ParticleEmitter flash = new ParticleEmitter(flashCfg);

        // 3. Grounded HORIZONTAL shockwave ring (lies flat on the floor)
        ParticleConfig ringCfg = new ParticleConfig();
        ringCfg.setLooping(false);
        ringCfg.setDuration(20);
        ringCfg.setSimulationSpace(ParticleConfig.Space.World);
        ringCfg.setStartLifetime(NumberFunction.constant(14));
        ringCfg.setStartSpeed(NumberFunction.constant(0.0F));
        ringCfg.setStartSize(new NumberFunction3(1.1F, 1.1F, 1.1F));
        ringCfg.setStartColor(NumberFunction.color(t.argb(0xB8, t.coreRgb)));
        ringCfg.setMaxParticles(2);
        ringCfg.emission.setEnable(true);
        ringCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst rb = new EmissionSetting.Burst();
        rb.time = 0.0F;
        rb.setCount(NumberFunction.constant(1));
        ringCfg.emission.setBursts(List.of(rb));
        ringCfg.sizeOverLifetime.setEnable(true);
        Curve rExp = linearCurve(0.0F, 6.5F, 0.75F, 5.8F);
        ringCfg.sizeOverLifetime.setSize(new NumberFunction3(rExp, rExp, rExp));
        ringCfg.colorOverLifetime.setEnable(true);
        ringCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0xB8, t.coreRgb),
                t.argb(0x5A, t.midRgb),
                t.argb(0x00, 0x000000)
        )));
        ringCfg.renderer.setRenderMode(ParticleRendererSetting.Mode.Horizontal);
        ringCfg.renderer.setMaterials(List.of(additiveMat(TEX_RING, t, 0.92F)));
        ParticleEmitter groundShockwave = new ParticleEmitter(ringCfg);

        // 4. Upward Hemisphere RPG billowing light orbs (blends blast cleanly into the scene!)
        ParticleConfig orbCfg = new ParticleConfig();
        orbCfg.setLooping(false);
        orbCfg.setDuration(30);
        orbCfg.setSimulationSpace(ParticleConfig.Space.World);
        orbCfg.setStartLifetime(new RandomConstant(13, 24));
        orbCfg.setStartSpeed(new RandomConstant(0.26F, 0.78F));
        orbCfg.setStartSize(new NumberFunction3(new RandomConstant(0.45F, 0.95F), new RandomConstant(0.45F, 0.95F), NumberFunction.constant(0.72F)));
        orbCfg.setStartColor(NumberFunction.color(t.argb(0x74, t.midRgb)));
        orbCfg.setMaxParticles(28);
        orbCfg.emission.setEnable(true);
        orbCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst ob = new EmissionSetting.Burst();
        ob.time = 0.0F;
        ob.setCount(NumberFunction.constant(22));
        orbCfg.emission.setBursts(List.of(ob));
        Hemisphere hemi = new Hemisphere();
        hemi.setRadius(0.32F);
        orbCfg.shape.setEnable(true);
        orbCfg.shape.setShape(hemi);
        orbCfg.sizeOverLifetime.setEnable(true);
        Curve oShrink = linearCurve(0.0F, 1.4F, 1.2F, 0.15F);
        orbCfg.sizeOverLifetime.setSize(new NumberFunction3(oShrink, oShrink, oShrink));
        orbCfg.colorOverLifetime.setEnable(true);
        orbCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0x7A, t.coreRgb),
                t.argb(0x46, t.midRgb),
                t.argb(0x00, t.deepRgb)
        )));
        orbCfg.renderer.setMaterials(List.of(additiveMat(TEX_GLOW, t, 0.72F)));
        enableOrganicNoise(orbCfg, 0.045F, 1.5F);
        enableFloorBounce(orbCfg, 0.02F, 0.5F, 0.35F);
        ParticleEmitter orbs = new ParticleEmitter(orbCfg);

        // 5. BIG Juicy RPG Stretched, floor-bouncing kinetic sparks spraying UP & OUT (3x larger so they truly pop!)
        ParticleConfig sparkCfg = new ParticleConfig();
        sparkCfg.setLooping(false);
        sparkCfg.setDuration(42);
        sparkCfg.setSimulationSpace(ParticleConfig.Space.World);
        sparkCfg.setStartLifetime(new RandomConstant(18, 36));
        sparkCfg.setStartSpeed(new RandomConstant(0.45F, 1.15F));
        sparkCfg.setStartSize(new NumberFunction3(new RandomConstant(0.26F, 0.52F), new RandomConstant(0.26F, 0.52F), NumberFunction.constant(0.38F)));
        sparkCfg.setStartColor(NumberFunction.color(t.argb(0xF5, t.coreRgb)));
        sparkCfg.setMaxParticles(88);
        sparkCfg.emission.setEnable(true);
        sparkCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst sb = new EmissionSetting.Burst();
        sb.time = 0.0F;
        sb.setCount(NumberFunction.constant(64));
        sparkCfg.emission.setBursts(List.of(sb));
        Hemisphere sparkHemi = new Hemisphere();
        sparkHemi.setRadius(0.32F);
        sparkCfg.shape.setEnable(true);
        sparkCfg.shape.setShape(sparkHemi);
        sparkCfg.colorOverLifetime.setEnable(true);
        sparkCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0xFF, t.coreRgb),
                t.argb(0xC8, t.midRgb),
                t.argb(0x00, t.deepRgb)
        )));
        sparkCfg.renderer.setRenderMode(ParticleRendererSetting.Mode.StretchedBillboard);
        sparkCfg.renderer.setVelocityScale(0.55F);
        sparkCfg.renderer.setLengthScale(2.6F);
        sparkCfg.renderer.setMaterials(List.of(additiveMat(TEX_SPARK, t, 1.22F)));
        enableFloorBounce(sparkCfg, t == Theme.HOLY || t == Theme.HEAL ? 0.03F : 0.09F, 0.85F, 0.52F);
        ParticleEmitter sparks = new ParticleEmitter(sparkCfg);

        LightObject light = new LightObject();
        light.config.setType(LightConfig.Type.Point);
        light.config.setLooping(false);
        light.config.setLifetime(24);
        light.config.setColor(NumberFunction.color(t.argb(0xFF, t.lightRgb)));
        light.config.setIntensity(NumberFunction.constant(2.8F));
        light.config.setRange(NumberFunction.constant(15.0F));

        FX fx = new FX();
        fx.getFxData().objects().addAll(new FXData(List.of(floorGlow, flash, groundShockwave, orbs, sparks, light)).objects());
        return fx;
    }

    /** Meaty RPG melee/impact finisher: punchy core flash + big bouncing StretchedBillboard sparks + drifting embers! */
    private static FX buildSlashSparkFx(Theme t) {
        ParticleConfig flashCfg = new ParticleConfig();
        flashCfg.setLooping(false);
        flashCfg.setDuration(12);
        flashCfg.setSimulationSpace(ParticleConfig.Space.World);
        flashCfg.setStartLifetime(NumberFunction.constant(7));
        flashCfg.setStartSpeed(NumberFunction.constant(0.0F));
        flashCfg.setStartSize(new NumberFunction3(0.95F, 0.95F, 0.95F));
        flashCfg.setStartColor(NumberFunction.color(t.argb(0x7C, t.coreRgb)));
        flashCfg.setMaxParticles(2);
        flashCfg.emission.setEnable(true);
        flashCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst fb = new EmissionSetting.Burst();
        fb.time = 0.0F;
        fb.setCount(NumberFunction.constant(1));
        flashCfg.emission.setBursts(List.of(fb));
        flashCfg.sizeOverLifetime.setEnable(true);
        Curve fExp = linearCurve(0.0F, 2.4F, 0.65F, 2.0F);
        flashCfg.sizeOverLifetime.setSize(new NumberFunction3(fExp, fExp, fExp));
        flashCfg.colorOverLifetime.setEnable(true);
        flashCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0x88, t.coreRgb),
                t.argb(0x4C, t.midRgb),
                t.argb(0x00, t.deepRgb)
        )));
        flashCfg.renderer.setMaterials(List.of(additiveMat(TEX_GLOW, t, 0.82F)));
        ParticleEmitter flash = new ParticleEmitter(flashCfg);

        ParticleConfig sparkCfg = new ParticleConfig();
        sparkCfg.setLooping(false);
        sparkCfg.setDuration(26);
        sparkCfg.setSimulationSpace(ParticleConfig.Space.World);
        sparkCfg.setStartLifetime(new RandomConstant(12, 24));
        sparkCfg.setStartSpeed(new RandomConstant(0.36F, 0.92F));
        sparkCfg.setStartSize(new NumberFunction3(new RandomConstant(0.24F, 0.48F), new RandomConstant(0.24F, 0.48F), NumberFunction.constant(0.34F)));
        sparkCfg.setStartColor(NumberFunction.color(t.argb(0xF0, t.coreRgb)));
        sparkCfg.setMaxParticles(52);
        sparkCfg.emission.setEnable(true);
        sparkCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst sb = new EmissionSetting.Burst();
        sb.time = 0.0F;
        sb.setCount(NumberFunction.constant(38));
        sparkCfg.emission.setBursts(List.of(sb));
        Hemisphere hemi = new Hemisphere();
        hemi.setRadius(0.28F);
        sparkCfg.shape.setEnable(true);
        sparkCfg.shape.setShape(hemi);
        sparkCfg.colorOverLifetime.setEnable(true);
        sparkCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0xFF, t.coreRgb),
                t.argb(0xC2, t.midRgb),
                t.argb(0x00, t.deepRgb)
        )));
        sparkCfg.renderer.setRenderMode(ParticleRendererSetting.Mode.StretchedBillboard);
        sparkCfg.renderer.setVelocityScale(0.55F);
        sparkCfg.renderer.setLengthScale(2.5F);
        sparkCfg.renderer.setMaterials(List.of(additiveMat(TEX_SPARK, t, 1.25F)));
        enableFloorBounce(sparkCfg, 0.07F, 0.82F, 0.48F);
        ParticleEmitter sparks = new ParticleEmitter(sparkCfg);

        ParticleConfig emberCfg = new ParticleConfig();
        emberCfg.setLooping(false);
        emberCfg.setDuration(26);
        emberCfg.setSimulationSpace(ParticleConfig.Space.World);
        emberCfg.setStartLifetime(new RandomConstant(12, 22));
        emberCfg.setStartSpeed(new RandomConstant(0.14F, 0.40F));
        emberCfg.setStartSize(new NumberFunction3(new RandomConstant(0.14F, 0.28F), new RandomConstant(0.14F, 0.28F), NumberFunction.constant(0.20F)));
        emberCfg.setStartColor(NumberFunction.color(t.argb(0xCC, t.coreRgb)));
        emberCfg.setMaxParticles(24);
        emberCfg.emission.setEnable(true);
        emberCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst eb = new EmissionSetting.Burst();
        eb.time = 0.0F;
        eb.setCount(NumberFunction.constant(14));
        emberCfg.emission.setBursts(List.of(eb));
        Sphere es = new Sphere();
        es.setRadius(0.35F);
        emberCfg.shape.setEnable(true);
        emberCfg.shape.setShape(es);
        emberCfg.colorOverLifetime.setEnable(true);
        emberCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0xE0, t.coreRgb),
                t.argb(0x88, t.midRgb),
                t.argb(0x00, t.deepRgb)
        )));
        emberCfg.renderer.setMaterials(List.of(additiveMat(TEX_GLOW, t, 1.05F)));
        enableOrganicNoise(emberCfg, 0.045F, 1.8F);
        ParticleEmitter embers = new ParticleEmitter(emberCfg);

        LightObject light = new LightObject();
        light.config.setType(LightConfig.Type.Point);
        light.config.setLooping(false);
        light.config.setLifetime(11);
        light.config.setColor(NumberFunction.color(t.argb(0xFF, t.lightRgb)));
        light.config.setIntensity(NumberFunction.constant(1.75F));
        light.config.setRange(NumberFunction.constant(9.0F));

        FX fx = new FX();
        fx.getFxData().objects().addAll(new FXData(List.of(flash, sparks, embers, light)).objects());
        return fx;
    }

    /** Sky beams / Thunder Strike / Sanctuary Beam / Cathedral: real 3D BeamEmitter + grounded spinning Horizontal rune circle + rising Cone wisps. */
    private static FX buildPillarFx(Theme t) {
        // 1. Grounded HORIZONTAL floor glow pool anchoring the beam firmly to the ground!
        ParticleConfig floorCfg = new ParticleConfig();
        floorCfg.setLooping(false);
        floorCfg.setDuration(30);
        floorCfg.setSimulationSpace(ParticleConfig.Space.World);
        floorCfg.setStartLifetime(NumberFunction.constant(26));
        floorCfg.setStartSpeed(NumberFunction.constant(0.0F));
        floorCfg.setStartSize(new NumberFunction3(3.6F, 3.6F, 3.6F));
        floorCfg.setStartColor(NumberFunction.color(t.argb(0x70, t.midRgb)));
        floorCfg.setMaxParticles(2);
        floorCfg.emission.setEnable(true);
        floorCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst fgb = new EmissionSetting.Burst();
        fgb.time = 0.0F;
        fgb.setCount(NumberFunction.constant(1));
        floorCfg.emission.setBursts(List.of(fgb));
        floorCfg.colorOverLifetime.setEnable(true);
        floorCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0x80, t.coreRgb),
                t.argb(0x48, t.midRgb),
                t.argb(0x00, t.deepRgb)
        )));
        floorCfg.renderer.setRenderMode(ParticleRendererSetting.Mode.Horizontal);
        floorCfg.renderer.setMaterials(List.of(additiveMat(TEX_SOFT, t, 0.78F)));
        ParticleEmitter floorGlow = new ParticleEmitter(floorCfg);

        // 2. Real 3D vertical laser/lightning beam anchored straight down to ground!
        BeamConfig beamCfg = new BeamConfig();
        beamCfg.setLooping(false);
        beamCfg.setDuration(16);
        beamCfg.getEnd().set(0.0F, 14.0F, 0.0F);
        beamCfg.setWidth(linearCurve(0.0F, 1.25F, 1.15F, 0.08F));
        beamCfg.setColor(new Gradient(new GradientColor(
                t.argb(0xDC, t.coreRgb),
                t.argb(0x88, t.midRgb),
                t.argb(0x00, t.deepRgb)
        )));
        beamCfg.renderer.setMaterials(List.of(additiveMat(TEX_LASER, t, 1.12F)));
        BeamEmitter beam = new BeamEmitter(beamCfg);

        // 3. Grounded Horizontal spinning rune circle anchoring the beam to the floor!
        ParticleConfig runeCfg = new ParticleConfig();
        runeCfg.setLooping(false);
        runeCfg.setDuration(32);
        runeCfg.setSimulationSpace(ParticleConfig.Space.World);
        runeCfg.setStartLifetime(NumberFunction.constant(28));
        runeCfg.setStartSpeed(NumberFunction.constant(0.0F));
        runeCfg.setStartSize(new NumberFunction3(3.6F, 3.6F, 3.6F));
        runeCfg.setStartColor(NumberFunction.color(t.argb(0xA4, t.coreRgb)));
        runeCfg.setMaxParticles(2);
        runeCfg.emission.setEnable(true);
        runeCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst rb = new EmissionSetting.Burst();
        rb.time = 0.0F;
        rb.setCount(NumberFunction.constant(1));
        runeCfg.emission.setBursts(List.of(rb));
        runeCfg.rotationOverLifetime.setEnable(true);
        runeCfg.rotationOverLifetime.setRoll(NumberFunction.constant(1.2F));
        runeCfg.colorOverLifetime.setEnable(true);
        runeCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0xB4, t.coreRgb),
                t.argb(0x78, t.midRgb),
                t.argb(0x00, t.deepRgb)
        )));
        runeCfg.renderer.setRenderMode(ParticleRendererSetting.Mode.Horizontal);
        runeCfg.renderer.setMaterials(List.of(additiveMat(TEX_RUNE, t, 0.92F)));
        ParticleEmitter rune = new ParticleEmitter(runeCfg);

        // 4. Upward Cone erupting big streaks with organic noise
        ParticleConfig riseCfg = new ParticleConfig();
        riseCfg.setLooping(false);
        riseCfg.setDuration(34);
        riseCfg.setSimulationSpace(ParticleConfig.Space.World);
        riseCfg.setStartLifetime(new RandomConstant(16, 28));
        riseCfg.setStartSpeed(new RandomConstant(0.24F, 0.62F));
        riseCfg.setStartSize(new NumberFunction3(new RandomConstant(0.24F, 0.46F), new RandomConstant(0.24F, 0.46F), NumberFunction.constant(0.32F)));
        riseCfg.setStartColor(NumberFunction.color(t.argb(0xE0, t.coreRgb)));
        riseCfg.setMaxParticles(52);
        riseCfg.emission.setEnable(true);
        riseCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst riseB = new EmissionSetting.Burst();
        riseB.time = 0.0F;
        riseB.setCount(NumberFunction.constant(42));
        riseCfg.emission.setBursts(List.of(riseB));
        Cone cone = new Cone();
        cone.setRadius(1.05F);
        cone.setAngle(22.0F);
        riseCfg.shape.setEnable(true);
        riseCfg.shape.setShape(cone);
        riseCfg.shape.setRotation(new NumberFunction3(NumberFunction.constant(-90.0F), NumberFunction.constant(0.0F), NumberFunction.constant(0.0F)));
        riseCfg.colorOverLifetime.setEnable(true);
        riseCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0xEE, t.coreRgb),
                t.argb(0x98, t.midRgb),
                t.argb(0x00, t.deepRgb)
        )));
        riseCfg.renderer.setRenderMode(ParticleRendererSetting.Mode.StretchedBillboard);
        riseCfg.renderer.setVelocityScale(0.45F);
        riseCfg.renderer.setLengthScale(2.3F);
        riseCfg.renderer.setMaterials(List.of(additiveMat(TEX_SPARK, t, 1.15F)));
        enableOrganicNoise(riseCfg, 0.05F, 2.0F);
        ParticleEmitter rising = new ParticleEmitter(riseCfg);

        LightObject light = new LightObject();
        light.config.setType(LightConfig.Type.Point);
        light.config.setLooping(false);
        light.config.setLifetime(26);
        light.config.setColor(NumberFunction.color(t.argb(0xFF, t.lightRgb)));
        light.config.setIntensity(NumberFunction.constant(2.6F));
        light.config.setRange(NumberFunction.constant(14.0F));

        FX fx = new FX();
        fx.getFxData().objects().addAll(new FXData(List.of(floorGlow, beam, rune, rising, light)).objects());
        return fx;
    }

    /** Grounded spinning Horizontal rune circle (`rune_circle.png`) + delicate rising Circle motes (anchors ground skills!). */
    private static FX buildGroundRuneFx(Theme t) {
        ParticleConfig runeCfg = new ParticleConfig();
        runeCfg.setLooping(false);
        runeCfg.setDuration(28);
        runeCfg.setSimulationSpace(ParticleConfig.Space.World);
        runeCfg.setStartLifetime(NumberFunction.constant(22));
        runeCfg.setStartSpeed(NumberFunction.constant(0.0F));
        runeCfg.setStartSize(new NumberFunction3(2.8F, 2.8F, 2.8F));
        runeCfg.setStartColor(NumberFunction.color(t.argb(0x88, t.coreRgb)));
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
                t.argb(0x90, t.coreRgb),
                t.argb(0x5A, t.midRgb),
                t.argb(0x00, t.deepRgb)
        )));
        runeCfg.renderer.setRenderMode(ParticleRendererSetting.Mode.Horizontal);
        runeCfg.renderer.setMaterials(List.of(additiveMat(TEX_RUNE, t, 0.80F)));
        ParticleEmitter rune = new ParticleEmitter(runeCfg);

        ParticleConfig rimCfg = new ParticleConfig();
        rimCfg.setLooping(false);
        rimCfg.setDuration(26);
        rimCfg.setSimulationSpace(ParticleConfig.Space.World);
        rimCfg.setStartLifetime(new RandomConstant(12, 20));
        rimCfg.setStartSpeed(new RandomConstant(0.04F, 0.12F));
        rimCfg.setStartSize(new NumberFunction3(new RandomConstant(0.07F, 0.14F), new RandomConstant(0.07F, 0.14F), NumberFunction.constant(0.10F)));
        rimCfg.setStartColor(NumberFunction.color(t.argb(0xBA, t.coreRgb)));
        rimCfg.setMaxParticles(24);
        rimCfg.emission.setEnable(true);
        rimCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst mb = new EmissionSetting.Burst();
        mb.time = 0.0F;
        mb.setCount(NumberFunction.constant(14));
        rimCfg.emission.setBursts(List.of(mb));
        Circle circle = new Circle();
        circle.setRadius(1.25F);
        circle.setRadiusThickness(0.15F);
        rimCfg.shape.setEnable(true);
        rimCfg.shape.setShape(circle);
        rimCfg.colorOverLifetime.setEnable(true);
        rimCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0xC8, t.coreRgb),
                t.argb(0x64, t.midRgb),
                t.argb(0x00, t.deepRgb)
        )));
        rimCfg.renderer.setMaterials(List.of(additiveMat(TEX_SOFT, t, 0.85F)));
        enableOrganicNoise(rimCfg, 0.03F, 1.6F);
        ParticleEmitter rimMotes = new ParticleEmitter(rimCfg);

        LightObject light = new LightObject();
        light.config.setType(LightConfig.Type.Point);
        light.config.setLooping(false);
        light.config.setLifetime(20);
        light.config.setColor(NumberFunction.color(t.argb(0xFF, t.lightRgb)));
        light.config.setIntensity(NumberFunction.constant(1.45F));
        light.config.setRange(NumberFunction.constant(8.5F));

        FX fx = new FX();
        fx.getFxData().objects().addAll(new FXData(List.of(rune, rimMotes, light)).objects());
        return fx;
    }

    /** Inward-converging StretchedBillboard energy streaks + spinning `flow_swirl.png` (NO ring.png!). */
    private static FX buildChargeFx(Theme t) {
        ParticleConfig swirlCfg = new ParticleConfig();
        swirlCfg.setLooping(false);
        swirlCfg.setDuration(22);
        swirlCfg.setSimulationSpace(ParticleConfig.Space.World);
        swirlCfg.setStartLifetime(NumberFunction.constant(16));
        swirlCfg.setStartSpeed(NumberFunction.constant(0.0F));
        swirlCfg.setStartSize(new NumberFunction3(2.1F, 2.1F, 2.1F));
        swirlCfg.setStartColor(NumberFunction.color(t.argb(0x6E, t.coreRgb)));
        swirlCfg.setMaxParticles(2);
        swirlCfg.emission.setEnable(true);
        swirlCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst cb = new EmissionSetting.Burst();
        cb.time = 0.0F;
        cb.setCount(NumberFunction.constant(1));
        swirlCfg.emission.setBursts(List.of(cb));
        swirlCfg.rotationOverLifetime.setEnable(true);
        swirlCfg.rotationOverLifetime.setRoll(NumberFunction.constant(4.5F));
        swirlCfg.sizeOverLifetime.setEnable(true);
        Curve shrink = linearCurve(0.0F, 2.2F, 1.35F, 0.30F);
        swirlCfg.sizeOverLifetime.setSize(new NumberFunction3(shrink, shrink, shrink));
        swirlCfg.colorOverLifetime.setEnable(true);
        swirlCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0x28, t.deepRgb),
                t.argb(0x70, t.midRgb),
                t.argb(0x90, t.coreRgb)
        )));
        swirlCfg.renderer.setRenderMode(ParticleRendererSetting.Mode.Horizontal);
        swirlCfg.renderer.setMaterials(List.of(additiveMat(TEX_SWIRL, t, 0.82F)));
        ParticleEmitter swirl = new ParticleEmitter(swirlCfg);

        ParticleConfig pullCfg = new ParticleConfig();
        pullCfg.setLooping(false);
        pullCfg.setDuration(22);
        pullCfg.setSimulationSpace(ParticleConfig.Space.World);
        pullCfg.setStartLifetime(new RandomConstant(10, 16));
        pullCfg.setStartSpeed(new RandomConstant(-0.34F, -0.18F));
        pullCfg.setStartSize(new NumberFunction3(new RandomConstant(0.09F, 0.18F), new RandomConstant(0.09F, 0.18F), NumberFunction.constant(0.14F)));
        pullCfg.setStartColor(NumberFunction.color(t.argb(0xD8, t.coreRgb)));
        pullCfg.setMaxParticles(32);
        pullCfg.emission.setEnable(true);
        pullCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst ob = new EmissionSetting.Burst();
        ob.time = 0.0F;
        ob.setCount(NumberFunction.constant(22));
        pullCfg.emission.setBursts(List.of(ob));
        Sphere shape = new Sphere();
        shape.setRadius(1.75F);
        pullCfg.shape.setEnable(true);
        pullCfg.shape.setShape(shape);
        pullCfg.colorOverLifetime.setEnable(true);
        pullCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0x38, t.deepRgb),
                t.argb(0xC2, t.midRgb),
                t.argb(0xE8, t.coreRgb)
        )));
        pullCfg.renderer.setRenderMode(ParticleRendererSetting.Mode.StretchedBillboard);
        pullCfg.renderer.setVelocityScale(0.45F);
        pullCfg.renderer.setLengthScale(1.8F);
        pullCfg.renderer.setMaterials(List.of(additiveMat(TEX_SPARK, t, 1.0F)));
        ParticleEmitter gather = new ParticleEmitter(pullCfg);

        LightObject light = new LightObject();
        light.config.setType(LightConfig.Type.Point);
        light.config.setLooping(false);
        light.config.setLifetime(18);
        light.config.setColor(NumberFunction.color(t.argb(0xFF, t.lightRgb)));
        light.config.setIntensity(NumberFunction.constant(1.65F));
        light.config.setRange(NumberFunction.constant(9.0F));

        FX fx = new FX();
        fx.getFxData().objects().addAll(new FXData(List.of(swirl, gather, light)).objects());
        return fx;
    }

    /** Subtle on-activation buff aura: organic Noise-turbulent rising motes around caster (no rings!). */
    private static FX buildBuffAuraFx(Theme t) {
        ParticleConfig moteCfg = new ParticleConfig();
        moteCfg.setLooping(false);
        moteCfg.setDuration(24);
        moteCfg.setSimulationSpace(ParticleConfig.Space.World);
        moteCfg.setStartLifetime(new RandomConstant(14, 24));
        moteCfg.setStartSpeed(new RandomConstant(0.03F, 0.08F));
        moteCfg.setStartSize(new NumberFunction3(new RandomConstant(0.08F, 0.16F), new RandomConstant(0.08F, 0.16F), NumberFunction.constant(0.12F)));
        moteCfg.setGravityModifier(NumberFunction.constant(-0.08F));
        moteCfg.setStartColor(NumberFunction.color(t.argb(0xAA, t.coreRgb)));
        moteCfg.setMaxParticles(20);
        moteCfg.emission.setEnable(true);
        moteCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst mb = new EmissionSetting.Burst();
        mb.time = 0.0F;
        mb.setCount(NumberFunction.constant(12));
        moteCfg.emission.setBursts(List.of(mb));
        Circle c = new Circle();
        c.setRadius(0.75F);
        moteCfg.shape.setEnable(true);
        moteCfg.shape.setShape(c);
        moteCfg.colorOverLifetime.setEnable(true);
        moteCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0xC2, t.coreRgb),
                t.argb(0x64, t.midRgb),
                t.argb(0x00, t.deepRgb)
        )));
        moteCfg.renderer.setMaterials(List.of(additiveMat(TEX_SOFT, t, 0.80F)));
        enableOrganicNoise(moteCfg, 0.04F, 1.8F);
        ParticleEmitter motes = new ParticleEmitter(moteCfg);

        LightObject light = new LightObject();
        light.config.setType(LightConfig.Type.Point);
        light.config.setLooping(false);
        light.config.setLifetime(18);
        light.config.setColor(NumberFunction.color(t.argb(0xFF, t.lightRgb)));
        light.config.setIntensity(NumberFunction.constant(1.15F));
        light.config.setRange(NumberFunction.constant(6.5F));

        FX fx = new FX();
        fx.getFxData().objects().addAll(new FXData(List.of(motes, light)).objects());
        return fx;
    }

    /** Delicate organic swirl + ambient motes for orbiting orbs, grimoires, and frost cages. */
    private static FX buildAuraFx(Theme t) {
        ParticleConfig moteCfg = new ParticleConfig();
        moteCfg.setLooping(false);
        moteCfg.setDuration(24);
        moteCfg.setSimulationSpace(ParticleConfig.Space.World);
        moteCfg.setStartLifetime(new RandomConstant(14, 24));
        moteCfg.setStartSpeed(new RandomConstant(0.04F, 0.12F));
        moteCfg.setStartSize(new NumberFunction3(new RandomConstant(0.08F, 0.18F), new RandomConstant(0.08F, 0.18F), NumberFunction.constant(0.12F)));
        moteCfg.setStartColor(NumberFunction.color(t.argb(0x98, t.coreRgb)));
        moteCfg.setMaxParticles(20);
        moteCfg.emission.setEnable(true);
        moteCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst mb = new EmissionSetting.Burst();
        mb.time = 0.0F;
        mb.setCount(NumberFunction.constant(10));
        moteCfg.emission.setBursts(List.of(mb));
        Sphere shape = new Sphere();
        shape.setRadius(0.85F);
        moteCfg.shape.setEnable(true);
        moteCfg.shape.setShape(shape);
        moteCfg.colorOverLifetime.setEnable(true);
        moteCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0xB8, t.coreRgb),
                t.argb(0x5E, t.midRgb),
                t.argb(0x00, t.deepRgb)
        )));
        moteCfg.renderer.setMaterials(List.of(additiveMat(TEX_SOFT, t, 0.78F)));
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

        // Explicit Photon VFX commands sent directly by server managers: "ma_vfx/photon_<archetype>_<theme>"
        if (modelPath.startsWith("ma_vfx/photon_")) {
            handleDirectPhotonCommand(modelPath.substring("ma_vfx/photon_".length()), effectKey, x, y, z, followEntityId);
            return;
        }

        // Fireball & its explosion use the dedicated PhotonFireballVfx tuning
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

        // Skip secondary flipbook layers on multi-bolt thunder_strike so lights don't triple-stack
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
            } else if ("divine_sigil".equals(animation) || "bell_spawn".equals(animation)) {
                spawnOneShot(Theme.HOLY, Archetype.RUNE_RING, x, y + 0.05D, z, followEntityId, true);
            } else if ("on".equals(animation) && modelPath.contains("divine_revelation")) {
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
        double initY = floorAnchor && followEntityId >= 0 ? y : y;
        runtime.getRoot().updatePos(new Vector3f((float) x, (float) initY, (float) z));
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
