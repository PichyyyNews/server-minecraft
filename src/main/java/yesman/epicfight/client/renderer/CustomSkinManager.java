package yesman.epicfight.client.renderer;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import yesman.epicfight.main.EpicFightMod;
import yesman.epicfight.world.character.EyeColor;
import yesman.epicfight.world.character.FaceStyle;
import yesman.epicfight.world.character.OutfitColor;
import yesman.epicfight.world.character.SkinTone;

import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

public final class CustomSkinManager {
    private static final ResourceLocation BASE_SKIN = EpicFightMod.identifier("textures/entity/default_player_skin.png");
    private static final ResourceLocation OUTFIT_SHIRT = EpicFightMod.identifier("textures/entity/outfit/tunic_shirt.png");
    private static final ResourceLocation OUTFIT_PANTS = EpicFightMod.identifier("textures/entity/outfit/tunic_pants.png");
    private static final ResourceLocation OUTFIT_SHOES = EpicFightMod.identifier("textures/entity/outfit/tunic_shoes.png");
    private static final Map<String, ResourceLocation> CACHE = new ConcurrentHashMap<>();

    private CustomSkinManager() {
    }

    public static ResourceLocation getSkinTexture(SkinTone tone, FaceStyle face, EyeColor eyeColor, OutfitColor shirt, OutfitColor pants, OutfitColor shoes) {
        SkinTone safeTone = tone != null ? tone : SkinTone.NORMAL;
        FaceStyle safeFace = face != null ? face : FaceStyle.FACE_01;
        EyeColor safeEye = eyeColor != null ? eyeColor : EyeColor.BLACK;
        OutfitColor safeShirt = shirt != null ? shirt : OutfitColor.LINEN;
        OutfitColor safePants = pants != null ? pants : OutfitColor.CHARCOAL;
        OutfitColor safeShoes = shoes != null ? shoes : OutfitColor.WARM_BROWN;
        String key = safeTone.getId() + "_" + safeFace.getId() + "_" + safeEye.getId()
                + "_" + safeShirt.getId() + "_" + safePants.getId() + "_" + safeShoes.getId();
        return CACHE.computeIfAbsent(key, k -> createRecoloredSkin(safeTone, safeFace, safeEye, safeShirt, safePants, safeShoes));
    }

    /**
     * Edge-preserving 2x upscale (64x64 -> 128x128) with alpha-aware sub-pixel shading
     * and subtle 16-bit micro-grain so UV edges stay razor-sharp while shading looks smooth.
     */
    private static NativeImage upscaleTo128Soft16Bit(NativeImage src) {
        int sw = src.getWidth();
        int sh = src.getHeight();
        if (sw >= 128 && sh >= 128) {
            return src;
        }
        int dw = sw * 2;
        int dh = sh * 2;
        NativeImage dst = new NativeImage(dstFormat(src), dw, dh, true);

        for (int sy = 0; sy < sh; sy++) {
            for (int sx = 0; sx < sw; sx++) {
                int c = src.getPixelRGBA(sx, sy);
                int ca = FastColor.ABGR32.alpha(c);
                if (ca == 0) {
                    dst.setPixelRGBA(sx * 2, sy * 2, 0);
                    dst.setPixelRGBA(sx * 2 + 1, sy * 2, 0);
                    dst.setPixelRGBA(sx * 2, sy * 2 + 1, 0);
                    dst.setPixelRGBA(sx * 2 + 1, sy * 2 + 1, 0);
                    continue;
                }
                int cr = FastColor.ABGR32.red(c);
                int cg = FastColor.ABGR32.green(c);
                int cb = FastColor.ABGR32.blue(c);

                for (int oy = 0; oy < 2; oy++) {
                    for (int ox = 0; ox < 2; ox++) {
                        int nx = sx + (ox == 0 ? -1 : 1);
                        int ny = sy + (oy == 0 ? -1 : 1);

                        float sumR = cr * 0.68F;
                        float sumG = cg * 0.68F;
                        float sumB = cb * 0.68F;
                        float wSum = 0.68F;

                        // Horizontal opaque neighbor (softens only similar-tone shading, preserves hard seams)
                        if (nx >= 0 && nx < sw) {
                            int h = src.getPixelRGBA(nx, sy);
                            if (FastColor.ABGR32.alpha(h) > 0 && colorDist(cr, cg, cb, h) < 42) {
                                sumR += FastColor.ABGR32.red(h) * 0.16F;
                                sumG += FastColor.ABGR32.green(h) * 0.16F;
                                sumB += FastColor.ABGR32.blue(h) * 0.16F;
                                wSum += 0.16F;
                            }
                        }
                        // Vertical opaque neighbor
                        if (ny >= 0 && ny < sh) {
                            int v = src.getPixelRGBA(sx, ny);
                            if (FastColor.ABGR32.alpha(v) > 0 && colorDist(cr, cg, cb, v) < 42) {
                                sumR += FastColor.ABGR32.red(v) * 0.16F;
                                sumG += FastColor.ABGR32.green(v) * 0.16F;
                                sumB += FastColor.ABGR32.blue(v) * 0.16F;
                                wSum += 0.16F;
                            }
                        }

                        int dx = sx * 2 + ox;
                        int dy = sy * 2 + oy;
                        // Subtle deterministic micro-grain (+/- ~1.5%) for richer 16-bit skin feel
                        int hash = (dx * 374761393 + dy * 668265263) ^ (dx * dy);
                        float grain = (((hash & 0xFF) / 255.0F) - 0.5F) * 0.03F;

                        int outR = Mth.clamp(Math.round((sumR / wSum) * (1.0F + grain)), 0, 255);
                        int outG = Mth.clamp(Math.round((sumG / wSum) * (1.0F + grain)), 0, 255);
                        int outB = Mth.clamp(Math.round((sumB / wSum) * (1.0F + grain)), 0, 255);
                        dst.setPixelRGBA(dx, dy, FastColor.ABGR32.color(ca, outB, outG, outR));
                    }
                }
            }
        }
        src.close();
        return dst;
    }

