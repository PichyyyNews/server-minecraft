package yesman.epicfight.client.renderer.blocky;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure-Java native loader for Hytale .blockymodel JSON files (+ attachments).
 * Preserves hierarchy, local position, quaternion orientation, shape offset, stretch (including negative mirroring),
 * per-face UV offsets/mirror/angle, fullbright shadingMode, and double-sided flags.
 */
public final class BlockyModel {
    private static final Logger LOGGER = LoggerFactory.getLogger("BlockyModel");

    public enum ShapeType { NONE, BOX, QUAD }

    public record FaceUv(int ox, int oy, boolean mirrorX, boolean mirrorY, int angle) {}

    public static final class Node {
        public final String name;
        public final Vector3f position;
        public final Quaternionf orientation;
        public final ShapeType shapeType;
        public final Vector3f shapeOffset;
        public final Vector3f shapeStretch;
        public final Vector3f shapeSize;
        public final String quadNormal;
        public final boolean visible;
        public final boolean doubleSided;
        public final boolean fullbright;
        public final Map<String, FaceUv> faces;
        public final ResourceLocation texture;
        public final int texWidth;
        public final int texHeight;
        public final List<Node> children = new ArrayList<>();

        public Node(String name, Vector3f position, Quaternionf orientation,
                    ShapeType shapeType, Vector3f shapeOffset, Vector3f shapeStretch, Vector3f shapeSize,
                    String quadNormal,
                    boolean visible, boolean doubleSided, boolean fullbright,
                    Map<String, FaceUv> faces, ResourceLocation texture, int texWidth, int texHeight) {
            this.name = name;
            this.position = position;
            this.orientation = orientation;
            this.shapeType = shapeType;
            this.shapeOffset = shapeOffset;
            this.shapeStretch = shapeStretch;
            this.shapeSize = shapeSize;
            this.quadNormal = (quadNormal != null && !quadNormal.isEmpty()) ? quadNormal : "+Z";
            this.visible = visible;
            this.doubleSided = doubleSided;
            this.fullbright = fullbright;
            this.faces = faces;
            this.texture = texture;
            this.texWidth = texWidth;
            this.texHeight = texHeight;
        }
    }

    public final ResourceLocation baseTexture;
    public final List<Node> roots = new ArrayList<>();
    private final Map<String, Node> byName = new HashMap<>();

    private BlockyModel(ResourceLocation baseTexture) {
        this.baseTexture = baseTexture;
    }

    public Node findNode(String name) {
        return this.byName.get(name);
    }

    public static BlockyModel load(ResourceLocation modelLoc, ResourceLocation texLoc) {
        int[] dims = readPngSize(texLoc);
        BlockyModel model = new BlockyModel(texLoc);
        try (InputStream in = openResource(modelLoc)) {
            if (in == null) {
                LOGGER.error("Missing .blockymodel resource: {}", modelLoc);
                return model;
            }
            JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            JsonArray nodes = root.getAsJsonArray("nodes");
            if (nodes != null) {
                for (JsonElement el : nodes) {
                    Node n = parseNode(el.getAsJsonObject(), texLoc, dims[0], dims[1], model.byName);
                    model.roots.add(n);
                }
            }
            LOGGER.info("Loaded BlockyModel {} ({} named nodes, tex={}x{})", modelLoc, model.byName.size(), dims[0], dims[1]);
        } catch (Exception e) {
            LOGGER.error("Failed to parse .blockymodel {}", modelLoc, e);
        }
        return model;
    }

    /**
     * Load a Hytale attachment .blockymodel (e.g., eyes, hair, armor) and merge its children
     * directly onto matching parent nodes inside this skeleton model.
     */
    public void attach(ResourceLocation attachmentModelLoc, ResourceLocation attachmentTexLoc) {
        int[] dims = readPngSize(attachmentTexLoc);
        try (InputStream in = openResource(attachmentModelLoc)) {
            if (in == null) {
                LOGGER.warn("Missing attachment .blockymodel: {}", attachmentModelLoc);
                return;
            }
            JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            JsonArray nodes = root.getAsJsonArray("nodes");
            if (nodes == null) return;

            int attachedCount = 0;
            for (JsonElement el : nodes) {
                JsonObject obj = el.getAsJsonObject();
                String attRootName = obj.has("name") ? obj.get("name").getAsString() : "";
                Node target = this.byName.get(attRootName);
                if (target != null && obj.has("children")) {
                    // Preserve attachment root stretch sign if present (e.g. L-Eye mirror X=-1)
                    JsonObject shape = obj.has("shape") && obj.get("shape").isJsonObject() ? obj.getAsJsonObject("shape") : null;
                    Vector3f attStretch = (shape != null) ? vec3(shape, "stretch", 1.0F) : new Vector3f(1.0F);
                    attachedCount += mergeAttachmentChildren(obj.getAsJsonArray("children"), target, attStretch, attachmentTexLoc, dims[0], dims[1]);
                }
            }
            LOGGER.info("Attached {} node(s) from {} to model", attachedCount, attachmentModelLoc);
        } catch (Exception e) {
            LOGGER.error("Failed to attach .blockymodel {}", attachmentModelLoc, e);
        }
    }

