package yesman.epicfight.config;

import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;
import yesman.epicfight.main.EpicFightMod;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Handles first-launch MMO client defaults and bundled forced resource pack extraction:
 * 1. Applies bundled default options.txt (keybinds, normal volume, GUI scale, etc.) once on first launch.
 * 2. Applies bundled default epicfight-client.toml (camera, HUD, clean indicators) once on first launch.
 * 3. Extracts bundled Excalibur resource pack zip to config/epicfight/builtin_packs/ so AddPackFindersEvent
 *    can register it as a mandatory, always-enabled PackSelectionConfig(required=true, TOP, fixed=true).
 */
public final class MmoFirstRunDefaults {
    private static final String DEFAULT_OPTIONS_RES = "/assets/epicfight/defaults/default_options.txt";
    private static final String DEFAULT_CLIENT_CFG_RES = "/assets/epicfight/defaults/default_epicfight_client.toml";
    private static final String EXCALIBUR_PACK_RES = "packs/excalibur.zip";

    private static final String OPTIONS_MARKER = "epicfight/mmo_options_v1.applied";
    private static final String CLIENT_CFG_MARKER = "epicfight/mmo_client_config_v1.applied";
    private static final String EXCALIBUR_CACHE_REL = "epicfight/builtin_packs/excalibur_v1.21.11.zip";

    /** Keys forcefully harmonized on first-time merge into an existing profile's options.txt. */
    private static final Set<String> FORCE_MERGE_KEYS = Set.of(
            "key_key.chat",
            "key_key.swapOffhand",
            "key_key.drop",
            "key_key.inventory",
            "autoJump",
            "advancedItemTooltips",
            "guiScale"
    );

    private static volatile boolean optionsCheckedThisSession = false;

    private MmoFirstRunDefaults() {}

    /**
     * Called from MixinOptions at HEAD of Options#load().
     * Writes or merges default_options.txt strictly once per game directory.
     */
    public static void applyDefaultOptionsIfNeeded(File optionsFile) {
        if (optionsCheckedThisSession || optionsFile == null) {
            return;
        }
        optionsCheckedThisSession = true;

        try {
            File gameDir = optionsFile.getParentFile();
            if (gameDir == null) {
                return;
            }
            Path marker = gameDir.toPath().resolve("config").resolve(OPTIONS_MARKER);
            if (Files.exists(marker)) {
                return;
            }

            List<String> defaultLines = readResourceLines(DEFAULT_OPTIONS_RES);
            if (defaultLines.isEmpty()) {
                return;
            }

            if (!optionsFile.exists()) {
                Files.createDirectories(gameDir.toPath());
                Files.write(optionsFile.toPath(), defaultLines, StandardCharsets.UTF_8);
            } else {
                List<String> existingLines = Files.readAllLines(optionsFile.toPath(), StandardCharsets.UTF_8);
                List<String> merged = mergeOptions(existingLines, defaultLines);
                Files.write(optionsFile.toPath(), merged, StandardCharsets.UTF_8);
            }

            Files.createDirectories(marker.getParent());
            Files.writeString(marker, "applied\n", StandardCharsets.UTF_8);
            EpicFightMod.LOGGER.info("Applied MMO first-run default options.txt");
        } catch (Exception e) {
            EpicFightMod.LOGGER.warn("Failed to apply MMO default options.txt: {}", e.getMessage());
        }
    }

    /**
     * Called in EpicFightMod constructor on physical client BEFORE ClientConfig.SPEC is registered.
     */
    public static void applyDefaultClientConfigIfNeeded() {
        try {
            Path configDir = FMLPaths.CONFIGDIR.get();
            Path marker = configDir.resolve(CLIENT_CFG_MARKER);
            if (Files.exists(marker)) {
                return;
            }

            try (InputStream in = MmoFirstRunDefaults.class.getResourceAsStream(DEFAULT_CLIENT_CFG_RES)) {
                if (in == null) {
                    return;
                }
                Path target = configDir.resolve("epicfight-client.toml");
                Files.createDirectories(target.getParent());
                Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            }

            Files.createDirectories(marker.getParent());
            Files.writeString(marker, "applied\n", StandardCharsets.UTF_8);
            EpicFightMod.LOGGER.info("Applied MMO first-run default epicfight-client.toml");
        } catch (Exception e) {
            EpicFightMod.LOGGER.warn("Failed to apply MMO default epicfight-client.toml: {}", e.getMessage());
        }
    }

