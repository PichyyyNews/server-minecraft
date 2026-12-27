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
 * Tailored AAA Photon 2 VFX engine for ALL 6 MMO skill packs:
 *  - Per-projectile individualized ribbons & trailing particles (arrows keep feathered trail; fire/ice/blood use sleek comet ribbon)
 *  - Split Air + Raycasted Ground Projection on explosions/bursts so rings & scorches ALWAYS sit flush on blocks (never float!)
 *  - SimulationSpace.Local on player-attached floor runes, charge rings & foot glows -> 144Hz butter-smooth tracking under feet (zero warping!)
 *  - Exact 1:1 Radius Ground AOE Telegraph (`photon_aoe_<theme>`, scale = gameplay radius) with crisp perimeter ring + subtle interior tint
 *  - Built-in Environmental Atmosphere per element (Ice snow+frost mist, Fire ash+dust, Thunder ozone static, Holy sunlit motes, Blood mist+dust, Wind breeze wisps)
 */
public final class PhotonSkillVfx {
    // Audited Photon textures
    private static final ResourceLocation TEX_GLOW = ResourceLocation.fromNamespaceAndPath("photon", "textures/kila/glow.png");
    private static final ResourceLocation TEX_RADIAL = ResourceLocation.fromNamespaceAndPath("photon", "textures/kila/gradient_radial.png");
    private static final ResourceLocation TEX_RIBBON = ResourceLocation.fromNamespaceAndPath("photon", "textures/kila/gradient_linear.png");
    private static final ResourceLocation TEX_FEATHER_TRAIL = ResourceLocation.fromNamespaceAndPath("photon", "textures/kila/trail.png");
    private static final ResourceLocation TEX_WAVE_TRAIL = ResourceLocation.fromNamespaceAndPath("photon", "textures/particle/kila_tail.png");
    private static final ResourceLocation TEX_LASER = ResourceLocation.fromNamespaceAndPath("photon", "textures/particle/laser.png");
    private static final ResourceLocation TEX_THIN_RING = ResourceLocation.fromNamespaceAndPath("photon", "textures/particle/ring.png");
    private static final ResourceLocation TEX_RUNE = ResourceLocation.fromNamespaceAndPath("photon", "textures/kila/rune_circle.png");
    private static final ResourceLocation TEX_SLASH = ResourceLocation.fromNamespaceAndPath("photon", "textures/kila/slash.png");

    // Custom verified element textures in assets/epicfight/textures/vfx/
    private static final ResourceLocation TEX_EMBER = ResourceLocation.fromNamespaceAndPath("epicfight", "textures/vfx/ember_tear.png");
    private static final ResourceLocation TEX_ICE = ResourceLocation.fromNamespaceAndPath("epicfight", "textures/vfx/ice_shard.png");
    private static final ResourceLocation TEX_BOLT = ResourceLocation.fromNamespaceAndPath("epicfight", "textures/vfx/electric_bolt.png");
    private static final ResourceLocation TEX_HOLY = ResourceLocation.fromNamespaceAndPath("epicfight", "textures/vfx/holy_mote.png");
    private static final ResourceLocation TEX_BLOOD = ResourceLocation.fromNamespaceAndPath("epicfight", "textures/vfx/blood_drop.png");
    private static final ResourceLocation TEX_WIND = ResourceLocation.fromNamespaceAndPath("epicfight", "textures/vfx/wind_wisp.png");
    private static final ResourceLocation TEX_SCORCH = ResourceLocation.fromNamespaceAndPath("epicfight", "textures/vfx/ground_scorch.png");
    private static final ResourceLocation TEX_PUFF = ResourceLocation.fromNamespaceAndPath("epicfight", "textures/vfx/soft_puff.png");

    public enum Theme {
        FIRE(0xFFD870, 0xFF6A14, 0xBB1800, 0xFF7A20, 0x160A06, 0x281812, 1.0F, 0.90F, 0.74F, TEX_EMBER, TEX_FEATHER_TRAIL, true),
        ICE(0xE8FAFF, 0x4FD4FF, 0x1664CC, 0x62D6FF, 0x0A1828, 0x9AD8F0, 0.82F, 0.96F, 1.0F, TEX_ICE, TEX_LASER, false),
        THUNDER(0xF0D8FF, 0xA844FF, 0x4E12B8, 0xA44EFF, 0x120A24, 0x221636, 0.92F, 0.82F, 1.0F, TEX_BOLT, TEX_WAVE_TRAIL, false),
        ARCANE(0xB8F0FF, 0x7A44FF, 0x321288, 0x7C66FF, 0x140A26, 0x22183A, 0.84F, 0.86F, 1.0F, TEX_HOLY, TEX_LASER, false),
        HOLY(0xFFF6CC, 0xFFCA48, 0xCC7E08, 0xFFD46B, 0x1C1408, 0x3A2E14, 1.0F, 0.95F, 0.78F, TEX_HOLY, TEX_FEATHER_TRAIL, false),
        EMERALD(0xE4FFA0, 0x48CC28, 0x127814, 0x6CE044, 0x0A180E, 0x1E3422, 0.82F, 1.0F, 0.76F, TEX_WIND, TEX_FEATHER_TRAIL, false),
        BLOOD(0xFF8894, 0xCC1424, 0x5A040C, 0xD82030, 0x1E0406, 0x2A0A0E, 1.0F, 0.72F, 0.76F, TEX_BLOOD, TEX_FEATHER_TRAIL, true),
        WIND(0xE0FFFF, 0x55DDEE, 0x147898, 0x6AE8F5, 0x0A181E, 0x263E48, 0.84F, 0.96F, 1.0F, TEX_WIND, TEX_FEATHER_TRAIL, false),
        HEAL(0xFFF9C8, 0xAEFF42, 0x2FA818, 0xA6F85C, 0x0C1A0C, 0x223822, 0.88F, 1.0F, 0.78F, TEX_HOLY, TEX_FEATHER_TRAIL, false);

