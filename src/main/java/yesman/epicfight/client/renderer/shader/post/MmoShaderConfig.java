package yesman.epicfight.client.renderer.shader.post;

import net.neoforged.fml.loading.FMLPaths;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Persistent client-side settings for the built-in Dark Fantasy post-processing & SSAO shader.
 * Stored at config/epicfight/mmo_shader.properties.
 */
public final class MmoShaderConfig {
    public enum Quality {
        OFF("OFF", 0, 0, 0, 0.0F, 0.0F),
        LOW("LOW", 0, 1, 0, 0.22F, 0.14F),
        MEDIUM("MEDIUM", 8, 1, 10, 0.30F, 0.22F),
        HIGH("HIGH", 14, 2, 16, 0.36F, 0.26F);

        public final String label;
        public final int ssaoSamples;
        public final int bloomPasses;
        public final int godRaySamples;
        public final float bloomStrength;
        public final float vignetteStrength;

        Quality(String label, int ssaoSamples, int bloomPasses, int godRaySamples,
                float bloomStrength, float vignetteStrength) {
            this.label = label;
            this.ssaoSamples = ssaoSamples;
            this.bloomPasses = bloomPasses;
            this.godRaySamples = godRaySamples;
            this.bloomStrength = bloomStrength;
            this.vignetteStrength = vignetteStrength;
        }

        public Quality next() {
            Quality[] vals = values();
            return vals[(this.ordinal() + 1) % vals.length];
        }
    }

    private static final String CONFIG_FILE = "epicfight/mmo_shader.properties";

    private static boolean loaded = false;
    private static Quality quality = Quality.MEDIUM;
    private static boolean ssaoEnabled = true;
    private static boolean bloomEnabled = true;
    private static boolean fogEnabled = true;

    private MmoShaderConfig() {}

    private static void ensureLoaded() {
        if (loaded) return;
        loaded = true;
        try {
            Path path = FMLPaths.CONFIGDIR.get().resolve(CONFIG_FILE);
            if (!Files.exists(path)) {
                save();
                return;
            }
            Properties props = new Properties();
            try (var reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                props.load(reader);
            }
            String q = props.getProperty("quality", Quality.MEDIUM.name()).trim().toUpperCase();
            try {
                quality = Quality.valueOf(q);
            } catch (IllegalArgumentException ignored) {
                quality = Quality.MEDIUM;
            }
            ssaoEnabled = Boolean.parseBoolean(props.getProperty("ssao", "true"));
            bloomEnabled = Boolean.parseBoolean(props.getProperty("bloom", "true"));
            fogEnabled = Boolean.parseBoolean(props.getProperty("fog", "true"));
        } catch (Exception ignored) {
            quality = Quality.MEDIUM;
            ssaoEnabled = true;
            bloomEnabled = true;
            fogEnabled = true;
        }
    }

    public static void save() {
        try {
            Path path = FMLPaths.CONFIGDIR.get().resolve(CONFIG_FILE);
            Files.createDirectories(path.getParent());
            Properties props = new Properties();
            props.setProperty("quality", quality.name());
            props.setProperty("ssao", Boolean.toString(ssaoEnabled));
            props.setProperty("bloom", Boolean.toString(bloomEnabled));
            props.setProperty("fog", Boolean.toString(fogEnabled));
            try (var writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
                props.store(writer, "Epic Fight MMO Built-in Dark Fantasy Shader Settings");
            }
        } catch (Exception ignored) {}
    }

    public static Quality getQuality() {
        ensureLoaded();
        return quality;
    }

    public static void setQuality(Quality q) {
        ensureLoaded();
        quality = (q != null) ? q : Quality.MEDIUM;
        save();
    }

    public static boolean isSsaoEnabled() {
        ensureLoaded();
        return ssaoEnabled;
    }

    public static void setSsaoEnabled(boolean enabled) {
        ensureLoaded();
        ssaoEnabled = enabled;
        save();
    }

    public static boolean isBloomEnabled() {
        ensureLoaded();
        return bloomEnabled;
    }

    public static void setBloomEnabled(boolean enabled) {
        ensureLoaded();
        bloomEnabled = enabled;
        save();
    }

    public static boolean isFogEnabled() {
        ensureLoaded();
        return fogEnabled;
    }

    public static void setFogEnabled(boolean enabled) {
        ensureLoaded();
        fogEnabled = enabled;
        save();
    }

    public static void applyPreset(Quality q, boolean ssao, boolean bloom, boolean fog) {
        loaded = true;
        quality = (q != null) ? q : Quality.MEDIUM;
        ssaoEnabled = ssao;
        bloomEnabled = bloom;
        fogEnabled = fog;
        save();
    }
}