    private static NativeImage.Format dstFormat(NativeImage src) {
        return src.format();
    }

    private static int colorDist(int r, int g, int b, int abgr) {
        return Math.abs(r - FastColor.ABGR32.red(abgr))
                + Math.abs(g - FastColor.ABGR32.green(abgr))
                + Math.abs(b - FastColor.ABGR32.blue(abgr));
    }

    private static ResourceLocation createRecoloredSkin(SkinTone tone, FaceStyle face, EyeColor eyeColor, OutfitColor shirt, OutfitColor pants, OutfitColor shoes) {
        try {
            Optional<Resource> res = Minecraft.getInstance().getResourceManager().getResource(BASE_SKIN);
            if (res.isEmpty()) {
                return BASE_SKIN;
            }
            NativeImage rawImage;
            try (InputStream is = res.get().open()) {
                rawImage = NativeImage.read(is);
            }

            // 1. Upscale base skin 64x64 -> 128x128 with soft edge-preserving 16-bit shading
            NativeImage image = upscaleTo128Soft16Bit(rawImage);

            // 2. Grayscale-first recoloring of base skin with preserved soft shading contrast
            for (int y = 0; y < image.getHeight(); y++) {
                for (int x = 0; x < image.getWidth(); x++) {
                    int abgr = image.getPixelRGBA(x, y);
                    int a = FastColor.ABGR32.alpha(abgr);
                    if (a > 0) {
                        int srcR = FastColor.ABGR32.red(abgr);
                        int srcG = FastColor.ABGR32.green(abgr);
                        int srcB = FastColor.ABGR32.blue(abgr);
                        float lum = (0.299F * srcR + 0.587F * srcG + 0.114F * srcB) / 255.0F;
                        // Grayscale skin lum spans ~0.41..0.83 (median ~0.674); keep midtone true while preserving shading
                        float shade = Mth.clamp(0.95F + (lum - 0.674F) * 1.45F, 0.48F, 1.08F);
                        int r = Mth.clamp(Math.round(tone.getTargetR() * shade), 0, 255);
                        int g = Mth.clamp(Math.round(tone.getTargetG() * shade), 0, 255);
                        int b = Mth.clamp(Math.round(tone.getTargetB() * shade), 0, 255);
                        image.setPixelRGBA(x, y, FastColor.ABGR32.color(a, b, g, r));
                    }
                }
            }

            // 3. Composite HD face overlay using full UV-normalized scaling
            if (face.getTexture() != null) {
                Optional<Resource> faceRes = Minecraft.getInstance().getResourceManager().getResource(face.getTexture());
                if (faceRes.isPresent()) {
                    try (InputStream fis = faceRes.get().open()) {
                        NativeImage faceImg = NativeImage.read(fis);
                        int dw = image.getWidth();
                        int dh = image.getHeight();
                        int fw = faceImg.getWidth();
                        int fh = faceImg.getHeight();
                        for (int y = 0; y < dh; y++) {
                            int fy = (y * fh) / dh;
                            for (int x = 0; x < dw; x++) {
                                int fx = (x * fw) / dw;
                                int srcAbgr = faceImg.getPixelRGBA(fx, fy);
                                int srcA = FastColor.ABGR32.alpha(srcAbgr);
                                if (srcA > 0) {
                                    int srcR = FastColor.ABGR32.red(srcAbgr);
                                    int srcG = FastColor.ABGR32.green(srcAbgr);
                                    int srcB = FastColor.ABGR32.blue(srcAbgr);
                                    int dstAbgr = image.getPixelRGBA(x, y);
                                    float alpha = srcA / 255.0F;
                                    int outR = Mth.clamp(Math.round(Mth.lerp(alpha, FastColor.ABGR32.red(dstAbgr), srcR)), 0, 255);
                                    int outG = Mth.clamp(Math.round(Mth.lerp(alpha, FastColor.ABGR32.green(dstAbgr), srcG)), 0, 255);
                                    int outB = Mth.clamp(Math.round(Mth.lerp(alpha, FastColor.ABGR32.blue(dstAbgr), srcB)), 0, 255);
                                    int outA = Math.max(FastColor.ABGR32.alpha(dstAbgr), srcA);
                                    image.setPixelRGBA(x, y, FastColor.ABGR32.color(outA, outB, outG, outR));
                                }
                            }
                        }
                        faceImg.close();
                    }
                }
            }

            // 4. Composite tinted grayscale outfit layers (pants under shirt hem so ragged hem overlaps waist cleanly)
            compositeGrayscaleLayer(image, OUTFIT_PANTS, pants);
            compositeGrayscaleLayer(image, OUTFIT_SHIRT, shirt);
            compositeGrayscaleLayer(image, OUTFIT_SHOES, shoes);

            DynamicTexture texture = new DynamicTexture(image);
            ResourceLocation id = EpicFightMod.identifier("dynamic_skin_" + tone.getId() + "_" + face.getId() + "_" + eyeColor.getId()
                    + "_" + shirt.getId() + "_" + pants.getId() + "_" + shoes.getId());
            Minecraft.getInstance().getTextureManager().register(id, texture);
            return id;
        } catch (IOException e) {
            return BASE_SKIN;
        }
    }

