#version 330 core

in vec2 vTexCoord;
out vec4 fragColor;

uniform sampler2D uSceneTex;
uniform sampler2D uDepthTex;
uniform float uThreshold;
uniform float uKnee;
uniform float uSkyBloomFactor;

float luminance(vec3 c) {
    return dot(c, vec3(0.2126, 0.7152, 0.0722));
}

void main() {
    vec3 col = texture(uSceneTex, vTexCoord).rgb;
    float depth = texture(uDepthTex, vTexCoord).r;

    // Gentle sky dampening so daylight sky never washes out while torches/magic/sun pop
    float isSky = step(0.9992, depth);
    float lum = luminance(col);

    // Warm/magic chroma boost so colored spell particles & fireballs bloom vividly in Dark Fantasy mood
    float maxC = max(col.r, max(col.g, col.b));
    float minC = min(col.r, min(col.g, col.b));
    float sat = maxC > 1e-4 ? (maxC - minC) / maxC : 0.0;
    float effectiveLum = mix(lum, maxC, sat * 0.42);

    float soft = clamp(effectiveLum - uThreshold + uKnee, 0.0, 2.0 * uKnee);
    soft = (soft * soft) / max(4.0 * uKnee, 1e-4);
    float contrib = max(soft, effectiveLum - uThreshold) / max(effectiveLum, 1e-4);

    vec3 bloom = col * max(contrib, 0.0);
    bloom *= mix(1.0, uSkyBloomFactor, isSky);
    // Clamp extreme fireflies
    bloom = min(bloom, vec3(2.2));
    fragColor = vec4(bloom, 1.0);
}
