precision mediump float;
uniform sampler2D sampler0;
uniform vec2 u_texelDelta;
varying vec2 v_texcoord0;

void main() {
    vec2 texSize = 1.0 / u_texelDelta;
    vec2 texel = v_texcoord0 * texSize;
    vec2 f = fract(texel);
    vec2 i = floor(texel);
    // Sharp sub-pixel interpolation: crisp pixel edges without shimmer
    f = clamp((f - 0.5) * 4.0 + 0.5, 0.0, 1.0);
    vec2 uv = (i + f) * u_texelDelta;
    gl_FragColor = texture2D(sampler0, uv);
}