    /**
     * Recursively merge Hytale attachment piece hierarchies into matching BASE skeleton bones.
     * Crucially, this continues checking for base-bone wrappers even inside shaped nodes
     * (e.g. Tshirt1 [box] -> R-Arm [none] -> Sleeve1 [box] / R-Forearm [none] -> Sleeve1 [box])
     * so sleeves & forearm cuffs ALWAYS bind to and animate with the real skeleton bones,
     * and attachment nodes NEVER overwrite base bone entries in {@code this.byName}.
     */
    private int mergeAttachmentChildren(JsonArray children, Node parentBone, Vector3f mirrorScale,
                                        ResourceLocation texLoc, int tw, int th) {
        int count = 0;
        boolean applyMirror = (mirrorScale.x < 0.0F || mirrorScale.y < 0.0F || mirrorScale.z < 0.0F);
        for (JsonElement ch : children) {
            JsonObject chObj = ch.getAsJsonObject();
            String chName = chObj.has("name") ? chObj.get("name").getAsString() : "";
            JsonObject sh = chObj.has("shape") && chObj.get("shape").isJsonObject() ? chObj.getAsJsonObject("shape") : null;
            String stType = (sh != null && sh.has("type")) ? sh.get("type").getAsString() : "none";

            // Empty bone-reference wrapper matching an existing base skeleton bone -> redirect children straight to it!
            Node existing = (!chName.isEmpty()) ? this.byName.get(chName) : null;
            if (existing != null && "none".equalsIgnoreCase(stType) && chObj.has("children")) {
                count += mergeAttachmentChildren(chObj.getAsJsonArray("children"), existing, new Vector3f(1.0F), texLoc, tw, th);
                continue;
            }

            // Parse ONLY this node (do NOT register into this.byName and do NOT blindly recurse children without merging!)
            Node child = parseSingleNode(chObj, texLoc, tw, th);
            if (applyMirror) {
                child.position.mul(mirrorScale);
                child.shapeStretch.mul(mirrorScale);
            }
            parentBone.children.add(child);
            count++;

            if (chObj.has("children") && chObj.getAsJsonArray("children").size() > 0) {
                count += mergeAttachmentChildren(chObj.getAsJsonArray("children"), child, new Vector3f(1.0F), texLoc, tw, th);
            }
        }
        return count;
    }

    private static Node parseNode(JsonObject obj, ResourceLocation tex, int tw, int th, Map<String, Node> index) {
        Node node = parseSingleNode(obj, tex, tw, th);
        if (!node.name.isEmpty()) {
            index.put(node.name, node);
        }
        if (obj.has("children") && obj.get("children").isJsonArray()) {
            for (JsonElement ch : obj.getAsJsonArray("children")) {
                node.children.add(parseNode(ch.getAsJsonObject(), tex, tw, th, index));
            }
        }
        return node;
    }

