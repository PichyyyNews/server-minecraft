#version 330 core

in vec2 vTexCoord;
out vec4 fragColor;

uniform sampler2D uSceneTex;
uniform sampler2D uDepthTex;
uniform sampler2D uSsaoTex;
uniform sampler2D uBloomTex;

uniform mat4 uInvProj;
uniform vec2 uSsaoTexel;
uniform vec2 uSunUv;
uniform float uSunVisibility;
uniform float uTimeOfDay;    // 0.0 noon, 0.25 sunset, 0.5 midnight, 0.75 sunrise
uniform float uDayFactor;    // 1.0 full day, 0.0 deep night
uniform float uSunsetFactor; // 1.0 golden/ash dusk or dawn
uniform float uRainFactor;   // 0.0 clear, 1.0 rain
uniform float uFluidMode;    // 0 air, 1 water, 2 lava
uniform float uFogEnd;

uniform int uEnableSsao;
uniform int uEnableBloom;
uniform int uEnableFog;
uniform int uGodRaySamples;
uniform float uBloomStrength;
uniform float uVignetteStrength;

float luminance(vec3 c) {
    return dot(c, vec3(0.2126, 0.7152, 0.0722));
}

float linearDistFromDepth(float depth) {
    vec4 ndc = vec4(0.0, 0.0, depth * 2.0 - 1.0, 1.0);
    vec4 vp = uInvProj * ndc;
    return -vp.z / max(vp.w, 1e-5);
}

// Edge-aware 5-tap blur on half-res SSAO so contact shadows stay soft without haloing swords/players
float sampleSoftSsao(vec2 uv, float centerDepth) {
    vec2 centerSample = texture(uSsaoTex, uv).rg;
    float total = centerSample.r * 2.0;
    float wSum = 2.0;

    vec2 offsets[4] = vec2[4](
        vec2(uSsaoTexel.x, 0.0),
        vec2(-uSsaoTexel.x, 0.0),
        vec2(0.0, uSsaoTexel.y),
        vec2(0.0, -uSsaoTexel.y)
    );
    for (int i = 0; i < 4; i++) {
        vec2 s = texture(uSsaoTex, uv + offsets[i]).rg;
        float depthDiff = abs(s.g - centerDepth);
        float w = exp(-depthDiff * 900.0);
        total += s.r * w;
        wSum += w;
    }
    return total / max(wSum, 1e-4);
}

// Subtle filmic ACES-inspired tone curve tuned to keep Dark Fantasy shadows rich yet playable
vec3 filmicCurve(vec3 x) {
    vec3 a = x * (x + 0.0245786) - 0.000090537;
    vec3 b = x * (0.983729 * x + 0.4329510) + 0.238081;
    return clamp(a / max(b, vec3(1e-4)), 0.0, 1.0);
}

