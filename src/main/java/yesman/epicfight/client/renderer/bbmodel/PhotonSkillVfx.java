package yesman.epicfight.client.renderer.bbmodel;

import com.lowdragmc.lowdraglib2.math.GradientColor;
import com.lowdragmc.lowdraglib2.math.HDRColor;
import com.lowdragmc.photon.client.fx.FX;
import com.lowdragmc.photon.client.fx.FXData;
import com.lowdragmc.photon.client.fx.FXRuntime;
import com.lowdragmc.photon.client.fx.IEffectExecutor;
import com.lowdragmc.photon.client.gameobject.IFXObject;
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
import com.lowdragmc.photon.client.gameobject.emitter.data.shape.Sphere;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleConfig;
import com.lowdragmc.photon.client.gameobject.emitter.particle.ParticleEmitter;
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

/**
 * Unified Photon 2 VFX engine for ALL 6 MMO skill packs (Mage, Cleric, Archer, Warrior, Vampire, Martial Artist).
 * - Exact zero-white-out HDR / alpha / curve budget calibrated on Fireball
 * - Per-projectile TailSpec sized & colored to match each .bbmodel's actual dimensions
 * - Dedicated archetypes for BURST, SLASH_SPARK, PILLAR, AURA, RING, CHARGE, and BUFF_AURA
 *   so ALL vanilla Minecraft Dust/Flame/Snowflake/Smoke/EndRod particles are replaced cleanly by Photon 2.
 */
