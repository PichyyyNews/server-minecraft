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

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * AAA 3-Layer Contrast Fireball VFX powered by Photon 2:
 *  - Flight: Feathered comet ribbon (kila/trail.png) + silky radial aura + teardrop embers + subtle dark smoke wisp + warm point light
 *  - Explosion:
 *      Layer 1 (Alpha Blend Grounding): Organic floor scorch shadow + billowing dark warm smoke puffs
 *      Layer 2 (Silky Additive Light): Zero-edge horizontal radial floor glow + razor-thin horizontal shockwave ring + soft core bloom
 *      Layer 3 (Crisp Silhouettes): 10 soft fire orbs + 32 floor-bouncing teardrop embers (NO spiky '+' stars, ZERO white-out!)
 */
public final class PhotonFireballVfx {
    private static final ResourceLocation TEX_GLOW = ResourceLocation.fromNamespaceAndPath("photon", "textures/kila/glow.png");
    private static final ResourceLocation TEX_RADIAL = ResourceLocation.fromNamespaceAndPath("photon", "textures/kila/gradient_radial.png");
    private static final ResourceLocation TEX_TRAIL = ResourceLocation.fromNamespaceAndPath("photon", "textures/kila/trail.png");
    private static final ResourceLocation TEX_THIN_RING = ResourceLocation.fromNamespaceAndPath("photon", "textures/particle/ring.png");
    private static final ResourceLocation TEX_EMBER = ResourceLocation.fromNamespaceAndPath("epicfight", "textures/vfx/ember_tear.png");
    private static final ResourceLocation TEX_SCORCH = ResourceLocation.fromNamespaceAndPath("epicfight", "textures/vfx/ground_scorch.png");
    private static final ResourceLocation TEX_PUFF = ResourceLocation.fromNamespaceAndPath("epicfight", "textures/vfx/soft_puff.png");

    private static FX flightFx;
    private static FX explosionFx;
    private static final Map<String, FXRuntime> ACTIVE_FLIGHTS = new ConcurrentHashMap<>();

    private PhotonFireballVfx() {}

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

    private static MaterialSetting additiveMat(ResourceLocation tex, float hdrIntensity) {
        TextureMaterial tm = new TextureMaterial(tex);
        tm.setHdr(new HDRColor(1.0F, 0.90F, 0.74F, 1.0F, hdrIntensity));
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

    private static FX getOrBuildFlightFx() {
        if (flightFx != null) return flightFx;

        // 1. Silky Feathered Comet Ribbon Tail (kila/trail.png fades softly on edges & length)
        TrailConfig ribbonCfg = new TrailConfig();
        ribbonCfg.setLooping(true);
        ribbonCfg.setDuration(100);
        ribbonCfg.setTime(14);
        ribbonCfg.setMaxLength(0.0F);
        ribbonCfg.setLengthFade(0.0F);
        ribbonCfg.setMinVertexDistance(0.04F);
        ribbonCfg.setWidthOverTrail(tailToHeadTaperCurve(0.32F));
        ribbonCfg.setColorOverTrail(new Gradient(new GradientColor(0x00000000, 0x66BB1800, 0xAAFF5A10, 0xD0FFB844)));
        ribbonCfg.renderer.setMaterials(List.of(additiveMat(TEX_TRAIL, 1.06F)));
        TrailEmitter ribbon = new TrailEmitter(ribbonCfg);

        // 2. Subtle Warm Smoke Wake (Alpha Blend contrast makes the bright fireball & ribbon POP!)
        ParticleConfig smokeCfg = new ParticleConfig();
        smokeCfg.setLooping(true);
        smokeCfg.setDuration(100);
        smokeCfg.setSimulationSpace(ParticleConfig.Space.World);
        smokeCfg.setStartLifetime(new RandomConstant(10, 18));
        smokeCfg.setStartSpeed(new RandomConstant(0.02F, 0.06F));
        smokeCfg.setStartSize(new NumberFunction3(new RandomConstant(0.34F, 0.56F), new RandomConstant(0.34F, 0.56F), NumberFunction.constant(0.45F)));
        smokeCfg.setStartRotation(new NumberFunction3(NumberFunction.constant(0.0F), NumberFunction.constant(0.0F), new RandomConstant(0.0F, 360.0F)));
        smokeCfg.setStartColor(NumberFunction.color(0x36221814));
        smokeCfg.setMaxParticles(24);
        smokeCfg.emission.setEnable(true);
        smokeCfg.emission.setEmissionRate(NumberFunction.constant(0.9F));
        smokeCfg.sizeOverLifetime.setEnable(true);
        Curve smExp = linearCurve(0.0F, 2.0F, 0.85F, 1.65F);
        smokeCfg.sizeOverLifetime.setSize(new NumberFunction3(smExp, smExp, smExp));
        smokeCfg.colorOverLifetime.setEnable(true);
        smokeCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(0x3A2A1C16, 0x26181210, 0x00100C0A)));
        smokeCfg.renderer.setMaterials(List.of(alphaMat(TEX_PUFF)));
        smokeCfg.noise.setEnable(true);
        smokeCfg.noise.setStrength(new NumberFunction3(0.03F, 0.03F, 0.03F));
        smokeCfg.noise.setFrequency(1.6F);
        ParticleEmitter smokeWake = new ParticleEmitter(smokeCfg);