        final int coreRgb, midRgb, deepRgb, lightRgb, scorchRgb, puffRgb;
        final float tintR, tintG, tintB;
        final ResourceLocation elemTex;
        final ResourceLocation beamTex;
        final boolean stretchElem;

        Theme(int coreRgb, int midRgb, int deepRgb, int lightRgb, int scorchRgb, int puffRgb,
              float tintR, float tintG, float tintB,
              ResourceLocation elemTex, ResourceLocation beamTex, boolean stretchElem) {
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

    /** Individualized projectile ribbon & trailing particle design — each weapon/spell has its own authentic look! */
    public enum TailSpec {
        // Ice: crisp glacial gradient ribbon + delicate rotating ice crystals
        GLACIAL_SPIKE(Theme.ICE, TEX_RIBBON, TEX_ICE, false, 0.20F, 12, 0.50F, 0.14F, 1.40F),
        // Fire heavy projectiles: smooth tapered gradient ribbon + round glowing fire orbs (NO arrow feathers!)
        METEOR(Theme.FIRE, TEX_RIBBON, TEX_GLOW, false, 0.68F, 18, 1.65F, 0.18F, 2.90F),
        FIREBLAST_BEAM(Theme.FIRE, TEX_RIBBON, TEX_GLOW, false, 0.54F, 14, 1.25F, 0.16F, 2.40F),
        // Cleric waves: silky feathered golden ribbon + gentle floating holy light motes
        HOLY_WAVE(Theme.HOLY, TEX_FEATHER_TRAIL, TEX_HOLY, false, 0.52F, 14, 1.00F, 0.16F, 1.95F),
        CROSS_WAVE(Theme.HOLY, TEX_FEATHER_TRAIL, TEX_HOLY, false, 0.46F, 14, 0.95F, 0.16F, 1.85F),
        // Arrows (user confirmed arrows look great!): feathered trail + wind/ember streaks
        ARROW_EMERALD(Theme.EMERALD, TEX_FEATHER_TRAIL, TEX_WIND, false, 0.11F, 10, 0.28F, 0.13F, 1.05F),
        ARROW_FIRE(Theme.FIRE, TEX_FEATHER_TRAIL, TEX_EMBER, true, 0.15F, 12, 0.36F, 0.15F, 1.35F),
        SHOT_OF_DESTRUCTION(Theme.FIRE, TEX_FEATHER_TRAIL, TEX_EMBER, true, 0.42F, 16, 1.05F, 0.20F, 2.20F),
        // Vampire needle: razor-thin sharp crimson ribbon + tiny crimson droplets
        BLOOD_NEEDLE(Theme.BLOOD, TEX_RIBBON, TEX_BLOOD, true, 0.07F, 9, 0.22F, 0.11F, 0.95F),
        DEFAULT_ARCANE(Theme.ARCANE, TEX_RIBBON, TEX_HOLY, false, 0.22F, 12, 0.50F, 0.14F, 1.35F);

        final Theme theme;
        final ResourceLocation ribbonTex;
        final ResourceLocation moteTex;
        final boolean stretchMote;
        final float headWidth;
        final int timeTicks;
        final float glowSize;
        final float moteSize;
        final float lightIntensity;

        TailSpec(Theme theme, ResourceLocation ribbonTex, ResourceLocation moteTex, boolean stretchMote,
                 float headWidth, int timeTicks, float glowSize, float moteSize, float lightIntensity) {
            this.theme = theme;
            this.ribbonTex = ribbonTex;
            this.moteTex = moteTex;
            this.stretchMote = stretchMote;
            this.headWidth = headWidth;
            this.timeTicks = timeTicks;
            this.glowSize = glowSize;
            this.moteSize = moteSize;
            this.lightIntensity = lightIntensity;
        }
    }

    private enum Archetype {
        BURST_AIR,
        BURST_GROUND,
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
            case BURST_AIR -> buildBurstAirFx(theme);
            case BURST_GROUND -> buildBurstGroundFx(theme);
            case SLASH_SPARK -> buildSlashSparkFx(theme);
            case PILLAR -> buildPillarFx(theme);
            case RUNE_RING -> buildGroundRuneFx(theme);
            case CHARGE -> buildChargeFx(theme);
            case BUFF_AURA -> buildBuffAuraFx(theme);
            case AURA -> buildAuraFx(theme);
        });
    }

