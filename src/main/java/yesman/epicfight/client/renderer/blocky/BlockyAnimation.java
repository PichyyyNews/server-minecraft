package yesman.epicfight.client.renderer.blocky;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure-Java native loader & evaluator for Hytale .blockyanim keyframe files (60 FPS timeline).
 * Supports delta position, delta quaternion orientation, shapeStretch, shapeVisible, smooth cubic easing,
 * and holdLastKeyframe (for Death animations).
 */
public final class BlockyAnimation {
    private static final Logger LOGGER = LoggerFactory.getLogger("BlockyAnimation");

    public record VecKf(float time, Vector3f value, boolean smooth) {}
    public record QuatKf(float time, Quaternionf value, boolean smooth) {}
    public record BoolKf(float time, boolean value) {}

    public static final class NodeTrack {
        public final List<VecKf> positions = new ArrayList<>();
        public final List<QuatKf> orientations = new ArrayList<>();
        public final List<VecKf> stretches = new ArrayList<>();
        public final List<BoolKf> visibilities = new ArrayList<>();
    }

    public final float duration;
    public final boolean holdLastKeyframe;
    private final Map<String, NodeTrack> tracks = new HashMap<>();

    private BlockyAnimation(float duration, boolean holdLastKeyframe) {
        this.duration = Math.max(1.0F, duration);
        this.holdLastKeyframe = holdLastKeyframe;
    }

    public NodeTrack getTrack(String nodeName) {
        return this.tracks.get(nodeName);
    }

    public float normalizeTime(float frameTime) {
        if (this.holdLastKeyframe) {
            return Math.max(0.0F, Math.min(this.duration, frameTime));
        }
        float t = frameTime % this.duration;
        return t < 0.0F ? t + this.duration : t;
    }

    public void samplePosition(NodeTrack track, float t, Vector3f outDelta) {
        outDelta.set(0.0F, 0.0F, 0.0F);
        if (track == null || track.positions.isEmpty()) return;
        List<VecKf> kfs = track.positions;
        if (kfs.size() == 1) {
            outDelta.set(kfs.get(0).value);
            return;
        }
        VecKf a, b;
        float u;
        float span;
        if (this.holdLastKeyframe) {
            if (t <= kfs.get(0).time) { outDelta.set(kfs.get(0).value); return; }
            if (t >= kfs.get(kfs.size() - 1).time) { outDelta.set(kfs.get(kfs.size() - 1).value); return; }
            int idx = findSegment(kfs, t);
            a = kfs.get(idx);
            b = kfs.get(idx + 1);
            span = b.time - a.time;
            u = (t - a.time) / Math.max(1e-4F, span);
        } else {
            int idx = findWrapSegment(kfs, t);
            a = kfs.get(idx);
            b = kfs.get((idx + 1) % kfs.size());
            span = (idx == kfs.size() - 1) ? (this.duration - a.time + b.time) : (b.time - a.time);
            float dt = (t >= a.time) ? (t - a.time) : (this.duration - a.time + t);
            u = dt / Math.max(1e-4F, span);
        }
        // Only apply smoothstep easing on sparse handcrafted keyframes (span >= 5 frames).
        // On dense baked 30fps Mixamo curves (span ~2 frames), smoothstep zeros velocity 30x/sec causing visible shudder!
        if (a.smooth && span >= 5.0F) u = u * u * (3.0F - 2.0F * u);
        a.value.lerp(b.value, Math.max(0.0F, Math.min(1.0F, u)), outDelta);
    }

    public void sampleOrientation(NodeTrack track, float t, Quaternionf outDelta) {
        outDelta.identity();
        if (track == null || track.orientations.isEmpty()) return;
        List<QuatKf> kfs = track.orientations;
        if (kfs.size() == 1) {
            outDelta.set(kfs.get(0).value);
            return;
        }
        QuatKf a, b;
        float u;
        float span;
        if (this.holdLastKeyframe) {
            if (t <= kfs.get(0).time) { outDelta.set(kfs.get(0).value); return; }
            if (t >= kfs.get(kfs.size() - 1).time) { outDelta.set(kfs.get(kfs.size() - 1).value); return; }
            int idx = findQuatSegment(kfs, t);
            a = kfs.get(idx);
            b = kfs.get(idx + 1);
            span = b.time - a.time;
            u = (t - a.time) / Math.max(1e-4F, span);
        } else {
            int idx = findWrapQuatSegment(kfs, t);
            a = kfs.get(idx);
            b = kfs.get((idx + 1) % kfs.size());
            span = (idx == kfs.size() - 1) ? (this.duration - a.time + b.time) : (b.time - a.time);
            float dt = (t >= a.time) ? (t - a.time) : (this.duration - a.time + t);
            u = dt / Math.max(1e-4F, span);
        }
        // Linear slerp on dense baked 30fps curves eliminates 30Hz stop-start jitter!
        if (a.smooth && span >= 5.0F) u = u * u * (3.0F - 2.0F * u);
        a.value.slerp(b.value, Math.max(0.0F, Math.min(1.0F, u)), outDelta);
    }

    public boolean sampleVisible(NodeTrack track, float t, boolean defaultVis) {
        if (track == null || track.visibilities.isEmpty()) return defaultVis;
        boolean vis = defaultVis;
        for (BoolKf kf : track.visibilities) {
            if (kf.time <= t) vis = kf.value;
            else break;
        }
        return vis;
    }

    private static int findSegment(List<VecKf> kfs, float t) {
        for (int i = 0; i < kfs.size() - 1; i++) {
            if (t >= kfs.get(i).time && t <= kfs.get(i + 1).time) return i;
        }
        return kfs.size() - 2;
    }