        // 3. Soft Radial Core Light Aura (silky gradient_radial so the .bbmodel texture stays crisp!)
        ParticleConfig glowCfg = new ParticleConfig();
        glowCfg.setLooping(true);
        glowCfg.setDuration(100);
        glowCfg.setSimulationSpace(ParticleConfig.Space.World);
        glowCfg.setStartLifetime(new RandomConstant(5, 7));
        glowCfg.setStartSpeed(NumberFunction.constant(0.02F));
        glowCfg.setStartSize(new NumberFunction3(1.10F, 1.10F, 1.10F));
        glowCfg.setStartColor(NumberFunction.color(0x4AFF8822));
        glowCfg.setMaxParticles(12);
        glowCfg.emission.setEnable(true);
        glowCfg.emission.setEmissionRate(NumberFunction.constant(0.55F));
        glowCfg.colorOverLifetime.setEnable(true);
        glowCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(0x58FFC860, 0x36FF550A, 0x00FF2200)));
        glowCfg.renderer.setMaterials(List.of(additiveMat(TEX_RADIAL, 0.90F)));
        ParticleEmitter glow = new ParticleEmitter(glowCfg);

        // 4. Sleek Teardrop Trailing Embers (smooth ember_tear.png, zero spiky '+' stars!)
        ParticleConfig emberCfg = new ParticleConfig();
        emberCfg.setLooping(true);
        emberCfg.setDuration(100);
        emberCfg.setSimulationSpace(ParticleConfig.Space.World);
        emberCfg.setStartLifetime(new RandomConstant(10, 18));
        emberCfg.setStartSpeed(new RandomConstant(0.05F, 0.14F));
        emberCfg.setStartSize(new NumberFunction3(new RandomConstant(0.11F, 0.21F), new RandomConstant(0.11F, 0.21F), NumberFunction.constant(0.16F)));
        emberCfg.setStartColor(NumberFunction.color(0xE8FFD468));
        emberCfg.setMaxParticles(48);
        emberCfg.emission.setEnable(true);
        emberCfg.emission.setEmissionRate(NumberFunction.constant(1.8F));
        Sphere emberShape = new Sphere();
        emberShape.setRadius(0.24F);
        emberCfg.shape.setEnable(true);
        emberCfg.shape.setShape(emberShape);
        emberCfg.colorOverLifetime.setEnable(true);
        emberCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(0xF0FFE088, 0xC2FF6A14, 0x00FF1800)));
        emberCfg.renderer.setRenderMode(ParticleRendererSetting.Mode.StretchedBillboard);
        emberCfg.renderer.setVelocityScale(0.35F);
        emberCfg.renderer.setLengthScale(1.6F);
        emberCfg.renderer.setMaterials(List.of(additiveMat(TEX_EMBER, 1.18F)));
        emberCfg.noise.setEnable(true);
        emberCfg.noise.setStrength(new NumberFunction3(0.03F, 0.025F, 0.03F));
        emberCfg.noise.setFrequency(2.0F);
        ParticleEmitter embers = new ParticleEmitter(emberCfg);

        // 5. Dynamic Point Light illuminating terrain & walls in flight
        LightObject light = new LightObject();
        light.config.setType(LightConfig.Type.Point);
        light.config.setLooping(true);
        light.config.setLifetime(100);
        light.config.setColor(NumberFunction.color(0xFFFF7A20));
        light.config.setIntensity(NumberFunction.constant(1.90F));
        light.config.setRange(NumberFunction.constant(9.0F));
        light.config.setFlicker(0.10F);
        light.config.setFlickerSpeed(14.0F);

        FX fx = new FX();
        FXData data = new FXData(List.of(ribbon, smokeWake, glow, embers, light));
        fx.getFxData().objects().addAll(data.objects());
        flightFx = fx;
        return flightFx;
    }

    private static FX getOrBuildExplosionFx() {
        if (explosionFx != null) return explosionFx;

        // ===== LAYER 1: DARK ALPHA-BLEND GROUNDING & SMOKE (makes blast feel heavy & grounded!) =====
        ParticleConfig scorchCfg = new ParticleConfig();
        scorchCfg.setLooping(false);
        scorchCfg.setDuration(40);
        scorchCfg.setSimulationSpace(ParticleConfig.Space.World);
        scorchCfg.setStartLifetime(NumberFunction.constant(34));
        scorchCfg.setStartSpeed(NumberFunction.constant(0.0F));
        scorchCfg.setStartSize(new NumberFunction3(3.4F, 3.4F, 3.4F));
        scorchCfg.setStartColor(NumberFunction.color(0x72120A06));
        scorchCfg.setMaxParticles(2);
        scorchCfg.emission.setEnable(true);
        scorchCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst scB = new EmissionSetting.Burst();
        scB.time = 0.0F;
        scB.setCount(NumberFunction.constant(1));
        scorchCfg.emission.setBursts(List.of(scB));
        scorchCfg.colorOverLifetime.setEnable(true);
        scorchCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(0x74140A06, 0x56100805, 0x00100805)));
        scorchCfg.renderer.setRenderMode(ParticleRendererSetting.Mode.Horizontal);
        scorchCfg.renderer.setMaterials(List.of(alphaMat(TEX_SCORCH)));
        ParticleEmitter scorch = new ParticleEmitter(scorchCfg);

        ParticleConfig smokeCfg = new ParticleConfig();
        smokeCfg.setLooping(false);
        smokeCfg.setDuration(36);
        smokeCfg.setSimulationSpace(ParticleConfig.Space.World);
        smokeCfg.setStartLifetime(new RandomConstant(18, 30));
        smokeCfg.setStartSpeed(new RandomConstant(0.14F, 0.36F));
        smokeCfg.setStartSize(new NumberFunction3(new RandomConstant(0.85F, 1.45F), new RandomConstant(0.85F, 1.45F), NumberFunction.constant(1.15F)));
        smokeCfg.setStartRotation(new NumberFunction3(NumberFunction.constant(0.0F), NumberFunction.constant(0.0F), new RandomConstant(0.0F, 360.0F)));
        smokeCfg.setStartColor(NumberFunction.color(0x4E241812));
        smokeCfg.setMaxParticles(14);
        smokeCfg.emission.setEnable(true);
        smokeCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst smB = new EmissionSetting.Burst();
        smB.time = 0.0F;
        smB.setCount(NumberFunction.constant(8));
        smokeCfg.emission.setBursts(List.of(smB));
        Hemisphere smHemi = new Hemisphere();
        smHemi.setRadius(0.40F);
        smokeCfg.shape.setEnable(true);
        smokeCfg.shape.setShape(smHemi);
        smokeCfg.sizeOverLifetime.setEnable(true);
        Curve smGrow = linearCurve(0.0F, 2.2F, 0.85F, 1.85F);
        smokeCfg.sizeOverLifetime.setSize(new NumberFunction3(smGrow, smGrow, smGrow));
        smokeCfg.colorOverLifetime.setEnable(true);
        smokeCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(0x52301C14, 0x361C1410, 0x00120E0C)));
        smokeCfg.renderer.setMaterials(List.of(alphaMat(TEX_PUFF)));
        smokeCfg.noise.setEnable(true);
        smokeCfg.noise.setStrength(new NumberFunction3(0.045F, 0.04F, 0.045F));
        smokeCfg.noise.setFrequency(1.4F);
        ParticleEmitter smoke = new ParticleEmitter(smokeCfg);

        // ===== LAYER 2: SILKY ZERO-EDGE GROUND LIGHT + RAZOR-THIN SHOCKWAVE + SOFT CORE BLOOM =====
        ParticleConfig floorCfg = new ParticleConfig();
        floorCfg.setLooping(false);
        floorCfg.setDuration(24);
        floorCfg.setSimulationSpace(ParticleConfig.Space.World);
        floorCfg.setStartLifetime(NumberFunction.constant(18));
        floorCfg.setStartSpeed(NumberFunction.constant(0.0F));
        floorCfg.setStartSize(new NumberFunction3(3.6F, 3.6F, 3.6F));
        floorCfg.setStartColor(NumberFunction.color(0x76FF7A18));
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
        floorCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(0x7AFFAA3A, 0x44FF4E08, 0x00220500)));
        floorCfg.renderer.setRenderMode(ParticleRendererSetting.Mode.Horizontal);
        floorCfg.renderer.setMaterials(List.of(additiveMat(TEX_RADIAL, 0.78F)));
        ParticleEmitter floorGlow = new ParticleEmitter(floorCfg);

        ParticleConfig ringCfg = new ParticleConfig();
        ringCfg.setLooping(false);
        ringCfg.setDuration(18);
        ringCfg.setSimulationSpace(ParticleConfig.Space.World);
        ringCfg.setStartLifetime(NumberFunction.constant(12));
        ringCfg.setStartSpeed(NumberFunction.constant(0.0F));
        ringCfg.setStartSize(new NumberFunction3(1.0F, 1.0F, 1.0F));
        ringCfg.setStartColor(NumberFunction.color(0xB4FFBB44));
        ringCfg.setMaxParticles(2);
        ringCfg.emission.setEnable(true);
        ringCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst ringBurst = new EmissionSetting.Burst();
        ringBurst.time = 0.0F;
        ringBurst.setCount(NumberFunction.constant(1));
        ringCfg.emission.setBursts(List.of(ringBurst));
        ringCfg.sizeOverLifetime.setEnable(true);
        Curve ringExpand = linearCurve(0.0F, 6.0F, 0.75F, 5.4F);
        ringCfg.sizeOverLifetime.setSize(new NumberFunction3(ringExpand, ringExpand, ringExpand));
        ringCfg.colorOverLifetime.setEnable(true);
        ringCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(0xB8FFCC55, 0x58FF5208, 0x00000000)));
        ringCfg.renderer.setRenderMode(ParticleRendererSetting.Mode.Horizontal);
        ringCfg.renderer.setMaterials(List.of(additiveMat(TEX_THIN_RING, 0.92F)));
        ParticleEmitter shockwave = new ParticleEmitter(ringCfg);

        ParticleConfig flashCfg = new ParticleConfig();
        flashCfg.setLooping(false);
        flashCfg.setDuration(14);
        flashCfg.setSimulationSpace(ParticleConfig.Space.World);
        flashCfg.setStartLifetime(NumberFunction.constant(8));
        flashCfg.setStartSpeed(NumberFunction.constant(0.0F));
        flashCfg.setStartSize(new NumberFunction3(1.5F, 1.5F, 1.5F));
        flashCfg.setStartColor(NumberFunction.color(0x82FFD870));
        flashCfg.setMaxParticles(2);
        flashCfg.emission.setEnable(true);
        flashCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst flashBurst = new EmissionSetting.Burst();
        flashBurst.time = 0.0F;
        flashBurst.setCount(NumberFunction.constant(1));
        flashCfg.emission.setBursts(List.of(flashBurst));
        flashCfg.sizeOverLifetime.setEnable(true);
        Curve flashExpand = linearCurve(0.0F, 3.2F, 0.65F, 2.6F);
        flashCfg.sizeOverLifetime.setSize(new NumberFunction3(flashExpand, flashExpand, flashExpand));
        flashCfg.colorOverLifetime.setEnable(true);
        flashCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(0x84FFD870, 0x4EFF6210, 0x00FF2200)));
        flashCfg.renderer.setMaterials(List.of(additiveMat(TEX_GLOW, 0.74F)));
        ParticleEmitter flash = new ParticleEmitter(flashCfg);

        // ===== LAYER 3: 10 SOFT RADIANT ORBS + 32 BOUNCING TEARDROP EMBERS (ZERO WHITE-OUT!) =====
        ParticleConfig orbCfg = new ParticleConfig();
        orbCfg.setLooping(false);
        orbCfg.setDuration(26);
        orbCfg.setSimulationSpace(ParticleConfig.Space.World);
        orbCfg.setStartLifetime(new RandomConstant(11, 20));
        orbCfg.setStartSpeed(new RandomConstant(0.24F, 0.66F));
        orbCfg.setStartSize(new NumberFunction3(new RandomConstant(0.36F, 0.72F), new RandomConstant(0.36F, 0.72F), NumberFunction.constant(0.54F)));
        orbCfg.setStartColor(NumberFunction.color(0x64FF8A20));
        orbCfg.setMaxParticles(16);
        orbCfg.emission.setEnable(true);
        orbCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst orbBurst = new EmissionSetting.Burst();
        orbBurst.time = 0.0F;
        orbBurst.setCount(NumberFunction.constant(10));
        orbCfg.emission.setBursts(List.of(orbBurst));
        Hemisphere orbHemi = new Hemisphere();
        orbHemi.setRadius(0.26F);
        orbCfg.shape.setEnable(true);
        orbCfg.shape.setShape(orbHemi);
        orbCfg.sizeOverLifetime.setEnable(true);
        Curve orbShrink = linearCurve(0.0F, 1.3F, 1.15F, 0.15F);
        orbCfg.sizeOverLifetime.setSize(new NumberFunction3(orbShrink, orbShrink, orbShrink));
        orbCfg.colorOverLifetime.setEnable(true);
        orbCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(0x68FFD058, 0x3EFF5208, 0x00220500)));
        orbCfg.renderer.setMaterials(List.of(additiveMat(TEX_GLOW, 0.66F)));
        ParticleEmitter orbs = new ParticleEmitter(orbCfg);

        ParticleConfig sparkCfg = new ParticleConfig();
        sparkCfg.setLooping(false);
        sparkCfg.setDuration(40);
        sparkCfg.setSimulationSpace(ParticleConfig.Space.World);
        sparkCfg.setStartLifetime(new RandomConstant(16, 32));
        sparkCfg.setStartSpeed(new RandomConstant(0.40F, 1.02F));
        sparkCfg.setStartSize(new NumberFunction3(new RandomConstant(0.15F, 0.29F), new RandomConstant(0.15F, 0.29F), NumberFunction.constant(0.22F)));
        sparkCfg.setStartColor(NumberFunction.color(0xF0FFD870));
        sparkCfg.setMaxParticles(48);
        sparkCfg.emission.setEnable(true);
        sparkCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst sparkBurst = new EmissionSetting.Burst();
        sparkBurst.time = 0.0F;
        sparkBurst.setCount(NumberFunction.constant(32));
        sparkCfg.emission.setBursts(List.of(sparkBurst));
        Hemisphere sparkHemi = new Hemisphere();
        sparkHemi.setRadius(0.28F);
        sparkCfg.shape.setEnable(true);
        sparkCfg.shape.setShape(sparkHemi);
        sparkCfg.colorOverLifetime.setEnable(true);
        sparkCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(0xF8FFE288, 0xC8FF6810, 0x00FF1800)));
        sparkCfg.renderer.setRenderMode(ParticleRendererSetting.Mode.StretchedBillboard);
        sparkCfg.renderer.setVelocityScale(0.40F);
        sparkCfg.renderer.setLengthScale(1.85F);
        sparkCfg.renderer.setMaterials(List.of(additiveMat(TEX_EMBER, 1.12F)));
        sparkCfg.physics.setEnable(true);
        sparkCfg.physics.setGravity(NumberFunction.constant(0.08F));
        sparkCfg.physics.setHasCollision(true);
        sparkCfg.physics.collision.setBlocks(true);
        sparkCfg.physics.setBounceChance(NumberFunction.constant(0.85F));
        sparkCfg.physics.setBounceRate(NumberFunction.constant(0.50F));
        sparkCfg.physics.setBounceSpreadRate(NumberFunction.constant(0.25F));
        sparkCfg.physics.setCollidedFriction(NumberFunction.constant(0.35F));
        ParticleEmitter sparks = new ParticleEmitter(sparkCfg);

        LightObject light = new LightObject();
        light.config.setType(LightConfig.Type.Point);
        light.config.setLooping(false);
        light.config.setLifetime(20);
        light.config.setColor(NumberFunction.color(0xFFFF7A20));
        light.config.setIntensity(NumberFunction.constant(2.40F));
        light.config.setRange(NumberFunction.constant(14.5F));

        FX fx = new FX();
        FXData data = new FXData(List.of(scorch, smoke, floorGlow, shockwave, flash, orbs, sparks, light));
        fx.getFxData().objects().addAll(data.objects());
        explosionFx = fx;
        return explosionFx;
    }

    public static void startFlight(String effectKey, double x, double y, double z) {
        Minecraft mc = Minecraft.getInstance();
        Level level = mc.level;
        if (level == null) return;

        stopFlight(effectKey);

        FXRuntime runtime = getOrBuildFlightFx().createRuntime();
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
        FXRuntime prev = ACTIVE_FLIGHTS.remove(effectKey);
        if (prev != null && !prev.isDestroyed()) {
            prev.destroy(false);
        }
    }

    public static void spawnExplosion(double x, double y, double z) {
        Minecraft mc = Minecraft.getInstance();
        Level level = mc.level;
        if (level == null) return;

        FXRuntime runtime = getOrBuildExplosionFx().createRuntime();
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
