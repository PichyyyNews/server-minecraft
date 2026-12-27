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
    private static final ResourceLocation TEX_TRAIL = ResourceLocation.fromNamespaceAndPath("photon", "textures/kila/gradient_linear.png");

    private static FX flightFx;
    private static FX explosionFx;
    private static final Map<String, FXRuntime> ACTIVE_FLIGHTS = new ConcurrentHashMap<>();

    private PhotonFireballVfx() {}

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

        // 1. 3D Ribbon Tail (smooth gradient from white-gold core -> fiery orange -> crimson -> transparent)
        TrailConfig trailCfg = new TrailConfig();
        trailCfg.setLooping(true);
        trailCfg.setDuration(100);
        trailCfg.setTime(11);
        trailCfg.setMaxLength(4.2F);
        trailCfg.setLengthFade(0.85F);
        trailCfg.setMinVertexDistance(0.08F);
        trailCfg.setWidthOverTrail(NumberFunction.constant(0.62F));
        GradientColor trailGrad = new GradientColor(0xFFFFF4C2, 0xFFFF8C24, 0xCCFF2A00, 0x00000000);
        trailCfg.setColorOverTrail(new Gradient(trailGrad));
        trailCfg.renderer.setMaterials(List.of(additiveMat(TEX_TRAIL, 2.4F)));
        TrailEmitter trail = new TrailEmitter(trailCfg);

        // 2. Core Glow Halo (soft bright aura around the fireball)
        ParticleConfig glowCfg = new ParticleConfig();
        glowCfg.setLooping(true);
        glowCfg.setDuration(100);
        glowCfg.setSimulationSpace(ParticleConfig.Space.World);
        glowCfg.setStartLifetime(new RandomConstant(6, 9));
        glowCfg.setStartSpeed(NumberFunction.constant(0.02F));
        glowCfg.setStartSize(new NumberFunction3(1.15F, 1.15F, 1.15F));
        glowCfg.setStartColor(NumberFunction.color(0xD8FF9B2A));
        glowCfg.setMaxParticles(48);
        glowCfg.emission.setEnable(true);
        glowCfg.emission.setEmissionRate(NumberFunction.constant(2.0F));
        glowCfg.colorOverLifetime.setEnable(true);
        glowCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(0xFFFFE58F, 0xCCFF6A10, 0x00FF2200)));
        glowCfg.sizeOverLifetime.setEnable(true);
        glowCfg.sizeOverLifetime.setSize(new NumberFunction3(0.85F, 0.85F, 0.85F));
        glowCfg.renderer.setMaterials(List.of(additiveMat(TEX_GLOW, 2.6F)));
        ParticleEmitter glow = new ParticleEmitter(glowCfg);

        // 3. Trailing Fire Sparks
        ParticleConfig sparkCfg = new ParticleConfig();
        sparkCfg.setLooping(true);
        sparkCfg.setDuration(100);
        sparkCfg.setSimulationSpace(ParticleConfig.Space.World);
        sparkCfg.setStartLifetime(new RandomConstant(10, 18));
        sparkCfg.setStartSpeed(new RandomConstant(0.06F, 0.16F));
        sparkCfg.setStartSize(new NumberFunction3(new RandomConstant(0.14F, 0.24F), new RandomConstant(0.14F, 0.24F), NumberFunction.constant(0.18F)));
        sparkCfg.setGravityModifier(NumberFunction.constant(0.22F));
        sparkCfg.setStartColor(NumberFunction.color(0xFFFFC04D));
        sparkCfg.setMaxParticles(120);
        sparkCfg.emission.setEnable(true);
        sparkCfg.emission.setEmissionRate(NumberFunction.constant(3.5F));
        Sphere sparkShape = new Sphere();
        sparkShape.setRadius(0.25F);
        sparkCfg.shape.setEnable(true);
        sparkCfg.shape.setShape(sparkShape);
        sparkCfg.colorOverLifetime.setEnable(true);
        sparkCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(0xFFFFF0A0, 0xFFFF7A18, 0x00FF1A00)));
        sparkCfg.renderer.setMaterials(List.of(additiveMat(TEX_GLOW, 2.8F)));
        ParticleEmitter sparks = new ParticleEmitter(sparkCfg);

        // 4. Dynamic Point Light illuminating terrain & walls in flight
        LightObject light = new LightObject();
        light.config.setType(LightConfig.Type.Point);
        light.config.setLooping(true);
        light.config.setLifetime(100);
        light.config.setColor(NumberFunction.color(0xFFFF7A20));
        light.config.setIntensity(NumberFunction.constant(3.4F));
        light.config.setRange(NumberFunction.constant(10.0F));
        light.config.setFlicker(0.18F);
        light.config.setFlickerSpeed(15.0F);

        FX fx = new FX();
        FXData data = new FXData(List.of(trail, glow, sparks, light));
        fx.getFxData().objects().addAll(data.objects());
        flightFx = fx;
        return flightFx;
    }

    private static FX getOrBuildExplosionFx() {
        if (explosionFx != null) return explosionFx;

        // 1. Bright Core Flash
        ParticleConfig flashCfg = new ParticleConfig();
        flashCfg.setLooping(false);
        flashCfg.setDuration(20);
        flashCfg.setSimulationSpace(ParticleConfig.Space.World);
        flashCfg.setStartLifetime(NumberFunction.constant(9));
        flashCfg.setStartSpeed(NumberFunction.constant(0.0F));
        flashCfg.setStartSize(new NumberFunction3(3.8F, 3.8F, 3.8F));
        flashCfg.setStartColor(NumberFunction.color(0xFFFFF2B2));
        flashCfg.setMaxParticles(4);
        flashCfg.emission.setEnable(true);
        flashCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst flashBurst = new EmissionSetting.Burst();
        flashBurst.time = 0.0F;
        flashBurst.setCount(NumberFunction.constant(1));
        flashCfg.emission.setBursts(List.of(flashBurst));
        flashCfg.colorOverLifetime.setEnable(true);
        flashCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(0xFFFFFFFF, 0xFFFF9820, 0x00FF2A00)));
        flashCfg.renderer.setMaterials(List.of(additiveMat(TEX_GLOW, 3.2F)));
        ParticleEmitter flash = new ParticleEmitter(flashCfg);

        // 2. Spherical Plasma Burst
        ParticleConfig plasmaCfg = new ParticleConfig();
        plasmaCfg.setLooping(false);
        plasmaCfg.setDuration(30);
        plasmaCfg.setSimulationSpace(ParticleConfig.Space.World);
        plasmaCfg.setStartLifetime(new RandomConstant(14, 24));
        plasmaCfg.setStartSpeed(new RandomConstant(0.16F, 0.40F));
        plasmaCfg.setStartSize(new NumberFunction3(new RandomConstant(0.75F, 1.40F), new RandomConstant(0.75F, 1.40F), NumberFunction.constant(1.0F)));
        plasmaCfg.setStartColor(NumberFunction.color(0xFFFF8C24));
        plasmaCfg.setMaxParticles(48);
        plasmaCfg.emission.setEnable(true);
        plasmaCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst plasmaBurst = new EmissionSetting.Burst();
        plasmaBurst.time = 0.0F;
        plasmaBurst.setCount(NumberFunction.constant(28));
        plasmaCfg.emission.setBursts(List.of(plasmaBurst));
        Sphere plasmaShape = new Sphere();
        plasmaShape.setRadius(0.35F);
        plasmaCfg.shape.setEnable(true);
        plasmaCfg.shape.setShape(plasmaShape);
        plasmaCfg.colorOverLifetime.setEnable(true);
        plasmaCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(0xFFFFE066, 0xEEFF6610, 0xAA881100, 0x00200500)));
        plasmaCfg.renderer.setMaterials(List.of(additiveMat(TEX_GLOW, 2.5F)));
        ParticleEmitter plasma = new ParticleEmitter(plasmaCfg);

        // 3. High-velocity Sparks
        ParticleConfig sparkCfg = new ParticleConfig();
        sparkCfg.setLooping(false);
        sparkCfg.setDuration(35);
        sparkCfg.setSimulationSpace(ParticleConfig.Space.World);
        sparkCfg.setStartLifetime(new RandomConstant(16, 28));
        sparkCfg.setStartSpeed(new RandomConstant(0.32F, 0.72F));
        sparkCfg.setStartSize(new NumberFunction3(new RandomConstant(0.12F, 0.24F), new RandomConstant(0.12F, 0.24F), NumberFunction.constant(0.18F)));
        sparkCfg.setGravityModifier(NumberFunction.constant(0.45F));
        sparkCfg.setStartColor(NumberFunction.color(0xFFFFD166));
        sparkCfg.setMaxParticles(64);
        sparkCfg.emission.setEnable(true);
        sparkCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst sparkBurst = new EmissionSetting.Burst();
        sparkBurst.time = 0.0F;
        sparkBurst.setCount(NumberFunction.constant(36));
        sparkCfg.emission.setBursts(List.of(sparkBurst));
        Sphere sparkShape = new Sphere();
        sparkShape.setRadius(0.3F);
        sparkCfg.shape.setEnable(true);
        sparkCfg.shape.setShape(sparkShape);
        sparkCfg.colorOverLifetime.setEnable(true);
        sparkCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(0xFFFFFFFF, 0xFFFF9020, 0x00FF1800)));
        sparkCfg.renderer.setMaterials(List.of(additiveMat(TEX_GLOW, 3.0F)));
        ParticleEmitter sparks = new ParticleEmitter(sparkCfg);

        // 4. Dynamic Explosion Flash Light
        LightObject light = new LightObject();
        light.config.setType(LightConfig.Type.Point);
        light.config.setLooping(false);
        light.config.setLifetime(18);
        light.config.setColor(NumberFunction.color(0xFFFF6E18));
        light.config.setIntensity(NumberFunction.constant(6.5F));
        light.config.setRange(NumberFunction.constant(15.0F));

        FX fx = new FX();
        FXData data = new FXData(List.of(flash, plasma, sparks, light));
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
