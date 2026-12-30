package yesman.epicfight.client.renderer.shader.post;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.material.FogType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import yesman.epicfight.main.EpicFightMod;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.charset.StandardCharsets;

/**
 * Built-in Dark Fantasy / Soulslike post-processing pipeline (no shader pack or Iris required).
 * Runs directly on Minecraft's main framebuffer at AFTER_LEVEL, so it works seamlessly with
 * Sodium 0.6.13, Epic Fight animated meshes, 3D weapons/grimoire, particles, and leaves 2D UI crisp.
 */
@EventBusSubscriber(modid = EpicFightMod.MODID, value = Dist.CLIENT)
public final class MmoShaderPipeline {
    private static final Logger LOGGER = LoggerFactory.getLogger("MmoShaderPipeline");
    private static final String SHADER_ROOT = "/assets/epicfight/shaders/post/";

    private static boolean initialized = false;
    private static boolean failed = false;

    private static int quadVao = 0;
    private static int quadVbo = 0;

    private static ShaderProg ssaoProg;
    private static ShaderProg bloomBrightProg;
    private static ShaderProg bloomBlurProg;
    private static ShaderProg compositeProg;

    private static int targetW = 0;
    private static int targetH = 0;
    private static int targetDepthFormat = 0;
    private static int halfW = 0;
    private static int halfH = 0;
    private static int quarterW = 0;
    private static int quarterH = 0;

    private static int copyFbo = 0;
    private static int copyColorTex = 0;
    private static int copyDepthTex = 0;

    private static int ssaoFbo = 0;
    private static int ssaoTex = 0;

    private static int bloomFboA = 0;
    private static int bloomTexA = 0;
    private static int bloomFboB = 0;
    private static int bloomTexB = 0;

    private static final Matrix4f INV_PROJ = new Matrix4f();
    private static final float[] MAT_BUF = new float[16];

