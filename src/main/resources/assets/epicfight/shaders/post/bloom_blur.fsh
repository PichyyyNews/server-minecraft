#version 330 core

in vec2 vTexCoord;
out vec4 fragColor;

uniform sampler2D uTex;
uniform vec2 uDirection; // (texelX, 0) or (0, texelY)

void main() {
    // 9-tap separable Gaussian weights (sigma ~ 2.4)
    vec3 sum = texture(uTex, vTexCoord).rgb * 0.2270270;
    sum += texture(uTex, vTexCoord + uDirection * 1.3846154).rgb * 0.3162162;
    sum += texture(uTex, vTexCoord - uDirection * 1.3846154).rgb * 0.3162162;
    sum += texture(uTex, vTexCoord + uDirection * 3.2307692).rgb * 0.0702703;
    sum += texture(uTex, vTexCoord - uDirection * 3.2307692).rgb * 0.0702703;
    fragColor = vec4(sum, 1.0);
}
