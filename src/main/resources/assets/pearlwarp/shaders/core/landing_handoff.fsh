#version 330

#moj_import <minecraft:dynamictransforms.glsl>

uniform sampler2D PreviousView;
in vec2 texCoord;
out vec4 fragColor;

void main() {
    // Scene targets need not have opaque alpha. Only the release curve controls the blend.
    fragColor = vec4(texture(PreviousView, texCoord).rgb, ColorModulator.a);
}