    private MmoShaderPipeline() {}

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            return;
        }
        MmoShaderConfig.Quality quality = MmoShaderConfig.getQuality();
        if (quality == MmoShaderConfig.Quality.OFF || failed) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) {
            return;
        }
        // Skip inside Iris shader packs if a player manually adds Iris later
        RenderTarget mainTarget = mc.getMainRenderTarget();
        if (mainTarget == null || !mainTarget.useDepth || mainTarget.getColorTextureId() <= 0 || mainTarget.getDepthTextureId() <= 0) {
            return;
        }
        int w = mainTarget.width;
        int h = mainTarget.height;
        if (w <= 4 || h <= 4) {
            return;
        }

        // Flush queued translucent world geometry before reading the framebuffer
        mc.renderBuffers().bufferSource().endBatch();

        if (!ensureInitialized()) {
            return;
        }

        // Save OpenGL state so Sodium/MC hand/HUD rendering stays 100% intact
        int prevFbo = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
        int prevProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        int prevVao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int prevActiveTex = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        boolean prevScissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        boolean prevDepth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean prevBlend = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean prevCull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean prevDepthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        int[] prevViewport = new int[4];
        byte[] prevColorMask = new byte[4];
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer vp = stack.mallocInt(4);
            GL11.glGetIntegerv(GL11.GL_VIEWPORT, vp);
            for (int i = 0; i < 4; i++) prevViewport[i] = vp.get(i);
            ByteBuffer cm = stack.malloc(4);
            GL11.glGetBooleanv(GL11.GL_COLOR_WRITEMASK, cm);
            for (int i = 0; i < 4; i++) prevColorMask[i] = cm.get(i);
        }

        try {
            // Query exact internal format of mainTarget depth texture for driver-safe blitting
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, mainTarget.getDepthTextureId());
            int depthInternalFmt = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_INTERNAL_FORMAT);
            if (depthInternalFmt <= 0) {
                depthInternalFmt = GL30.GL_DEPTH_COMPONENT24;
            }
            if (!ensureTargets(w, h, depthInternalFmt)) {
                return;
            }

            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDisable(GL11.GL_BLEND);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glDepthMask(false);
            GL11.glColorMask(true, true, true, true);

            // Step 0: Copy color & depth from mainTarget to copyFbo (eliminates read/write feedback loop!)
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, mainTarget.frameBufferId);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, copyFbo);
            GL30.glBlitFramebuffer(0, 0, w, h, 0, 0, w, h, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
            GL30.glBlitFramebuffer(0, 0, w, h, 0, 0, w, h, GL11.GL_DEPTH_BUFFER_BIT, GL11.GL_NEAREST);

            Matrix4f proj = event.getProjectionMatrix();
            Matrix4f modelView = event.getModelViewMatrix();
            INV_PROJ.set(proj).invert();

            float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
            float tod = level.getTimeOfDay(partialTick);
            float sunAngle = tod * (float) (Math.PI * 2.0);
            Vector3f sunWorld = new Vector3f(-Mth.sin(sunAngle), Mth.cos(sunAngle), 0.0F).normalize();
            float sunHeight = sunWorld.y;
            float dayFactor = Mth.clamp((sunHeight + 0.12F) / 0.38F, 0.0F, 1.0F);
            float sunsetFactor = Mth.clamp(1.0F - Math.abs(sunHeight - 0.06F) / 0.28F, 0.0F, 1.0F);
            float rainFactor = Mth.clamp(level.getRainLevel(partialTick), 0.0F, 1.0F);

            // Project sun direction to screen UV for subtle god-rays
            Vector3f sunView = new Vector3f(sunWorld);
            modelView.transformDirection(sunView);
            float sunForward = -sunView.z;
            float sunUvX = 0.5F;
            float sunUvY = 0.5F;
            float sunVisibility = 0.0F;
            if (sunForward > 0.05F && sunHeight > -0.10F) {
                Vector4f clip = new Vector4f(sunView.x * 100.0F, sunView.y * 100.0F, sunView.z * 100.0F, 1.0F);
                proj.transform(clip);
                if (clip.w > 0.001F) {
                    sunUvX = (clip.x / clip.w) * 0.5F + 0.5F;
                    sunUvY = (clip.y / clip.w) * 0.5F + 0.5F;
                    float onScreen = Mth.clamp(1.0F - Math.max(Math.abs(sunUvX - 0.5F) - 0.55F, Math.abs(sunUvY - 0.5F) - 0.55F) / 0.85F, 0.0F, 1.0F);
                    sunVisibility = Mth.clamp(sunForward, 0.0F, 1.0F) * onScreen * Mth.clamp((sunHeight + 0.10F) / 0.25F, 0.0F, 1.0F);
                }
            }

            Camera camera = event.getCamera();
            FogType fogType = camera.getFluidInCamera();
            float fluidMode = (fogType == FogType.LAVA) ? 2.0F : ((fogType == FogType.WATER) ? 1.0F : 0.0F);
            float fogEnd = Math.max(48.0F, mc.options.getEffectiveRenderDistance() * 16.0F);

            boolean doSsao = MmoShaderConfig.isSsaoEnabled() && quality.ssaoSamples > 0 && fluidMode < 0.5F;
            boolean doBloom = MmoShaderConfig.isBloomEnabled() && quality.bloomPasses > 0;
            boolean doFog = MmoShaderConfig.isFogEnabled() && fluidMode < 0.5F;

            GL30.glBindVertexArray(quadVao);

            // Step 1: Half-res SSAO pass
            if (doSsao) {
                GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, ssaoFbo);
                GL11.glViewport(0, 0, halfW, halfH);
                ssaoProg.use();
                bindTex(0, copyDepthTex);
                ssaoProg.setInt("uDepthTex", 0);
                ssaoProg.setMat4("uInvProj", INV_PROJ);
                ssaoProg.setMat4("uProj", proj);
                ssaoProg.setVec2("uTexelSize", 1.0F / halfW, 1.0F / halfH);
                ssaoProg.setInt("uSamples", quality.ssaoSamples);
                ssaoProg.setFloat("uRadius", quality == MmoShaderConfig.Quality.HIGH ? 1.30F : 1.15F);
                ssaoProg.setFloat("uIntensity", quality == MmoShaderConfig.Quality.HIGH ? 0.92F : 0.80F);
                drawQuad();
            }

            // Step 2: Quarter-res Bloom bright-pass + separable Gaussian blur
            if (doBloom) {
                GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, bloomFboA);
                GL11.glViewport(0, 0, quarterW, quarterH);
                bloomBrightProg.use();
                bindTex(0, copyColorTex);
                bindTex(1, copyDepthTex);
                bloomBrightProg.setInt("uSceneTex", 0);
                bloomBrightProg.setInt("uDepthTex", 1);
                bloomBrightProg.setFloat("uThreshold", quality == MmoShaderConfig.Quality.HIGH ? 0.68F : 0.74F);
                bloomBrightProg.setFloat("uKnee", 0.28F);
                bloomBrightProg.setFloat("uSkyBloomFactor", Mth.lerp(dayFactor, 0.45F, 0.16F));
                drawQuad();

                bloomBlurProg.use();
                bloomBlurProg.setInt("uTex", 0);
                for (int pass = 0; pass < quality.bloomPasses; pass++) {
                    float spread = 1.0F + pass * 0.65F;
                    // Horizontal
                    GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, bloomFboB);
                    bindTex(0, bloomTexA);
                    bloomBlurProg.setVec2("uDirection", spread / quarterW, 0.0F);
                    drawQuad();
                    // Vertical
                    GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, bloomFboA);
                    bindTex(0, bloomTexB);
                    bloomBlurProg.setVec2("uDirection", 0.0F, spread / quarterH);
                    drawQuad();
                }
            }

            // Step 3: Full-res Composite back into mainTarget
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, mainTarget.frameBufferId);
            GL11.glViewport(0, 0, w, h);
            compositeProg.use();
            bindTex(0, copyColorTex);
            bindTex(1, copyDepthTex);
            bindTex(2, doSsao ? ssaoTex : copyColorTex);
            bindTex(3, doBloom ? bloomTexA : copyColorTex);
            compositeProg.setInt("uSceneTex", 0);
            compositeProg.setInt("uDepthTex", 1);
            compositeProg.setInt("uSsaoTex", 2);
            compositeProg.setInt("uBloomTex", 3);
            compositeProg.setMat4("uInvProj", INV_PROJ);
            compositeProg.setVec2("uSsaoTexel", 1.0F / halfW, 1.0F / halfH);
            compositeProg.setVec2("uSunUv", sunUvX, sunUvY);
            compositeProg.setFloat("uSunVisibility", sunVisibility);
            compositeProg.setFloat("uTimeOfDay", tod);
            compositeProg.setFloat("uDayFactor", dayFactor);
            compositeProg.setFloat("uSunsetFactor", sunsetFactor);
            compositeProg.setFloat("uRainFactor", rainFactor);
            compositeProg.setFloat("uFluidMode", fluidMode);
            compositeProg.setFloat("uFogEnd", fogEnd);
            compositeProg.setInt("uEnableSsao", doSsao ? 1 : 0);
            compositeProg.setInt("uEnableBloom", doBloom ? 1 : 0);
            compositeProg.setInt("uEnableFog", doFog ? 1 : 0);
            compositeProg.setInt("uGodRaySamples", quality.godRaySamples);
            compositeProg.setFloat("uBloomStrength", quality.bloomStrength);
            compositeProg.setFloat("uVignetteStrength", quality.vignetteStrength);
            drawQuad();
        } catch (Throwable t) {
            LOGGER.error("MmoShaderPipeline disabled due to runtime error", t);
            failed = true;
        } finally {
            // Unbind extra units cleanly and restore GlStateManager shadow state
            for (int u = 3; u >= 0; u--) {
                GlStateManager._activeTexture(GL13.GL_TEXTURE0 + u);
                GlStateManager._bindTexture(0);
            }
            GlStateManager._activeTexture(prevActiveTex);
            GL30.glBindVertexArray(prevVao);
            GL20.glUseProgram(prevProgram);
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, prevFbo);
            GL11.glViewport(prevViewport[0], prevViewport[1], prevViewport[2], prevViewport[3]);
            GL11.glDepthMask(prevDepthMask);
            GL11.glColorMask(prevColorMask[0] != 0, prevColorMask[1] != 0, prevColorMask[2] != 0, prevColorMask[3] != 0);
            if (prevDepth) GL11.glEnable(GL11.GL_DEPTH_TEST); else GL11.glDisable(GL11.GL_DEPTH_TEST);
            if (prevBlend) GL11.glEnable(GL11.GL_BLEND); else GL11.glDisable(GL11.GL_BLEND);
            if (prevCull) GL11.glEnable(GL11.GL_CULL_FACE); else GL11.glDisable(GL11.GL_CULL_FACE);
            if (prevScissor) GL11.glEnable(GL11.GL_SCISSOR_TEST); else GL11.glDisable(GL11.GL_SCISSOR_TEST);
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        }
    }

    private static void bindTex(int unit, int texId) {
        GL13.glActiveTexture(GL13.GL_TEXTURE0 + unit);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texId);
    }

    private static void drawQuad() {
        GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);
    }

    private static boolean ensureInitialized() {
        if (initialized) return !failed;
        initialized = true;
        try {
            // Single oversized screen-covering triangle (faster & no diagonal seam!)
            float[] verts = new float[] {
                    -1.0F, -1.0F,
                     3.0F, -1.0F,
                    -1.0F,  3.0F
            };
            quadVao = GL30.glGenVertexArrays();
            quadVbo = GL15.glGenBuffers();
            GL30.glBindVertexArray(quadVao);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, quadVbo);
            try (MemoryStack stack = MemoryStack.stackPush()) {
                FloatBuffer fb = stack.mallocFloat(verts.length);
                fb.put(verts).flip();
                GL15.glBufferData(GL15.GL_ARRAY_BUFFER, fb, GL15.GL_STATIC_DRAW);
            }
            GL20.glEnableVertexAttribArray(0);
            GL20.glVertexAttribPointer(0, 2, GL11.GL_FLOAT, false, 2 * Float.BYTES, 0L);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
            GL30.glBindVertexArray(0);

            String vertSrc = loadShader("fullscreen.vsh");
            ssaoProg = ShaderProg.compile("ssao", vertSrc, loadShader("ssao.fsh"));
            bloomBrightProg = ShaderProg.compile("bloom_bright", vertSrc, loadShader("bloom_bright.fsh"));
            bloomBlurProg = ShaderProg.compile("bloom_blur", vertSrc, loadShader("bloom_blur.fsh"));
            compositeProg = ShaderProg.compile("composite", vertSrc, loadShader("composite.fsh"));
            LOGGER.info("MmoShaderPipeline initialized (Dark Fantasy / Soulslike built-in shader)");
            return true;
        } catch (Throwable t) {
            LOGGER.error("Failed to initialize MmoShaderPipeline — disabling built-in shader", t);
            failed = true;
            return false;
        }
    }

    private static boolean ensureTargets(int w, int h, int depthFmt) {
        if (w == targetW && h == targetH && depthFmt == targetDepthFormat && copyFbo != 0) {
            return true;
        }
        deleteTargets();
        targetW = w;
        targetH = h;
        targetDepthFormat = depthFmt;
        halfW = Math.max(2, w / 2);
        halfH = Math.max(2, h / 2);
        quarterW = Math.max(2, w / 4);
        quarterH = Math.max(2, h / 4);

        boolean depthStencil = (depthFmt == GL30.GL_DEPTH24_STENCIL8 || depthFmt == GL30.GL_DEPTH32F_STENCIL8);
        int depthAttach = depthStencil ? GL30.GL_DEPTH_STENCIL_ATTACHMENT : GL30.GL_DEPTH_ATTACHMENT;
        int depthUploadFmt = depthStencil ? GL30.GL_DEPTH_STENCIL : GL11.GL_DEPTH_COMPONENT;
        int depthUploadType = depthStencil
                ? (depthFmt == GL30.GL_DEPTH32F_STENCIL8 ? GL30.GL_FLOAT_32_UNSIGNED_INT_24_8_REV : GL30.GL_UNSIGNED_INT_24_8)
                : (depthFmt == GL30.GL_DEPTH_COMPONENT32F ? GL11.GL_FLOAT : GL11.GL_UNSIGNED_INT);

        // Full-res copy FBO (color + exact-format depth)
        copyColorTex = createColorTex(w, h, GL11.GL_RGBA8, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, GL11.GL_LINEAR);
        copyDepthTex = GL11.glGenTextures();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, copyDepthTex);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, depthFmt, w, h, 0, depthUploadFmt, depthUploadType, (ByteBuffer) null);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);

        copyFbo = GL30.glGenFramebuffers();
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, copyFbo);
        GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, copyColorTex, 0);
        GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, depthAttach, GL11.GL_TEXTURE_2D, copyDepthTex, 0);
        if (GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE) {
            LOGGER.error("MmoShaderPipeline copyFbo incomplete (depthFmt=0x{})", Integer.toHexString(depthFmt));
            deleteTargets();
            failed = true;
            return false;
        }

        // Half-res SSAO FBO (R = AO, G = linear/raw depth for edge-aware upsample)
        ssaoTex = createColorTex(halfW, halfH, GL30.GL_RG16F, GL30.GL_RG, GL30.GL_HALF_FLOAT, GL11.GL_LINEAR);
        ssaoFbo = createColorFbo(ssaoTex);

        // Quarter-res Bloom ping-pong FBOs (RGBA16F so bright spells/torches never clip mid-blur!)
        bloomTexA = createColorTex(quarterW, quarterH, GL30.GL_RGBA16F, GL11.GL_RGBA, GL30.GL_HALF_FLOAT, GL11.GL_LINEAR);
        bloomFboA = createColorFbo(bloomTexA);
        bloomTexB = createColorTex(quarterW, quarterH, GL30.GL_RGBA16F, GL11.GL_RGBA, GL30.GL_HALF_FLOAT, GL11.GL_LINEAR);
        bloomFboB = createColorFbo(bloomTexB);

        if (GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE) {
            LOGGER.error("MmoShaderPipeline post FBO incomplete");
            deleteTargets();
            failed = true;
            return false;
        }
        return true;
    }

    private static int createColorTex(int w, int h, int internalFmt, int fmt, int type, int filter) {
        int id = GL11.glGenTextures();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, id);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, internalFmt, w, h, 0, fmt, type, (ByteBuffer) null);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, filter);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, filter);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        return id;
    }

    private static int createColorFbo(int texId) {
        int fbo = GL30.glGenFramebuffers();
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo);
        GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, texId, 0);
        return fbo;
    }

    private static void deleteTargets() {
        if (copyFbo != 0) { GL30.glDeleteFramebuffers(copyFbo); copyFbo = 0; }
        if (copyColorTex != 0) { GL11.glDeleteTextures(copyColorTex); copyColorTex = 0; }
        if (copyDepthTex != 0) { GL11.glDeleteTextures(copyDepthTex); copyDepthTex = 0; }
        if (ssaoFbo != 0) { GL30.glDeleteFramebuffers(ssaoFbo); ssaoFbo = 0; }
        if (ssaoTex != 0) { GL11.glDeleteTextures(ssaoTex); ssaoTex = 0; }
        if (bloomFboA != 0) { GL30.glDeleteFramebuffers(bloomFboA); bloomFboA = 0; }
        if (bloomTexA != 0) { GL11.glDeleteTextures(bloomTexA); bloomTexA = 0; }
        if (bloomFboB != 0) { GL30.glDeleteFramebuffers(bloomFboB); bloomFboB = 0; }
        if (bloomTexB != 0) { GL11.glDeleteTextures(bloomTexB); bloomTexB = 0; }
        targetW = 0;
        targetH = 0;
        targetDepthFormat = 0;
    }

    private static String loadShader(String fileName) throws IOException {
        try (InputStream in = MmoShaderPipeline.class.getResourceAsStream(SHADER_ROOT + fileName)) {
            if (in == null) {
                throw new IOException("Missing shader resource: " + SHADER_ROOT + fileName);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static final class ShaderProg {
        final int id;

        private ShaderProg(int id) {
            this.id = id;
        }

        static ShaderProg compile(String name, String vertSrc, String fragSrc) {
            int vs = compileStage(name + ".vsh", GL20.GL_VERTEX_SHADER, vertSrc);
            int fs = compileStage(name + ".fsh", GL20.GL_FRAGMENT_SHADER, fragSrc);
            int prog = GL20.glCreateProgram();
            GL20.glAttachShader(prog, vs);
            GL20.glAttachShader(prog, fs);
            GL20.glLinkProgram(prog);
            int linked = GL20.glGetProgrami(prog, GL20.GL_LINK_STATUS);
            GL20.glDeleteShader(vs);
            GL20.glDeleteShader(fs);
            if (linked == GL11.GL_FALSE) {
                String log = GL20.glGetProgramInfoLog(prog);
                GL20.glDeleteProgram(prog);
                throw new IllegalStateException("Shader link failed (" + name + "): " + log);
            }
            return new ShaderProg(prog);
        }

        private static int compileStage(String name, int type, String src) {
            int shader = GL20.glCreateShader(type);
            GL20.glShaderSource(shader, src);
            GL20.glCompileShader(shader);
            int ok = GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS);
            if (ok == GL11.GL_FALSE) {
                String log = GL20.glGetShaderInfoLog(shader);
                GL20.glDeleteShader(shader);
                throw new IllegalStateException("Shader compile failed (" + name + "): " + log);
            }
            return shader;
        }

        void use() {
            GL20.glUseProgram(this.id);
        }

        void setInt(String name, int v) {
            int loc = GL20.glGetUniformLocation(this.id, name);
            if (loc >= 0) GL20.glUniform1i(loc, v);
        }

        void setFloat(String name, float v) {
            int loc = GL20.glGetUniformLocation(this.id, name);
            if (loc >= 0) GL20.glUniform1f(loc, v);
        }

        void setVec2(String name, float x, float y) {
            int loc = GL20.glGetUniformLocation(this.id, name);
            if (loc >= 0) GL20.glUniform2f(loc, x, y);
        }

        void setMat4(String name, Matrix4f mat) {
            int loc = GL20.glGetUniformLocation(this.id, name);
            if (loc >= 0) {
                mat.get(MAT_BUF);
                GL20.glUniformMatrix4fv(loc, false, MAT_BUF);
            }
        }
    }
}