    /** Environmental Atmosphere emitter per element (snowflakes/frost mist for Ice, ash/cinders for Fire, static for Thunder, sunlit motes for Holy, etc.). */
    private static ParticleEmitter buildEnvEmitter(Theme t, float radius, int count, int lifeMin, int lifeMax) {
        ParticleConfig env = new ParticleConfig();
        env.setLooping(false);
        env.setDuration(lifeMax + 6);
        env.setSimulationSpace(ParticleConfig.Space.World);
        env.setStartLifetime(new RandomConstant(lifeMin, lifeMax));
        env.setMaxParticles(Math.max(20, count + 8));
        env.emission.setEnable(true);
        env.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst b = new EmissionSetting.Burst();
        b.time = 0.0F;
        b.setCount(NumberFunction.constant(count));
        env.emission.setBursts(List.of(b));

        Circle area = new Circle();
        area.setRadius(Math.max(1.2F, radius));
        env.shape.setEnable(true);
        env.shape.setShape(area);

        switch (t) {
            case ICE -> {
                // Drifting gentle snowflakes & frost glints falling slowly with wind drift
                env.setStartSpeed(new RandomConstant(0.01F, 0.05F));
                env.setGravityModifier(NumberFunction.constant(0.025F));
                env.setStartSize(new NumberFunction3(new RandomConstant(0.08F, 0.16F), new RandomConstant(0.08F, 0.16F), NumberFunction.constant(0.12F)));
                env.setStartColor(NumberFunction.color(0xD8E8FAFF));
                env.colorOverLifetime.setEnable(true);
                env.colorOverLifetime.setColor(new Gradient(new GradientColor(0xE0F0FCFF, 0xAA66D8FF, 0x001664CC)));
                env.renderer.setMaterials(List.of(additiveMat(TEX_HOLY, t, 0.96F)));
                enableOrganicNoise(env, 0.045F, 1.4F);
            }
            case FIRE -> {
                // Rising glowing cinders & ash drifting upward on heat currents
                env.setStartSpeed(new RandomConstant(0.02F, 0.07F));
                env.setGravityModifier(NumberFunction.constant(-0.04F));
                env.setStartSize(new NumberFunction3(new RandomConstant(0.06F, 0.13F), new RandomConstant(0.06F, 0.13F), NumberFunction.constant(0.09F)));
                env.setStartColor(NumberFunction.color(0xCCFF9830));
                env.colorOverLifetime.setEnable(true);
                env.colorOverLifetime.setColor(new Gradient(new GradientColor(0xDDFFBA48, 0x99FF5208, 0x00220500)));
                env.renderer.setMaterials(List.of(additiveMat(TEX_GLOW, t, 1.05F)));
                enableOrganicNoise(env, 0.045F, 1.6F);
            }
            case THUNDER -> {
                // Flickering static electric motes suspended in the storm air
                env.setStartSpeed(new RandomConstant(0.02F, 0.08F));
                env.setStartSize(new NumberFunction3(new RandomConstant(0.10F, 0.19F), new RandomConstant(0.10F, 0.19F), NumberFunction.constant(0.14F)));
                env.setStartRotation(new NumberFunction3(NumberFunction.constant(0.0F), NumberFunction.constant(0.0F), new RandomConstant(0.0F, 360.0F)));
                env.setStartColor(NumberFunction.color(0xD4F0D8FF));
                env.colorOverLifetime.setEnable(true);
                env.colorOverLifetime.setColor(new Gradient(new GradientColor(0xE8F4E0FF, 0xAA9933FF, 0x00330888)));
                env.renderer.setMaterials(List.of(additiveMat(TEX_BOLT, t, 1.08F)));
                enableOrganicNoise(env, 0.06F, 3.0F);
            }
            case HOLY, HEAL, ARCANE -> {
                // Sunlit cathedral / arcane light dust gently floating upward
                env.setStartSpeed(new RandomConstant(0.01F, 0.05F));
                env.setGravityModifier(NumberFunction.constant(-0.025F));
                env.setStartSize(new NumberFunction3(new RandomConstant(0.08F, 0.15F), new RandomConstant(0.08F, 0.15F), NumberFunction.constant(0.11F)));
                env.setStartColor(NumberFunction.color(t.argb(0xCC, t.coreRgb)));
                env.colorOverLifetime.setEnable(true);
                env.colorOverLifetime.setColor(new Gradient(new GradientColor(t.argb(0xD8, t.coreRgb), t.argb(0x88, t.midRgb), t.argb(0x00, t.deepRgb))));
                env.renderer.setMaterials(List.of(additiveMat(TEX_HOLY, t, 0.94F)));
                enableOrganicNoise(env, 0.035F, 1.3F);
            }
            case BLOOD -> {
                // Rising dark crimson mist & floating ash dust
                env.setStartSpeed(new RandomConstant(0.02F, 0.06F));
                env.setGravityModifier(NumberFunction.constant(-0.02F));
                env.setStartSize(new NumberFunction3(new RandomConstant(0.55F, 1.05F), new RandomConstant(0.55F, 1.05F), NumberFunction.constant(0.80F)));
                env.setStartRotation(new NumberFunction3(NumberFunction.constant(0.0F), NumberFunction.constant(0.0F), new RandomConstant(0.0F, 360.0F)));
                env.setStartColor(NumberFunction.color(0x3C2A080C));
                env.colorOverLifetime.setEnable(true);
                env.colorOverLifetime.setColor(new Gradient(new GradientColor(0x42320A10, 0x261A0406, 0x00140204)));
                env.renderer.setMaterials(List.of(alphaMat(TEX_PUFF)));
                enableOrganicNoise(env, 0.04F, 1.3F);
            }
            default -> {
                // Emerald / Wind: swirling breeze leaf-wisps dancing in the air
                env.setStartSpeed(new RandomConstant(0.04F, 0.12F));
                env.setGravityModifier(NumberFunction.constant(-0.015F));
                env.setStartSize(new NumberFunction3(new RandomConstant(0.12F, 0.22F), new RandomConstant(0.12F, 0.22F), NumberFunction.constant(0.16F)));
                env.setStartRotation(new NumberFunction3(NumberFunction.constant(0.0F), NumberFunction.constant(0.0F), new RandomConstant(0.0F, 360.0F)));
                env.rotationOverLifetime.setEnable(true);
                env.rotationOverLifetime.setRoll(new RandomConstant(-3.0F, 3.0F));
                env.setStartColor(NumberFunction.color(t.argb(0xB8, t.coreRgb)));
                env.colorOverLifetime.setEnable(true);
                env.colorOverLifetime.setColor(new Gradient(new GradientColor(t.argb(0xCC, t.coreRgb), t.argb(0x74, t.midRgb), t.argb(0x00, t.deepRgb))));
                env.renderer.setMaterials(List.of(additiveMat(TEX_WIND, t, 0.94F)));
                enableOrganicNoise(env, 0.06F, 1.8F);
            }
        }
        return new ParticleEmitter(env);
    }

