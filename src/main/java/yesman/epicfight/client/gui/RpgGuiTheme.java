package yesman.epicfight.client.gui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import yesman.epicfight.main.EpicFightMod;

import java.util.List;

/**
 * Shared dark-espresso RPG container theme sliced directly from the user's
 * resource pack UI sheet so custom screens match vanilla containers seamlessly.
 * Uses batched 9-slice quad emission to keep GPU draw calls minimal.
 */
public final class RpgGuiTheme {
    public static final ResourceLocation PANEL_TEX = EpicFightMod.identifier("textures/gui/rpg_panel.png");
    public static final ResourceLocation SLOT_TEX = EpicFightMod.identifier("textures/gui/rpg_slot.png");
    public static final ResourceLocation SLOT_FRAME_TEX = EpicFightMod.identifier("textures/gui/rpg_slot_frame.png");
    public static final ResourceLocation CLOSE_TEX = EpicFightMod.identifier("textures/gui/rpg_close.png");
    public static final ResourceLocation CLOSE_HOVER_TEX = EpicFightMod.identifier("textures/gui/rpg_close_hover.png");

    private static final int PANEL_TEX_SIZE = 32;
    private static final int PANEL_BORDER = 4;
    private static final int SLOT_TEX_SIZE = 18;
    private static final int SLOT_FRAME_SIZE = 80;
    private static final int CLOSE_TEX_SIZE = 12;

    private RpgGuiTheme() {
    }

    /**
     * Draws a crisp 9-sliced beveled RPG panel in a single GPU draw call.
     */
    public static void drawPanel(GuiGraphics g, int x, int y, int w, int h) {
        g.flush();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderTexture(0, PANEL_TEX);
        Matrix4f mat = g.pose().last().pose();
        BufferBuilder bb = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        emitNineSlice(bb, mat, x, y, w, h, PANEL_BORDER, PANEL_TEX_SIZE);
        BufferUploader.drawWithShader(bb.buildOrThrow());
        RenderSystem.disableBlend();
    }

    /**
     * Draws a recessed RPG item slot in a single GPU draw call.
     */
    public static void drawSlot(GuiGraphics g, int x, int y, int size) {
        drawSlot(g, x, y, size, size);
    }

    /**
     * Draws a crisp 9-sliced recessed RPG slot box in a single GPU draw call.
     */
    public static void drawSlot(GuiGraphics g, int x, int y, int w, int h) {
        g.flush();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderTexture(0, SLOT_TEX);
        Matrix4f mat = g.pose().last().pose();
        BufferBuilder bb = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        emitNineSlice(bb, mat, x, y, w, h, 2, SLOT_TEX_SIZE);
        BufferUploader.drawWithShader(bb.buildOrThrow());
        RenderSystem.disableBlend();
    }

    /**
     * Draws many recessed RPG slots in ONE single GPU draw call (4 rects = [x, y, w, h]).
     */
    public static void drawSlotsBatch(GuiGraphics g, List<int[]> rects) {
        if (rects.isEmpty()) return;
        g.flush();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderTexture(0, SLOT_TEX);
        Matrix4f mat = g.pose().last().pose();
        BufferBuilder bb = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        for (int[] r : rects) {
            emitNineSlice(bb, mat, r[0], r[1], r[2], r[3], 2, SLOT_TEX_SIZE);
        }
        BufferUploader.drawWithShader(bb.buildOrThrow());
        RenderSystem.disableBlend();
    }

    /**
     * Draws a uniform grid of recessed RPG slots in ONE single GPU draw call.
     */
    public static void drawSlotGrid(GuiGraphics g, int startX, int startY, int cols, int rows, int stepX, int stepY, int slotW, int slotH) {
        if (cols <= 0 || rows <= 0) return;
        g.flush();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderTexture(0, SLOT_TEX);
        Matrix4f mat = g.pose().last().pose();
        BufferBuilder bb = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        for (int row = 0; row < rows; row++) {
            for (int col = 0; col < cols; col++) {
                emitNineSlice(bb, mat, startX + col * stepX, startY + row * stepY, slotW, slotH, 2, SLOT_TEX_SIZE);
            }
        }
        BufferUploader.drawWithShader(bb.buildOrThrow());
        RenderSystem.disableBlend();
    }

    private static void emitNineSlice(BufferBuilder bb, Matrix4f mat, int x, int y, int w, int h, int b, int texSize) {
        if (w < b * 2 || h < b * 2) {
            emitQuad(bb, mat, x, y, w, h, 0, 0, texSize, texSize, texSize);
            return;
        }
        int innerW = w - b * 2;
        int innerH = h - b * 2;
        int srcInner = texSize - b * 2;

        // 4 Corners
        emitQuad(bb, mat, x, y, b, b, 0, 0, b, b, texSize);
        emitQuad(bb, mat, x + w - b, y, b, b, texSize - b, 0, b, b, texSize);
        emitQuad(bb, mat, x, y + h - b, b, b, 0, texSize - b, b, b, texSize);
        emitQuad(bb, mat, x + w - b, y + h - b, b, b, texSize - b, texSize - b, b, b, texSize);

        // 4 Edges
        emitQuad(bb, mat, x + b, y, innerW, b, b, 0, srcInner, b, texSize);
        emitQuad(bb, mat, x + b, y + h - b, innerW, b, b, texSize - b, srcInner, b, texSize);
        emitQuad(bb, mat, x, y + b, b, innerH, 0, b, b, srcInner, texSize);
        emitQuad(bb, mat, x + w - b, y + b, b, innerH, texSize - b, b, b, srcInner, texSize);

        // Center fill
        emitQuad(bb, mat, x + b, y + b, innerW, innerH, b, b, srcInner, srcInner, texSize);
    }

    private static void emitQuad(BufferBuilder bb, Matrix4f mat, float x, float y, float w, float h, int u, int v, int uw, int vh, int texSize) {
        float u0 = u / (float) texSize;
        float v0 = v / (float) texSize;
        float u1 = (u + uw) / (float) texSize;
        float v1 = (v + vh) / (float) texSize;
        bb.addVertex(mat, x, y + h, 0.0F).setUv(u0, v1);
        bb.addVertex(mat, x + w, y + h, 0.0F).setUv(u1, v1);
        bb.addVertex(mat, x + w, y, 0.0F).setUv(u1, v0);
        bb.addVertex(mat, x, y, 0.0F).setUv(u0, v0);
    }

    /**
     * Draws the ornate square slot frame from the resource pack (e.g. for featured Weapon/Off-Hand slots).
     */
    public static void drawSlotFrame(GuiGraphics g, int x, int y, int size) {
        g.blit(SLOT_FRAME_TEX, x, y, size, size, 0, 0, SLOT_FRAME_SIZE, SLOT_FRAME_SIZE, SLOT_FRAME_SIZE, SLOT_FRAME_SIZE);
    }

    /**
     * Draws the close 'X' button icon from the resource pack.
     */
    public static void drawCloseIcon(GuiGraphics g, int x, int y, int size) {
        drawCloseIcon(g, x, y, size, false);
    }

    public static void drawCloseIcon(GuiGraphics g, int x, int y, int size, boolean hovered) {
        ResourceLocation tex = hovered ? CLOSE_HOVER_TEX : CLOSE_TEX;
        g.blit(tex, x, y, size, size, 0, 0, CLOSE_TEX_SIZE, CLOSE_TEX_SIZE, CLOSE_TEX_SIZE, CLOSE_TEX_SIZE);
    }
}