    private static Node parseSingleNode(JsonObject obj, ResourceLocation tex, int tw, int th) {
        String name = obj.has("name") ? obj.get("name").getAsString() : "";
        Vector3f pos = vec3(obj, "position", 0.0F);
        Quaternionf orient = quat(obj, "orientation");

        ShapeType shapeType = ShapeType.NONE;
        Vector3f offset = new Vector3f(0.0F);
        Vector3f stretch = new Vector3f(1.0F);
        Vector3f size = new Vector3f(0.0F);
        String quadNormal = "+Z";
        boolean visible = true;
        boolean doubleSided = false;
        boolean fullbright = false;
        Map<String, FaceUv> faces = new HashMap<>();

        if (obj.has("shape") && obj.get("shape").isJsonObject()) {
            JsonObject sh = obj.getAsJsonObject("shape");
            String typeStr = sh.has("type") ? sh.get("type").getAsString() : "none";
            if ("box".equalsIgnoreCase(typeStr)) shapeType = ShapeType.BOX;
            else if ("quad".equalsIgnoreCase(typeStr)) shapeType = ShapeType.QUAD;

            offset = vec3(sh, "offset", 0.0F);
            stretch = vec3(sh, "stretch", 1.0F);
            visible = !sh.has("visible") || sh.get("visible").getAsBoolean();
            doubleSided = sh.has("doubleSided") && sh.get("doubleSided").getAsBoolean();
            String shade = sh.has("shadingMode") ? sh.get("shadingMode").getAsString() : "flat";
            fullbright = "fullbright".equalsIgnoreCase(shade);

            if (sh.has("settings") && sh.get("settings").isJsonObject()) {
                JsonObject st = sh.getAsJsonObject("settings");
                if (st.has("size")) {
                    size = vec3(st, "size", 0.0F);
                }
                if (st.has("normal") && st.get("normal").isJsonPrimitive()) {
                    quadNormal = st.get("normal").getAsString().trim().toUpperCase();
                }
            }
            if (sh.has("textureLayout") && sh.get("textureLayout").isJsonObject()) {
                JsonObject tl = sh.getAsJsonObject("textureLayout");
                for (var entry : tl.entrySet()) {
                    if (!entry.getValue().isJsonObject()) continue;
                    JsonObject fObj = entry.getValue().getAsJsonObject();
                    int ox = 0, oy = 0;
                    if (fObj.has("offset") && fObj.get("offset").isJsonObject()) {
                        JsonObject o = fObj.getAsJsonObject("offset");
                        ox = o.has("x") ? o.get("x").getAsInt() : 0;
                        oy = o.has("y") ? o.get("y").getAsInt() : 0;
                    }
                    boolean mx = false, my = false;
                    if (fObj.has("mirror") && fObj.get("mirror").isJsonObject()) {
                        JsonObject m = fObj.getAsJsonObject("mirror");
                        mx = m.has("x") && m.get("x").getAsBoolean();
                        my = m.has("y") && m.get("y").getAsBoolean();
                    }
                    int angle = fObj.has("angle") ? fObj.get("angle").getAsInt() : 0;
                    faces.put(entry.getKey().toLowerCase(), new FaceUv(ox, oy, mx, my, angle));
                }
            }
        }

        return new Node(name, pos, orient, shapeType, offset, stretch, size, quadNormal, visible, doubleSided, fullbright, faces, tex, tw, th);
    }

    private static Vector3f vec3(JsonObject parent, String key, float def) {
        if (!parent.has(key) || !parent.get(key).isJsonObject()) {
            return new Vector3f(def, def, def);
        }
        JsonObject o = parent.getAsJsonObject(key);
        float x = o.has("x") ? o.get("x").getAsFloat() : def;
        float y = o.has("y") ? o.get("y").getAsFloat() : def;
        float z = o.has("z") ? o.get("z").getAsFloat() : def;
        return new Vector3f(x, y, z);
    }

    private static Quaternionf quat(JsonObject parent, String key) {
        if (!parent.has(key) || !parent.get(key).isJsonObject()) {
            return new Quaternionf();
        }
        JsonObject o = parent.getAsJsonObject(key);
        float x = o.has("x") ? o.get("x").getAsFloat() : 0.0F;
        float y = o.has("y") ? o.get("y").getAsFloat() : 0.0F;
        float z = o.has("z") ? o.get("z").getAsFloat() : 0.0F;
        float w = o.has("w") ? o.get("w").getAsFloat() : 1.0F;
        return new Quaternionf(x, y, z, w).normalize();
    }

    private static int[] readPngSize(ResourceLocation texLoc) {
        try (InputStream in = openResource(texLoc)) {
            if (in != null) {
                try (NativeImage img = NativeImage.read(in)) {
                    return new int[] { img.getWidth(), img.getHeight() };
                }
            }
        } catch (Exception ignored) {}
        return new int[] { 64, 64 };
    }

    private static InputStream openResource(ResourceLocation loc) {
        try {
            var res = Minecraft.getInstance().getResourceManager().getResource(loc);
            if (res.isPresent()) {
                return res.get().open();
            }
        } catch (Exception ignored) {}
        return BlockyModel.class.getResourceAsStream("/assets/" + loc.getNamespace() + "/" + loc.getPath());
    }
}
