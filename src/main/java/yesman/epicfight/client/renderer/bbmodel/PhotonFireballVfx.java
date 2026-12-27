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
    private static final ResourceLocation TEX_TRAIL = ResourceLocation.fromNamespaceAndPath("photon", "textures/kila/trail.png");
    private static final ResourceLocation TEX_TAIL = ResourceLocation.fromNamespaceAndPath("photon", "textures/particle/kila_tail.png");
    private static final ResourceLocation TEX_SPARK = ResourceLocation.fromNamespaceAndPath("photon", "textures/kila/spark.png");
    private static final ResourceLocation TEX_FIRE_PLUME = ResourceLocation.fromNamespaceAndPath("photon", "textures/kila/smoke_burst.png");
    private static final ResourceLocation TEX_RING = ResourceLocation.fromNamespaceAndPath("photon", "textures/kila/ring.png");

    private static FX flightFx;
    private static FX explosionFx;
    private static final Map<String, FXRuntime> ACTIVE_FLIGHTS = new ConcurrentHashMap<>();

    private PhotonFireballVfx() {}

    private static Curve taperedCurve(float startWidth) {
        return new Curve(
                0.0F, startWidth, 0.0F, 1.0F, "Trail", "Width",
                new ECBCurves(0.0F, 1.0F, 0.25F, 0.72F, 0.65F, 0.14F, 1.0F, 0.0F)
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

        // 1a. Inner Hot Core Ribbon Tail (tapers smoothly to a razor-sharp tip)
        TrailConfig coreTrailCfg = new TrailConfig();
        coreTrailCfg.setLooping(true);
        coreTrailCfg.setDuration(100);
        coreTrailCfg.setTime(10);
        coreTrailCfg.setMaxLength(3.8F);
        coreTrailCfg.setLengthFade(0.85F);
        coreTrailCfg.setMinVertexDistance(0.06F);
        coreTrailCfg.setWidthOverTrail(taperedCurve(0.44F));
        coreTrailCfg.setColorOverTrail(new Gradient(new GradientColor(0xEEFFD97D, 0xCCFF6A14, 0x77CC1E00, 0x00000000)));
        coreTrailCfg.renderer.setMaterials(List.of(additiveMat(TEX_TRAIL, 1.45F)));
        TrailEmitter coreTrail = new TrailEmitter(coreTrailCfg);

        // 1b. Outer Fiery Aura Tail (wider, longer, deep orange-crimson flame wake tapering to 0)
        TrailConfig outerTrailCfg = new TrailConfig();
        outerTrailCfg.setLooping(true);
        outerTrailCfg.setDuration(100);
        outerTrailCfg.setTime(13);
        outerTrailCfg.setMaxLength(4.8F);
        outerTrailCfg.setLengthFade(0.90F);
        outerTrailCfg.setMinVertexDistance(0.06F);
        outerTrailCfg.setWidthOverTrail(taperedCurve(0.68F));
        outerTrailCfg.setColorOverTrail(new Gradient(new GradientColor(0x99FF6A18, 0x66D82800, 0x33770A00, 0x00000000)));
        outerTrailCfg.renderer.setMaterials(List.of(additiveMat(TEX_TAIL, 1.18F)));
        TrailEmitter outerTrail = new TrailEmitter(outerTrailCfg);

        // 2. Core Glow Halo (soft warm aura around the fireball without hiding model texture)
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
        glowCfg.renderer.setMaterials(List.of(additiveMat(TEX_GLOW, 1.14F)));
        ParticleEmitter glow = new ParticleEmitter(glowCfg);

        // 3. Swirling Flame Wisps trailing off the fireball
        ParticleConfig flameCfg = new ParticleConfig();
        flameCfg.setLooping(true);
        flameCfg.setDuration(100);
        flameCfg.setSimulationSpace(ParticleConfig.Space.World);
        flameCfg.setStartLifetime(new RandomConstant(8, 14));
        flameCfg.setStartSpeed(new RandomConstant(0.03F, 0.09F));
        flameCfg.setStartSize(new NumberFunction3(new RandomConstant(0.38F, 0.62F), new RandomConstant(0.38F, 0.62F), NumberFunction.constant(0.5F)));
        flameCfg.setStartRotation(new NumberFunction3(NumberFunction.constant(0.0F), NumberFunction.constant(0.0F), new RandomConstant(0.0F, 360.0F)));
        flameCfg.setStartColor(NumberFunction.color(0xAAFF5A10));
        flameCfg.setMaxParticles(48);
        flameCfg.emission.setEnable(true);
        flameCfg.emission.setEmissionRate(NumberFunction.constant(2.0F));
        Sphere flameShape = new Sphere();
        flameShape.setRadius(0.22F);
        flameCfg.shape.setEnable(true);
        flameCfg.shape.setShape(flameShape);
        flameCfg.colorOverLifetime.setEnable(true);
        flameCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(0xBBFF8820, 0x77CC2200, 0x00330500)));
        flameCfg.sizeOverLifetime.setEnable(true);
        flameCfg.sizeOverLifetime.setSize(new NumberFunction3(1.25F, 1.25F, 1.25F));
        flameCfg.renderer.setMaterials(List.of(additiveMat(TEX_FIRE_PLUME, 1.12F)));
        ParticleEmitter flameWisps = new ParticleEmitter(flameCfg);

        // 4. Sharp Streak Fire Sparks
        ParticleConfig sparkCfg = new ParticleConfig();
        sparkCfg.setLooping(true);
        sparkCfg.setDuration(100);
        sparkCfg.setSimulationSpace(ParticleConfig.Space.World);
        sparkCfg.setStartLifetime(new RandomConstant(10, 18));
        sparkCfg.setStartSpeed(new RandomConstant(0.08F, 0.22F));
        sparkCfg.setStartSize(new NumberFunction3(new RandomConstant(0.14F, 0.26F), new RandomConstant(0.14F, 0.26F), NumberFunction.constant(0.20F)));
        sparkCfg.setStartRotation(new NumberFunction3(NumberFunction.constant(0.0F), NumberFunction.constant(0.0F), new RandomConstant(0.0F, 360.0F)));
        sparkCfg.setGravityModifier(NumberFunction.constant(0.25F));
        sparkCfg.setStartColor(NumberFunction.color(0xEEFFD260));
        sparkCfg.setMaxParticles(120);
        sparkCfg.emission.setEnable(true);
        sparkCfg.emission.setEmissionRate(NumberFunction.constant(4.5F));
        Sphere sparkShape = new Sphere();
        sparkShape.setRadius(0.28F);
        sparkCfg.shape.setEnable(true);
        sparkCfg.shape.setShape(sparkShape);
        sparkCfg.colorOverLifetime.setEnable(true);
        sparkCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(0xFFFFE070, 0xEEFF6610, 0x00FF1800)));
        sparkCfg.renderer.setMaterials(List.of(additiveMat(TEX_SPARK, 1.65F)));
        ParticleEmitter sparks = new ParticleEmitter(sparkCfg);

        // 5. Dynamic Point Light illuminating terrain & walls in flight
        LightObject light = new LightObject();
        light.config.setType(LightConfig.Type.Point);
        light.config.setLooping(true);
        light.config.setLifetime(100);
        light.config.setColor(NumberFunction.color(0xFFFF7A20));
        light.config.setIntensity(NumberFunction.constant(2.16F));
        light.config.setRange(NumberFunction.constant(9.0F));
        light.config.setFlicker(0.15F);
        light.config.setFlickerSpeed(15.0F);

        FX fx = new FX();
        FXData data = new FXData(List.of(coreTrail, outerTrail, glow, flameWisps, sparks, light));
        fx.getFxData().objects().addAll(data.objects());
        flightFx = fx;
        return flightFx;
    }

    private static FX getOrBuildExplosionFx() {
        if (explosionFx != null) return explosionFx;

        // 1. Core Flash
        ParticleConfig flashCfg = new ParticleConfig();
        flashCfg.setLooping(false);
        flashCfg.setDuration(20);
        flashCfg.setSimulationSpace(ParticleConfig.Space.World);
        flashCfg.setStartLifetime(NumberFunction.constant(6));
        flashCfg.setStartSpeed(NumberFunction.constant(0.0F));
        flashCfg.setStartSize(new NumberFunction3(2.4F, 2.4F, 2.4F));
        flashCfg.setStartColor(NumberFunction.color(0xCCFFE8A0));
        flashCfg.setMaxParticles(4);
        flashCfg.emission.setEnable(true);
        flashCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst flashBurst = new EmissionSetting.Burst();
        flashBurst.time = 0.0F;
        flashBurst.setCount(NumberFunction.constant(1));
        flashCfg.emission.setBursts(List.of(flashBurst));
        flashCfg.colorOverLifetime.setEnable(true);
        flashCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(0xCCFFE8A0, 0x99FF7A18, 0x00FF2A00)));
        flashCfg.renderer.setMaterials(List.of(additiveMat(TEX_GLOW, 1.62F)));
        ParticleEmitter flash = new ParticleEmitter(flashCfg);

        // 2. Expanding Shockwave Ring
        ParticleConfig ringCfg = new ParticleConfig();
        ringCfg.setLooping(false);
        ringCfg.setDuration(15);
        ringCfg.setSimulationSpace(ParticleConfig.Space.World);
        ringCfg.setStartLifetime(NumberFunction.constant(10));
        ringCfg.setStartSpeed(NumberFunction.constant(0.0F));
        ringCfg.setStartSize(new NumberFunction3(0.6F, 0.6F, 0.6F));
        ringCfg.setStartColor(NumberFunction.color(0xDDFFAA33));
        ringCfg.setMaxParticles(4);
        ringCfg.emission.setEnable(true);
        ringCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst ringBurst = new EmissionSetting.Burst();
        ringBurst.time = 0.0F;
        ringBurst.setCount(NumberFunction.constant(1));
        ringCfg.emission.setBursts(List.of(ringBurst));
        ringCfg.sizeOverLifetime.setEnable(true);
        ringCfg.sizeOverLifetime.setSize(new NumberFunction3(8.0F, 8.0F, 8.0F));
        ringCfg.colorOverLifetime.setEnable(true);
        ringCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(0xDDFFBB44, 0x88FF4400, 0x00000000)));
        ringCfg.renderer.setMaterials(List.of(additiveMat(TEX_RING, 1.55F)));
        ParticleEmitter shockwave = new ParticleEmitter(ringCfg);

        // 3. Turbulent Fire / Plasma Plume Burst
        ParticleConfig plasmaCfg = new ParticleConfig();
        plasmaCfg.setLooping(false);
        plasmaCfg.setDuration(30);
        plasmaCfg.setSimulationSpace(ParticleConfig.Space.World);
        plasmaCfg.setStartLifetime(new RandomConstant(14, 24));
        plasmaCfg.setStartSpeed(new RandomConstant(0.16F, 0.42F));
        plasmaCfg.setStartSize(new NumberFunction3(new RandomConstant(0.70F, 1.25F), new RandomConstant(0.70F, 1.25F), NumberFunction.constant(0.95F)));
        plasmaCfg.setStartRotation(new NumberFunction3(NumberFunction.constant(0.0F), NumberFunction.constant(0.0F), new RandomConstant(0.0F, 360.0F)));
        plasmaCfg.setStartColor(NumberFunction.color(0xBBFF8820));
        plasmaCfg.setMaxParticles(36);
        plasmaCfg.emission.setEnable(true);
        plasmaCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst plasmaBurst = new EmissionSetting.Burst();
        plasmaBurst.time = 0.0F;
        plasmaBurst.setCount(NumberFunction.constant(18));
        plasmaCfg.emission.setBursts(List.of(plasmaBurst));
        Sphere plasmaShape = new Sphere();
        plasmaShape.setRadius(0.35F);
        plasmaCfg.shape.setEnable(true);
        plasmaCfg.shape.setShape(plasmaShape);
        plasmaCfg.colorOverLifetime.setEnable(true);
        plasmaCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(0xBBFFAA33, 0x88CC2200, 0x44660A00, 0x00200500)));
        plasmaCfg.sizeOverLifetime.setEnable(true);
        plasmaCfg.sizeOverLifetime.setSize(new NumberFunction3(1.35F, 1.35F, 1.35F));
        plasmaCfg.renderer.setMaterials(List.of(additiveMat(TEX_FIRE_PLUME, 1.28F)));
        ParticleEmitter plasma = new ParticleEmitter(plasmaCfg);

        // 4. High-velocity Sharp Sparks
        ParticleConfig sparkCfg = new ParticleConfig();
        sparkCfg.setLooping(false);
        sparkCfg.setDuration(35);
        sparkCfg.setSimulationSpace(ParticleConfig.Space.World);
        sparkCfg.setStartLifetime(new RandomConstant(16, 28));
        sparkCfg.setStartSpeed(new RandomConstant(0.34F, 0.78F));
        sparkCfg.setStartSize(new NumberFunction3(new RandomConstant(0.14F, 0.26F), new RandomConstant(0.14F, 0.26F), NumberFunction.constant(0.20F)));
        sparkCfg.setStartRotation(new NumberFunction3(NumberFunction.constant(0.0F), NumberFunction.constant(0.0F), new RandomConstant(0.0F, 360.0F)));
        sparkCfg.setGravityModifier(NumberFunction.constant(0.45F));
        sparkCfg.setStartColor(NumberFunction.color(0xEEFFD166));
        sparkCfg.setMaxParticles(64);
        sparkCfg.emission.setEnable(true);
        sparkCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst sparkBurst = new EmissionSetting.Burst();
        sparkBurst.time = 0.0F;
        sparkBurst.setCount(NumberFunction.constant(40));
        sparkCfg.emission.setBursts(List.of(sparkBurst));
        Sphere sparkShape = new Sphere();
        sparkShape.setRadius(0.3F);
        sparkCfg.shape.setEnable(true);
        sparkCfg.shape.setShape(sparkShape);
        sparkCfg.colorOverLifetime.setEnable(true);
        sparkCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(0xFFFFE8A0, 0xCCFF8018, 0x00FF1800)));
        sparkCfg.renderer.setMaterials(List.of(additiveMat(TEX_SPARK, 1.75F)));
        ParticleEmitter sparks = new ParticleEmitter(sparkCfg);

        // 5. Dynamic Explosion Flash Light
        LightObject light = new LightObject();
        light.config.setType(LightConfig.Type.Point);
        light.config.setLooping(false);
        light.config.setLifetime(18);
        light.config.setColor(NumberFunction.color(0xFFFF6E18));
        light.config.setIntensity(NumberFunction.constant(3.36F));
        light.config.setRange(NumberFunction.constant(12.5F));

        FX fx = new FX();
        FXData data = new FXData(List.of(flash, shockwave, plasma, sparks, light));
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
