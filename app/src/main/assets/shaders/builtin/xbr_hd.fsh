precision mediump float;
uniform sampler2D sampler0;
uniform vec2 u_texelDelta;
varying vec2 v_texcoord0;

float luma(vec3 c) {
    return dot(c, vec3(0.299, 0.587, 0.114));
}

void main() {
    vec2 dx = vec2(u_texelDelta.x, 0.0);
    vec2 dy = vec2(0.0, u_texelDelta.y);

    vec3 c  = texture2D(sampler0, v_texcoord0).rgb;
    vec3 n  = texture2D(sampler0, v_texcoord0 - dy).rgb;
    vec3 s  = texture2D(sampler0, v_texcoord0 + dy).rgb;
    vec3 w  = texture2D(sampler0, v_texcoord0 - dx).rgb;
    vec3 e  = texture2D(sampler0, v_texcoord0 + dx).rgb;

    float lc = luma(c);
    float ln = luma(n);
    float ls = luma(s);
    float lw = luma(w);
    float le = luma(e);

    // Lightweight 1-pass diagonal edge smoothing
    vec2 f = fract(v_texcoord0 / u_texelDelta);
    vec3 res = c;
    float thresh = 0.08;

    if (abs(ln - ls) > thresh && abs(lw - le) > thresh) {
        if (f.x < 0.5 && f.y < 0.5 && abs(ln - lw) < thresh && abs(lc - ln) > thresh) {
            res = mix(c, 0.5 * (n + w), 0.55);
        } else if (f.x >= 0.5 && f.y < 0.5 && abs(ln - le) < thresh && abs(lc - ln) > thresh) {
            res = mix(c, 0.5 * (n + e), 0.55);
        } else if (f.x < 0.5 && f.y >= 0.5 && abs(ls - lw) < thresh && abs(lc - ls) > thresh) {
            res = mix(c, 0.5 * (s + w), 0.55);
        } else if (f.x >= 0.5 && f.y >= 0.5 && abs(ls - le) < thresh && abs(lc - ls) > thresh) {
            res = mix(c, 0.5 * (s + e), 0.55);
        }
    }

    gl_FragColor = vec4(res, 1.0);
}