    private static void compositeGrayscaleLayer(NativeImage dst, ResourceLocation layerLoc, OutfitColor color) {
        if (color == null) return;
        Optional<Resource> layerRes = Minecraft.getInstance().getResourceManager().getResource(layerLoc);
        if (layerRes.isEmpty()) return;
        try (InputStream is = layerRes.get().open()) {
            NativeImage layer = NativeImage.read(is);
            int dw = dst.getWidth();
            int dh = dst.getHeight();
            int lw = layer.getWidth();
            int lh = layer.getHeight();
            for (int y = 0; y < dh; y++) {
                int ly = (y * lh) / dh;
                for (int x = 0; x < dw; x++) {
                    int lx = (x * lw) / dw;
                    int srcAbgr = layer.getPixelRGBA(lx, ly);
                    int srcA = FastColor.ABGR32.alpha(srcAbgr);
                    if (srcA > 0) {
                        int srcR = FastColor.ABGR32.red(srcAbgr);
                        int srcG = FastColor.ABGR32.green(srcAbgr);
                        int srcB = FastColor.ABGR32.blue(srcAbgr);
                        float lum = (0.299F * srcR + 0.587F * srcG + 0.114F * srcB) / 255.0F;
                        // Preserve fabric folds & shadows while keeping base-tone colors true to swatch
                        float shade = Mth.clamp(lum * 1.45F, 0.0F, 1.15F);
                        int tr = Mth.clamp(Math.round(color.getR() * shade), 0, 255);
                        int tg = Mth.clamp(Math.round(color.getG() * shade), 0, 255);
                        int tb = Mth.clamp(Math.round(color.getB() * shade), 0, 255);

                        int dstAbgr = dst.getPixelRGBA(x, y);
                        float alpha = srcA / 255.0F;
                        int outR = Mth.clamp(Math.round(Mth.lerp(alpha, FastColor.ABGR32.red(dstAbgr), tr)), 0, 255);
                        int outG = Mth.clamp(Math.round(Mth.lerp(alpha, FastColor.ABGR32.green(dstAbgr), tg)), 0, 255);
                        int outB = Mth.clamp(Math.round(Mth.lerp(alpha, FastColor.ABGR32.blue(dstAbgr), tb)), 0, 255);
                        int outA = Math.max(FastColor.ABGR32.alpha(dstAbgr), srcA);
                        dst.setPixelRGBA(x, y, FastColor.ABGR32.color(outA, outB, outG, outR));
                    }
                }
            }
            layer.close();
        } catch (IOException ignored) {
        }
    }
}
