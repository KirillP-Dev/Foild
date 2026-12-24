#version 300 es
// Draws the card. It lies flat on the screen unless a finger leans it.
layout(location = 0) in vec2 aCorner;   // 0..1, y down, same as the card image
uniform vec2 uLean;                     // -1..1 on each axis
uniform float uFlip;                    // radians that this side is turned away, around the upright axis
uniform vec2 uFit;                      // half size of the card in clip space
uniform float uBleed;                   // how far to draw past the card's edges, for a sticker that hangs over them
out vec2 vPlace;

void main() {
    vPlace = aCorner * (1.0 + 2.0 * uBleed) - uBleed;
    vec2 p = vec2(vPlace.x * 2.0 - 1.0, 1.0 - vPlace.y * 2.0) * vec2(63.0 / 88.0, 1.0);
    vec2 a = uLean * 0.28 + vec2(uFlip, 0.0);
    float z = p.x * sin(a.x) + p.y * sin(a.y);
    vec2 q = p * cos(a);
    float w = 1.0 + z * 0.22;
    gl_Position = vec4(q * vec2(88.0 / 63.0, 1.0) * uFit, 0.0, w);
}