    /** Individualized projectile trail (each weapon/spell gets its own ribbon + mote texture). */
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
                t.argb(0xD0, t.coreRgb)
        )));
        ribbonCfg.renderer.setMaterials(List.of(additiveMat(spec.ribbonTex, t, 1.04F)));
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

        ParticleConfig moteCfg = new ParticleConfig();
        moteCfg.setLooping(true);
        moteCfg.setDuration(100);
        moteCfg.setSimulationSpace(ParticleConfig.Space.World);
        moteCfg.setStartLifetime(new RandomConstant(9, 16));
        moteCfg.setStartSpeed(new RandomConstant(0.04F, 0.12F));
        float minS = spec.moteSize * 0.72F;
        float maxS = spec.moteSize * 1.25F;
        moteCfg.setStartSize(new NumberFunction3(new RandomConstant(minS, maxS), new RandomConstant(minS, maxS), NumberFunction.constant(spec.moteSize)));
        moteCfg.setStartColor(NumberFunction.color(t.argb(0xE0, t.coreRgb)));
        moteCfg.setMaxParticles(44);
        moteCfg.emission.setEnable(true);
        moteCfg.emission.setEmissionRate(NumberFunction.constant(spec == TailSpec.METEOR || spec == TailSpec.SHOT_OF_DESTRUCTION ? 2.6F : 1.6F));
        Sphere shape = new Sphere();
        shape.setRadius(Math.max(0.12F, spec.headWidth * 0.68F));
        moteCfg.shape.setEnable(true);
        moteCfg.shape.setShape(shape);
        moteCfg.colorOverLifetime.setEnable(true);
        moteCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0xEE, t.coreRgb),
                t.argb(0xB8, t.midRgb),
                t.argb(0x00, t.deepRgb)
        )));
        if (spec.stretchMote) {
            moteCfg.renderer.setRenderMode(ParticleRendererSetting.Mode.StretchedBillboard);
            moteCfg.renderer.setVelocityScale(0.35F);
            moteCfg.renderer.setLengthScale(1.6F);
        } else if (spec.moteTex != TEX_GLOW) {
            moteCfg.setStartRotation(new NumberFunction3(NumberFunction.constant(0.0F), NumberFunction.constant(0.0F), new RandomConstant(0.0F, 360.0F)));
            moteCfg.rotationOverLifetime.setEnable(true);
            moteCfg.rotationOverLifetime.setRoll(new RandomConstant(-2.5F, 2.5F));
        }
        moteCfg.renderer.setMaterials(List.of(additiveMat(spec.moteTex, t, 1.18F)));
        enableOrganicNoise(moteCfg, 0.03F, 1.8F);
        ParticleEmitter motes = new ParticleEmitter(moteCfg);

        LightObject light = new LightObject();
        light.config.setType(LightConfig.Type.Point);
        light.config.setLooping(true);
        light.config.setLifetime(100);
        light.config.setColor(NumberFunction.color(t.argb(0xFF, t.lightRgb)));
        light.config.setIntensity(NumberFunction.constant(spec.lightIntensity));
        light.config.setRange(NumberFunction.constant(Math.max(5.5F, spec.lightIntensity * 4.2F)));

        FX fx = new FX();
        fx.getFxData().objects().addAll(new FXData(List.of(ribbon, glow, motes, light)).objects());
        return fx;
    }

    /** Air-centered explosion burst: Alpha-Blend mist/smoke + soft core bloom + 10 orbs + 30 bouncing element silhouettes + Env Atmosphere. */
    private static FX buildBurstAirFx(Theme t) {
        ParticleConfig puffCfg = new ParticleConfig();
        puffCfg.setLooping(false);
        puffCfg.setDuration(34);
        puffCfg.setSimulationSpace(ParticleConfig.Space.World);
        puffCfg.setStartLifetime(new RandomConstant(16, 28));
        puffCfg.setStartSpeed(new RandomConstant(0.14F, 0.34F));
        puffCfg.setStartSize(new NumberFunction3(new RandomConstant(0.80F, 1.40F), new RandomConstant(0.80F, 1.40F), NumberFunction.constant(1.10F)));
        puffCfg.setStartRotation(new NumberFunction3(NumberFunction.constant(0.0F), NumberFunction.constant(0.0F), new RandomConstant(0.0F, 360.0F)));
        puffCfg.setStartColor(NumberFunction.color(t.argb(0x46, t.puffRgb)));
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
                t.argb(0x4A, t.puffRgb),
                t.argb(0x30, t.puffRgb),
                t.argb(0x00, t.puffRgb)
        )));
        puffCfg.renderer.setMaterials(List.of(alphaMat(TEX_PUFF)));
        enableOrganicNoise(puffCfg, 0.045F, 1.4F);
        ParticleEmitter smoke = new ParticleEmitter(puffCfg);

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

        ParticleConfig elemCfg = new ParticleConfig();
        elemCfg.setLooping(false);
        elemCfg.setDuration(40);
        elemCfg.setSimulationSpace(ParticleConfig.Space.World);
        elemCfg.setStartLifetime(new RandomConstant(16, 32));
        elemCfg.setStartSpeed(new RandomConstant(0.38F, 0.96F));
        elemCfg.setStartSize(new NumberFunction3(new RandomConstant(0.16F, 0.31F), new RandomConstant(0.16F, 0.31F), NumberFunction.constant(0.23F)));
        elemCfg.setStartColor(NumberFunction.color(t.argb(0xF0, t.coreRgb)));
        elemCfg.setMaxParticles(44);
        elemCfg.emission.setEnable(true);
        elemCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst eb = new EmissionSetting.Burst();
        eb.time = 0.0F;
        eb.setCount(NumberFunction.constant(30));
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

        ParticleEmitter env = buildEnvEmitter(t, 2.4F, 18, 24, 42);

        LightObject light = new LightObject();
        light.config.setType(LightConfig.Type.Point);
        light.config.setLooping(false);
        light.config.setLifetime(20);
        light.config.setColor(NumberFunction.color(t.argb(0xFF, t.lightRgb)));
        light.config.setIntensity(NumberFunction.constant(2.35F));
        light.config.setRange(NumberFunction.constant(14.0F));

        FX fx = new FX();
        fx.getFxData().objects().addAll(new FXData(List.of(smoke, flash, orbs, elems, env, light)).objects());
        return fx;
    }

    /** Ground-projected burst layers (spawned STRICTLY on raycasted groundY + 0.04 so rings NEVER float!). */
    private static FX buildBurstGroundFx(Theme t) {
        ParticleConfig scorchCfg = new ParticleConfig();
        scorchCfg.setLooping(false);
        scorchCfg.setDuration(40);
        scorchCfg.setSimulationSpace(ParticleConfig.Space.World);
        scorchCfg.setStartLifetime(NumberFunction.constant(34));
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
        Curve rExp = linearCurve(0.0F, 6.2F, 0.75F, 5.6F);
        ringCfg.sizeOverLifetime.setSize(new NumberFunction3(rExp, rExp, rExp));
        ringCfg.colorOverLifetime.setEnable(true);
        ringCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0xB8, t.coreRgb),
                t.argb(0x56, t.midRgb),
                t.argb(0x00, 0x000000)
        )));
        ringCfg.renderer.setRenderMode(ParticleRendererSetting.Mode.Horizontal);
        ringCfg.renderer.setMaterials(List.of(additiveMat(TEX_THIN_RING, t, 0.92F)));
        ParticleEmitter shockwave = new ParticleEmitter(ringCfg);

        FX fx = new FX();
        fx.getFxData().objects().addAll(new FXData(List.of(scorch, floorGlow, shockwave)).objects());
        return fx;
    }

    /** Crisp melee/impact finisher: Crescent slash arc + subtle puff + 24 bouncing element silhouettes + light env motes. */
    private static FX buildSlashSparkFx(Theme t) {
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

    /** Sky Pillar: Ground shadow + silky glow + spinning Horizontal rune + theme-matched 3D Beam + rising silhouettes + Env Atmosphere. */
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

        ParticleEmitter env = buildEnvEmitter(t, 2.6F, 18, 26, 44);

        LightObject light = new LightObject();
        light.config.setType(LightConfig.Type.Point);
        light.config.setLooping(false);
        light.config.setLifetime(24);
        light.config.setColor(NumberFunction.color(t.argb(0xFF, t.lightRgb)));
        light.config.setIntensity(NumberFunction.constant(2.4F));
        light.config.setRange(NumberFunction.constant(13.5F));

        FX fx = new FX();
        fx.getFxData().objects().addAll(new FXData(List.of(scorch, floorGlow, beam, rune, rising, env, light)).objects());
        return fx;
    }

    /** Grounded spinning Horizontal rune circle using SimulationSpace.Local so it glides 144Hz under the player's feet without warping! */
    private static FX buildGroundRuneFx(Theme t) {
        ParticleConfig floorCfg = new ParticleConfig();
        floorCfg.setLooping(false);
        floorCfg.setDuration(28);
        floorCfg.setSimulationSpace(ParticleConfig.Space.Local);
        floorCfg.setStartLifetime(NumberFunction.constant(24));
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
        runeCfg.setSimulationSpace(ParticleConfig.Space.Local);
        runeCfg.setStartLifetime(NumberFunction.constant(26));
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

    /** Inward-converging energy charge using SimulationSpace.Local on the imploding floor ring so it tracks caster smoothly! */
    private static FX buildChargeFx(Theme t) {
        ParticleConfig implCfg = new ParticleConfig();
        implCfg.setLooping(false);
        implCfg.setDuration(20);
        implCfg.setSimulationSpace(ParticleConfig.Space.Local);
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
        pullCfg.setSimulationSpace(ParticleConfig.Space.Local);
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

    /** Subtle on-activation buff aura with SimulationSpace.Local floor glow gliding smoothly under boots! */
    private static FX buildBuffAuraFx(Theme t) {
        ParticleConfig floorCfg = new ParticleConfig();
        floorCfg.setLooping(false);
        floorCfg.setDuration(24);
        floorCfg.setSimulationSpace(ParticleConfig.Space.Local);
        floorCfg.setStartLifetime(NumberFunction.constant(20));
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

    /** Exact 1:1 Radius Ground AOE Telegraph (2-layer: crisp perimeter ring + soft translucent interior tint + elemental weather!). */
    private static void spawnAoeZone(Theme t, double x, double y, double z, float radius, float durationSec) {
        Minecraft mc = Minecraft.getInstance();
        Level level = mc.level;
        if (level == null) return;

        double groundY = PhotonFireballVfx.findGroundY(level, x, y, z, 8.0D);
        double gy = Double.isNaN(groundY) ? y : groundY + 0.045D;

        float r = Math.max(1.0F, Math.min(14.0F, radius));
        float diameter = r * 2.0F;
        int lifeTicks = Math.max(14, Math.min(80, Math.round(Math.max(0.85F, durationSec) * 20.0F)));

        // Layer 1: Crisp 1:1 Horizontal Perimeter Ring (`particle/ring.png`)
        ParticleConfig rimCfg = new ParticleConfig();
        rimCfg.setLooping(false);
        rimCfg.setDuration(lifeTicks + 4);
        rimCfg.setSimulationSpace(ParticleConfig.Space.World);
        rimCfg.setStartLifetime(NumberFunction.constant(lifeTicks));
        rimCfg.setStartSpeed(NumberFunction.constant(0.0F));
        rimCfg.setStartSize(new NumberFunction3(diameter, diameter, diameter));
        rimCfg.setStartColor(NumberFunction.color(t.argb(0xBA, t.coreRgb)));
        rimCfg.setMaxParticles(2);
        rimCfg.emission.setEnable(true);
        rimCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst rb = new EmissionSetting.Burst();
        rb.time = 0.0F;
        rb.setCount(NumberFunction.constant(1));
        rimCfg.emission.setBursts(List.of(rb));
        rimCfg.colorOverLifetime.setEnable(true);
        rimCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0xC2, t.coreRgb),
                t.argb(0xA4, t.midRgb),
                t.argb(0x00, t.deepRgb)
        )));
        rimCfg.renderer.setRenderMode(ParticleRendererSetting.Mode.Horizontal);
        rimCfg.renderer.setMaterials(List.of(additiveMat(TEX_THIN_RING, t, 0.90F)));
        ParticleEmitter perimeterRing = new ParticleEmitter(rimCfg);

        // Layer 2: Soft translucent interior area fill (`gradient_radial.png`, never obscures monsters!)
        ParticleConfig fillCfg = new ParticleConfig();
        fillCfg.setLooping(false);
        fillCfg.setDuration(lifeTicks + 4);
        fillCfg.setSimulationSpace(ParticleConfig.Space.World);
        fillCfg.setStartLifetime(NumberFunction.constant(lifeTicks));
        fillCfg.setStartSpeed(NumberFunction.constant(0.0F));
        fillCfg.setStartSize(new NumberFunction3(diameter * 0.98F, diameter * 0.98F, diameter * 0.98F));
        fillCfg.setStartColor(NumberFunction.color(t.argb(0x36, t.midRgb)));
        fillCfg.setMaxParticles(2);
        fillCfg.emission.setEnable(true);
        fillCfg.emission.setEmissionRate(NumberFunction.constant(0.0F));
        EmissionSetting.Burst fb = new EmissionSetting.Burst();
        fb.time = 0.0F;
        fb.setCount(NumberFunction.constant(1));
        fillCfg.emission.setBursts(List.of(fb));
        fillCfg.colorOverLifetime.setEnable(true);
        fillCfg.colorOverLifetime.setColor(new Gradient(new GradientColor(
                t.argb(0x3C, t.midRgb),
                t.argb(0x28, t.deepRgb),
                t.argb(0x00, t.deepRgb)
        )));
        fillCfg.renderer.setRenderMode(ParticleRendererSetting.Mode.Horizontal);
        fillCfg.renderer.setMaterials(List.of(additiveMat(TEX_RADIAL, t, 0.65F)));
        ParticleEmitter interiorTint = new ParticleEmitter(fillCfg);

        // Layer 3: Environmental Weather distributed cleanly inside the exact AOE circle!
        int envCount = Math.min(38, Math.max(14, Math.round(r * 3.8F)));
        ParticleEmitter env = buildEnvEmitter(t, r * 0.88F, envCount, Math.max(16, lifeTicks / 2), lifeTicks + 12);

        FX fx = new FX();
        fx.getFxData().objects().addAll(new FXData(List.of(perimeterRing, interiorTint, env)).objects());
        emitFixed(fx, x, gy, z);
    }

    /** Routes any played .bbmodel or ma_vfx/ effect across all 6 skill packs with ground-projection, Space.Local tracking, and 1:1 AOE telegraphs. */
    public static void onVfxPlay(String modelPath, String animation, String effectKey,
                                 double x, double y, double z, float scale, float durationSec,
                                 boolean hasVelocity, int followEntityId) {
        if (modelPath == null || modelPath.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;

        if (modelPath.startsWith("ma_vfx/photon_")) {
            handleDirectPhotonCommand(modelPath.substring("ma_vfx/photon_".length()), effectKey, x, y, z, scale, durationSec, followEntityId);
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
                    // Exact 4.5-block AOE ice telegraph + falling snow environment!
                    spawnAoeZone(Theme.ICE, x, y, z, 4.5F, 3.2F);
                } else if (!modelPath.contains("cryo_prison_cage") && allowThrottled("am_ice", 160L)) {
                    spawnOneShot(Theme.ICE, Archetype.SLASH_SPARK, x, y, z, followEntityId, false);
                }
            } else if (modelPath.contains("thunder_")) {
                if (modelPath.contains("explosion")) {
                    spawnBurst(Theme.THUNDER, x, y, z);
                } else if (modelPath.contains("teleport")) {
                    spawnOneShot(Theme.THUNDER, Archetype.SLASH_SPARK, x, y, z, followEntityId, false);
                } else if (ThreadLocalRandom.current().nextFloat() < 0.45F || allowThrottled("am_bolt", 220L)) {
                    spawnOneShot(Theme.THUNDER, Archetype.PILLAR, x, y, z, -1, true);
                }
            } else if (modelPath.contains("meteor_of_doom_cross")) {
                spawnBurst(Theme.FIRE, x, y, z);
            } else if (modelPath.contains("meteor_of_doom")) {
                if (hasVelocity && effectKey != null && !effectKey.isEmpty()) {
                    startTail(TailSpec.METEOR, effectKey, x, y, z);
                } else {
                    spawnOneShot(Theme.FIRE, Archetype.CHARGE, x, y, z, followEntityId, true);
                }
            } else if (modelPath.contains("big_fireball_charge")) {
                spawnOneShot(Theme.FIRE, Archetype.CHARGE, x, y + 0.05D, z, followEntityId, true);
            } else if (modelPath.contains("magic_fire_circle")) {
                if (allowThrottled("am_fcircle", 220L)) {
                    spawnOneShot(Theme.FIRE, Archetype.RUNE_RING, x, y, z, followEntityId, true);
                }
            } else if (modelPath.contains("earthquake_rupture") || modelPath.contains("vfx_rubbles")) {
                if (allowThrottled("am_quake", 180L)) {
                    spawnBurst(Theme.THUNDER, x, y, z);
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
                spawnBurst(Theme.HOLY, x, y, z);
            } else if ("holy_bash".equals(animation) || "bell_hit".equals(animation)) {
                spawnOneShot(Theme.HOLY, Archetype.SLASH_SPARK, x, y, z, followEntityId, false);
            } else if (modelPath.contains("sanctuary_beam") || "holy_spiritual_cross_spawn".equals(animation)) {
                spawnOneShot(Theme.HOLY, Archetype.PILLAR, x, y, z, -1, true);
            } else if ("divine_sigil".equals(animation)) {
                spawnAoeZone(Theme.HOLY, x, y, z, 6.0F, 3.0F);
            } else if ("bell_spawn".equals(animation)) {
                spawnAoeZone(Theme.HOLY, x, y, z, 10.0F, 2.5F);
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
                spawnBurst(Theme.FIRE, x, y, z);
            } else if (modelPath.contains("shot_charging")) {
                spawnOneShot(Theme.FIRE, Archetype.CHARGE, x, y + 0.06D, z, followEntityId, true);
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
                    spawnBurst(Theme.BLOOD, x, y, z);
                }
            } else if ("charge".equals(animation) || "charge_sword".equals(animation)) {
                spawnOneShot(Theme.BLOOD, Archetype.CHARGE, x, y + 0.05D, z, followEntityId, true);
            } else if (modelPath.contains("bloodbound_barrier")) {
                spawnOneShot(Theme.BLOOD, Archetype.BUFF_AURA, x, y + 0.05D, z, followEntityId, true);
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
                spawnBurst(Theme.BLOOD, x, y, z);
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
                spawnBurst(theme, x, y, z);
            } else if (modelPath.contains("evasion")) {
                spawnOneShot(theme, Archetype.BUFF_AURA, x, y + 0.05D, z, followEntityId, true);
            } else if (allowThrottled("ma_hit", 160L)) {
                spawnOneShot(theme, Archetype.SLASH_SPARK, x, y + 0.6D, z, -1, false);
            }
        }
    }

    private static void handleDirectPhotonCommand(String cmd, String effectKey, double x, double y, double z,
                                                  float scale, float durationSec, int followEntityId) {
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

        if ("aoe".equals(archStr)) {
            if (!allowThrottled("aoe_" + theme.name() + "_" + Math.round(scale), 450L)) return;
            spawnAoeZone(theme, x, y, z, scale > 0.2F ? scale : 3.5F, durationSec > 0.3F ? durationSec : 1.4F);
            return;
        }
        if ("burst".equals(archStr)) {
            if (!allowThrottled("cmd_" + cmd, 160L)) return;
            spawnBurst(theme, x, y, z);
            return;
        }
        Archetype type = switch (archStr) {
            case "ring" -> Archetype.RUNE_RING;
            case "charge" -> Archetype.CHARGE;
            case "buff" -> Archetype.BUFF_AURA;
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

    /** Spawns air explosion at exact (x,y,z) AND projects ground ring/scorch strictly down onto the block floor! */
    private static void spawnBurst(Theme theme, double x, double y, double z) {
        Minecraft mc = Minecraft.getInstance();
        Level level = mc.level;
        if (level == null) return;

        emitFixed(getOrBuild(theme, Archetype.BURST_AIR), x, y, z);
        double groundY = PhotonFireballVfx.findGroundY(level, x, y, z, 7.0D);
        if (!Double.isNaN(groundY)) {
            emitFixed(getOrBuild(theme, Archetype.BURST_GROUND), x, groundY + 0.04D, z);
        }
    }

    private static void emitFixed(FX fx, double x, double y, double z) {
        FXRuntime runtime = fx.createRuntime();
        runtime.getRoot().updatePos(new Vector3f((float) x, (float) y, (float) z));
        runtime.emit(new IEffectExecutor() {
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
        });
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
        Level level = mc.level;
        if (level == null) return;

        double spawnY = y;
        if (floorAnchor && followEntityId < 0) {
            double gy = PhotonFireballVfx.findGroundY(level, x, y, z, 7.0D);
            if (!Double.isNaN(gy)) {
                spawnY = gy + 0.045D;
            }
        }
        final double fixedY = spawnY;

        FXRuntime runtime = getOrBuild(theme, type).createRuntime();
        runtime.getRoot().updatePos(new Vector3f((float) x, (float) fixedY, (float) z));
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
                            double fy = floorAnchor ? ent.getY() + 0.05D : ent.getY() + ent.getBbHeight() * 0.5D;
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
                            double fy = floorAnchor ? baseY + 0.05D : baseY + ent.getBbHeight() * 0.5D;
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
                            double fy = floorAnchor ? baseY + 0.05D : baseY + ent.getBbHeight() * 0.5D;
                            outPos.set(fx, fy, fz);
                            outRot.identity();
                            return true;
                        }
                    }
                }
                outPos.set(x, fixedY, z);
                outRot.identity();
                return true;
            }
        };
        runtime.emit(executor);
    }
}
