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
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Unified Photon 2 VFX engine for ALL 6 MMO skill packs (Mage, Cleric, Archer, Warrior, Vampire, Martial Artist).
 * Uses the exact tuned zero-white-out HDR / alpha / curve sweet spot perfected on Fireball:
 *  - Clean tapered luminous ribbons (gradient_linear.png, tail-to-head t=0->1, lengthFade=0)
 *  - Soft low-alpha glow auras so .bbmodel textures stay crisp and readable
 *  - Outward-expanding bursts with ring.png shockwaves and glowing spark showers
 *  - Dynamic Point Lights matching each element's palette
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
        WIND(0xE0FFFF, 0x55DDEE, 0x147898, 0x6AE8F5, 0.84F, 0.96F, 1.0F);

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
    }

    private enum Archetype {
        TRAIL,
        BURST,
        SLASH_SPARK,
        PILLAR,
        AURA
    }

    private static final Map<Theme, EnumMap<Archetype, FX>> CACHE = new EnumMap<>(Theme.class);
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

    private static FX getOrBuild(Theme theme, Archetype type) {
        EnumMap<Archetype, FX> map = CACHE.computeIfAbsent(theme, k -> new EnumMap<>(Archetype.class));
        return map.computeIfAbsent(type, k -> switch (type) {
            case TRAIL -> buildTrailFx(theme);
            case BURST -> buildBurstFx(theme);
            case SLASH_SPARK -> buildSlashSparkFx(theme);
            case PILLAR -> buildPillarFx(theme);
            case AURA -> buildAuraFx(theme);
        });
    }

    /** Looping sleek luminous ribbon + subtle core glow + motes + dynamic light for projectiles. */
    private static FX buildTrailFx(Theme t) {
        TrailConfig ribbonCfg = new TrailConfig();
        ribbonCfg.setLooping(true);
        ribbonCfg.setDuration(100);
        ribbonCfg.setTime(13);
        ribbonCfg.setMaxLength(0.0F);
        ribbonCfg.setLengthFade(0.0F);
        ribbonCfg.setMinVertexDistance(0.04F);
        ribbonCfg.setWidthOverTrail(tailToHeadTaperCurve(0.24F));
        ribbonCfg.setColorOverTrail(new Gradient(new GradientColor(
                t.argb(0x00, 0x000000),
                t.argb(0x60, t.deepRgb),
                t.argb(0xA6, t.midRgb),
                t.argb(0xC8, t.coreRgb)
        )));
        ribbonCfg.renderer.setMaterials(List.of(additiveMat(TEX_RIBBON, t, 1.02F)));
        TrailEmitter ribbon = new TrailEmitter(ribbonCfg);

        ParticleConfig glowCfg = new ParticleConfig();
        glowCfg.setLooping(true);
        glowCfg.setDuration(100);
        glowCfg.setSimulationSpace(ParticleConfig.Space.World);
        glowCfg.setStartLifetime(new RandomConstant(4, 7));
        glowCfg.setStartSpeed(NumberFunction.constant(0.02F));
        glowCfg.setStartSize(new NumberFunction3(0.82F, 0.82F, 0.82F));
        glowCfg.setStartColor(NumberFunction.color(t.argb(0x48, t.midRgb)));
        glowCfg.setMaxParticles(12);
        glowCfg.emission.setEnable(true);
        glowCfg.emission.setEmissionRate(NumberFunction.constant(0.55F));
        glowCfg.colorOverLifetime.setEnable(true);
        glowCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0x5A, t.coreRgb),
                t.argb(0x38, t.midRgb),
                t.argb(0x00, t.deepRgb)
        )));
        glowCfg.sizeOverLifetime.setEnable(true);
        glowCfg.sizeOverLifetime.setSize(new NumberFunction3(0.75F, 0.75F, 0.75F));
        glowCfg.renderer.setMaterials(List.of(additiveMat(TEX_GLOW, t, 0.92F)));
        ParticleEmitter glow = new ParticleEmitter(glowCfg);

        ParticleConfig sparkCfg = new ParticleConfig();
        sparkCfg.setLooping(true);
        sparkCfg.setDuration(100);
        sparkCfg.setSimulationSpace(ParticleConfig.Space.World);
        sparkCfg.setStartLifetime(new RandomConstant(8, 16));
        sparkCfg.setStartSpeed(new RandomConstant(0.04F, 0.13F));
        sparkCfg.setStartSize(new NumberFunction3(new RandomConstant(0.08F, 0.16F), new RandomConstant(0.08F, 0.16F), NumberFunction.constant(0.12F)));
        sparkCfg.setGravityModifier(NumberFunction.constant(0.12F));
        sparkCfg.setStartColor(NumberFunction.color(t.argb(0xDE, t.coreRgb)));
        sparkCfg.setMaxParticles(64);
        sparkCfg.emission.setEnable(true);
        sparkCfg.emission.setEmissionRate(NumberFunction.constant(2.0F));
        Sphere sparkShape = new Sphere();
        sparkShape.setRadius(0.22F);
        sparkCfg.shape.setEnable(true);
        sparkCfg.shape.setShape(sparkShape);
        sparkCfg.colorOverLifetime.setEnable(true);
        sparkCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0xEE, t.coreRgb),
                t.argb(0xBB, t.midRgb),
                t.argb(0x00, t.deepRgb)
        )));
        sparkCfg.renderer.setMaterials(List.of(additiveMat(TEX_GLOW, t, 1.32F)));
        ParticleEmitter sparks = new ParticleEmitter(sparkCfg);

        LightObject light = new LightObject();
        light.config.setType(LightConfig.Type.Point);
        light.config.setLooping(true);
        light.config.setLifetime(100);
        light.config.setColor(NumberFunction.color(t.argb(0xFF, t.lightRgb)));
        light.config.setIntensity(NumberFunction.constant(1.75F));
        light.config.setRange(NumberFunction.constant(8.0F));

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
        sparkCfg.setGravityModifier(NumberFunction.constant(t == Theme.HOLY || t == Theme.ARCANE ? 0.15F : 0.42F));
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

    /** Gentle ambient aura motes + soft light for shields, circles, buffs, and charges. */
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

    /** Routes any played .bbmodel or ma_vfx/ effect across all 6 skill packs to its tailored Photon VFX. */
    public static void onVfxPlay(String modelPath, String animation, String effectKey,
                                 double x, double y, double z, boolean hasVelocity) {
        if (modelPath == null || modelPath.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;

        // Fireball & its explosion use the dedicated PhotonFireballVfx tuning
        if (modelPath.contains("awakened_mage/fireball.bbmodel")) {
            if (effectKey != null && !effectKey.isEmpty()) {
                PhotonFireballVfx.startFlight(effectKey, x, y, z);
            }
            return;
        }
        if (modelPath.contains("photon_fireball_explosion")
                || (modelPath.contains("awakened_mage/fireball_explosion") && "animation".equals(animation))) {
            PhotonFireballVfx.spawnExplosion(x, y, z);
            return;
        }

        // Skip secondary flipbook layers on multi-call explosion/bolt effects so we never double-stack additive light
        if (modelPath.contains("awakened_mage/fireball_explosion")) return;
        if (modelPath.contains("awakened_mage/thunder_strike") && !"animation2".equals(animation)) return;

        Theme theme;
        Archetype type;

        // ---- 1. AWAKENED MAGE ----
        if (modelPath.contains("awakened_mage/")) {
            if (modelPath.contains("glacial_spike") || modelPath.contains("cryo_prison") || modelPath.contains("hailpiercer")) {
                theme = Theme.ICE;
                type = (hasVelocity) ? Archetype.TRAIL : (modelPath.contains("cryo_prison_cage") ? Archetype.AURA : Archetype.PILLAR);
            } else if (modelPath.contains("thunder_")) {
                theme = Theme.THUNDER;
                type = modelPath.contains("explosion") ? Archetype.BURST
                        : (modelPath.contains("teleport") ? Archetype.SLASH_SPARK : Archetype.PILLAR);
            } else if (modelPath.contains("meteor_of_doom_cross")) {
                theme = Theme.FIRE;
                type = Archetype.BURST;
            } else if (modelPath.contains("meteor_of_doom")) {
                theme = Theme.FIRE;
                type = hasVelocity ? Archetype.TRAIL : Archetype.AURA;
            } else if (modelPath.contains("magic_fire_circle") || modelPath.contains("big_fireball_charge")) {
                theme = Theme.FIRE;
                type = Archetype.AURA;
            } else if (modelPath.contains("earthquake_rupture") || modelPath.contains("vfx_rubbles")) {
                theme = Theme.THUNDER;
                type = Archetype.BURST;
            } else {
                theme = Theme.ARCANE;
                type = Archetype.AURA;
            }
        }
        // ---- 2. AWAKENED CLERIC ----
        else if (modelPath.contains("awakened_cleric/")) {
            theme = Theme.HOLY;
            if (hasVelocity || "holy_wave".equals(animation) || "x_shape_wave".equals(animation)) {
                type = Archetype.TRAIL;
            } else if ("holy_explosion".equals(animation) || "holy_ground_smash".equals(animation)) {
                type = Archetype.BURST;
            } else if ("swing_left".equals(animation) || "swing_right".equals(animation) || "holy_bash".equals(animation) || "bell_hit".equals(animation)) {
                type = Archetype.SLASH_SPARK;
            } else if (modelPath.contains("sanctuary_beam") || modelPath.contains("divine_cathedral") || "bell_spawn".equals(animation)) {
                type = Archetype.PILLAR;
            } else if ("bell_idle".equals(animation) || "divine_shield".equals(animation) || "loop".equals(animation)) {
                type = Archetype.AURA;
            } else {
                type = Archetype.AURA;
            }
        }
        // ---- 3. AWAKENED ARCHER ----
        else if (modelPath.contains("awakened_archer/")) {
            boolean isFireShot = modelPath.contains("shot_of_destruction") || "shoot2".equals(animation) || modelPath.contains("shot_charging");
            theme = isFireShot ? Theme.FIRE : Theme.EMERALD;
            if (hasVelocity || modelPath.contains("vfx_awakened_arrow.bbmodel") || modelPath.contains("vfx_shot_of_destruction")) {
                type = Archetype.TRAIL;
            } else if ("shoot_impact".equals(animation) || modelPath.contains("vfx_sod_rubble")) {
                type = Archetype.BURST;
            } else if (modelPath.contains("impact") || modelPath.contains("evasive_shot") || modelPath.contains("volley_of_arrow")) {
                type = Archetype.SLASH_SPARK;
            } else if (modelPath.contains("piercing_skyfall")) {
                type = "firing_multiple_arrows".equals(animation) ? Archetype.AURA : Archetype.SLASH_SPARK;
            } else {
                type = Archetype.AURA;
            }
        }
        // ---- 4. AWAKENED WARRIOR ----
        else if (modelPath.contains("awakened_warrior/")) {
            theme = Theme.BLOOD;
            if (modelPath.contains("earthquake_rupture") || modelPath.contains("vfx_rubbles")
                    || "floor_crack".equals(animation) || "sword_stomp".equals(animation) || "strike".equals(animation)) {
                type = Archetype.BURST;
            } else if (modelPath.contains("bloodbound_barrier") || "charge".equals(animation) || "charge_sword".equals(animation)) {
                type = Archetype.AURA;
            } else {
                type = Archetype.SLASH_SPARK;
            }
        }
        // ---- 5. BLOODMOON VAMPIRE ----
        else if (modelPath.contains("bloodmoon_vampire/")) {
            theme = Theme.BLOOD;
            if (hasVelocity || "shooting".equals(animation)) {
                type = Archetype.TRAIL;
            } else if (modelPath.contains("blood_rupture") || modelPath.contains("blood_impact")
                    || modelPath.contains("blood_meteor") || (animation != null && animation.contains("bigslash"))) {
                type = Archetype.BURST;
            } else if (modelPath.contains("blood_transform") || modelPath.contains("blood_spike")) {
                type = Archetype.PILLAR;
            } else if (modelPath.contains("grimoire") || modelPath.contains("blood_bat") || "idle".equals(animation) || "spawn".equals(animation)) {
                type = Archetype.AURA;
            } else {
                type = Archetype.SLASH_SPARK;
            }
        }
        // ---- 6. MARTIAL ARTIST (ma_vfx/*) ----
        else if (modelPath.startsWith("ma_vfx/")) {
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
                type = Archetype.BURST;
            } else if (modelPath.contains("evasion") || modelPath.contains("aura")) {
                type = Archetype.AURA;
            } else {
                type = Archetype.SLASH_SPARK;
            }
        } else {
            return;
        }

        if (type == Archetype.TRAIL && effectKey != null && !effectKey.isEmpty()) {
            startTrail(theme, effectKey, x, y, z);
        } else {
            spawnOneShot(theme, type, x, y, z);
        }
    }

    public static void startTrail(Theme theme, String effectKey, double x, double y, double z) {
        Minecraft mc = Minecraft.getInstance();
        Level level = mc.level;
        if (level == null || effectKey == null || effectKey.isEmpty()) return;

        stopFlight(effectKey);

        FXRuntime runtime = getOrBuild(theme, Archetype.TRAIL).createRuntime();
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
