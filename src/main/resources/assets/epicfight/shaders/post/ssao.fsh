#version 330 core

in vec2 vTexCoord;
out vec4 fragColor;

uniform sampler2D uDepthTex;
uniform mat4 uInvProj;
uniform mat4 uProj;
uniform vec2 uTexelSize;
uniform int uSamples;
uniform float uRadius;
uniform float uIntensity;

float hash12(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

vec3 viewPosFromDepth(vec2 uv, float depth) {
    vec4 ndc = vec4(uv * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    vec4 vp = uInvProj * ndc;
    return vp.xyz / max(vp.w, 1e-5);
}

void main() {
    float centerDepth = texture(uDepthTex, vTexCoord).r;
    // Skip sky & very far background
    if (centerDepth >= 0.9995) {
        fragColor = vec4(1.0, 1.0, 1.0, 1.0);
        return;
    }

    vec3 centerPos = viewPosFromDepth(vTexCoord, centerDepth);
    float dist = -centerPos.z;
    if (dist <= 0.15 || dist > 96.0) {
        fragColor = vec4(1.0, 1.0, 1.0, 1.0);
        return;
    }

    // Reconstruct crisp edge-aware view-space normal from depth neighbors
    vec3 pR = viewPosFromDepth(vTexCoord + vec2(uTexelSize.x, 0.0), texture(uDepthTex, vTexCoord + vec2(uTexelSize.x, 0.0)).r);
    vec3 pL = viewPosFromDepth(vTexCoord - vec2(uTexelSize.x, 0.0), texture(uDepthTex, vTexCoord - vec2(uTexelSize.x, 0.0)).r);
    vec3 pU = viewPosFromDepth(vTexCoord + vec2(0.0, uTexelSize.y), texture(uDepthTex, vTexCoord + vec2(0.0, uTexelSize.y)).r);
    vec3 pD = viewPosFromDepth(vTexCoord - vec2(0.0, uTexelSize.y), texture(uDepthTex, vTexCoord - vec2(0.0, uTexelSize.y)).r);

    vec3 dX = abs(pR.z - centerPos.z) < abs(centerPos.z - pL.z) ? (pR - centerPos) : (centerPos - pL);
    vec3 dY = abs(pU.z - centerPos.z) < abs(centerPos.z - pD.z) ? (pU - centerPos) : (centerPos - pD);
    vec3 normal = normalize(cross(dX, dY));
    if (dot(normal, -centerPos) < 0.0) {
        normal = -normal;
    }

    // Slight world-space radius growth with distance so far architecture keeps depth cues
    float radius = uRadius * mix(0.85, 1.75, clamp(dist / 42.0, 0.0, 1.0));
    float bias = 0.025 + dist * 0.004;
    float rotAngle = hash12(gl_FragCoord.xy) * 6.2831853;
    float cosR = cos(rotAngle);
    float sinR = sin(rotAngle);
    mat2 rot = mat2(cosR, -sinR, sinR, cosR);

    float occlusion = 0.0;
    float validCount = 0.0;
    float goldenAngle = 2.3999632;

    for (int i = 0; i < 16; i++) {
        if (i >= uSamples) break;
        float frac = (float(i) + 0.5) / float(uSamples);
        float r = sqrt(frac);
        float theta = float(i) * goldenAngle;
        vec2 disk = rot * (vec2(cos(theta), sin(theta)) * r);
        float zOff = sqrt(max(0.05, 1.0 - r * r * 0.85));

        vec3 tangent = normalize(vec3(disk, zOff));
        vec3 up = abs(normal.z) < 0.99 ? vec3(0.0, 0.0, 1.0) : vec3(1.0, 0.0, 0.0);
        vec3 T = normalize(cross(up, normal));
        vec3 B = cross(normal, T);
        vec3 sampleDir = T * tangent.x + B * tangent.y + normal * tangent.z;

        float scale = mix(0.18, 1.0, frac * frac);
        vec3 samplePos = centerPos + sampleDir * (radius * scale);

        vec4 offset = uProj * vec4(samplePos, 1.0);
        if (offset.w <= 1e-4) continue;
        vec2 sampleUv = (offset.xy / offset.w) * 0.5 + 0.5;
        if (sampleUv.x < 0.0 || sampleUv.x > 1.0 || sampleUv.y < 0.0 || sampleUv.y > 1.0) continue;

        float sampleDepthRaw = texture(uDepthTex, sampleUv).r;
        if (sampleDepthRaw >= 0.9995) {
            validCount += 1.0;
            continue;
        }
        vec3 actualPos = viewPosFromDepth(sampleUv, sampleDepthRaw);
        float diff = actualPos.z - samplePos.z;
        float rangeCheck = smoothstep(0.0, 1.0, radius / max(abs(centerPos.z - actualPos.z), 1e-4));
        if (diff > bias && diff < radius * 2.2) {
            occlusion += rangeCheck;
        }
        validCount += 1.0;
    }

    float occ = validCount > 0.0 ? (occlusion / validCount) : 0.0;
    float distFade = 1.0 - smoothstep(42.0, 96.0, dist);
    float ao = 1.0 - clamp(occ * uIntensity * distFade, 0.0, 0.68);
    fragColor = vec4(ao, centerDepth, 0.0, 1.0);
}
