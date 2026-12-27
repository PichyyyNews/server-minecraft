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

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Full AAA Fireball VFX powered by Photon 2:
 *  - Flight: 3D HDR additive ribbon tail + core glow aura + trailing fire sparks + dynamic point light
 *  - Explosion: Core flash + expanding spherical plasma burst + high-velocity fire sparks + flash point light
 */
public final class PhotonFireballVfx {
    private static final ResourceLocation TEX_GLOW = ResourceLocation.fromNamespaceAndPath("photon", "textures/kila/glow.png");
    private static final ResourceLocation TEX_RIBBON = ResourceLocation.fromNamespaceAndPath("photon", "textures/kila/gradient_linear.png");
    private static final ResourceLocation TEX_RING = ResourceLocation.fromNamespaceAndPath("photon", "textures/kila/ring.png");
    private static final ResourceLocation TEX_SPARK = ResourceLocation.fromNamespaceAndPath("photon", "textures/kila/spark.png");
    private static final ResourceLocation TEX_SOFT = ResourceLocation.fromNamespaceAndPath("photon", "textures/kila/soft_circle.png");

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
        tm.setHdr(new HDRColor(1.0F, 0.92F, 0.78F, 1.0F, hdrIntensity));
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

    private static FX getOrBuildFlightFx() {
        if (flightFx != null) return flightFx;

        // 1. Sleek Luminous Ribbon Tail (slimmer 0.24F head width, warm gold-orange taper)
        TrailConfig ribbonCfg = new TrailConfig();
        ribbonCfg.setLooping(true);
        ribbonCfg.setDuration(100);
        ribbonCfg.setTime(14);
        ribbonCfg.setMaxLength(0.0F);
        ribbonCfg.setLengthFade(0.0F);
        ribbonCfg.setMinVertexDistance(0.04F);
        ribbonCfg.setWidthOverTrail(tailToHeadTaperCurve(0.28F));
        ribbonCfg.setColorOverTrail(new Gradient(new GradientColor(0x00000000, 0x66BB1800, 0xAAFF5A10, 0xCCFFAA33)));
        ribbonCfg.renderer.setMaterials(List.of(additiveMat(TEX_RIBBON, 1.06F)));
        TrailEmitter ribbon = new TrailEmitter(ribbonCfg);

        // 2. Core Light Aura (soft warm glow around the fireball while keeping .bbmodel texture visible)
        ParticleConfig glowCfg = new ParticleConfig();
        glowCfg.setLooping(true);
        glowCfg.setDuration(100);
        glowCfg.setSimulationSpace(ParticleConfig.Space.World);
        glowCfg.setStartLifetime(new RandomConstant(5, 7));
        glowCfg.setStartSpeed(NumberFunction.constant(0.02F));
        glowCfg.setStartSize(new NumberFunction3(0.95F, 0.95F, 0.95F));
        glowCfg.setStartColor(NumberFunction.color(0x55FF8822));
        glowCfg.setMaxParticles(16);
        glowCfg.emission.setEnable(true);
        glowCfg.emission.setEmissionRate(NumberFunction.constant(0.65F));
        glowCfg.colorOverLifetime.setEnable(true);
        glowCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(0x66FFCC66, 0x44FF550A, 0x00FF2200)));
        glowCfg.sizeOverLifetime.setEnable(true);
        glowCfg.sizeOverLifetime.setSize(new NumberFunction3(0.75F, 0.75F, 0.75F));
        glowCfg.renderer.setMaterials(List.of(additiveMat(TEX_GLOW, 1.03F)));
        ParticleEmitter glow = new ParticleEmitter(glowCfg);

        // 3. Clean Glowing Light Motes / Sparks
        ParticleConfig sparkCfg = new ParticleConfig();
        sparkCfg.setLooping(true);
        sparkCfg.setDuration(100);
        sparkCfg.setSimulationSpace(ParticleConfig.Space.World);
        sparkCfg.setStartLifetime(new RandomConstant(10, 18));
        sparkCfg.setStartSpeed(new RandomConstant(0.05F, 0.14F));
        sparkCfg.setStartSize(new NumberFunction3(new RandomConstant(0.09F, 0.17F), new RandomConstant(0.09F, 0.17F), NumberFunction.constant(0.13F)));
        sparkCfg.setGravityModifier(NumberFunction.constant(0.18F));
        sparkCfg.setStartColor(NumberFunction.color(0xEEFFD260));
        sparkCfg.setMaxParticles(80);
        sparkCfg.emission.setEnable(true);
        sparkCfg.emission.setEmissionRate(NumberFunction.constant(2.5F));
        Sphere sparkShape = new Sphere();
        sparkShape.setRadius(0.24F);
        sparkCfg.shape.setEnable(true);
        sparkCfg.shape.setShape(sparkShape);
        sparkCfg.colorOverLifetime.setEnable(true);
        sparkCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(0xFFFFE590, 0xCCFF6A14, 0x00FF1800)));
        sparkCfg.renderer.setMaterials(List.of(additiveMat(TEX_GLOW, 1.40F)));
        ParticleEmitter sparks = new ParticleEmitter(sparkCfg);

        // 4. Dynamic Point Light illuminating terrain & walls in flight
        LightObject light = new LightObject();
        light.config.setType(LightConfig.Type.Point);
        light.config.setLooping(true);
        light.config.setLifetime(100);
        light.config.setColor(NumberFunction.color(0xFFFF7A20));
        light.config.setIntensity(NumberFunction.constant(1.94F));
        light.config.setRange(NumberFunction.constant(9.0F));
        light.config.setFlicker(0.12F);
        light.config.setFlickerSpeed(15.0F);

        FX fx = new FX();
        FXData data = new FXData(List.of(ribbon, glow, sparks, light));
        fx.getFxData().objects().addAll(data.objects());
        flightFx = fx;
        return flightFx;
    }

    private static FX getOrBuildExplosionFx() {
        if (explosionFx != null) return explosionFx;

        // 1. Radiant Nova Core Flash (expands rapidly from 0.6x to 3.6x)
        ParticleConfig flashCfg = new ParticleConfig();
        flashCfg.setLooping(false);
        flashCfg.setDuration(20);
        flashCfg.setSimulationSpace(ParticleConfig.Space.World);
        flashCfg.setStartLifetime(NumberFunction.constant(12));
        flashCfg.setStartSpeed(NumberFunction.constant(0.0F));
        flashCfg.setStartSize(new NumberFunction3(1.6F, 1.6F, 1.6F));
        flashCfg.setStartColor(NumberFunction.color(0x99FFD870));
        flashCfg.setMaxParticles(4);
        flashCfg.emission.setEnable(true);
        flashCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst flashBurst = new EmissionSetting.Burst();
        flashBurst.time = 0.0F;
        flashBurst.setCount(NumberFunction.constant(1));
        flashCfg.emission.setBursts(List.of(flashBurst));
        flashCfg.sizeOverLifetime.setEnable(true);
        Curve flashExpand = linearCurve(0.0F, 4.0F, 0.6F, 3.6F);
        flashCfg.sizeOverLifetime.setSize(new NumberFunction3(flashExpand, flashExpand, flashExpand));
        flashCfg.colorOverLifetime.setEnable(true);
        flashCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(0x99FFD870, 0x66FF6610, 0x00FF2200)));
        flashCfg.renderer.setMaterials(List.of(additiveMat(TEX_GLOW, 0.78F)));
        ParticleEmitter flash = new ParticleEmitter(flashCfg);

        // 2. Expanding Luminous Shockwave Ring
        ParticleConfig ringCfg = new ParticleConfig();
        ringCfg.setLooping(false);
        ringCfg.setDuration(20);
        ringCfg.setSimulationSpace(ParticleConfig.Space.World);
        ringCfg.setStartLifetime(NumberFunction.constant(12));
        ringCfg.setStartSpeed(NumberFunction.constant(0.0F));
        ringCfg.setStartSize(new NumberFunction3(1.0F, 1.0F, 1.0F));
        ringCfg.setStartColor(NumberFunction.color(0xAAFFBB44));
        ringCfg.setMaxParticles(4);
        ringCfg.emission.setEnable(true);
        ringCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst ringBurst = new EmissionSetting.Burst();
        ringBurst.time = 0.0F;
        ringBurst.setCount(NumberFunction.constant(1));
        ringCfg.emission.setBursts(List.of(ringBurst));
        ringCfg.sizeOverLifetime.setEnable(true);
        Curve ringExpand = linearCurve(0.0F, 6.5F, 0.8F, 5.8F);
        ringCfg.sizeOverLifetime.setSize(new NumberFunction3(ringExpand, ringExpand, ringExpand));
        ringCfg.colorOverLifetime.setEnable(true);
        ringCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(0xAAFFBB44, 0x55FF4400, 0x00000000)));
        ringCfg.renderer.setRenderMode(ParticleRendererSetting.Mode.Horizontal);
        ringCfg.renderer.setMaterials(List.of(additiveMat(TEX_RING, 0.88F)));
        ParticleEmitter shockwave = new ParticleEmitter(ringCfg);

        // 3. Outward Bursting Light Orbs (20 radiant orbs, controlled alpha so center doesn't blow out)
        ParticleConfig haloCfg = new ParticleConfig();
        haloCfg.setLooping(false);
        haloCfg.setDuration(30);
        haloCfg.setSimulationSpace(ParticleConfig.Space.World);
        haloCfg.setStartLifetime(new RandomConstant(12, 22));
        haloCfg.setStartSpeed(new RandomConstant(0.25F, 0.85F));
        haloCfg.setStartSize(new NumberFunction3(new RandomConstant(0.55F, 1.10F), new RandomConstant(0.55F, 1.10F), NumberFunction.constant(0.80F)));
        haloCfg.setStartColor(NumberFunction.color(0x77FF8820));
        haloCfg.setMaxParticles(32);
        haloCfg.emission.setEnable(true);
        haloCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst haloBurst = new EmissionSetting.Burst();
        haloBurst.time = 0.0F;
        haloBurst.setCount(NumberFunction.constant(20));
        haloCfg.emission.setBursts(List.of(haloBurst));
        Sphere haloShape = new Sphere();
        haloShape.setRadius(0.22F);
        haloCfg.shape.setEnable(true);
        haloCfg.shape.setShape(haloShape);
        haloCfg.sizeOverLifetime.setEnable(true);
        Curve orbShrink = linearCurve(0.0F, 1.5F, 1.3F, 0.15F);
        haloCfg.sizeOverLifetime.setSize(new NumberFunction3(orbShrink, orbShrink, orbShrink));
        haloCfg.colorOverLifetime.setEnable(true);
        haloCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(0x77FFD055, 0x44FF550A, 0x00220500)));
        haloCfg.renderer.setMaterials(List.of(additiveMat(TEX_GLOW, 0.68F)));
        ParticleEmitter halos = new ParticleEmitter(haloCfg);

        // 4. Epic Shower of Glowing Sparks (90 sparks arcing outward & raining down)
        ParticleConfig sparkCfg = new ParticleConfig();
        sparkCfg.setLooping(false);
        sparkCfg.setDuration(40);
        sparkCfg.setSimulationSpace(ParticleConfig.Space.World);
        sparkCfg.setStartLifetime(new RandomConstant(18, 32));
        sparkCfg.setStartSpeed(new RandomConstant(0.45F, 1.15F));
        sparkCfg.setStartSize(new NumberFunction3(new RandomConstant(0.26F, 0.52F), new RandomConstant(0.26F, 0.52F), NumberFunction.constant(0.38F)));
        sparkCfg.setGravityModifier(NumberFunction.constant(0.42F));
        sparkCfg.setStartColor(NumberFunction.color(0xF5FFD870));
        sparkCfg.setMaxParticles(110);
        sparkCfg.emission.setEnable(true);
        sparkCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst sparkBurst = new EmissionSetting.Burst();
        sparkBurst.time = 0.0F;
        sparkBurst.setCount(NumberFunction.constant(80));
        sparkCfg.emission.setBursts(List.of(sparkBurst));
        Hemisphere sparkShape = new Hemisphere();
        sparkShape.setRadius(0.30F);
        sparkCfg.shape.setEnable(true);
        sparkCfg.shape.setShape(sparkShape);
        sparkCfg.colorOverLifetime.setEnable(true);
        sparkCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(0xFFFFE598, 0xCCFF6A14, 0x00FF1800)));
        sparkCfg.renderer.setRenderMode(ParticleRendererSetting.Mode.StretchedBillboard);
        sparkCfg.renderer.setVelocityScale(0.55F);
        sparkCfg.renderer.setLengthScale(2.6F);
        sparkCfg.renderer.setMaterials(List.of(additiveMat(TEX_SPARK, 1.22F)));
        sparkCfg.physics.setEnable(true);
        sparkCfg.physics.setGravity(NumberFunction.constant(0.08F));
        sparkCfg.physics.setHasCollision(true);
        sparkCfg.physics.collision.setBlocks(true);
        sparkCfg.physics.setBounceChance(NumberFunction.constant(0.85F));
        sparkCfg.physics.setBounceRate(NumberFunction.constant(0.52F));
        sparkCfg.physics.setBounceSpreadRate(NumberFunction.constant(0.25F));
        sparkCfg.physics.setCollidedFriction(NumberFunction.constant(0.35F));
        ParticleEmitter sparks = new ParticleEmitter(sparkCfg);

        // 5. Dynamic Explosion Flash Light
        LightObject light = new LightObject();
        light.config.setType(LightConfig.Type.Point);
        light.config.setLooping(false);
        light.config.setLifetime(22);
        light.config.setColor(NumberFunction.color(0xFFFF7A20));
        light.config.setIntensity(NumberFunction.constant(2.4F));
        light.config.setRange(NumberFunction.constant(16.0F));

        // 6. Grounded HORIZONTAL floor glow pool (anchors explosion firmly to the terrain!)
        ParticleConfig floorCfg = new ParticleConfig();
        floorCfg.setLooping(false);
        floorCfg.setDuration(26);
        floorCfg.setSimulationSpace(ParticleConfig.Space.World);
        floorCfg.setStartLifetime(NumberFunction.constant(22));
        floorCfg.setStartSpeed(NumberFunction.constant(0.0F));
        floorCfg.setStartSize(new NumberFunction3(3.6F, 3.6F, 3.6F));
        floorCfg.setStartColor(NumberFunction.color(0x80FF7818));
        floorCfg.setMaxParticles(2);
        floorCfg.emission.setEnable(true);
        floorCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst fgb = new EmissionSetting.Burst();
        fgb.time = 0.0F;
        fgb.setCount(NumberFunction.constant(1));
        floorCfg.emission.setBursts(List.of(fgb));
        floorCfg.sizeOverLifetime.setEnable(true);
        Curve fgExp = linearCurve(0.0F, 2.2F, 0.7F, 1.9F);
        floorCfg.sizeOverLifetime.setSize(new NumberFunction3(fgExp, fgExp, fgExp));
        floorCfg.colorOverLifetime.setEnable(true);
        floorCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(0x88FFBB44, 0x50FF5508, 0x00220500)));
        floorCfg.renderer.setRenderMode(ParticleRendererSetting.Mode.Horizontal);
        floorCfg.renderer.setMaterials(List.of(additiveMat(TEX_SOFT, 0.85F)));
        ParticleEmitter floorGlow = new ParticleEmitter(floorCfg);

        FX fx = new FX();
        FXData data = new FXData(List.of(floorGlow, flash, shockwave, halos, sparks, light));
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
        runtime.getRoot().updatePos(new org.joml.Vector3f((float) x, (float) y, (float) z));
        Vector3d lastPos = new Vector3d(x, y, z);
        IEffectExecutor executor = new IEffectExecutor() {
            @Override
            public Level getLevel() {
                return Minecraft.getInstance().level;
            }

            @Override
            public void updateFXObjectTick(IFXObject fxObject) {
                if (fxObject == runtime.getRoot() && BbModelVfxClient.getLivePosition(effectKey, lastPos)) {
                    fxObject.updatePos(new org.joml.Vector3f((float) lastPos.x, (float) lastPos.y, (float) lastPos.z));
                }
            }

            @Override
            public void updateFXObjectFrame(IFXObject fxObject, float partialTick) {
                if (fxObject == runtime.getRoot() && BbModelVfxClient.getLivePosition(effectKey, lastPos)) {
                    fxObject.updatePos(new org.joml.Vector3f((float) lastPos.x, (float) lastPos.y, (float) lastPos.z));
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
        runtime.getRoot().updatePos(new org.joml.Vector3f((float) x, (float) y, (float) z));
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