void main() {
    vec3 raw = texture(uSceneTex, vTexCoord).rgb;
    float depth = texture(uDepthTex, vTexCoord).r;
    float isSky = step(0.9994, depth);
    float viewDist = isSky > 0.5 ? uFogEnd * 1.4 : linearDistFromDepth(depth);

    // 1) Convert slightly toward linear working space
    vec3 color = pow(max(raw, vec3(0.0)), vec3(1.18));

    // 2) Apply edge-aware SSAO (stronger in shadows, never darkens glowing torches/spells or sky)
    if (uEnableSsao == 1 && isSky < 0.5 && uFluidMode < 0.5) {
        float ao = sampleSoftSsao(vTexCoord, depth);
        float lum = luminance(color);
        // Protect emissive light sources (torches, lava, magic spells) from getting darkened
        float emissiveProtect = smoothstep(0.45, 0.92, lum);
        float effectiveAo = mix(ao, 1.0, emissiveProtect * 0.85);
        // Slightly deepen crevice darkness with a cool slate shadow tint
        vec3 aoTint = mix(vec3(0.84, 0.87, 0.95), vec3(1.0), effectiveAo);
        color *= mix(effectiveAo, 1.0, 0.14) * aoTint;
    }

    // 3) Soft dark-fantasy bloom (makes fireballs, torches, runes & glowing weapons pop)
    if (uEnableBloom == 1) {
        vec3 bloom = texture(uBloomTex, vTexCoord).rgb;
        float fluidDamp = uFluidMode > 1.5 ? 0.35 : 1.0; // Tone down in lava
        // Gently warm-tint neutral bright bloom while preserving colored magic spells
        color += bloom * uBloomStrength * fluidDamp;
    }

    // 4) Depth-based Atmospheric Fog / Haze (Ashy overcast day, muted amber dusk, playable indigo night)
    if (uEnableFog == 1 && isSky < 0.5 && uFluidMode < 0.5) {
        vec3 dayFog = vec3(0.40, 0.43, 0.47);
        vec3 sunsetFog = vec3(0.50, 0.34, 0.25);
        vec3 nightFog = vec3(0.075, 0.098, 0.145);

        vec3 fogColor = mix(nightFog, dayFog, uDayFactor);
        fogColor = mix(fogColor, sunsetFog, uSunsetFactor * (1.0 - uRainFactor * 0.55));
        fogColor = mix(fogColor, vec3(0.24, 0.27, 0.31), uRainFactor * 0.65);

        float fogStart = mix(22.0, 12.0, uRainFactor);
        float fogFar = max(fogStart + 24.0, uFogEnd * mix(1.08, 0.72, uRainFactor));
        float fogT = clamp((viewDist - fogStart) / (fogFar - fogStart), 0.0, 1.0);
        fogT = fogT * fogT * (3.0 - 2.0 * fogT); // Smoothstep curve
        float maxFog = mix(0.42, 0.58, uRainFactor);
        maxFog = mix(maxFog, 0.52, uSunsetFactor * 0.6);
        color = mix(color, fogColor, fogT * maxFog);
    }

    // 5) Subtle radial Sun God-rays (only in clear air when looking toward the sun)
    if (uGodRaySamples > 0 && uSunVisibility > 0.02 && uFluidMode < 0.5) {
        float rayFade = uSunVisibility * (1.0 - uRainFactor * 0.85) * mix(0.32, 1.0, max(uDayFactor, uSunsetFactor));
        if (rayFade > 0.02) {
            vec2 delta = (vTexCoord - uSunUv) * (0.48 / float(uGodRaySamples));
            vec2 rayUv = vTexCoord;
            float illum = 1.0;
            float accum = 0.0;
            for (int i = 0; i < 16; i++) {
                if (i >= uGodRaySamples) break;
                rayUv -= delta;
                if (rayUv.x < 0.0 || rayUv.x > 1.0 || rayUv.y < 0.0 || rayUv.y > 1.0) continue;
                float d = texture(uDepthTex, rayUv).r;
                if (d >= 0.9992) {
                    vec3 sCol = texture(uSceneTex, rayUv).rgb;
                    accum += luminance(sCol) * illum;
                }
                illum *= 0.92;
            }
            accum /= float(uGodRaySamples);
            vec3 rayColor = mix(vec3(0.95, 0.86, 0.68), vec3(1.0, 0.62, 0.34), uSunsetFactor);
            float distFromSun = length((vTexCoord - uSunUv) * vec2(1.4, 1.0));
            float radialMask = 1.0 - smoothstep(0.10, 0.95, distFromSun);
            color += rayColor * accum * radialMask * rayFade * 0.24;
        }
    }

    // 6) Dark Fantasy / Soulslike Color Grading + Playable Night Balance
    float lum = luminance(color);

    // Subtle desaturation (keeps muted medieval stone/iron feel while magic & fire stay vivid!)
    float satKeep = mix(0.84, 0.96, smoothstep(0.35, 0.85, lum));
    color = mix(vec3(lum), color, satKeep);

    // Split toning: cool slate-blue shadows, muted warm-ash/gold highlights
    float shadowMask = 1.0 - smoothstep(0.06, 0.42, lum);
    float highlightMask = smoothstep(0.45, 0.95, lum);

    vec3 dayShadowTint = vec3(0.92, 0.95, 1.04);
    vec3 nightShadowTint = vec3(0.86, 0.93, 1.12);
    vec3 shadowTint = mix(nightShadowTint, dayShadowTint, uDayFactor);

    vec3 dayHiTint = vec3(1.04, 1.00, 0.93);
    vec3 sunsetHiTint = vec3(1.12, 0.94, 0.80);
    vec3 nightHiTint = vec3(0.95, 0.98, 1.08);
    vec3 hiTint = mix(nightHiTint, dayHiTint, uDayFactor);
    hiTint = mix(hiTint, sunsetHiTint, uSunsetFactor);

    color *= mix(vec3(1.0), shadowTint, shadowMask * 0.52);
    color *= mix(vec3(1.0), hiTint, highlightMask * 0.46);

    // Gentle exposure & playable night lift (never crushed to unreadable black!)
    float exposure = mix(1.06, 1.04, uDayFactor);
    exposure = mix(exposure, 0.97, uRainFactor * 0.55);
    color *= exposure;

    // Subtle contrast curve & gentle filmic rolloff
    color = mix(color, filmicCurve(color * 1.12), 0.36);
    color = pow(max(color, vec3(0.0)), vec3(1.0 / 1.14));

    // Keep deep night shadow floor clearly readable for fighting undead
    float nightLift = (1.0 - uDayFactor) * 0.014 * (1.0 - smoothstep(0.0, 0.16, lum));
    color += vec3(nightLift * 0.72, nightLift * 0.88, nightLift * 1.25);

    // Slight moody overcast cool shift during rain
    color = mix(color, color * vec3(0.90, 0.94, 1.00), uRainFactor * 0.35);

    // 7) Subtle cinematic edge vignette (keeps center crisp, frames Dark Fantasy atmosphere)
    if (uVignetteStrength > 0.001) {
        vec2 centered = (vTexCoord - 0.5) * vec2(1.12, 1.0);
        float vig = 1.0 - smoothstep(0.42, 0.98, length(centered));
        color *= mix(1.0 - uVignetteStrength, 1.0, vig);
    }

    fragColor = vec4(clamp(color, 0.0, 1.0), 1.0);
}