public final class PhotonSkillVfx {
    private static final ResourceLocation TEX_GLOW = ResourceLocation.fromNamespaceAndPath("photon", "textures/kila/glow.png");
    private static final ResourceLocation TEX_RIBBON = ResourceLocation.fromNamespaceAndPath("photon", "textures/kila/gradient_linear.png");
    private static final ResourceLocation TEX_RING = ResourceLocation.fromNamespaceAndPath("photon", "textures/kila/ring.png");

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
        GLACIAL_SPIKE(Theme.ICE, 0.22F, 12, 0.58F, 0.11F, 1.6F),
        METEOR(Theme.FIRE, 0.68F, 18, 1.85F, 0.20F, 3.2F),
        FIREBLAST_BEAM(Theme.FIRE, 0.58F, 14, 1.40F, 0.18F, 2.8F),
        HOLY_WAVE(Theme.HOLY, 0.52F, 14, 1.15F, 0.15F, 2.2F),
        CROSS_WAVE(Theme.HOLY, 0.46F, 14, 1.05F, 0.15F, 2.1F),
        ARROW_EMERALD(Theme.EMERALD, 0.09F, 10, 0.34F, 0.08F, 1.15F),
        ARROW_FIRE(Theme.FIRE, 0.13F, 12, 0.42F, 0.10F, 1.45F),
        SHOT_OF_DESTRUCTION(Theme.FIRE, 0.42F, 16, 1.25F, 0.16F, 2.4F),
        BLOOD_NEEDLE(Theme.BLOOD, 0.07F, 9, 0.28F, 0.07F, 1.05F),
        DEFAULT_ARCANE(Theme.ARCANE, 0.22F, 12, 0.60F, 0.11F, 1.5F);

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
        BURST,
        SLASH_SPARK,
        PILLAR,
        AURA,
        RING,
        CHARGE,
        BUFF_AURA
    }

    private static final Map<Theme, EnumMap<Archetype, FX>> CACHE = new EnumMap<>(Theme.class);
    private static final Map<TailSpec, FX> TAIL_CACHE = new EnumMap<>(TailSpec.class);
    private static final Map<String, FXRuntime> ACTIVE_FLIGHTS = new ConcurrentHashMap<>();

    private PhotonSkillVfx() {}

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
            case AURA -> buildAuraFx(theme);
            case RING -> buildRingFx(theme);
            case CHARGE -> buildChargeFx(theme);
            case BUFF_AURA -> buildBuffAuraFx(theme);
        });
    }

    /** Per-projectile sleek tapered ribbon + soft core glow + motes + dynamic light matched to model size. */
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
        ribbonCfg.renderer.setMaterials(List.of(additiveMat(TEX_RIBBON, t, 1.04F)));
        TrailEmitter ribbon = new TrailEmitter(ribbonCfg);

        ParticleConfig glowCfg = new ParticleConfig();
        glowCfg.setLooping(true);
        glowCfg.setDuration(100);
        glowCfg.setSimulationSpace(ParticleConfig.Space.World);
        glowCfg.setStartLifetime(new RandomConstant(4, 7));
        glowCfg.setStartSpeed(NumberFunction.constant(0.02F));
        glowCfg.setStartSize(new NumberFunction3(spec.glowSize, spec.glowSize, spec.glowSize));
        glowCfg.setStartColor(NumberFunction.color(t.argb(0x46, t.midRgb)));
        glowCfg.setMaxParticles(12);
        glowCfg.emission.setEnable(true);
        glowCfg.emission.setEmissionRate(NumberFunction.constant(0.55F));
        glowCfg.colorOverLifetime.setEnable(true);
        glowCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0x56, t.coreRgb),
                t.argb(0x34, t.midRgb),
                t.argb(0x00, t.deepRgb)
        )));
        glowCfg.sizeOverLifetime.setEnable(true);
        glowCfg.sizeOverLifetime.setSize(new NumberFunction3(0.75F, 0.75F, 0.75F));
        glowCfg.renderer.setMaterials(List.of(additiveMat(TEX_GLOW, t, 0.90F)));
        ParticleEmitter glow = new ParticleEmitter(glowCfg);

        ParticleConfig sparkCfg = new ParticleConfig();
        sparkCfg.setLooping(true);
        sparkCfg.setDuration(100);
        sparkCfg.setSimulationSpace(ParticleConfig.Space.World);
        sparkCfg.setStartLifetime(new RandomConstant(8, 15));
        sparkCfg.setStartSpeed(new RandomConstant(0.04F, 0.14F));
        float minS = spec.sparkSize * 0.75F;
        float maxS = spec.sparkSize * 1.25F;
        sparkCfg.setStartSize(new NumberFunction3(new RandomConstant(minS, maxS), new RandomConstant(minS, maxS), NumberFunction.constant(spec.sparkSize)));
        sparkCfg.setGravityModifier(NumberFunction.constant(t == Theme.HOLY || t == Theme.EMERALD ? 0.08F : 0.16F));
        sparkCfg.setStartColor(NumberFunction.color(t.argb(0xE0, t.coreRgb)));
        sparkCfg.setMaxParticles(64);
        sparkCfg.emission.setEnable(true);
        sparkCfg.emission.setEmissionRate(NumberFunction.constant(spec == TailSpec.METEOR || spec == TailSpec.SHOT_OF_DESTRUCTION ? 3.5F : 2.0F));
        Sphere sparkShape = new Sphere();
        sparkShape.setRadius(Math.max(0.12F, spec.headWidth * 0.75F));
        sparkCfg.shape.setEnable(true);
        sparkCfg.shape.setShape(sparkShape);
        sparkCfg.colorOverLifetime.setEnable(true);
        sparkCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0xEE, t.coreRgb),
                t.argb(0xB8, t.midRgb),
                t.argb(0x00, t.deepRgb)
        )));
        sparkCfg.renderer.setMaterials(List.of(additiveMat(TEX_GLOW, t, 1.32F)));
        ParticleEmitter sparks = new ParticleEmitter(sparkCfg);

        LightObject light = new LightObject();
        light.config.setType(LightConfig.Type.Point);
        light.config.setLooping(true);
        light.config.setLifetime(100);
        light.config.setColor(NumberFunction.color(t.argb(0xFF, t.lightRgb)));
        light.config.setIntensity(NumberFunction.constant(spec.lightIntensity));
        light.config.setRange(NumberFunction.constant(Math.max(5.5F, spec.lightIntensity * 4.5F)));

        FX fx = new FX();
        fx.getFxData().objects().addAll(new FXData(List.of(ribbon, glow, sparks, light)).objects());
        return fx;
    }

    /** Radiant outward explosion: soft core flash + shockwave ring + 18 light orbs + 70 sparks + flash light. */
    private static FX buildBurstFx(Theme t) {
        ParticleConfig flashCfg = new ParticleConfig();
        flashCfg.setLooping(false);
        flashCfg.setDuration(20);
        flashCfg.setSimulationSpace(ParticleConfig.Space.World);
        flashCfg.setStartLifetime(NumberFunction.constant(11));
        flashCfg.setStartSpeed(NumberFunction.constant(0.0F));
        flashCfg.setStartSize(new NumberFunction3(1.5F, 1.5F, 1.5F));
        flashCfg.setStartColor(NumberFunction.color(t.argb(0x90, t.coreRgb)));
        flashCfg.setMaxParticles(4);
        flashCfg.emission.setEnable(true);
        flashCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst flashBurst = new EmissionSetting.Burst();
        flashBurst.time = 0.0F;
        flashBurst.setCount(NumberFunction.constant(1));
        flashCfg.emission.setBursts(List.of(flashBurst));
        flashCfg.sizeOverLifetime.setEnable(true);
        Curve flashExpand = linearCurve(0.0F, 3.8F, 0.6F, 3.4F);
        flashCfg.sizeOverLifetime.setSize(new NumberFunction3(flashExpand, flashExpand, flashExpand));
        flashCfg.colorOverLifetime.setEnable(true);
        flashCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0x90, t.coreRgb),
                t.argb(0x5E, t.midRgb),
                t.argb(0x00, t.deepRgb)
        )));
        flashCfg.renderer.setMaterials(List.of(additiveMat(TEX_GLOW, t, 0.76F)));
        ParticleEmitter flash = new ParticleEmitter(flashCfg);

        ParticleConfig ringCfg = new ParticleConfig();
        ringCfg.setLooping(false);
        ringCfg.setDuration(20);
        ringCfg.setSimulationSpace(ParticleConfig.Space.World);
        ringCfg.setStartLifetime(NumberFunction.constant(12));
        ringCfg.setStartSpeed(NumberFunction.constant(0.0F));
        ringCfg.setStartSize(new NumberFunction3(0.95F, 0.95F, 0.95F));
        ringCfg.setStartColor(NumberFunction.color(t.argb(0xA6, t.coreRgb)));
        ringCfg.setMaxParticles(4);
        ringCfg.emission.setEnable(true);
        ringCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst ringBurst = new EmissionSetting.Burst();
        ringBurst.time = 0.0F;
        ringBurst.setCount(NumberFunction.constant(1));
        ringCfg.emission.setBursts(List.of(ringBurst));
        ringCfg.sizeOverLifetime.setEnable(true);
        Curve ringExpand = linearCurve(0.0F, 6.2F, 0.75F, 5.4F);
        ringCfg.sizeOverLifetime.setSize(new NumberFunction3(ringExpand, ringExpand, ringExpand));
        ringCfg.colorOverLifetime.setEnable(true);
        ringCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0xA6, t.coreRgb),
                t.argb(0x52, t.midRgb),
                t.argb(0x00, 0x000000)
        )));
        ringCfg.renderer.setMaterials(List.of(additiveMat(TEX_RING, t, 0.86F)));
        ParticleEmitter shockwave = new ParticleEmitter(ringCfg);

        ParticleConfig haloCfg = new ParticleConfig();
        haloCfg.setLooping(false);
        haloCfg.setDuration(28);
        haloCfg.setSimulationSpace(ParticleConfig.Space.World);
        haloCfg.setStartLifetime(new RandomConstant(11, 20));
        haloCfg.setStartSpeed(new RandomConstant(0.24F, 0.80F));
        haloCfg.setStartSize(new NumberFunction3(new RandomConstant(0.48F, 0.98F), new RandomConstant(0.48F, 0.98F), NumberFunction.constant(0.75F)));
        haloCfg.setStartColor(NumberFunction.color(t.argb(0x70, t.midRgb)));
        haloCfg.setMaxParticles(28);
        haloCfg.emission.setEnable(true);
        haloCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst haloBurst = new EmissionSetting.Burst();
        haloBurst.time = 0.0F;
        haloBurst.setCount(NumberFunction.constant(18));
        haloCfg.emission.setBursts(List.of(haloBurst));
        Sphere haloShape = new Sphere();
        haloShape.setRadius(0.22F);
        haloCfg.shape.setEnable(true);
        haloCfg.shape.setShape(haloShape);
        haloCfg.sizeOverLifetime.setEnable(true);
        Curve orbShrink = linearCurve(0.0F, 1.4F, 1.25F, 0.15F);
        haloCfg.sizeOverLifetime.setSize(new NumberFunction3(orbShrink, orbShrink, orbShrink));
        haloCfg.colorOverLifetime.setEnable(true);
        haloCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0x72, t.coreRgb),
                t.argb(0x42, t.midRgb),
                t.argb(0x00, t.deepRgb)
        )));
        haloCfg.renderer.setMaterials(List.of(additiveMat(TEX_GLOW, t, 0.66F)));
        ParticleEmitter halos = new ParticleEmitter(haloCfg);

        ParticleConfig sparkCfg = new ParticleConfig();
        sparkCfg.setLooping(false);
        sparkCfg.setDuration(38);
        sparkCfg.setSimulationSpace(ParticleConfig.Space.World);
        sparkCfg.setStartLifetime(new RandomConstant(16, 30));
        sparkCfg.setStartSpeed(new RandomConstant(0.42F, 1.08F));
        sparkCfg.setStartSize(new NumberFunction3(new RandomConstant(0.09F, 0.20F), new RandomConstant(0.09F, 0.20F), NumberFunction.constant(0.14F)));
        sparkCfg.setGravityModifier(NumberFunction.constant(t == Theme.HOLY || t == Theme.ARCANE || t == Theme.HEAL ? 0.15F : 0.42F));
        sparkCfg.setStartColor(NumberFunction.color(t.argb(0xE8, t.coreRgb)));
        sparkCfg.setMaxParticles(90);
        sparkCfg.emission.setEnable(true);
        sparkCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst sparkBurst = new EmissionSetting.Burst();
        sparkBurst.time = 0.0F;
        sparkBurst.setCount(NumberFunction.constant(70));
        sparkCfg.emission.setBursts(List.of(sparkBurst));
        Sphere sparkShape = new Sphere();
        sparkShape.setRadius(0.24F);
        sparkCfg.shape.setEnable(true);
        sparkCfg.shape.setShape(sparkShape);
        sparkCfg.colorOverLifetime.setEnable(true);
        sparkCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0xEE, t.coreRgb),
                t.argb(0xBB, t.midRgb),
                t.argb(0x00, t.deepRgb)
        )));
        sparkCfg.renderer.setMaterials(List.of(additiveMat(TEX_GLOW, t, 1.05F)));
        ParticleEmitter sparks = new ParticleEmitter(sparkCfg);

        LightObject light = new LightObject();
        light.config.setType(LightConfig.Type.Point);
        light.config.setLooping(false);
        light.config.setLifetime(20);
        light.config.setColor(NumberFunction.color(t.argb(0xFF, t.lightRgb)));
        light.config.setIntensity(NumberFunction.constant(2.35F));
        light.config.setRange(NumberFunction.constant(14.0F));

        FX fx = new FX();
        fx.getFxData().objects().addAll(new FXData(List.of(flash, shockwave, halos, sparks, light)).objects());
        return fx;
    }

    /** Crisp melee/slash/kick spark burst + soft flash + light (keeps rapid combos readable & punchy). */
    private static FX buildSlashSparkFx(Theme t) {
        ParticleConfig flashCfg = new ParticleConfig();
        flashCfg.setLooping(false);
        flashCfg.setDuration(12);
        flashCfg.setSimulationSpace(ParticleConfig.Space.World);
        flashCfg.setStartLifetime(NumberFunction.constant(7));
        flashCfg.setStartSpeed(NumberFunction.constant(0.0F));
        flashCfg.setStartSize(new NumberFunction3(0.95F, 0.95F, 0.95F));
        flashCfg.setStartColor(NumberFunction.color(t.argb(0x70, t.coreRgb)));
        flashCfg.setMaxParticles(4);
        flashCfg.emission.setEnable(true);
        flashCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst fb = new EmissionSetting.Burst();
        fb.time = 0.0F;
        fb.setCount(NumberFunction.constant(1));
        flashCfg.emission.setBursts(List.of(fb));
        flashCfg.sizeOverLifetime.setEnable(true);
        Curve fExp = linearCurve(0.0F, 2.2F, 0.65F, 1.9F);
        flashCfg.sizeOverLifetime.setSize(new NumberFunction3(fExp, fExp, fExp));
        flashCfg.colorOverLifetime.setEnable(true);
        flashCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0x78, t.coreRgb),
                t.argb(0x44, t.midRgb),
                t.argb(0x00, t.deepRgb)
        )));
        flashCfg.renderer.setMaterials(List.of(additiveMat(TEX_GLOW, t, 0.72F)));
        ParticleEmitter flash = new ParticleEmitter(flashCfg);

        ParticleConfig sparkCfg = new ParticleConfig();
        sparkCfg.setLooping(false);
        sparkCfg.setDuration(24);
        sparkCfg.setSimulationSpace(ParticleConfig.Space.World);
        sparkCfg.setStartLifetime(new RandomConstant(10, 20));
        sparkCfg.setStartSpeed(new RandomConstant(0.28F, 0.76F));
        sparkCfg.setStartSize(new NumberFunction3(new RandomConstant(0.08F, 0.16F), new RandomConstant(0.08F, 0.16F), NumberFunction.constant(0.12F)));
        sparkCfg.setGravityModifier(NumberFunction.constant(0.32F));
        sparkCfg.setStartColor(NumberFunction.color(t.argb(0xE0, t.coreRgb)));
        sparkCfg.setMaxParticles(40);
        sparkCfg.emission.setEnable(true);
        sparkCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst sb = new EmissionSetting.Burst();
        sb.time = 0.0F;
        sb.setCount(NumberFunction.constant(28));
        sparkCfg.emission.setBursts(List.of(sb));
        Sphere shape = new Sphere();
        shape.setRadius(0.28F);
        sparkCfg.shape.setEnable(true);
        sparkCfg.shape.setShape(shape);
        sparkCfg.colorOverLifetime.setEnable(true);
        sparkCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0xEE, t.coreRgb),
                t.argb(0xAA, t.midRgb),
                t.argb(0x00, t.deepRgb)
        )));
        sparkCfg.renderer.setMaterials(List.of(additiveMat(TEX_GLOW, t, 1.02F)));
        ParticleEmitter sparks = new ParticleEmitter(sparkCfg);

        LightObject light = new LightObject();
        light.config.setType(LightConfig.Type.Point);
        light.config.setLooping(false);
        light.config.setLifetime(10);
        light.config.setColor(NumberFunction.color(t.argb(0xFF, t.lightRgb)));
        light.config.setIntensity(NumberFunction.constant(1.45F));
        light.config.setRange(NumberFunction.constant(8.5F));

        FX fx = new FX();
        fx.getFxData().objects().addAll(new FXData(List.of(flash, sparks, light)).objects());
        return fx;
    }

    /** Vertical rising radiant motes + expanding shockwave ring + pillar glow light. */
    private static FX buildPillarFx(Theme t) {
        ParticleConfig ringCfg = new ParticleConfig();
        ringCfg.setLooping(false);
        ringCfg.setDuration(24);
        ringCfg.setSimulationSpace(ParticleConfig.Space.World);
        ringCfg.setStartLifetime(NumberFunction.constant(16));
        ringCfg.setStartSpeed(NumberFunction.constant(0.0F));
        ringCfg.setStartSize(new NumberFunction3(1.1F, 1.1F, 1.1F));
        ringCfg.setStartColor(NumberFunction.color(t.argb(0x9E, t.coreRgb)));
        ringCfg.setMaxParticles(4);
        ringCfg.emission.setEnable(true);
        ringCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst rb = new EmissionSetting.Burst();
        rb.time = 0.0F;
        rb.setCount(NumberFunction.constant(1));
        ringCfg.emission.setBursts(List.of(rb));
        ringCfg.sizeOverLifetime.setEnable(true);
        Curve rExp = linearCurve(0.0F, 5.5F, 0.7F, 4.8F);
        ringCfg.sizeOverLifetime.setSize(new NumberFunction3(rExp, rExp, rExp));
        ringCfg.colorOverLifetime.setEnable(true);
        ringCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0x9E, t.coreRgb),
                t.argb(0x52, t.midRgb),
                t.argb(0x00, 0x000000)
        )));
        ringCfg.renderer.setMaterials(List.of(additiveMat(TEX_RING, t, 0.84F)));
        ParticleEmitter ring = new ParticleEmitter(ringCfg);

        ParticleConfig riseCfg = new ParticleConfig();
        riseCfg.setLooping(false);
        riseCfg.setDuration(36);
        riseCfg.setSimulationSpace(ParticleConfig.Space.World);
        riseCfg.setStartLifetime(new RandomConstant(16, 30));
        riseCfg.setStartSpeed(new RandomConstant(0.08F, 0.28F));
        riseCfg.setStartSize(new NumberFunction3(new RandomConstant(0.12F, 0.28F), new RandomConstant(0.12F, 0.28F), NumberFunction.constant(0.20F)));
        riseCfg.setGravityModifier(NumberFunction.constant(-0.22F));
        riseCfg.setStartColor(NumberFunction.color(t.argb(0xCC, t.coreRgb)));
        riseCfg.setMaxParticles(56);
        riseCfg.emission.setEnable(true);
        riseCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst riseB = new EmissionSetting.Burst();
        riseB.time = 0.0F;
        riseB.setCount(NumberFunction.constant(36));
        riseCfg.emission.setBursts(List.of(riseB));
        Sphere shape = new Sphere();
        shape.setRadius(1.25F);
        riseCfg.shape.setEnable(true);
        riseCfg.shape.setShape(shape);
        riseCfg.colorOverLifetime.setEnable(true);
        riseCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0xDD, t.coreRgb),
                t.argb(0x88, t.midRgb),
                t.argb(0x00, t.deepRgb)
        )));
        riseCfg.renderer.setMaterials(List.of(additiveMat(TEX_GLOW, t, 0.96F)));
        ParticleEmitter rising = new ParticleEmitter(riseCfg);

        LightObject light = new LightObject();
        light.config.setType(LightConfig.Type.Point);
        light.config.setLooping(false);
        light.config.setLifetime(26);
        light.config.setColor(NumberFunction.color(t.argb(0xFF, t.lightRgb)));
        light.config.setIntensity(NumberFunction.constant(2.25F));
        light.config.setRange(NumberFunction.constant(13.0F));

        FX fx = new FX();
        fx.getFxData().objects().addAll(new FXData(List.of(ring, rising, light)).objects());
        return fx;
    }

    /** Gentle ambient aura motes + soft light for shields, circles, buffs, and ambient casts. */
    private static FX buildAuraFx(Theme t) {
        ParticleConfig moteCfg = new ParticleConfig();
        moteCfg.setLooping(false);
        moteCfg.setDuration(26);
        moteCfg.setSimulationSpace(ParticleConfig.Space.World);
        moteCfg.setStartLifetime(new RandomConstant(16, 26));
        moteCfg.setStartSpeed(new RandomConstant(0.05F, 0.16F));
        moteCfg.setStartSize(new NumberFunction3(new RandomConstant(0.10F, 0.22F), new RandomConstant(0.10F, 0.22F), NumberFunction.constant(0.15F)));
        moteCfg.setGravityModifier(NumberFunction.constant(-0.10F));
        moteCfg.setStartColor(NumberFunction.color(t.argb(0xB8, t.coreRgb)));
        moteCfg.setMaxParticles(32);
        moteCfg.emission.setEnable(true);
        moteCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst mb = new EmissionSetting.Burst();
        mb.time = 0.0F;
        mb.setCount(NumberFunction.constant(16));
        moteCfg.emission.setBursts(List.of(mb));
        Sphere shape = new Sphere();
        shape.setRadius(0.95F);
        moteCfg.shape.setEnable(true);
        moteCfg.shape.setShape(shape);
        moteCfg.colorOverLifetime.setEnable(true);
        moteCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0xCC, t.coreRgb),
                t.argb(0x70, t.midRgb),
                t.argb(0x00, t.deepRgb)
        )));
        moteCfg.renderer.setMaterials(List.of(additiveMat(TEX_GLOW, t, 0.88F)));
        ParticleEmitter motes = new ParticleEmitter(moteCfg);

        LightObject light = new LightObject();
        light.config.setType(LightConfig.Type.Point);
        light.config.setLooping(false);
        light.config.setLifetime(24);
        light.config.setColor(NumberFunction.color(t.argb(0xFF, t.lightRgb)));
        light.config.setIntensity(NumberFunction.constant(1.55F));
        light.config.setRange(NumberFunction.constant(9.0F));

        FX fx = new FX();
        fx.getFxData().objects().addAll(new FXData(List.of(motes, light)).objects());
        return fx;
    }

    /** Clean expanding luminous ring (replaces vanilla Dust particle rings on ground/shields/warnings). */
    private static FX buildRingFx(Theme t) {
        ParticleConfig ringCfg = new ParticleConfig();
        ringCfg.setLooping(false);
        ringCfg.setDuration(22);
        ringCfg.setSimulationSpace(ParticleConfig.Space.World);
        ringCfg.setStartLifetime(NumberFunction.constant(15));
        ringCfg.setStartSpeed(NumberFunction.constant(0.0F));
        ringCfg.setStartSize(new NumberFunction3(1.15F, 1.15F, 1.15F));
        ringCfg.setStartColor(NumberFunction.color(t.argb(0xA8, t.coreRgb)));
        ringCfg.setMaxParticles(4);
        ringCfg.emission.setEnable(true);
        ringCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst rb = new EmissionSetting.Burst();
        rb.time = 0.0F;
        rb.setCount(NumberFunction.constant(1));
        ringCfg.emission.setBursts(List.of(rb));
        ringCfg.sizeOverLifetime.setEnable(true);
        Curve rExp = linearCurve(0.0F, 5.2F, 0.55F, 4.4F);
        ringCfg.sizeOverLifetime.setSize(new NumberFunction3(rExp, rExp, rExp));
        ringCfg.colorOverLifetime.setEnable(true);
        ringCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0xA8, t.coreRgb),
                t.argb(0x60, t.midRgb),
                t.argb(0x00, 0x000000)
        )));
        ringCfg.renderer.setMaterials(List.of(additiveMat(TEX_RING, t, 0.88F)));
        ParticleEmitter ring = new ParticleEmitter(ringCfg);

        ParticleConfig rimCfg = new ParticleConfig();
        rimCfg.setLooping(false);
        rimCfg.setDuration(22);
        rimCfg.setSimulationSpace(ParticleConfig.Space.World);
        rimCfg.setStartLifetime(new RandomConstant(10, 18));
        rimCfg.setStartSpeed(new RandomConstant(0.16F, 0.36F));
        rimCfg.setStartSize(new NumberFunction3(new RandomConstant(0.09F, 0.17F), new RandomConstant(0.09F, 0.17F), NumberFunction.constant(0.13F)));
        rimCfg.setGravityModifier(NumberFunction.constant(-0.08F));
        rimCfg.setStartColor(NumberFunction.color(t.argb(0xD0, t.coreRgb)));
        rimCfg.setMaxParticles(36);
        rimCfg.emission.setEnable(true);
        rimCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst mb = new EmissionSetting.Burst();
        mb.time = 0.0F;
        mb.setCount(NumberFunction.constant(22));
        rimCfg.emission.setBursts(List.of(mb));
        Sphere shape = new Sphere();
        shape.setRadius(0.65F);
        rimCfg.shape.setEnable(true);
        rimCfg.shape.setShape(shape);
        rimCfg.colorOverLifetime.setEnable(true);
        rimCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0xDD, t.coreRgb),
                t.argb(0x78, t.midRgb),
                t.argb(0x00, t.deepRgb)
        )));
        rimCfg.renderer.setMaterials(List.of(additiveMat(TEX_GLOW, t, 0.96F)));
        ParticleEmitter rimMotes = new ParticleEmitter(rimCfg);

        LightObject light = new LightObject();
        light.config.setType(LightConfig.Type.Point);
        light.config.setLooping(false);
        light.config.setLifetime(18);
        light.config.setColor(NumberFunction.color(t.argb(0xFF, t.lightRgb)));
        light.config.setIntensity(NumberFunction.constant(1.85F));
        light.config.setRange(NumberFunction.constant(10.5F));

        FX fx = new FX();
        fx.getFxData().objects().addAll(new FXData(List.of(ring, rimMotes, light)).objects());
        return fx;
    }

    /** Inward-converging energy charge (replaces vanilla compressing Dust spheres during skill charges). */
    private static FX buildChargeFx(Theme t) {
        ParticleConfig coreCfg = new ParticleConfig();
        coreCfg.setLooping(false);
        coreCfg.setDuration(20);
        coreCfg.setSimulationSpace(ParticleConfig.Space.World);
        coreCfg.setStartLifetime(NumberFunction.constant(12));
        coreCfg.setStartSpeed(NumberFunction.constant(0.0F));
        coreCfg.setStartSize(new NumberFunction3(1.15F, 1.15F, 1.15F));
        coreCfg.setStartColor(NumberFunction.color(t.argb(0x7E, t.coreRgb)));
        coreCfg.setMaxParticles(4);
        coreCfg.emission.setEnable(true);
        coreCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst cb = new EmissionSetting.Burst();
        cb.time = 0.0F;
        cb.setCount(NumberFunction.constant(1));
        coreCfg.emission.setBursts(List.of(cb));
        coreCfg.sizeOverLifetime.setEnable(true);
        Curve shrink = linearCurve(0.0F, 2.2F, 1.8F, 0.35F);
        coreCfg.sizeOverLifetime.setSize(new NumberFunction3(shrink, shrink, shrink));
        coreCfg.colorOverLifetime.setEnable(true);
        coreCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0x28, t.deepRgb),
                t.argb(0x78, t.midRgb),
                t.argb(0x98, t.coreRgb)
        )));
        coreCfg.renderer.setMaterials(List.of(additiveMat(TEX_RING, t, 0.85F)));
        ParticleEmitter implosionRing = new ParticleEmitter(coreCfg);

        ParticleConfig orbCfg = new ParticleConfig();
        orbCfg.setLooping(false);
        orbCfg.setDuration(22);
        orbCfg.setSimulationSpace(ParticleConfig.Space.World);
        orbCfg.setStartLifetime(new RandomConstant(10, 16));
        orbCfg.setStartSpeed(new RandomConstant(-0.34F, -0.18F));
        orbCfg.setStartSize(new NumberFunction3(new RandomConstant(0.10F, 0.22F), new RandomConstant(0.10F, 0.22F), NumberFunction.constant(0.16F)));
        orbCfg.setStartColor(NumberFunction.color(t.argb(0xD8, t.coreRgb)));
        orbCfg.setMaxParticles(40);
        orbCfg.emission.setEnable(true);
        orbCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst ob = new EmissionSetting.Burst();
        ob.time = 0.0F;
        ob.setCount(NumberFunction.constant(26));
        orbCfg.emission.setBursts(List.of(ob));
        Sphere shape = new Sphere();
        shape.setRadius(1.9F);
        orbCfg.shape.setEnable(true);
        orbCfg.shape.setShape(shape);
        orbCfg.colorOverLifetime.setEnable(true);
        orbCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0x40, t.deepRgb),
                t.argb(0xCC, t.midRgb),
                t.argb(0xEE, t.coreRgb)
        )));
        orbCfg.renderer.setMaterials(List.of(additiveMat(TEX_GLOW, t, 1.02F)));
        ParticleEmitter gatherMotes = new ParticleEmitter(orbCfg);

        LightObject light = new LightObject();
        light.config.setType(LightConfig.Type.Point);
        light.config.setLooping(false);
        light.config.setLifetime(18);
        light.config.setColor(NumberFunction.color(t.argb(0xFF, t.lightRgb)));
        light.config.setIntensity(NumberFunction.constant(1.95F));
        light.config.setRange(NumberFunction.constant(10.0F));

        FX fx = new FX();
        fx.getFxData().objects().addAll(new FXData(List.of(implosionRing, gatherMotes, light)).objects());
        return fx;
    }

    /** Soft entity-friendly buff pulse (replaces vanilla ticking dust loops on Ambush / Mana Barrier / Bulwark). */
    private static FX buildBuffAuraFx(Theme t) {
        ParticleConfig moteCfg = new ParticleConfig();
        moteCfg.setLooping(false);
        moteCfg.setDuration(18);
        moteCfg.setSimulationSpace(ParticleConfig.Space.World);
        moteCfg.setStartLifetime(new RandomConstant(10, 18));
        moteCfg.setStartSpeed(new RandomConstant(0.03F, 0.09F));
        moteCfg.setStartSize(new NumberFunction3(new RandomConstant(0.08F, 0.16F), new RandomConstant(0.08F, 0.16F), NumberFunction.constant(0.12F)));
        moteCfg.setGravityModifier(NumberFunction.constant(-0.14F));
        moteCfg.setStartColor(NumberFunction.color(t.argb(0xA8, t.coreRgb)));
        moteCfg.setMaxParticles(20);
        moteCfg.emission.setEnable(true);
        moteCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst mb = new EmissionSetting.Burst();
        mb.time = 0.0F;
        mb.setCount(NumberFunction.constant(10));
        moteCfg.emission.setBursts(List.of(mb));
        Sphere shape = new Sphere();
        shape.setRadius(0.72F);
        moteCfg.shape.setEnable(true);
        moteCfg.shape.setShape(shape);
        moteCfg.colorOverLifetime.setEnable(true);
        moteCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0xC0, t.coreRgb),
                t.argb(0x64, t.midRgb),
                t.argb(0x00, t.deepRgb)
        )));
        moteCfg.renderer.setMaterials(List.of(additiveMat(TEX_GLOW, t, 0.82F)));
        ParticleEmitter motes = new ParticleEmitter(moteCfg);

        LightObject light = new LightObject();
        light.config.setType(LightConfig.Type.Point);
        light.config.setLooping(false);
        light.config.setLifetime(14);
        light.config.setColor(NumberFunction.color(t.argb(0xFF, t.lightRgb)));
        light.config.setIntensity(NumberFunction.constant(1.15F));
        light.config.setRange(NumberFunction.constant(6.5F));

        FX fx = new FX();
        fx.getFxData().objects().addAll(new FXData(List.of(motes, light)).objects());
        return fx;
    }

    /** Routes any played .bbmodel or ma_vfx/ effect across all 6 skill packs to its tailored Photon VFX. */
    public static void onVfxPlay(String modelPath, String animation, String effectKey,
                                 double x, double y, double z, boolean hasVelocity) {
        if (modelPath == null || modelPath.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;

        // Explicit Photon VFX commands sent directly by server managers: "ma_vfx/photon_<archetype>_<theme>"
        if (modelPath.startsWith("ma_vfx/photon_")) {
            handleDirectPhotonCommand(modelPath.substring("ma_vfx/photon_".length()), effectKey, x, y, z, hasVelocity);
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
                } else {
                    spawnOneShot(Theme.ICE, modelPath.contains("cryo_prison_cage") ? Archetype.AURA : Archetype.PILLAR, x, y, z);
                }
            } else if (modelPath.contains("thunder_")) {
                spawnOneShot(Theme.THUNDER, modelPath.contains("explosion") ? Archetype.BURST
                        : (modelPath.contains("teleport") ? Archetype.SLASH_SPARK : Archetype.PILLAR), x, y, z);
            } else if (modelPath.contains("meteor_of_doom_cross")) {
                spawnOneShot(Theme.FIRE, Archetype.BURST, x, y, z);
            } else if (modelPath.contains("meteor_of_doom")) {
                if (hasVelocity && effectKey != null && !effectKey.isEmpty()) {
                    startTail(TailSpec.METEOR, effectKey, x, y, z);
                } else {
                    spawnOneShot(Theme.FIRE, Archetype.CHARGE, x, y, z);
                }
            } else if (modelPath.contains("big_fireball_charge")) {
                spawnOneShot(Theme.FIRE, Archetype.CHARGE, x, y, z);
            } else if (modelPath.contains("magic_fire_circle")) {
                spawnOneShot(Theme.FIRE, Archetype.AURA, x, y, z);
            } else if (modelPath.contains("earthquake_rupture") || modelPath.contains("vfx_rubbles")) {
                spawnOneShot(Theme.THUNDER, Archetype.BURST, x, y, z);
            } else {
                spawnOneShot(Theme.ARCANE, Archetype.AURA, x, y, z);
            }
            return;
        }

        // ---- 2. AWAKENED CLERIC ----
        if (modelPath.contains("awakened_cleric/")) {
            if ("holy_wave".equals(animation) && effectKey != null && !effectKey.isEmpty()) {
                startTail(TailSpec.HOLY_WAVE, effectKey, x, y, z);
            } else if ("x_shape_wave".equals(animation) && effectKey != null && !effectKey.isEmpty()) {
                startTail(TailSpec.CROSS_WAVE, effectKey, x, y, z);
            } else if (hasVelocity && effectKey != null && !effectKey.isEmpty()) {
                startTail(TailSpec.HOLY_WAVE, effectKey, x, y, z);
            } else if ("holy_explosion".equals(animation) || "holy_ground_smash".equals(animation)) {
                spawnOneShot(Theme.HOLY, Archetype.BURST, x, y, z);
            } else if ("swing_left".equals(animation) || "swing_right".equals(animation) || "holy_bash".equals(animation) || "bell_hit".equals(animation)) {
                spawnOneShot(Theme.HOLY, Archetype.SLASH_SPARK, x, y, z);
            } else if (modelPath.contains("sanctuary_beam") || modelPath.contains("divine_cathedral") || "bell_spawn".equals(animation)) {
                spawnOneShot(Theme.HOLY, Archetype.PILLAR, x, y, z);
            } else {
                spawnOneShot(Theme.HOLY, Archetype.AURA, x, y, z);
            }
            return;
        }

        // ---- 3. AWAKENED ARCHER ----
        if (modelPath.contains("awakened_archer/")) {
            if (modelPath.contains("vfx_shot_of_destruction") && effectKey != null && !effectKey.isEmpty()) {
                startTail(TailSpec.SHOT_OF_DESTRUCTION, effectKey, x, y, z);
            } else if (modelPath.contains("vfx_awakened_arrow.bbmodel") && effectKey != null && !effectKey.isEmpty()) {
                startTail("shoot2".equals(animation) ? TailSpec.ARROW_FIRE : TailSpec.ARROW_EMERALD, effectKey, x, y, z);
            } else if ("shoot_impact".equals(animation) || modelPath.contains("vfx_sod_rubble")) {
                spawnOneShot(Theme.FIRE, Archetype.BURST, x, y, z);
            } else if (modelPath.contains("shot_charging")) {
                spawnOneShot(Theme.FIRE, Archetype.CHARGE, x, y, z);
            } else if (modelPath.contains("impact") || modelPath.contains("evasive_shot") || modelPath.contains("volley_of_arrow")) {
                spawnOneShot(Theme.EMERALD, Archetype.SLASH_SPARK, x, y, z);
            } else if (modelPath.contains("piercing_skyfall")) {
                spawnOneShot(Theme.EMERALD, "firing_multiple_arrows".equals(animation) ? Archetype.AURA : Archetype.SLASH_SPARK, x, y, z);
            } else {
                spawnOneShot(Theme.EMERALD, Archetype.AURA, x, y, z);
            }
            return;
        }

        // ---- 4. AWAKENED WARRIOR ----
        if (modelPath.contains("awakened_warrior/")) {
            if (modelPath.contains("earthquake_rupture") || modelPath.contains("vfx_rubbles")
                    || "floor_crack".equals(animation) || "sword_stomp".equals(animation) || "strike".equals(animation)) {
                spawnOneShot(Theme.BLOOD, Archetype.BURST, x, y, z);
            } else if ("charge".equals(animation) || "charge_sword".equals(animation)) {
                spawnOneShot(Theme.BLOOD, Archetype.CHARGE, x, y, z);
            } else if (modelPath.contains("bloodbound_barrier")) {
                spawnOneShot(Theme.BLOOD, Archetype.RING, x, y, z);
            } else {
                spawnOneShot(Theme.BLOOD, Archetype.SLASH_SPARK, x, y, z);
            }
            return;
        }

        // ---- 5. BLOODMOON VAMPIRE ----
        if (modelPath.contains("bloodmoon_vampire/")) {
            if ("shooting".equals(animation) && effectKey != null && !effectKey.isEmpty()) {
                startTail(TailSpec.BLOOD_NEEDLE, effectKey, x, y, z);
            } else if (hasVelocity && effectKey != null && !effectKey.isEmpty()) {
                startTail(TailSpec.BLOOD_NEEDLE, effectKey, x, y, z);
            } else if (modelPath.contains("blood_rupture") || modelPath.contains("blood_impact")
                    || modelPath.contains("blood_meteor") || (animation != null && animation.contains("bigslash"))) {
                spawnOneShot(Theme.BLOOD, Archetype.BURST, x, y, z);
            } else if (modelPath.contains("blood_transform") || modelPath.contains("blood_spike")) {
                spawnOneShot(Theme.BLOOD, Archetype.PILLAR, x, y, z);
            } else if (modelPath.contains("grimoire") || modelPath.contains("blood_bat") || "idle".equals(animation) || "spawn".equals(animation)) {
                spawnOneShot(Theme.BLOOD, Archetype.AURA, x, y, z);
            } else {
                spawnOneShot(Theme.BLOOD, Archetype.SLASH_SPARK, x, y, z);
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
                spawnOneShot(theme, Archetype.BURST, x, y, z);
            } else if (modelPath.contains("evasion") || modelPath.contains("aura")) {
                spawnOneShot(theme, Archetype.BUFF_AURA, x, y, z);
            } else {
                spawnOneShot(theme, Archetype.SLASH_SPARK, x, y, z);
            }
        }
    }

    private static void handleDirectPhotonCommand(String cmd, String effectKey, double x, double y, double z, boolean hasVelocity) {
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
        // Format: "<archetype>_<theme>" e.g. ring_holy, charge_fire, buff_emerald, burst_blood, slash_wind, pillar_thunder
        String[] parts = cmd.split("_", 2);
        String archStr = parts[0].toLowerCase(Locale.ROOT);
        Theme theme = parts.length > 1 ? Theme.parse(parts[1], Theme.ARCANE) : Theme.ARCANE;
        Archetype type = switch (archStr) {
            case "ring" -> Archetype.RING;
            case "charge" -> Archetype.CHARGE;
            case "buff" -> Archetype.BUFF_AURA;
            case "burst" -> Archetype.BURST;
            case "slash" -> Archetype.SLASH_SPARK;
            case "pillar" -> Archetype.PILLAR;
            default -> Archetype.AURA;
        };
        spawnOneShot(theme, type, x, y, z);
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

    private static void spawnOneShot(Theme theme, Archetype type, double x, double y, double z) {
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
            public boolean sampleRootWorldPose(IFXObject fxObject, float partialTick, Vector3d outPos, Quaternionf outRot) {
                outPos.set(x, y, z);
                outRot.identity();
                return true;
            }
        };
        runtime.emit(executor);
    }
}