    private static int findWrapSegment(List<VecKf> kfs, float t) {
        for (int i = 0; i < kfs.size() - 1; i++) {
            if (t >= kfs.get(i).time && t < kfs.get(i + 1).time) return i;
        }
        return kfs.size() - 1;
    }

    private static int findQuatSegment(List<QuatKf> kfs, float t) {
        for (int i = 0; i < kfs.size() - 1; i++) {
            if (t >= kfs.get(i).time && t <= kfs.get(i + 1).time) return i;
        }
        return kfs.size() - 2;
    }

    private static int findWrapQuatSegment(List<QuatKf> kfs, float t) {
        for (int i = 0; i < kfs.size() - 1; i++) {
            if (t >= kfs.get(i).time && t < kfs.get(i + 1).time) return i;
        }
        return kfs.size() - 1;
    }

    public static BlockyAnimation load(ResourceLocation loc) {
        try (InputStream in = openResource(loc)) {
            if (in == null) {
                LOGGER.warn("Missing .blockyanim: {}", loc);
                return new BlockyAnimation(60.0F, false);
            }
            JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            float dur = root.has("duration") ? root.get("duration").getAsFloat() : 60.0F;
            boolean hold = root.has("holdLastKeyframe") && root.get("holdLastKeyframe").getAsBoolean();
            BlockyAnimation anim = new BlockyAnimation(dur, hold);

            if (root.has("nodeAnimations") && root.get("nodeAnimations").isJsonObject()) {
                JsonObject na = root.getAsJsonObject("nodeAnimations");
                for (var entry : na.entrySet()) {
                    if (!entry.getValue().isJsonObject()) continue;
                    JsonObject obj = entry.getValue().getAsJsonObject();
                    NodeTrack track = new NodeTrack();

                    parseVecList(obj, "position", track.positions);
                    parseVecList(obj, "shapeStretch", track.stretches);
                    parseQuatList(obj, "orientation", track.orientations);
                    parseBoolList(obj, "shapeVisible", track.visibilities);

                    track.positions.sort(Comparator.comparingDouble(k -> k.time));
                    track.stretches.sort(Comparator.comparingDouble(k -> k.time));
                    track.orientations.sort(Comparator.comparingDouble(k -> k.time));
                    track.visibilities.sort(Comparator.comparingDouble(k -> k.time));

                    anim.tracks.put(entry.getKey(), track);
                }
            }
            LOGGER.info("Loaded BlockyAnimation {} (dur={} frames, holdLast={}, tracks={})", loc, dur, hold, anim.tracks.size());
            return anim;
        } catch (Exception e) {
            LOGGER.error("Failed to parse .blockyanim {}", loc, e);
            return new BlockyAnimation(60.0F, false);
        }
    }

    private static void parseVecList(JsonObject parent, String key, List<VecKf> out) {
        if (!parent.has(key) || !parent.get(key).isJsonArray()) return;
        JsonArray arr = parent.getAsJsonArray(key);
        for (JsonElement el : arr) {
            JsonObject kf = el.getAsJsonObject();
            float t = kf.has("time") ? kf.get("time").getAsFloat() : 0.0F;
            boolean smooth = !kf.has("interpolationType") || "smooth".equalsIgnoreCase(kf.get("interpolationType").getAsString());
            if (kf.has("delta") && kf.get("delta").isJsonObject()) {
                JsonObject d = kf.getAsJsonObject("delta");
                out.add(new VecKf(t, new Vector3f(
                        d.has("x") ? d.get("x").getAsFloat() : 0.0F,
                        d.has("y") ? d.get("y").getAsFloat() : 0.0F,
                        d.has("z") ? d.get("z").getAsFloat() : 0.0F
                ), smooth));
            }
        }
    }

    private static void parseQuatList(JsonObject parent, String key, List<QuatKf> out) {
        if (!parent.has(key) || !parent.get(key).isJsonArray()) return;
        JsonArray arr = parent.getAsJsonArray(key);
        for (JsonElement el : arr) {
            JsonObject kf = el.getAsJsonObject();
            float t = kf.has("time") ? kf.get("time").getAsFloat() : 0.0F;
            boolean smooth = !kf.has("interpolationType") || "smooth".equalsIgnoreCase(kf.get("interpolationType").getAsString());
            if (kf.has("delta") && kf.get("delta").isJsonObject()) {
                JsonObject d = kf.getAsJsonObject("delta");
                Quaternionf q = new Quaternionf(
                        d.has("x") ? d.get("x").getAsFloat() : 0.0F,
                        d.has("y") ? d.get("y").getAsFloat() : 0.0F,
                        d.has("z") ? d.get("z").getAsFloat() : 0.0F,
                        d.has("w") ? d.get("w").getAsFloat() : 1.0F
                ).normalize();
                out.add(new QuatKf(t, q, smooth));
            }
        }
    }

    private static void parseBoolList(JsonObject parent, String key, List<BoolKf> out) {
        if (!parent.has(key) || !parent.get(key).isJsonArray()) return;
        JsonArray arr = parent.getAsJsonArray(key);
        for (JsonElement el : arr) {
            JsonObject kf = el.getAsJsonObject();
            float t = kf.has("time") ? kf.get("time").getAsFloat() : 0.0F;
            boolean val = !kf.has("delta") || kf.get("delta").getAsBoolean();
            out.add(new BoolKf(t, val));
        }
    }

    private static InputStream openResource(ResourceLocation loc) {
        try {
            var res = Minecraft.getInstance().getResourceManager().getResource(loc);
            if (res.isPresent()) {
                return res.get().open();
            }
        } catch (Exception ignored) {}
        return BlockyAnimation.class.getResourceAsStream("/assets/" + loc.getNamespace() + "/" + loc.getPath());
    }
}
