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
    private static final ResourceLocation TEX_RIBBON = ResourceLocation.fromNamespaceAndPath("photon", "textures/kila/gradient_linear.png");
    private static final ResourceLocation TEX_RADIAL = ResourceLocation.fromNamespaceAndPath("photon", "textures/kila/gradient_radial.png");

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

        // 1. Sleek Luminous Ribbon Tail (clean gradient_linear ribbon tapering smoothly to a sharp point)
        TrailConfig ribbonCfg = new TrailConfig();
        ribbonCfg.setLooping(true);
        ribbonCfg.setDuration(100);
        ribbonCfg.setTime(11);
        ribbonCfg.setMaxLength(4.2F);
        ribbonCfg.setLengthFade(0.85F);
        ribbonCfg.setMinVertexDistance(0.06F);
        ribbonCfg.setWidthOverTrail(taperedCurve(0.46F));
        ribbonCfg.setColorOverTrail(new Gradient(new GradientColor(0xDDFFD980, 0xBBFF7A18, 0x77DD2400, 0x00000000)));
        ribbonCfg.renderer.setMaterials(List.of(additiveMat(TEX_RIBBON, 1.38F)));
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
        glowCfg.renderer.setMaterials(List.of(additiveMat(TEX_GLOW, 1.14F)));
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
        sparkCfg.renderer.setMaterials(List.of(additiveMat(TEX_GLOW, 1.55F)));
        ParticleEmitter sparks = new ParticleEmitter(sparkCfg);

        // 4. Dynamic Point Light illuminating terrain & walls in flight
        LightObject light = new LightObject();
        light.config.setType(LightConfig.Type.Point);
        light.config.setLooping(true);
        light.config.setLifetime(100);
        light.config.setColor(NumberFunction.color(0xFFFF7A20));
        light.config.setIntensity(NumberFunction.constant(2.16F));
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

        // 1. Clean Luminous Core Flash (smooth expanding radial light bloom)
        ParticleConfig flashCfg = new ParticleConfig();
        flashCfg.setLooping(false);
        flashCfg.setDuration(20);
        flashCfg.setSimulationSpace(ParticleConfig.Space.World);
        flashCfg.setStartLifetime(NumberFunction.constant(10));
        flashCfg.setStartSpeed(NumberFunction.constant(0.0F));
        flashCfg.setStartSize(new NumberFunction3(1.6F, 1.6F, 1.6F));
        flashCfg.setStartColor(NumberFunction.color(0xCCFFE8A0));
        flashCfg.setMaxParticles(4);
        flashCfg.emission.setEnable(true);
        flashCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst flashBurst = new EmissionSetting.Burst();
        flashBurst.time = 0.0F;
        flashBurst.setCount(NumberFunction.constant(1));
        flashCfg.emission.setBursts(List.of(flashBurst));
        flashCfg.sizeOverLifetime.setEnable(true);
        flashCfg.sizeOverLifetime.setSize(new NumberFunction3(2.4F, 2.4F, 2.4F));
        flashCfg.colorOverLifetime.setEnable(true);
        flashCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(0xDDFFF0B8, 0x99FF7A18, 0x00FF2A00)));
        flashCfg.renderer.setMaterials(List.of(additiveMat(TEX_RADIAL, 1.48F)));
        ParticleEmitter flash = new ParticleEmitter(flashCfg);

        // 2. Soft Expanding Light Halo Orbs (clean radiant glow without messy smoke)
        ParticleConfig haloCfg = new ParticleConfig();
        haloCfg.setLooping(false);
        haloCfg.setDuration(28);
        haloCfg.setSimulationSpace(ParticleConfig.Space.World);
        haloCfg.setStartLifetime(new RandomConstant(12, 20));
        haloCfg.setStartSpeed(new RandomConstant(0.12F, 0.30F));
        haloCfg.setStartSize(new NumberFunction3(new RandomConstant(0.55F, 0.95F), new RandomConstant(0.55F, 0.95F), NumberFunction.constant(0.75F)));
        haloCfg.setStartColor(NumberFunction.color(0x88FF9428));
        haloCfg.setMaxParticles(24);
        haloCfg.emission.setEnable(true);
        haloCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst haloBurst = new EmissionSetting.Burst();
        haloBurst.time = 0.0F;
        haloBurst.setCount(NumberFunction.constant(14));
        haloCfg.emission.setBursts(List.of(haloBurst));
        Sphere haloShape = new Sphere();
        haloShape.setRadius(0.30F);
        haloCfg.shape.setEnable(true);
        haloCfg.shape.setShape(haloShape);
        haloCfg.sizeOverLifetime.setEnable(true);
        haloCfg.sizeOverLifetime.setSize(new NumberFunction3(1.45F, 1.45F, 1.45F));
        haloCfg.colorOverLifetime.setEnable(true);
        haloCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(0x99FFD866, 0x66FF550A, 0x00220500)));
        haloCfg.renderer.setMaterials(List.of(additiveMat(TEX_GLOW, 1.18F)));
        ParticleEmitter halos = new ParticleEmitter(haloCfg);

        // 3. Clean Glowing Light Motes Burst
        ParticleConfig sparkCfg = new ParticleConfig();
        sparkCfg.setLooping(false);
        sparkCfg.setDuration(35);
        sparkCfg.setSimulationSpace(ParticleConfig.Space.World);
        sparkCfg.setStartLifetime(new RandomConstant(16, 26));
        sparkCfg.setStartSpeed(new RandomConstant(0.24F, 0.56F));
        sparkCfg.setStartSize(new NumberFunction3(new RandomConstant(0.09F, 0.17F), new RandomConstant(0.09F, 0.17F), NumberFunction.constant(0.13F)));
        sparkCfg.setGravityModifier(NumberFunction.constant(0.32F));
        sparkCfg.setStartColor(NumberFunction.color(0xEEFFD870));
        sparkCfg.setMaxParticles(48);
        sparkCfg.emission.setEnable(true);
        sparkCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst sparkBurst = new EmissionSetting.Burst();
        sparkBurst.time = 0.0F;
        sparkBurst.setCount(NumberFunction.constant(30));
        sparkCfg.emission.setBursts(List.of(sparkBurst));
        Sphere sparkShape = new Sphere();
        sparkShape.setRadius(0.25F);
        sparkCfg.shape.setEnable(true);
        sparkCfg.shape.setShape(sparkShape);
        sparkCfg.colorOverLifetime.setEnable(true);
        sparkCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(0xFFFFEBA8, 0xCCFF7A18, 0x00FF1800)));
        sparkCfg.renderer.setMaterials(List.of(additiveMat(TEX_GLOW, 1.62F)));
        ParticleEmitter sparks = new ParticleEmitter(sparkCfg);

        // 4. Dynamic Explosion Flash Light
        LightObject light = new LightObject();
        light.config.setType(LightConfig.Type.Point);
        light.config.setLooping(false);
        light.config.setLifetime(18);
        light.config.setColor(NumberFunction.color(0xFFFF7A20));
        light.config.setIntensity(NumberFunction.constant(3.36F));
        light.config.setRange(NumberFunction.constant(12.5F));

        FX fx = new FX();
        FXData data = new FXData(List.of(flash, halos, sparks, light));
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
