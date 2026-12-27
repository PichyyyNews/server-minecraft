package yesman.epicfight.client.gui.screen;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL11;
import yesman.epicfight.client.gui.RpgGuiTheme;
import yesman.epicfight.client.input.EpicFightKeyMappings;
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.network.EpicFightNetworkManager;
import yesman.epicfight.network.client.CPAllocateSkillNodes;
import yesman.epicfight.world.skilltree.PassiveNode;
import yesman.epicfight.world.skilltree.PassiveSkillTree;
import yesman.epicfight.world.skilltree.PlayerSkillTreeData;
import yesman.epicfight.world.skilltree.SkillTreeBranch;
import yesman.epicfight.world.skilltree.SkillTreeStatType;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@EventBusSubscriber(modid = EpicFightMod.MODID, value = Dist.CLIENT)
public class PassiveSkillTreeScreen extends Screen {
    private static final ResourceLocation CANVAS_BG = EpicFightMod.identifier("textures/gui/skilltree/ui/canvas_bg.png");
    private static final ResourceLocation UI_INFO_PANEL = EpicFightMod.identifier("textures/gui/skilltree/ui/info_panel.png");
    private static final ResourceLocation UI_HINT_BAR = EpicFightMod.identifier("textures/gui/skilltree/ui/hint_bar.png");
    private static final ResourceLocation UI_CONFIRM_BAR = EpicFightMod.identifier("textures/gui/skilltree/ui/confirm_bar.png");
    private static final ResourceLocation UI_BTN_GOLD = EpicFightMod.identifier("textures/gui/skilltree/ui/btn_gold.png");
    private static final ResourceLocation UI_BTN_BRONZE = EpicFightMod.identifier("textures/gui/skilltree/ui/btn_bronze.png");
    private static final ResourceLocation UI_TOOLTIP_FRAME = EpicFightMod.identifier("textures/gui/skilltree/ui/tooltip_frame.png");
    private static final ResourceLocation UI_NODE_SMALL = EpicFightMod.identifier("textures/gui/skilltree/ui/node_small.png");
    private static final ResourceLocation UI_NODE_MEDIUM = EpicFightMod.identifier("textures/gui/skilltree/ui/node_medium.png");
    private static final ResourceLocation UI_NODE_LARGE = EpicFightMod.identifier("textures/gui/skilltree/ui/node_large.png");
    private static final ResourceLocation UI_NODE_KEYSTONE = EpicFightMod.identifier("textures/gui/skilltree/ui/node_keystone.png");
    private static final ResourceLocation UI_GEM_STR = EpicFightMod.identifier("textures/gui/skilltree/ui/gem_str.png");
    private static final ResourceLocation UI_GEM_AGI = EpicFightMod.identifier("textures/gui/skilltree/ui/gem_agi.png");
    private static final ResourceLocation UI_GEM_INT = EpicFightMod.identifier("textures/gui/skilltree/ui/gem_int.png");
    private static final ResourceLocation UI_GEM_VIT = EpicFightMod.identifier("textures/gui/skilltree/ui/gem_vit.png");
    private static final ResourceLocation WIRE_LINE = EpicFightMod.identifier("textures/gui/skilltree/ui/wire_line.png");
    private static final ResourceLocation WIRE_JOINT = EpicFightMod.identifier("textures/gui/skilltree/ui/wire_joint.png");
    private static final ResourceLocation CORE_GEM = EpicFightMod.identifier("textures/gui/skilltree/ui/core_gem.png");

    private static final int WIRE_THICKNESS = 6;
    private static final float WIRE_TILE_LEN = 12.0F;
    private static final int CORE_GEM_HALF = 72;
    private static final int AMBIENT_DUST_COUNT = 28;
    private static final int AMBIENT_MIST_COUNT = 10;

    private record CachedEdge(PassiveNode a, PassiveNode b, SkillTreeBranch branch, boolean crossBranch) {
        boolean connects(String id1, String id2) {
            return (a.getId().equals(id1) && b.getId().equals(id2))
                    || (a.getId().equals(id2) && b.getId().equals(id1));
        }
    }

    private static final class ClickBurst {
        final float x;
        final float y;
        final int color;
        final float startTime;
        final float duration;
        final float maxRadius;

        ClickBurst(float x, float y, int color, float startTime, float duration, float maxRadius) {
            this.x = x;
            this.y = y;
            this.color = color;
            this.startTime = startTime;
            this.duration = duration;
            this.maxRadius = maxRadius;
        }
    }

    private final List<CachedEdge> cachedEdges = new ArrayList<>();
    private final List<PassiveNode> keystoneNodes = new ArrayList<>();
    private final Map<String, List<CachedEdge>> edgesByNode = new HashMap<>();
    private final int totalSelectable;

    // Pending plan (RPG preview + confirm flow)
    private final LinkedHashSet<String> pendingNodes = new LinkedHashSet<>();
    private final List<ClickBurst> activeBursts = new ArrayList<>();

    // Cached shortest-path hover preview (only recomputed when hover or state changes)
    private String lastHoverPathKey = "";
    private final Set<CachedEdge> hoverPathEdges = new HashSet<>();
    private final Set<String> hoverPathNodes = new HashSet<>();
    private int hoverPathCost = 0;

    // Confirm bar & Status button bounds (drawn with compact HUD_SCALE so UI feels sleek & uncluttered)
    private static final float HUD_PANEL_SCALE = 0.78F;
    private static final int CONFIRM_BAR_W = 224;
    private static final int CONFIRM_BAR_H = 56;
    private int confirmBtnX, confirmBtnY, confirmBtnW = 96, confirmBtnH = 20;
    private int cancelBtnX, cancelBtnY, cancelBtnW = 96, cancelBtnH = 20;
    private int confirmHitX, confirmHitY, confirmHitW, confirmHitH;
    private int cancelHitX, cancelHitY, cancelHitW, cancelHitH;
    private int statusBtnX = 8, statusBtnY = 76, statusBtnW = 84, statusBtnH = 24;
    private int statusHitX = 6, statusHitY = 60, statusHitW = 66, statusHitH = 19;
    private boolean confirmBarVisible = false;

    // Pre-allocated ambient cave dust & soft drifting mist (zero per-frame GC churn!)
    private static final class AmbientParticle {
        float nx;     // normalized 0..1 screen X
        float ny;     // normalized 0..1 screen Y
        float vx;
        float vy;
        float size;
        float phase;
        float alpha;
        int color;
    }

    private final AmbientParticle[] ambientDust = new AmbientParticle[AMBIENT_DUST_COUNT];
    private final AmbientParticle[] ambientMist = new AmbientParticle[AMBIENT_MIST_COUNT];

    private float panX = 0.0F;
    private float panY = 0.0F;
    private float zoom = 0.34F;
    private boolean dragging = false;
    private double dragDistance = 0.0;
    private final long openTimeNanos = System.nanoTime();

    public PassiveSkillTreeScreen() {
        super(Component.literal("Passive Skill Tree"));
        int selectable = 0;
        for (PassiveNode node : PassiveSkillTree.getAllNodes()) {
            if (!PassiveSkillTree.START_NODE_ID.equals(node.getId())) {
                selectable++;
            }
            if (node.getTier() == PassiveNode.Tier.LARGE) {
                this.keystoneNodes.add(node);
            }
            for (String neighborId : node.getNeighbors()) {
                if (node.getId().compareTo(neighborId) < 0) {
                    PassiveNode neighbor = PassiveSkillTree.getNode(neighborId);
                    if (neighbor == null) continue;
                    boolean cross = node.getId().startsWith("br_")
                            || neighborId.startsWith("br_")
                            || (node.getBranch() != SkillTreeBranch.CORE
                            && neighbor.getBranch() != SkillTreeBranch.CORE
                            && node.getBranch() != neighbor.getBranch());
                    SkillTreeBranch br = node.getBranch() != SkillTreeBranch.CORE ? node.getBranch() : neighbor.getBranch();
                    CachedEdge edge = new CachedEdge(node, neighbor, br, cross);
                    this.cachedEdges.add(edge);
                    this.edgesByNode.computeIfAbsent(node.getId(), k -> new ArrayList<>()).add(edge);
                    this.edgesByNode.computeIfAbsent(neighborId, k -> new ArrayList<>()).add(edge);
                }
            }
        }
        this.totalSelectable = selectable;

        // Seed ambient cave dust motes & slow soft mist clouds
        java.util.Random rng = new java.util.Random(4207L);
        int[] dustPalette = {
                0xFFE6C200, // warm gold
                0xFF9AC5FF, // faint arcane blue
                0xFFFF7A7A, // faint ember red
                0xFF7AE59A, // faint emerald spore
                0xFFD4DCF0  // pale cavern dust
        };
        for (int i = 0; i < AMBIENT_DUST_COUNT; i++) {
            AmbientParticle p = new AmbientParticle();
            p.nx = rng.nextFloat();
            p.ny = rng.nextFloat();
            p.vx = (rng.nextFloat() - 0.5F) * 0.009F;
            p.vy = -0.006F - rng.nextFloat() * 0.012F;
            p.size = 0.7F + rng.nextFloat() * 0.9F;
            p.phase = rng.nextFloat() * Mth.TWO_PI;
            p.alpha = 0.14F + rng.nextFloat() * 0.20F;
            p.color = dustPalette[i % dustPalette.length];
            this.ambientDust[i] = p;
        }
        int[] mistPalette = { 0xFF1F2B3D, 0xFF2B2435, 0xFF1D2C2B, 0xFF2A2618 };
        for (int i = 0; i < AMBIENT_MIST_COUNT; i++) {
            AmbientParticle m = new AmbientParticle();
            m.nx = rng.nextFloat();
            m.ny = rng.nextFloat();
            m.vx = 0.005F + rng.nextFloat() * 0.008F;
            m.vy = -0.002F + rng.nextFloat() * 0.004F;
            m.size = 85.0F + rng.nextFloat() * 75.0F;
            m.phase = rng.nextFloat() * Mth.TWO_PI;
            m.alpha = 0.035F + rng.nextFloat() * 0.030F;
            m.color = mistPalette[i % mistPalette.length];
            this.ambientMist[i] = m;
        }
    }