    /**
     * Ensures the bundled Excalibur resource pack zip is extracted to config/epicfight/builtin_packs/
     * so Minecraft's FilePackResources can mount it (with full 1.21.1 overlays support).
     */
    public static Path prepareExcaliburPackZip() {
        try {
            Path target = FMLPaths.CONFIGDIR.get().resolve(EXCALIBUR_CACHE_REL);
            Files.createDirectories(target.getParent());

            Path modResource = null;
            var modFile = ModList.get().getModFileById(EpicFightMod.MODID);
            if (modFile != null) {
                Path candidate = modFile.getFile().findResource(EXCALIBUR_PACK_RES);
                if (candidate != null && Files.exists(candidate)) {
                    modResource = candidate;
                }
            }

            if (modResource != null) {
                long expectedSize = Files.size(modResource);
                if (Files.exists(target) && Files.size(target) == expectedSize) {
                    return target;
                }
                Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
                try (InputStream in = Files.newInputStream(modResource)) {
                    Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING);
                }
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
                return target;
            }

            // Fallback via classpath stream
            try (InputStream in = MmoFirstRunDefaults.class.getResourceAsStream("/" + EXCALIBUR_PACK_RES)) {
                if (in == null) {
                    return null;
                }
                if (!Files.exists(target) || Files.size(target) == 0L) {
                    Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
                    Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING);
                    Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
                }
                return target;
            }
        } catch (Exception e) {
            EpicFightMod.LOGGER.error("Failed to extract bundled Excalibur resource pack", e);
            return null;
        }
    }

    private static List<String> readResourceLines(String path) throws IOException {
        try (InputStream in = MmoFirstRunDefaults.class.getResourceAsStream(path)) {
            if (in == null) {
                return List.of();
            }
            List<String> lines = new ArrayList<>();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    lines.add(line);
                }
            }
            return lines;
        }
    }

    private static List<String> mergeOptions(List<String> existingLines, List<String> defaultLines) {
        LinkedHashMap<String, String> existing = parseOptions(existingLines);
        LinkedHashMap<String, String> defaults = parseOptions(defaultLines);

        for (Map.Entry<String, String> entry : defaults.entrySet()) {
            String key = entry.getKey();
            String defVal = entry.getValue();
            if (!existing.containsKey(key) || shouldForceMerge(key)) {
                existing.put(key, defVal);
            }
        }

        // Strip redundant external Excalibur entry if present, since Excalibur is now a forced built-in pack
        String rp = existing.get("resourcePacks");
        if (rp != null && rp.contains("Excalibur")) {
            String cleaned = rp
                    .replace(",\"file/Excalibur_V1.21.11.zip\"", "")
                    .replace("\"file/Excalibur_V1.21.11.zip\",", "")
                    .replace("\"file/Excalibur_V1.21.11.zip\"", "");
            existing.put("resourcePacks", cleaned);
        }

        List<String> out = new ArrayList<>(existing.size());
        for (Map.Entry<String, String> entry : existing.entrySet()) {
            out.add(entry.getKey() + ":" + entry.getValue());
        }
        return out;
    }

    private static boolean shouldForceMerge(String key) {
        return FORCE_MERGE_KEYS.contains(key) || key.startsWith("key_key.epicfight.");
    }

    private static LinkedHashMap<String, String> parseOptions(List<String> lines) {
        LinkedHashMap<String, String> map = new LinkedHashMap<>();
        for (String line : lines) {
            if (line == null || line.isEmpty()) continue;
            int idx = line.indexOf(':');
            if (idx <= 0) continue;
            map.put(line.substring(0, idx), line.substring(idx + 1));
        }
        return map;
    }
}
