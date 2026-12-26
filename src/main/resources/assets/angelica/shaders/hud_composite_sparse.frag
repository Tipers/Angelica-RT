#version 330 core

in vec2 v_TexCoord;

uniform sampler2D u_Texture;
uniform sampler2D u_Depth;

out vec4 fragColor;

void main() {
    vec4 color = texture(u_Texture, v_TexCoord);
    float depth = texture(u_Depth, v_TexCoord).r;
    // As cleared: nothing was drawn here
    if (depth == 1.0 && color == vec4(0.0)) discard;
    fragColor = color;
    gl_FragDepth = depth;
}