    public PassiveSkillTreeScreen(SkillTreeBranch focusBranch) {
        this();
        if (focusBranch != null) {
            this.zoom = 0.56F;
            switch (focusBranch) {
                case STR -> { this.panX = 0.0F; this.panY = 230.0F; }
                case VIT -> { this.panX = 0.0F; this.panY = -230.0F; }
                case AGI -> { this.panX = -230.0F; this.panY = 0.0F; }
                case INT -> { this.panX = 230.0F; this.panY = 0.0F; }
                default -> {}
            }
        }
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.screen == null && EpicFightKeyMappings.OPEN_SKILL_TREE.consumeClick()) {
            mc.setScreen(new PassiveSkillTreeScreen());
        }
    }

    @Override
    protected void init() {
        super.init();
        int bx = -CONFIRM_BAR_W / 2;
        int by = -CONFIRM_BAR_H;
        this.confirmBtnX = bx + 12;
        this.confirmBtnY = by + 25;
        this.cancelBtnX = bx + CONFIRM_BAR_W - this.cancelBtnW - 12;
        this.cancelBtnY = by + 25;

        float cCx = this.width / 2.0F;
        float cBy = this.height - 8.0F;
        this.confirmHitX = Math.round(cCx + this.confirmBtnX * HUD_PANEL_SCALE);
        this.confirmHitY = Math.round(cBy + this.confirmBtnY * HUD_PANEL_SCALE);
        this.confirmHitW = Math.round(this.confirmBtnW * HUD_PANEL_SCALE);
        this.confirmHitH = Math.round(this.confirmBtnH * HUD_PANEL_SCALE);
        this.cancelHitX = Math.round(cCx + this.cancelBtnX * HUD_PANEL_SCALE);
        this.cancelHitY = Math.round(cBy + this.cancelBtnY * HUD_PANEL_SCALE);
        this.cancelHitW = Math.round(this.cancelBtnW * HUD_PANEL_SCALE);
        this.cancelHitH = Math.round(this.cancelBtnH * HUD_PANEL_SCALE);

        this.statusBtnX = 0;
        this.statusBtnY = 66;
        this.statusHitX = Math.round(6.0F + this.statusBtnX * HUD_PANEL_SCALE);
        this.statusHitY = Math.round(6.0F + this.statusBtnY * HUD_PANEL_SCALE);
        this.statusHitW = Math.round(this.statusBtnW * HUD_PANEL_SCALE);
        this.statusHitH = Math.round(this.statusBtnH * HUD_PANEL_SCALE);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        // Override to disable Minecraft 1.21.1 menu blur
    }

    private float getElapsedSeconds() {
        return (System.nanoTime() - this.openTimeNanos) / 1_000_000_000.0F;
    }

    private boolean isEffectivelyAllocated(String nodeId, Set<String> allocated) {
        return allocated.contains(nodeId) || this.pendingNodes.contains(nodeId);
    }

    private Set<String> activeWithPending(Set<String> allocated) {
        Set<String> merged = new LinkedHashSet<>(allocated);
        merged.addAll(this.pendingNodes);
        return merged;
    }

    private int getPendingCost() {
        if (this.pendingNodes.isEmpty()) return 0;
        Set<String> base = PlayerSkillTreeData.getClientAllocatedNodes();
        Set<String> merged = activeWithPending(base);
        return Math.max(0, PlayerSkillTreeData.computeTotalCost(merged) - PlayerSkillTreeData.computeTotalCost(base));
    }

    private boolean canQueuePending(String nodeId, Set<String> allocated, int totalPoints) {
        if (isEffectivelyAllocated(nodeId, allocated)) return false;
        PassiveNode node = PassiveSkillTree.getNode(nodeId);
        if (node == null || node.getCost() <= 0) return false;
        int effCost = PlayerSkillTreeData.getNodeEffectiveCost(activeWithPending(allocated), nodeId);
        if (totalPoints - getPendingCost() < effCost) return false;
        for (String neighbor : node.getNeighbors()) {
            if (isEffectivelyAllocated(neighbor, allocated)) {
                return true;
            }
        }
        return false;
    }

    private boolean isAdjacentToActive(String nodeId, Set<String> allocated) {
        if (isEffectivelyAllocated(nodeId, allocated)) return false;
        PassiveNode node = PassiveSkillTree.getNode(nodeId);
        if (node == null) return false;
        for (String neighbor : node.getNeighbors()) {
            if (isEffectivelyAllocated(neighbor, allocated)) {
                return true;
            }
        }
        return false;
    }

    private boolean canRemovePending(String nodeId, Set<String> allocated) {
        if (!this.pendingNodes.contains(nodeId)) return false;
        if (this.pendingNodes.size() == 1) return true;
        // BFS from allocated nodes while excluding nodeId: all remaining pending nodes must remain reachable
        Set<String> allowed = new HashSet<>(this.pendingNodes);
        allowed.remove(nodeId);
        Set<String> visited = new HashSet<>(allocated);
        ArrayDeque<String> queue = new ArrayDeque<>(allocated);
        while (!queue.isEmpty()) {
            String cur = queue.poll();
            PassiveNode n = PassiveSkillTree.getNode(cur);
            if (n == null) continue;
            for (String nb : n.getNeighbors()) {
                if (allowed.contains(nb) && visited.add(nb)) {
                    queue.add(nb);
                }
            }
        }
        return visited.containsAll(allowed);
    }

    private void updateHoverPath(PassiveNode hovered, Set<String> allocated) {
        String key = (hovered == null ? "" : hovered.getId()) + "|" + allocated.size() + "|" + this.pendingNodes.size();
        if (key.equals(this.lastHoverPathKey)) return;
        this.lastHoverPathKey = key;
        this.hoverPathEdges.clear();
        this.hoverPathNodes.clear();
        this.hoverPathCost = 0;

        if (hovered == null || isEffectivelyAllocated(hovered.getId(), allocated)) {
            return;
        }

        // BFS from all allocated + pending nodes to hovered node
        Set<String> active = new HashSet<>(allocated);
        active.addAll(this.pendingNodes);
        Map<String, String> parentNode = new HashMap<>();
        Map<String, CachedEdge> parentEdge = new HashMap<>();
        ArrayDeque<String> queue = new ArrayDeque<>(active);
        Set<String> visited = new HashSet<>(active);
        boolean found = false;

        while (!queue.isEmpty()) {
            String cur = queue.poll();
            if (cur.equals(hovered.getId())) {
                found = true;
                break;
            }
            List<CachedEdge> edges = this.edgesByNode.get(cur);
            if (edges == null) continue;
            for (CachedEdge edge : edges) {
                String next = edge.a.getId().equals(cur) ? edge.b.getId() : edge.a.getId();
                if (visited.add(next)) {
                    parentNode.put(next, cur);
                    parentEdge.put(next, edge);
                    queue.add(next);
                }
            }
        }

        if (found) {
            String step = hovered.getId();
            int steps = 0;
            while (!active.contains(step)) {
                this.hoverPathNodes.add(step);
                CachedEdge e = parentEdge.get(step);
                if (e != null) this.hoverPathEdges.add(e);
                step = parentNode.get(step);
                steps++;
                if (step == null || steps > 200) break;
            }
            Set<String> afterPath = new LinkedHashSet<>(active);
            afterPath.addAll(this.hoverPathNodes);
            this.hoverPathCost = Math.max(steps, PlayerSkillTreeData.computeTotalCost(afterPath) - PlayerSkillTreeData.computeTotalCost(active));
        }
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        float time = getElapsedSeconds();
        float pulse = 0.86F + 0.14F * Mth.sin(time * 4.2F);
        float slowPulse = 0.5F + 0.5F * Mth.sin(time * 3.0F);

        float centerX = this.width / 2.0F + this.panX;
        float centerY = this.height / 2.0F + this.panY;
        float invZoom = 1.0F / this.zoom;
        float viewMinX = -centerX * invZoom - 140.0F;
        float viewMaxX = (this.width - centerX) * invZoom + 140.0F;
        float viewMinY = -centerY * invZoom - 140.0F;
        float viewMaxY = (this.height - centerY) * invZoom + 140.0F;

        // 1. World-locked deepslate + ore vein clusters (stays glued to nodes at ALL zoom levels!)
        renderStoneBackground(guiGraphics, centerX, centerY, invZoom);
        // Flush buffered vignette gradients before raw BufferUploader draws
        guiGraphics.flush();

        // 1.2 Subtle drifting cavern mist behind the skill tree (batched Triangle Fans)
        renderAmbientMist(guiGraphics.pose().last().pose(), time);

        Set<String> allocated = PlayerSkillTreeData.getClientAllocatedNodes();
        // Clean out any pending nodes that were already confirmed by server sync
        this.pendingNodes.removeIf(allocated::contains);
        int totalPoints = PlayerSkillTreeData.getClientSkillPoints();
        int pendingCost = getPendingCost();
        int remainingPoints = Math.max(0, totalPoints - pendingCost);

        // Hit-test visible nodes before drawing wires so hover path highlights instantaneously
        PassiveNode hoveredNode = null;
        float worldMouseX = (mouseX - centerX) * invZoom;
        float worldMouseY = (mouseY - centerY) * invZoom;
        boolean overConfirmBar = this.confirmBarVisible && isInside(
                mouseX, mouseY,
                Math.round(this.width / 2.0F - (CONFIRM_BAR_W * HUD_PANEL_SCALE) / 2.0F),
                Math.round(this.height - 8.0F - CONFIRM_BAR_H * HUD_PANEL_SCALE),
                Math.round(CONFIRM_BAR_W * HUD_PANEL_SCALE),
                Math.round(CONFIRM_BAR_H * HUD_PANEL_SCALE)
        );

        List<PassiveNode> visibleNodes = new ArrayList<>(128);
        for (PassiveNode node : PassiveSkillTree.getAllNodes()) {
            float nx = node.getX();
            float ny = node.getY();
            if (nx < viewMinX || nx > viewMaxX || ny < viewMinY || ny > viewMaxY) continue;
            visibleNodes.add(node);

            if (!overConfirmBar) {
                int half = PassiveSkillTree.START_NODE_ID.equals(node.getId()) ? CORE_GEM_HALF : node.getTier().getHalfSize();
                if (Math.abs(worldMouseX - nx) <= half + 3 && Math.abs(worldMouseY - ny) <= half + 3) {
                    hoveredNode = node;
                }
            }
        }

        updateHoverPath(hoveredNode, allocated);

        guiGraphics.pose().pushPose();
        guiGraphics.pose().translate(centerX, centerY, 0.0F);
        guiGraphics.pose().scale(this.zoom, this.zoom, 1.0F);
        Matrix4f mat = guiGraphics.pose().last().pose();

        // 1.5 Soft PoE2-style radial constellation aura behind visible LARGE Keystones & Core Gem (1 batched draw call!)
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder auraBb = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        boolean hasAuras = false;
        for (PassiveNode node : this.keystoneNodes) {
            float nx = node.getX();
            float ny = node.getY();
            if (nx < viewMinX || nx > viewMaxX || ny < viewMinY || ny > viewMaxY) continue;
            boolean isCore = PassiveSkillTree.START_NODE_ID.equals(node.getId());
            boolean isAlloc = allocated.contains(node.getId());
            boolean isPend = this.pendingNodes.contains(node.getId());
            int col = isPend ? 0xFFFFE066 : node.getBranch().getColor();
            float ar = ((col >> 16) & 0xFF) / 255.0F;
            float ag = ((col >> 8) & 0xFF) / 255.0F;
            float ab = (col & 0xFF) / 255.0F;
            float rad = isCore ? 188.0F : (isAlloc || isPend ? 102.0F : 88.0F);
            float alpha = isCore ? (0.38F * pulse) : (isAlloc ? 0.34F * pulse : (isPend ? 0.38F * pulse : 0.14F));
            emitRadialAura(auraBb, mat, nx, ny, rad, ar, ag, ab, alpha);
            hasAuras = true;
        }
        if (hasAuras) {
            BufferUploader.drawWithShader(auraBb.buildOrThrow());
        } else {
            auraBb.build();
        }

        // 2. Batched 90-degree zigzag Redstone wires with CLEAR branch colors & 4 states + hover path highlight
        renderBatchedRedstoneWires(mat, allocated, pulse, slowPulse, viewMinX, viewMaxX, viewMinY, viewMaxY);

        // 2.5 Batched click/confirm shockwave bursts & Core Gem drifting wisps
        renderCoreWisps(mat, time);
        renderClickBursts(mat, time);
        RenderSystem.disableBlend();

        // 3. Pass A: subtle soft state glow halos behind visible nodes (no flat harsh diamonds!)
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder auraNodeBb = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        boolean hasNodeGlow = false;
        for (PassiveNode node : visibleNodes) {
            if (PassiveSkillTree.START_NODE_ID.equals(node.getId())) continue;
            boolean isAllocated = allocated.contains(node.getId());
            boolean isPending = this.pendingNodes.contains(node.getId());
            boolean isAvailable = isAdjacentToActive(node.getId(), allocated) && remainingPoints > 0;
            boolean isPathNode = this.hoverPathNodes.contains(node.getId());
            boolean isHovered = node == hoveredNode;
            if (!isAllocated && !isPending && !isAvailable && !isPathNode && !isHovered) continue;
            int half = node.getTier().getHalfSize();
            float glowRad = half + (node.isKeystone() ? 32.0F : (node.getTier() == PassiveNode.Tier.LARGE ? 24.0F : 16.0F));
            int gCol = isPending ? 0xFF38BDF8 : (isPathNode ? 0xFFFFF5B8 : (isAllocated ? node.getBranch().getColor() : 0xFFFFD866));
            float ga = isPending ? (0.46F * slowPulse + 0.16F) : (isHovered ? 0.45F : (isAllocated ? 0.36F * pulse : (0.20F + 0.16F * slowPulse)));
            float gr = ((gCol >> 16) & 0xFF) / 255.0F;
            float gg = ((gCol >> 8) & 0xFF) / 255.0F;
            float gb = (gCol & 0xFF) / 255.0F;
            emitRadialAura(auraNodeBb, mat, node.getX(), node.getY(), glowRad, gr, gg, gb, ga);
            hasNodeGlow = true;
        }
        if (hasNodeGlow) {
            BufferUploader.drawWithShader(auraNodeBb.buildOrThrow());
        } else {
            auraNodeBb.build();
        }
        RenderSystem.disableBlend();

        // 4. Pass B: crisp sliced ornate node socket frames, custom Core Gem, and dead-centered node icons
        for (PassiveNode node : visibleNodes) {
            boolean isCore = PassiveSkillTree.START_NODE_ID.equals(node.getId());
            int half = isCore ? CORE_GEM_HALF : node.getTier().getHalfSize();
            boolean isAllocated = allocated.contains(node.getId());
            boolean isPending = this.pendingNodes.contains(node.getId());
            boolean isAdjacent = isAdjacentToActive(node.getId(), allocated);
            boolean isAvailable = isAdjacent && remainingPoints > 0;
            boolean isPathNode = this.hoverPathNodes.contains(node.getId());
            boolean isHovered = node == hoveredNode;
            int nx = Math.round(node.getX());
            int ny = Math.round(node.getY());

            if (isCore) {
                float gemScale = isHovered ? 1.06F : 1.0F + 0.018F * Mth.sin(time * 2.5F);
                int drawSize = Math.round(CORE_GEM_HALF * 2.0F * gemScale);
                int gx = nx - drawSize / 2;
                int gy = ny - drawSize / 2;
                RenderSystem.enableBlend();
                RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
                guiGraphics.blit(CORE_GEM, gx, gy, 0.0F, 0.0F, drawSize, drawSize, drawSize, drawSize);
                RenderSystem.disableBlend();
                continue;
            }

            // Pick matching ornate socket sprite & exact visual scale
            ResourceLocation frameTex;
            int frameW, frameH, iconSize, iconOffsetY;
            if (node.isKeystone()) {
                frameTex = UI_NODE_KEYSTONE;
                frameW = Math.round(half * 3.15F);
                frameH = Math.round(frameW * (176.0F / 192.0F));
                iconSize = Math.round(half * 1.48F);
                iconOffsetY = Math.round(frameH * 0.025F);
            } else if (node.getTier() == PassiveNode.Tier.LARGE) {
                frameTex = UI_NODE_LARGE;
                frameW = Math.round(half * 2.85F);
                frameH = frameW;
                iconSize = Math.round(half * 1.56F);
                iconOffsetY = Math.round(frameH * 0.020F);
            } else if (node.getTier() == PassiveNode.Tier.MEDIUM) {
                frameTex = UI_NODE_MEDIUM;
                frameW = Math.round(half * 2.95F);
                frameH = frameW;
                iconSize = Math.round(half * 1.42F);
                iconOffsetY = Math.round(frameH * 0.018F);
            } else {
                frameTex = UI_NODE_SMALL;
                frameW = Math.round(half * 2.72F);
                frameH = frameW;
                iconSize = Math.round(half * 1.42F);
                iconOffsetY = Math.round(frameH * 0.012F);
            }

            // Tint bronze filigree frame subtly to communicate state clearly
            float fr, fg, fb;
            if (isHovered) {
                fr = 1.18F; fg = 1.14F; fb = 1.05F;
            } else if (isPending) {
                fr = Mth.lerp(slowPulse, 1.05F, 0.55F);
                fg = Mth.lerp(slowPulse, 0.96F, 1.08F);
                fb = Mth.lerp(slowPulse, 0.58F, 1.22F);
            } else if (isAllocated) {
                int bc = node.getBranch().getColor();
                fr = 0.85F + 0.30F * (((bc >> 16) & 0xFF) / 255.0F);
                fg = 0.85F + 0.30F * (((bc >> 8) & 0xFF) / 255.0F);
                fb = 0.85F + 0.30F * ((bc & 0xFF) / 255.0F);
            } else if (isAvailable || isPathNode) {
                fr = 1.04F; fg = 0.96F; fb = 0.72F;
            } else {
                fr = 0.62F; fg = 0.58F; fb = 0.54F;
            }

            RenderSystem.enableBlend();
            RenderSystem.setShaderColor(Math.min(1.0F, fr), Math.min(1.0F, fg), Math.min(1.0F, fb), 1.0F);
            guiGraphics.blit(frameTex, nx - frameW / 2, ny - frameH / 2, 0.0F, 0.0F, frameW, frameH, frameW, frameH);
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

            if (node.getIcon() != null) {
                float bright = isAllocated ? 1.0F : (isPending ? 1.0F : (isAvailable ? 0.92F : (isHovered || isPathNode ? 0.88F : 0.48F)));
                RenderSystem.setShaderColor(bright, bright, bright, 1.0F);
                guiGraphics.blit(node.getIcon(), nx - iconSize / 2, ny - iconSize / 2 + iconOffsetY,
                        0.0F, 0.0F, iconSize, iconSize, iconSize, iconSize);
                RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            }
            RenderSystem.disableBlend();
        }

        // Branch & sub-theme labels (nudged slightly off the cardinal conduit wires)
        drawBranchLabel(guiGraphics, "STR", 22, -110, SkillTreeBranch.STR.getColor());
        drawBranchLabel(guiGraphics, "VIT", 22, 110, SkillTreeBranch.VIT.getColor());
        drawBranchLabel(guiGraphics, "AGI", 114, -14, SkillTreeBranch.AGI.getColor());
        drawBranchLabel(guiGraphics, "INT", -114, -14, SkillTreeBranch.INT.getColor());
        drawBranchLabel(guiGraphics, "Crit Dmg", -200, -490, 0xFFFF8787);
        drawBranchLabel(guiGraphics, "Atk Dmg", 200, -490, 0xFFFF8787);
        drawBranchLabel(guiGraphics, "Armor", -200, 490, 0xFF8CE99A);
        drawBranchLabel(guiGraphics, "Max HP", 200, 490, 0xFF8CE99A);
        drawBranchLabel(guiGraphics, "Crit Rate", 490, -200, 0xFFFFE066);
        drawBranchLabel(guiGraphics, "Atk Spd", 490, 200, 0xFFFFE066);
        drawBranchLabel(guiGraphics, "Magic", -490, -200, 0xFF7DD3FC);
        drawBranchLabel(guiGraphics, "Mana/CD", -490, 200, 0xFF7DD3FC);

        guiGraphics.pose().popPose();

        // 4.5 Floating ambient dust motes & subtle embers across screen (1 batched draw call!)
        guiGraphics.flush();
        renderAmbientDust(guiGraphics.pose().last().pose(), time);

        // 5. Top-left HUD Info Card (TRUE 9-slice unstretched antique-gold bronze frame!) + Status shortcut button
        int unlocked = 0;
        for (String id : allocated) {
            if (!PassiveSkillTree.START_NODE_ID.equals(id) && PassiveSkillTree.getNode(id) != null) {
                unlocked++;
            }
        }
        String ptText = this.pendingNodes.isEmpty()
                ? "Skill Points: " + totalPoints
                : "Points: " + remainingPoints + "  (-" + getPendingCost() + " pending)";
        String allocText = "Allocated: " + unlocked + " / " + this.totalSelectable;
        int infoW = Math.max(182, Math.max(this.font.width("PASSIVE SKILL TREE"), Math.max(this.font.width(ptText), this.font.width(allocText))) + 32);
        int infoH = 62;
        RenderSystem.enableBlend();
        guiGraphics.pose().pushPose();
        guiGraphics.pose().translate(6.0F, 6.0F, 0.0F);
        guiGraphics.pose().scale(HUD_PANEL_SCALE, HUD_PANEL_SCALE, 1.0F);
        drawNineSlice(guiGraphics, UI_INFO_PANEL, 0, 0, infoW, infoH, 512, 207, 56, 56, 18);
        guiGraphics.drawString(this.font, "PASSIVE SKILL TREE", 14, 11, 0xFFF2D69A, true);
        guiGraphics.drawString(this.font, ptText, 14, 26, remainingPoints > 0 ? 0xFF8BE28B : (this.pendingNodes.isEmpty() ? 0xFFCDBBA9 : 0xFFF2C94C), true);
        guiGraphics.drawString(this.font, allocText, 14, 40, 0xFFB09E8B, true);

        // Ornate Status (C) shortcut button directly underneath info panel
        boolean statusHover = isInside(mouseX, mouseY, this.statusHitX, this.statusHitY, this.statusHitW, this.statusHitH);
        RenderSystem.setShaderColor(statusHover ? 1.15F : 1.0F, statusHover ? 1.12F : 1.0F, statusHover ? 1.05F : 1.0F, 1.0F);
        drawNineSlice(guiGraphics, UI_BTN_BRONZE, this.statusBtnX, this.statusBtnY, this.statusBtnW, this.statusBtnH, 222, 63, 20, 16, 7);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        guiGraphics.drawCenteredString(this.font, "Status (C)", this.statusBtnX + this.statusBtnW / 2, this.statusBtnY + 8, statusHover ? 0xFFF2D69A : 0xFFD9C7B4);
        guiGraphics.pose().popPose();

        // Top-right Branch Legend (compact scaled 9-slice filigree corners!)
        int legendW = Math.max(118, this.font.width("AGI (Yellow)") + 46);
        int legendH = 92;
        guiGraphics.pose().pushPose();
        guiGraphics.pose().translate(this.width - 6.0F - legendW * HUD_PANEL_SCALE, 6.0F, 0.0F);
        guiGraphics.pose().scale(HUD_PANEL_SCALE, HUD_PANEL_SCALE, 1.0F);
        drawNineSlice(guiGraphics, UI_TOOLTIP_FRAME, 0, 0, legendW, legendH, 261, 320, 62, 62, 22);
        drawLegendRow(guiGraphics, 16, 16, UI_GEM_STR, "STR (Red)");
        drawLegendRow(guiGraphics, 16, 32, UI_GEM_AGI, "AGI (Yellow)");
        drawLegendRow(guiGraphics, 16, 48, UI_GEM_INT, "INT (Blue)");
        drawLegendRow(guiGraphics, 16, 64, UI_GEM_VIT, "VIT (Green)");
        guiGraphics.pose().popPose();

        // 6. Floating ornate Confirm / Cancel action bar when nodes are pending
        this.confirmBarVisible = !this.pendingNodes.isEmpty();
        if (this.confirmBarVisible) {
            renderConfirmBar(guiGraphics, remainingPoints, mouseX, mouseY);
        }

        // Bottom-left slim bronze controls hint bar (compact scaled!)
        String hintText = "Click: Queue  |  Drag: Pan  |  Scroll: Zoom  |  Enter: Confirm  |  K: Close";
        int hintW = Math.max(240, this.font.width(hintText) + 34);
        int hintH = 26;
        guiGraphics.pose().pushPose();
        guiGraphics.pose().translate(6.0F, this.height - 6.0F - hintH * HUD_PANEL_SCALE, 0.0F);
        guiGraphics.pose().scale(HUD_PANEL_SCALE, HUD_PANEL_SCALE, 1.0F);
        drawNineSlice(guiGraphics, UI_HINT_BAR, 0, 0, hintW, hintH, 512, 74, 34, 18, 12);
        guiGraphics.drawString(this.font, hintText, 16, 9, 0xFFD9C7B4, true);
        guiGraphics.pose().popPose();
        RenderSystem.disableBlend();

        super.render(guiGraphics, mouseX, mouseY, partialTick);

        // 7. Ornate filigree tooltip card
        if (hoveredNode != null) {
            drawEpicFightTooltip(guiGraphics, hoveredNode, allocated, remainingPoints, mouseX, mouseY);
        }
    }

    private void renderConfirmBar(GuiGraphics g, int remainingPoints, int mouseX, int mouseY) {
        int bx = -CONFIRM_BAR_W / 2;
        int by = -CONFIRM_BAR_H;

        g.pose().pushPose();
        g.pose().translate(this.width / 2.0F, this.height - 8.0F, 0.0F);
        g.pose().scale(HUD_PANEL_SCALE, HUD_PANEL_SCALE, 1.0F);

        RenderSystem.enableBlend();
        // Crisp 9-slice brass-riveted rectangular frame so header & buttons sit neatly inside with generous padding
        drawNineSlice(g, UI_INFO_PANEL, bx, by, CONFIRM_BAR_W, CONFIRM_BAR_H, 512, 207, 56, 56, 16);

        String header = "Pending: " + this.pendingNodes.size() + " node" + (this.pendingNodes.size() == 1 ? "" : "s") + "  |  Left: " + remainingPoints + " pt";
        g.drawCenteredString(this.font, header, 0, by + 11, 0xFFF2D69A);

        boolean hoverConfirm = isInside(mouseX, mouseY, this.confirmHitX, this.confirmHitY, this.confirmHitW, this.confirmHitH);
        boolean hoverCancel = isInside(mouseX, mouseY, this.cancelHitX, this.cancelHitY, this.cancelHitW, this.cancelHitH);

        RenderSystem.setShaderColor(hoverConfirm ? 1.15F : 1.0F, hoverConfirm ? 1.12F : 1.0F, hoverConfirm ? 1.05F : 1.0F, 1.0F);
        drawNineSlice(g, UI_BTN_GOLD, this.confirmBtnX, this.confirmBtnY, this.confirmBtnW, this.confirmBtnH, 223, 64, 20, 16, 7);
        RenderSystem.setShaderColor(hoverCancel ? 1.15F : 1.0F, hoverCancel ? 1.12F : 1.0F, hoverCancel ? 1.05F : 1.0F, 1.0F);
        drawNineSlice(g, UI_BTN_BRONZE, this.cancelBtnX, this.cancelBtnY, this.cancelBtnW, this.cancelBtnH, 222, 63, 20, 16, 7);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.disableBlend();

        // Bright crisp ivory text on gold button (no muddy dark-on-gold shadow bleed!)
        g.drawCenteredString(this.font, "Confirm", this.confirmBtnX + this.confirmBtnW / 2, this.confirmBtnY + 6, hoverConfirm ? 0xFFFFFFFF : 0xFFFFF4D6);
        g.drawCenteredString(this.font, "Cancel", this.cancelBtnX + this.cancelBtnW / 2, this.cancelBtnY + 6, hoverCancel ? 0xFFF2D69A : 0xFFD9C7B4);

        g.pose().popPose();
    }

    private static int resolveBorderColor(PassiveNode node, boolean isHovered, boolean isAllocated, boolean isPending, boolean isAvailable, boolean isPathNode, float slowPulse) {
        if (isHovered) return 0xFFFFFFFF;
        if (isPending) return lerpColor(0xFFFFE066, 0xFF38BDF8, slowPulse);
        if (isAllocated) return node.getBranch().getColor();
        if (isPathNode) return 0xFFFFF5B8;
        if (isAvailable) return lerpColor(0xFFB8963A, 0xFFFFE57F, slowPulse);
        return switch (node.getTier()) {
            case LARGE -> 0xFF8C7232;
            case MEDIUM -> 0xFF465570;
            default -> 0xFF32394A;
        };
    }

    private static int lerpColor(int a, int b, float t) {
        int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        int r = Math.round(ar + (br - ar) * t);
        int g = Math.round(ag + (bg - ag) * t);
        int bl = Math.round(ab + (bb - ab) * t);
        return (0xFF << 24) | (r << 16) | (g << 8) | bl;
    }

    private void renderStoneBackground(GuiGraphics guiGraphics, float centerX, float centerY, float invZoom) {
        final float worldTile = 512.0F;
        float wMinX = -centerX * invZoom;
        float wMaxX = (this.width - centerX) * invZoom;
        float wMinY = -centerY * invZoom;
        float wMaxY = (this.height - centerY) * invZoom;

        // World-locked seamless carved slate & bronze celestial rings canvas (1 single quad!)
        Matrix4f screenMat = guiGraphics.pose().last().pose();
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, CANVAS_BG);
        RenderSystem.texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL11.GL_REPEAT);
        RenderSystem.texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL11.GL_REPEAT);
        float u0 = wMinX / worldTile;
        float u1 = wMaxX / worldTile;
        float v0 = wMinY / worldTile;
        float v1 = wMaxY / worldTile;
        int tint = 215; // slight atmospheric dim so vibrant branch wires & gems pop cleanly
        BufferBuilder bb = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        bb.addVertex(screenMat, 0.0F, this.height, 0.0F).setUv(u0, v1).setColor(tint, tint, tint, 255);
        bb.addVertex(screenMat, this.width, this.height, 0.0F).setUv(u1, v1).setColor(tint, tint, tint, 255);
        bb.addVertex(screenMat, this.width, 0.0F, 0.0F).setUv(u1, v0).setColor(tint, tint, tint, 255);
        bb.addVertex(screenMat, 0.0F, 0.0F, 0.0F).setUv(u0, v0).setColor(tint, tint, tint, 255);
        BufferUploader.drawWithShader(bb.buildOrThrow());

        guiGraphics.fillGradient(0, 0, this.width, 72, 0x99000000, 0x00000000);
        guiGraphics.fillGradient(0, this.height - 72, this.width, this.height, 0x00000000, 0x99000000);
    }

    private void renderBatchedRedstoneWires(Matrix4f mat, Set<String> allocated, float pulse, float slowPulse, float viewMinX, float viewMaxX, float viewMinY, float viewMaxY) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, WIRE_LINE);
        RenderSystem.texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        RenderSystem.texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        RenderSystem.texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, org.lwjgl.opengl.GL12.GL_CLAMP_TO_EDGE);
        RenderSystem.texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL11.GL_REPEAT);
        BufferBuilder lineBuf = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        List<float[]> dots = new ArrayList<>(256);
        boolean hasLines = false;

        for (CachedEdge edge : this.cachedEdges) {
            float x0 = edge.a.getX();
            float y0 = edge.a.getY();
            float x1 = edge.b.getX();
            float y1 = edge.b.getY();
            if (Math.max(x0, x1) < viewMinX || Math.min(x0, x1) > viewMaxX
                    || Math.max(y0, y1) < viewMinY || Math.min(y0, y1) > viewMaxY) {
                continue;
            }

            boolean aAlloc = allocated.contains(edge.a.getId());
            boolean bAlloc = allocated.contains(edge.b.getId());
            boolean aPend = this.pendingNodes.contains(edge.a.getId());
            boolean bPend = this.pendingNodes.contains(edge.b.getId());
            boolean aEff = aAlloc || aPend;
            boolean bEff = bAlloc || bPend;
            boolean onHoverPath = this.hoverPathEdges.contains(edge);

            int baseCol = edge.crossBranch ? 0xFFF5D061 : edge.branch.getColor();
            int r, g, b, a = 255;
            if (onHoverPath) {
                // Crisp glowing white-gold shortest-path preview!
                int hl = lerpColor(baseCol, 0xFFFFFFFF, 0.72F);
                r = (hl >> 16) & 0xFF;
                g = (hl >> 8) & 0xFF;
                b = hl & 0xFF;
                a = 255;
            } else if (aAlloc && bAlloc) {
                // Unlocked path: full vivid branch color + subtle pulse
                r = Mth.clamp(Math.round(((baseCol >> 16) & 0xFF) * pulse), 0, 255);
                g = Mth.clamp(Math.round(((baseCol >> 8) & 0xFF) * pulse), 0, 255);
                b = Mth.clamp(Math.round((baseCol & 0xFF) * pulse), 0, 255);
            } else if (aEff && bEff) {
                // Queued pending connection: pulsing gold-cyan preview!
                int pCol = lerpColor(0xFFFFE066, 0xFF38BDF8, slowPulse);
                r = (pCol >> 16) & 0xFF;
                g = (pCol >> 8) & 0xFF;
                b = pCol & 0xFF;
            } else if (aEff || bEff) {
                // Next step reachable wire: bright distinct branch hue (68%)
                r = Math.round(((baseCol >> 16) & 0xFF) * 0.68F);
                g = Math.round(((baseCol >> 8) & 0xFF) * 0.68F);
                b = Math.round((baseCol & 0xFF) * 0.68F);
            } else {
                // Locked wire: still clearly colored by branch (36%) so every path is readable!
                r = Math.round(((baseCol >> 16) & 0xFF) * 0.36F);
                g = Math.round(((baseCol >> 8) & 0xFF) * 0.36F);
                b = Math.round((baseCol & 0xFF) * 0.36F);
                a = 215;
            }

            float thickness = onHoverPath ? (WIRE_THICKNESS * 1.25F) : ((aEff && bEff) ? (WIRE_THICKNESS * 1.08F) : WIRE_THICKNESS);
            emitEdgeWire(lineBuf, dots, mat, x0, y0, x1, y1, thickness, r, g, b, a);
            hasLines = true;
        }
        if (hasLines) {
            BufferUploader.drawWithShader(lineBuf.buildOrThrow());
        } else {
            lineBuf.build();
        }

        if (!dots.isEmpty()) {
            RenderSystem.setShaderTexture(0, WIRE_JOINT);
            RenderSystem.texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
            RenderSystem.texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
            RenderSystem.texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, org.lwjgl.opengl.GL12.GL_CLAMP_TO_EDGE);
            RenderSystem.texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, org.lwjgl.opengl.GL12.GL_CLAMP_TO_EDGE);
            BufferBuilder dotBuf = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            for (float[] d : dots) {
                float cx = d[0], cy = d[1], h = d[6] * 0.54F;
                int r = (int) d[2], g = (int) d[3], b = (int) d[4], a = (int) d[5];
                dotBuf.addVertex(mat, cx - h, cy + h, 0.0F).setUv(0.0F, 1.0F).setColor(r, g, b, a);
                dotBuf.addVertex(mat, cx + h, cy + h, 0.0F).setUv(1.0F, 1.0F).setColor(r, g, b, a);
                dotBuf.addVertex(mat, cx + h, cy - h, 0.0F).setUv(1.0F, 0.0F).setColor(r, g, b, a);
                dotBuf.addVertex(mat, cx - h, cy - h, 0.0F).setUv(0.0F, 0.0F).setColor(r, g, b, a);
            }
            BufferUploader.drawWithShader(dotBuf.buildOrThrow());
        }
    }

    private static void emitEdgeWire(BufferBuilder lineBuf, List<float[]> dots, Matrix4f mat,
                                     float x0, float y0, float x1, float y1,
                                     float thickness, int r, int g, int b, int a) {
        float dx = Math.abs(x1 - x0);
        float dy = Math.abs(y1 - y0);
        if (dx < 5.0F) {
            emitVerticalWire(lineBuf, mat, (x0 + x1) * 0.5F, Math.min(y0, y1), Math.max(y0, y1), thickness, r, g, b, a);
        } else if (dy < 5.0F) {
            emitHorizontalWire(lineBuf, mat, Math.min(x0, x1), Math.max(x0, x1), (y0 + y1) * 0.5F, thickness, r, g, b, a);
        } else if (dx >= dy) {
            float midX = (x0 + x1) * 0.5F;
            emitHorizontalWire(lineBuf, mat, Math.min(x0, midX), Math.max(x0, midX), y0, thickness, r, g, b, a);
            emitVerticalWire(lineBuf, mat, midX, Math.min(y0, y1), Math.max(y0, y1), thickness, r, g, b, a);
            emitHorizontalWire(lineBuf, mat, Math.min(midX, x1), Math.max(midX, x1), y1, thickness, r, g, b, a);
            dots.add(new float[]{ midX, y0, r, g, b, a, thickness });
            dots.add(new float[]{ midX, y1, r, g, b, a, thickness });
        } else {
            float midY = (y0 + y1) * 0.5F;
            emitVerticalWire(lineBuf, mat, x0, Math.min(y0, midY), Math.max(y0, midY), thickness, r, g, b, a);
            emitHorizontalWire(lineBuf, mat, Math.min(x0, x1), Math.max(x0, x1), midY, thickness, r, g, b, a);
            emitVerticalWire(lineBuf, mat, x1, Math.min(midY, y1), Math.max(midY, y1), thickness, r, g, b, a);
            dots.add(new float[]{ x0, midY, r, g, b, a, thickness });
            dots.add(new float[]{ x1, midY, r, g, b, a, thickness });
        }
    }

    private static void emitVerticalWire(BufferBuilder bb, Matrix4f mat, float x, float yMin, float yMax, float thickness, int r, int g, int b, int a) {
        float h = thickness * 0.5F;
        float vEnd = (yMax - yMin) / WIRE_TILE_LEN;
        bb.addVertex(mat, x - h, yMax, 0.0F).setUv(0.0F, vEnd).setColor(r, g, b, a);
        bb.addVertex(mat, x + h, yMax, 0.0F).setUv(1.0F, vEnd).setColor(r, g, b, a);
        bb.addVertex(mat, x + h, yMin, 0.0F).setUv(1.0F, 0.0F).setColor(r, g, b, a);
        bb.addVertex(mat, x - h, yMin, 0.0F).setUv(0.0F, 0.0F).setColor(r, g, b, a);
    }

    private static void emitHorizontalWire(BufferBuilder bb, Matrix4f mat, float xMin, float xMax, float y, float thickness, int r, int g, int b, int a) {
        float h = thickness * 0.5F;
        float vEnd = (xMax - xMin) / WIRE_TILE_LEN;
        bb.addVertex(mat, xMin, y + h, 0.0F).setUv(0.0F, 0.0F).setColor(r, g, b, a);
        bb.addVertex(mat, xMax, y + h, 0.0F).setUv(0.0F, vEnd).setColor(r, g, b, a);
        bb.addVertex(mat, xMax, y - h, 0.0F).setUv(1.0F, vEnd).setColor(r, g, b, a);
        bb.addVertex(mat, xMin, y - h, 0.0F).setUv(1.0F, 0.0F).setColor(r, g, b, a);
    }

    private void renderAmbientMist(Matrix4f mat, float time) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder bb = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        for (AmbientParticle m : this.ambientMist) {
            float x = wrap01(m.nx + m.vx * time) * (this.width + 240.0F) - 120.0F;
            float y = wrap01(m.ny + m.vy * time + 0.015F * Mth.sin(time * 0.4F + m.phase)) * this.height;
            float pulseA = m.alpha * (0.75F + 0.25F * Mth.sin(time * 0.7F + m.phase));
            float r = ((m.color >> 16) & 0xFF) / 255.0F;
            float g = ((m.color >> 8) & 0xFF) / 255.0F;
            float b = (m.color & 0xFF) / 255.0F;
            emitRadialAura(bb, mat, x, y, m.size, r, g, b, pulseA);
        }
        BufferUploader.drawWithShader(bb.buildOrThrow());
        RenderSystem.disableBlend();
    }

    private void renderAmbientDust(Matrix4f mat, float time) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder bb = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        for (AmbientParticle p : this.ambientDust) {
            float x = wrap01(p.nx + p.vx * time + 0.008F * Mth.sin(time * 0.9F + p.phase)) * this.width;
            float y = wrap01(p.ny + p.vy * time) * this.height;
            float twinkle = 0.55F + 0.45F * Mth.sin(time * 2.2F + p.phase);
            int a = Math.round(p.alpha * twinkle * 255.0F);
            int cr = (p.color >> 16) & 0xFF;
            int cg = (p.color >> 8) & 0xFF;
            int cb = p.color & 0xFF;
            float s = p.size * (0.85F + 0.2F * twinkle);
            emitDiamond(bb, mat, x, y, s, (a << 24) | (cr << 16) | (cg << 8) | cb);
        }
        BufferUploader.drawWithShader(bb.buildOrThrow());
        RenderSystem.disableBlend();
    }

    private void renderCoreWisps(Matrix4f mat, float time) {
        int[] branchCols = {
                SkillTreeBranch.STR.getColor(),
                SkillTreeBranch.AGI.getColor(),
                SkillTreeBranch.VIT.getColor(),
                SkillTreeBranch.INT.getColor()
        };
        float[] baseAngles = { -Mth.HALF_PI, 0.0F, Mth.HALF_PI, Mth.PI };
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder bb = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        for (int b = 0; b < 4; b++) {
            int col = branchCols[b];
            int cr = (col >> 16) & 0xFF;
            int cg = (col >> 8) & 0xFF;
            int cb = col & 0xFF;
            for (int i = 0; i < 3; i++) {
                float cycle = (time * 0.42F + i / 3.0F + b * 0.17F) % 1.0F;
                float dist = 48.0F + cycle * 42.0F;
                float ang = baseAngles[b] + Mth.sin(time * 1.6F + i * 2.1F + b) * 0.22F;
                float px = Mth.cos(ang) * dist;
                float py = Mth.sin(ang) * dist;
                float fade = Mth.sin(cycle * Mth.PI);
                int a = Math.round(fade * 130.0F);
                float sp = 1.1F + 1.0F * fade;
                emitDiamond(bb, mat, px, py, sp, (a << 24) | (cr << 16) | (cg << 8) | cb);
            }
        }
        BufferUploader.drawWithShader(bb.buildOrThrow());
    }

    private static float wrap01(float v) {
        float r = v % 1.0F;
        return r < 0.0F ? r + 1.0F : r;
    }

    private void renderClickBursts(Matrix4f mat, float now) {
        if (this.activeBursts.isEmpty()) return;
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder bb = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        boolean any = false;
        Iterator<ClickBurst> it = this.activeBursts.iterator();
        while (it.hasNext()) {
            ClickBurst burst = it.next();
            float t = (now - burst.startTime) / burst.duration;
            if (t >= 1.0F) {
                it.remove();
                continue;
            }
            float ease = 1.0F - (1.0F - t) * (1.0F - t);
            int alpha = Math.round((1.0F - ease) * 230.0F);
            int cr = (burst.color >> 16) & 0xFF;
            int cg = (burst.color >> 8) & 0xFF;
            int cb = burst.color & 0xFF;
            int ringArgb = (alpha << 24) | (cr << 16) | (cg << 8) | cb;
            float rad = 10.0F + burst.maxRadius * ease;
            emitDiamond(bb, mat, burst.x, burst.y, rad, (Math.round(alpha * 0.45F) << 24) | (cr << 16) | (cg << 8) | cb);
            // 8 radiating sparkle squares
            for (int i = 0; i < 8; i++) {
                float ang = i * (Mth.TWO_PI / 8.0F) + 0.35F * ease;
                float sx = burst.x + Mth.cos(ang) * (rad * 1.15F);
                float sy = burst.y + Mth.sin(ang) * (rad * 1.15F);
                float sp = 2.8F * (1.0F - ease * 0.6F);
                bb.addVertex(mat, sx - sp, sy + sp, 0.0F).setColor(cr, cg, cb, alpha);
                bb.addVertex(mat, sx + sp, sy + sp, 0.0F).setColor(cr, cg, cb, alpha);
                bb.addVertex(mat, sx + sp, sy - sp, 0.0F).setColor(cr, cg, cb, alpha);
                bb.addVertex(mat, sx - sp, sy - sp, 0.0F).setColor(cr, cg, cb, alpha);
            }
            any = true;
        }
        if (any) {
            BufferUploader.drawWithShader(bb.buildOrThrow());
        } else {
            bb.build();
        }
    }

    private static int pickOreVeinIndex(int tx, int ty) {
        int cellX = Math.floorDiv(tx, 6);
        int cellY = Math.floorDiv(ty, 6);
        int h = tileHash(cellX, cellY, 9137);
        if ((h & 0xFF) > 108) return -1;
        int cx = cellX * 6 + ((h >>> 8) & 3) + 1;
        int cy = cellY * 6 + ((h >>> 12) & 3) + 1;
        int dx = tx - cx;
        int dy = ty - cy;
        if (dx * dx + dy * dy > 2) return -1;
        if ((Math.abs(dx) + Math.abs(dy) >= 2) && (tileHash(tx, ty, 331) & 1) == 0) return -1;
        int roll = (h >>> 16) % 100;
        if (roll < 24) return 0; // Coal
        if (roll < 46) return 1; // Iron
        if (roll < 62) return 2; // Copper
        if (roll < 74) return 3; // Gold
        if (roll < 84) return 4; // Redstone
        if (roll < 91) return 5; // Lapis
        if (roll < 97) return 6; // Diamond
        return 7;                // Emerald
    }

    private static int tileHash(int x, int y, int seed) {
        int h = x * 374761393 + y * 668265263 + seed * 1442695041;
        h = (h ^ (h >>> 13)) * 1274126177;
        return h ^ (h >>> 16);
    }

    private static void emitDiamond(BufferBuilder bb, Matrix4f mat, float cx, float cy, float r, int argb) {
        int a = (argb >>> 24) & 0xFF;
        int red = (argb >>> 16) & 0xFF;
        int gr = (argb >>> 8) & 0xFF;
        int bl = argb & 0xFF;
        bb.addVertex(mat, cx, cy - r, 0.0F).setColor(red, gr, bl, a);
        bb.addVertex(mat, cx - r, cy, 0.0F).setColor(red, gr, bl, a);
        bb.addVertex(mat, cx, cy + r, 0.0F).setColor(red, gr, bl, a);
        bb.addVertex(mat, cx + r, cy, 0.0F).setColor(red, gr, bl, a);
    }

    private static void drawOctagonFrame(GuiGraphics g, int cx, int cy, int r, int borderCol, int fillCol) {
        int cut = Math.max(3, r / 3);
        g.fill(cx - r + cut, cy - r, cx + r - cut, cy + r, borderCol);
        g.fill(cx - r, cy - r + cut, cx + r, cy + r - cut, borderCol);
        int ir = r - 2;
        int ic = Math.max(2, cut - 1);
        g.fill(cx - ir + ic, cy - ir, cx + ir - ic, cy + ir, fillCol);
        g.fill(cx - ir, cy - ir + ic, cx + ir, cy + ir - ic, fillCol);
    }

    private void drawEpicFightTooltip(GuiGraphics g, PassiveNode node, Set<String> allocated, int remainingPoints, int mouseX, int mouseY) {
        boolean isCore = PassiveSkillTree.START_NODE_ID.equals(node.getId());
        boolean isAlloc = allocated.contains(node.getId());
        boolean isPend = this.pendingNodes.contains(node.getId());
        int effCost = PlayerSkillTreeData.getNodeEffectiveCost(activeWithPending(allocated), node.getId());
        boolean isCrossPenalty = !isAlloc && !isPend && !isCore && effCost > node.getCost();
        boolean isAvail = isAdjacentToActive(node.getId(), allocated) && remainingPoints >= effCost;

        int branchColor = node.getBranch().getColor();

        String tierLabel;
        int tierColor;
        if (isCore) {
            tierLabel = "ORIGIN";
            tierColor = 0xFFFFE066;
        } else if (node.isKeystone()) {
            tierLabel = "KEYSTONE (" + effCost + " PT)";
            tierColor = isCrossPenalty ? 0xFFFF7A59 : 0xFFFFB703;
        } else {
            switch (node.getTier()) {
                case LARGE -> {
                    tierLabel = node.getKind() == PassiveNode.Kind.HUB ? "HUB" : "NOTABLE";
                    tierColor = 0xFFFFB703;
                }
                case MEDIUM -> {
                    tierLabel = "RARE";
                    tierColor = 0xFF38BDF8;
                }
                default -> {
                    tierLabel = node.getKind() == PassiveNode.Kind.BRIDGE ? "BRIDGE" : "COMMON";
                    tierColor = 0xFFA8B2C8;
                }
            }
        }

        List<String> extraLines = new ArrayList<>();
        List<Integer> extraColors = new ArrayList<>();
        String statLine = null;
        if (node.getStatType() != SkillTreeStatType.NONE) {
            statLine = "▸ " + node.getStatType().format(node.getAmount()) + " " + node.getStatType().getDisplayName();
        }
        for (PassiveNode.Extra ex : node.getExtras()) {
            if (ex.stat() != SkillTreeStatType.NONE) {
                extraLines.add("▸ " + ex.stat().format(ex.amount()) + " " + ex.stat().getDisplayName());
                extraColors.add(statColor(ex.stat()));
            }
        }
        if (node.getKind() != PassiveNode.Kind.CORE && node.getCost() > 0) {
            int c = node.getCost();
            switch (node.getBranch()) {
                case STR -> {
                    extraLines.add("▸ +" + String.format("%.2f", 0.25D * c) + " Flat ATK");
                    extraColors.add(0xFFFF6B6B);
                }
                case VIT -> {
                    extraLines.add("▸ +" + String.format("%.1f", 0.50D * c) + " Flat Max HP");
                    extraColors.add(0xFF4ADE80);
                }
                case AGI -> {
                    extraLines.add("▸ +" + String.format("%.2f", 0.02D * c) + " Flat ASP");
                    extraColors.add(0xFFFFD43B);
                }
                case INT -> {
                    extraLines.add("▸ +" + String.format("%.2f", 0.35D * c) + " Flat MAG");
                    extraColors.add(0xFF5CC8FF);
                    extraLines.add("▸ +" + (2 * c) + " Max Mana");
                    extraColors.add(0xFF5CC8FF);
                }
                default -> {}
            }
            double mr = yesman.epicfight.world.skilltree.SkillTreeTotals.manaRegenForNode(node) * 100.0D;
            if (mr > 0.0D) {
                extraLines.add("▸ +" + String.format("%.1f", mr) + "% Mana Regen");
                extraColors.add(0xFF7DD3FC);
            }
        }
        String ksDesc = null;
        if (node.isKeystone()) {
            PassiveSkillTree.KeystoneDef kd = PassiveSkillTree.getKeystone(node.getKeystoneId());
            if (kd != null) ksDesc = kd.description();
        }

        String statusText;
        int statusColor;
        if (isAlloc) {
            statusText = "✓ ALLOCATED";
            statusColor = 0xFF4ADE80;
        } else if (isPend) {
            statusText = "◈ PENDING (Click to remove)";
            statusColor = 0xFF38BDF8;
        } else if (isAvail) {
            statusText = isCrossPenalty
                    ? ("◆ CLICK TO QUEUE (" + effCost + " PTS • Cross-Branch x3)")
                    : ("◆ CLICK TO QUEUE (" + effCost + " PT" + (effCost == 1 ? "" : "S") + ")");
            statusColor = isCrossPenalty ? 0xFFFF9F43 : 0xFFFFE066;
        } else if (isAdjacentToActive(node.getId(), allocated) && remainingPoints < effCost) {
            statusText = "✖ NEED " + effCost + " PTS" + (isCrossPenalty ? " (Cross-Branch x3)" : "");
            statusColor = 0xFFFF7A7A;
        } else if (this.hoverPathCost > 0) {
            statusText = "✖ LOCKED  •  Path: " + this.hoverPathCost + " pt" + (this.hoverPathCost == 1 ? "" : "s");
            statusColor = 0xFF9AA4B8;
        } else {
            statusText = "✖ LOCKED";
            statusColor = 0xFF717B90;
        }

        int pillW = Math.round(this.font.width(tierLabel) * 0.68F) + 8;
        int titleW = this.font.width(node.getName()) + pillW + 18;
        int branchW = this.font.width(node.getBranch().getDisplayName() + " Branch") + 28;
        int statW = statLine != null ? this.font.width(statLine) + 18 : 0;
        for (String ex : extraLines) {
            statW = Math.max(statW, this.font.width(ex) + 18);
        }
        int statusW = Math.round(this.font.width(statusText) * 0.78F) + 18;
        List<net.minecraft.util.FormattedCharSequence> ksWrapped = ksDesc != null
                ? this.font.split(Component.literal(ksDesc), 210)
                : List.of();

        int cardW = Math.max(ksWrapped.isEmpty() ? 174 : 240, Math.max(Math.max(titleW, branchW), Math.max(statW, statusW)) + 14);
        int cardH = (statLine != null ? 74 : 60) + extraLines.size() * 11 + (ksWrapped.isEmpty() ? 0 : ksWrapped.size() * 10 + 6);

        int tx = mouseX + 14;
        int ty = mouseY - 12;
        if (tx + cardW + 6 > this.width) tx = mouseX - cardW - 14;
        if (ty + cardH + 6 > this.height) ty = this.height - cardH - 6;
        if (tx < 6) tx = 6;
        if (ty < 6) ty = 6;

        g.pose().pushPose();
        g.pose().translate(0.0F, 0.0F, 400.0F);

        RenderSystem.enableBlend();
        drawNineSlice(g, UI_TOOLTIP_FRAME, tx, ty, cardW, cardH, 261, 320, 62, 62, Math.min(24, Math.min(cardW, cardH) / 3));
        RenderSystem.disableBlend();
        int headerTint = (0x36 << 24) | (branchColor & 0x00FFFFFF);
        g.fillGradient(tx + 10, ty + 10, tx + cardW - 10, ty + 28, headerTint, 0x00000000);

        g.drawString(this.font, node.getName(), tx + 13, ty + 12, branchColor, true);
        int pillX = tx + cardW - pillW - 12;
        g.fill(pillX, ty + 11, pillX + pillW, ty + 21, (0x44 << 24) | (tierColor & 0x00FFFFFF));
        g.renderOutline(pillX, ty + 11, pillW, 10, tierColor);
        g.pose().pushPose();
        g.pose().translate(pillX + 4, ty + 13, 0.0F);
        g.pose().scale(0.68F, 0.68F, 1.0F);
        g.drawString(this.font, tierLabel, 0, 0, tierColor, true);
        g.pose().popPose();

        g.fill(tx + 12, ty + 25, tx + cardW - 12, ty + 26, (0x66 << 24) | (branchColor & 0x00FFFFFF));

        g.fill(tx + 13, ty + 31, tx + 19, ty + 37, branchColor);
        g.drawString(this.font, node.getBranch().getDisplayName() + " Branch", tx + 23, ty + 30, 0xFFD8E0F0, true);

        int footerY = ty + 43;
        if (statLine != null) {
            int br = Math.min(255, ((branchColor >> 16) & 0xFF) + 70);
            int bg = Math.min(255, ((branchColor >> 8) & 0xFF) + 70);
            int bb = Math.min(255, (branchColor & 0xFF) + 70);
            int brightBranch = (0xFF << 24) | (br << 16) | (bg << 8) | bb;
            g.drawString(this.font, statLine, tx + 13, ty + 42, brightBranch, true);
            footerY = ty + 55;
        }
        for (int i = 0; i < extraLines.size(); i++) {
            g.drawString(this.font, extraLines.get(i), tx + 13, footerY - 1, extraColors.get(i), true);
            footerY += 11;
        }
        if (!ksWrapped.isEmpty()) {
            footerY += 2;
            for (net.minecraft.util.FormattedCharSequence ksLine : ksWrapped) {
                g.drawString(this.font, ksLine, tx + 13, footerY, 0xFFFFE6A8, true);
                footerY += 10;
            }
            footerY += 2;
        }

        g.pose().pushPose();
        g.pose().translate(tx + 13, footerY, 0.0F);
        g.pose().scale(0.78F, 0.78F, 1.0F);
        g.drawString(this.font, statusText, 0, 0, statusColor, true);
        g.pose().popPose();

        g.pose().popPose();
    }

    private static final int AURA_SEGS = 20;
    private static final float[] AURA_COS = new float[AURA_SEGS + 1];
    private static final float[] AURA_SIN = new float[AURA_SEGS + 1];

    static {
        for (int i = 0; i <= AURA_SEGS; i++) {
            float a = (i / (float) AURA_SEGS) * Mth.TWO_PI;
            AURA_COS[i] = Mth.cos(a);
            AURA_SIN[i] = Mth.sin(a);
        }
    }

    private static void emitRadialAura(BufferBuilder bb, Matrix4f mat, float cx, float cy, float radius, float r, float gr, float b, float centerAlpha) {
        for (int i = 0; i < AURA_SEGS; i++) {
            bb.addVertex(mat, cx, cy, 0.0F).setColor(r, gr, b, centerAlpha);
            bb.addVertex(mat, cx + AURA_COS[i] * radius, cy + AURA_SIN[i] * radius, 0.0F).setColor(r, gr, b, 0.0F);
            bb.addVertex(mat, cx + AURA_COS[i + 1] * radius, cy + AURA_SIN[i + 1] * radius, 0.0F).setColor(r, gr, b, 0.0F);
        }
    }

    private void drawBranchLabel(GuiGraphics g, String label, int x, int y, int color) {
        int w = this.font.width(label);
        g.fill(x - w / 2 - 4, y - 6, x + w / 2 + 4, y + 6, 0xCC0A0C10);
        g.drawCenteredString(this.font, label, x, y - 4, color);
    }

    /** Renders a high-res ornate UI panel using exact 9-slice coordinates so corner filigree NEVER stretches! */
    private static void drawNineSlice(GuiGraphics g, ResourceLocation tex, int x, int y, int w, int h,
                                      int srcW, int srcH, int scx, int scy, int dc) {
        g.flush();
        int dcx = Math.min(dc, w / 2);
        int dcy = Math.min(dc, h / 2);
        int innerW = w - dcx * 2;
        int innerH = h - dcy * 2;
        int srcInnerW = Math.max(1, srcW - scx * 2);
        int srcInnerH = Math.max(1, srcH - scy * 2);

        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderTexture(0, tex);
        // Enable clean bilinear filtering for razor-smooth downsampled ornate filigree!
        RenderSystem.texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        RenderSystem.texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        RenderSystem.texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, org.lwjgl.opengl.GL12.GL_CLAMP_TO_EDGE);
        RenderSystem.texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, org.lwjgl.opengl.GL12.GL_CLAMP_TO_EDGE);

        Matrix4f mat = g.pose().last().pose();
        BufferBuilder bb = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        // Corners
        emitSliceQuad(bb, mat, x, y, dcx, dcy, 0, 0, scx, scy, srcW, srcH);
        emitSliceQuad(bb, mat, x + w - dcx, y, dcx, dcy, srcW - scx, 0, scx, scy, srcW, srcH);
        emitSliceQuad(bb, mat, x, y + h - dcy, dcx, dcy, 0, srcH - scy, scx, scy, srcW, srcH);
        emitSliceQuad(bb, mat, x + w - dcx, y + h - dcy, dcx, dcy, srcW - scx, srcH - scy, scx, scy, srcW, srcH);
        // Edges
        if (innerW > 0) {
            emitSliceQuad(bb, mat, x + dcx, y, innerW, dcy, scx, 0, srcInnerW, scy, srcW, srcH);
            emitSliceQuad(bb, mat, x + dcx, y + h - dcy, innerW, dcy, scx, srcH - scy, srcInnerW, scy, srcW, srcH);
        }
        if (innerH > 0) {
            emitSliceQuad(bb, mat, x, y + dcy, dcx, innerH, 0, scy, scx, srcInnerH, srcW, srcH);
            emitSliceQuad(bb, mat, x + w - dcx, y + dcy, dcx, innerH, srcW - scx, scy, scx, srcInnerH, srcW, srcH);
        }
        // Center
        if (innerW > 0 && innerH > 0) {
            emitSliceQuad(bb, mat, x + dcx, y + dcy, innerW, innerH, scx, scy, srcInnerW, srcInnerH, srcW, srcH);
        }
        BufferUploader.drawWithShader(bb.buildOrThrow());
    }

    private static void emitSliceQuad(BufferBuilder bb, Matrix4f mat, float x, float y, float w, float h,
                                      int u, int v, int uw, int vh, int tw, int th) {
        float u0 = u / (float) tw, v0 = v / (float) th;
        float u1 = (u + uw) / (float) tw, v1 = (v + vh) / (float) th;
        bb.addVertex(mat, x, y + h, 0.0F).setUv(u0, v1);
        bb.addVertex(mat, x + w, y + h, 0.0F).setUv(u1, v1);
        bb.addVertex(mat, x + w, y, 0.0F).setUv(u1, v0);
        bb.addVertex(mat, x, y, 0.0F).setUv(u0, v0);
    }

    private void drawLegendRow(GuiGraphics g, int x, int y, ResourceLocation gemTex, String label) {
        g.blit(gemTex, x, y - 2, 0.0F, 0.0F, 12, 12, 12, 12);
        g.drawString(this.font, label, x + 16, y, 0xFFE6D6C2, true);
    }

    private static int statColor(SkillTreeStatType stat) {
        return switch (stat) {
            case ATTACK_DAMAGE, CRIT_DAMAGE -> 0xFFFF6B6B;
            case MAGIC_DAMAGE, SPELL_POWER, MANA_COOLDOWN -> 0xFF5CC8FF;
            case MAX_HEALTH, ARMOR -> 0xFF4ADE80;
            case CRIT_RATE, ATTACK_SPEED, MOVEMENT_SPEED -> 0xFFFFD43B;
            default -> 0xFFE2E8F0;
        };
    }

    private static boolean isInside(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    private void confirmPending() {
        if (this.pendingNodes.isEmpty()) return;
        float now = getElapsedSeconds();
        List<String> toAllocate = new ArrayList<>(this.pendingNodes);
        for (String id : toAllocate) {
            PassiveNode n = PassiveSkillTree.getNode(id);
            if (n != null) {
                float rad = n.getTier() == PassiveNode.Tier.LARGE ? 78.0F : 52.0F;
                this.activeBursts.add(new ClickBurst(n.getX(), n.getY(), n.getBranch().getColor(), now, 0.65F, rad));
                this.activeBursts.add(new ClickBurst(n.getX(), n.getY(), 0xFFFFF5B8, now + 0.04F, 0.45F, rad * 0.72F));
            }
        }
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.AMETHYST_CLUSTER_BREAK, 1.15F, 0.9F));
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.0F, 0.8F));
        EpicFightNetworkManager.sendToServer(new CPAllocateSkillNodes(toAllocate));
        this.pendingNodes.clear();
        this.lastHoverPathKey = "";
    }

    private void cancelPending() {
        if (this.pendingNodes.isEmpty()) return;
        this.pendingNodes.clear();
        this.lastHoverPathKey = "";
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 0.85F, 0.6F));
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            if (isInside(mouseX, mouseY, this.statusHitX, this.statusHitY, this.statusHitW, this.statusHitH)) {
                Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.0F, 0.6F));
                if (this.minecraft != null) {
                    this.minecraft.setScreen(new PlayerStatusScreen());
                }
                return true;
            }
            if (this.confirmBarVisible) {
                if (isInside(mouseX, mouseY, this.confirmHitX, this.confirmHitY, this.confirmHitW, this.confirmHitH)) {
                    confirmPending();
                    return true;
                }
                if (isInside(mouseX, mouseY, this.cancelHitX, this.cancelHitY, this.cancelHitW, this.cancelHitH)) {
                    cancelPending();
                    return true;
                }
            }
        }
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (button == 0) {
            this.dragging = true;
            this.dragDistance = 0.0;
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0) {
            boolean wasDragging = this.dragging;
            this.dragging = false;
            if (wasDragging && this.dragDistance < 5.0) {
                float centerX = this.width / 2.0F + this.panX;
                float centerY = this.height / 2.0F + this.panY;
                float worldMouseX = (float) (mouseX - centerX) / this.zoom;
                float worldMouseY = (float) (mouseY - centerY) / this.zoom;

                Set<String> allocated = PlayerSkillTreeData.getClientAllocatedNodes();
                int totalPoints = PlayerSkillTreeData.getClientSkillPoints();
                float now = getElapsedSeconds();

                for (PassiveNode node : PassiveSkillTree.getAllNodes()) {
                    if (PassiveSkillTree.START_NODE_ID.equals(node.getId())) continue;
                    int half = node.getTier().getHalfSize();
                    if (Math.abs(worldMouseX - node.getX()) <= half + 3 && Math.abs(worldMouseY - node.getY()) <= half + 3) {
                        String id = node.getId();
                        if (this.pendingNodes.contains(id)) {
                            if (canRemovePending(id, allocated)) {
                                this.pendingNodes.remove(id);
                                this.lastHoverPathKey = "";
                                Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 0.9F, 0.55F));
                            } else {
                                Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BASS.value(), 0.7F, 0.5F));
                            }
                        } else if (canQueuePending(id, allocated, totalPoints)) {
                            this.pendingNodes.add(id);
                            this.lastHoverPathKey = "";
                            float pitch = Math.min(1.8F, 1.0F + 0.07F * this.pendingNodes.size());
                            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.AMETHYST_BLOCK_CHIME, pitch, 0.85F));
                            this.activeBursts.add(new ClickBurst(node.getX(), node.getY(), 0xFFFFE066, now, 0.42F, 36.0F));
                        } else if (!allocated.contains(id)) {
                            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BASS.value(), 0.6F, 0.45F));
                        }
                        break;
                    }
                }
            }
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (this.dragging && button == 0) {
            this.panX += (float) dragX;
            this.panY += (float) dragY;
            this.dragDistance += Math.hypot(dragX, dragY);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        float prevZoom = this.zoom;
        float nextZoom = Mth.clamp(this.zoom * (scrollY > 0 ? 1.15F : 0.87F), 0.14F, 2.5F);
        float cx = this.width / 2.0F + this.panX;
        float cy = this.height / 2.0F + this.panY;
        float wx = ((float) mouseX - cx) / prevZoom;
        float wy = ((float) mouseY - cy) / prevZoom;
        this.zoom = nextZoom;
        this.panX = (float) mouseX - this.width / 2.0F - wx * nextZoom;
        this.panY = (float) mouseY - this.height / 2.0F - wy * nextZoom;
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            if (!this.pendingNodes.isEmpty()) {
                confirmPending();
                return true;
            }
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE && !this.pendingNodes.isEmpty()) {
            cancelPending();
            return true;
        }
        if (EpicFightKeyMappings.OPEN_SKILL_TREE.matches(keyCode, scanCode)) {
            this.onClose();
            return true;
        }
        if (EpicFightKeyMappings.OPEN_STATUS.matches(keyCode, scanCode)) {
            if (this.minecraft != null) {
                this.minecraft.setScreen(new PlayerStatusScreen());
            }
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_R) {
            this.panX = 0.0F;
            this.panY = 0.0F;
            this.zoom = 0.34F;
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}
