#version 300 es
precision highp float;

in vec2 vPlace;
out vec4 fragColor;

uniform sampler2D uCard;
uniform sampler2D uMap;      // from FoilMap.kt: R = foil showing, G = special ink or pattern, B = height
uniform vec2 uTilt;          // where the light is: phone tilt, joystick and finger lean, about -1..1 per axis, y up
uniform vec2 uTurn;          // cosine and sine of how far the phone is turned on its own plane
uniform float uLight;        // how bright the room is, 0..1; only neon ink has a slider for it
uniform vec2 uOffset;        // in mm; a new one for every card shown, so patterns never sit in the same place
uniform vec2 uGrain;         // cosine and sine of the angle at which the card was cut from the foil sheet, also new every time
uniform bool uMarks;         // false when the picture already has the Phyrexian marks in it
uniform float uPeel;         // how far the sticker is pulled off, 0..1; 0 for everything that is not a sticker
uniform int uFoil;           // one of the numbers below

// The sliders in the app (Tuning.kt) say how far each of these is from normal. 0 is the foil as it should look, and
// that is also what a program gets that never sets them, like the Chrome extension.
uniform float uStrength;     // -1 is no foil light at all, 1 is twice as strong; the next three count the same way
uniform float uColor;
uniform float uSpeed;        // how fast the light moves with the tilt
uniform float uSize;         // of the pattern
uniform float uWidth;        // of the rainbow, the beams or the lamp
uniform float uAngle;        // radians added to the direction of the light and the pattern

// The Foil enum in Card.kt.
const int NONE = 0, TRADITIONAL = 1, SURGE = 2, GALAXY = 3, ETCHED = 4;
const int METALLIC_INK = 5, SILVER = 6, OIL_SLICK = 7, STEP_AND_COMPLEAT = 8, HALO = 9;
const int CONFETTI = 10, RIPPLE = 11, FRACTURE = 12, DOUBLE_RAINBOW = 13, RAINBOW = 14;
const int TEXTURED = 15, GILDED = 16, NEON_INK = 17, MANA = 18, FIRST_PLACE = 19;
const int DRAGONSCALE = 20, RAISED = 21, SPOTS = 22, METALLIC_LINES = 23, EMBOSSED = 24;
const int INVISIBLE_INK = 25, COSMIC = 26, SINGULARITY = 27, FACET = 28, GOLD = 29;
const int DAZZLE = 30, VAULT = 31, METAL_CARD = 32;

const vec2 CARD_MM = vec2(63.0, 88.0);
const vec2 CARD_PIXELS = vec2(672.0, 936.0);

// The place on the card that shows here. Not the same as vPlace where a sticker is curled up.
vec2 vUv;

// Tilt as the foils use it, set in main. Growing values move patterns towards the raised edge.
vec2 tilt;

// Cosine and sine of uAngle alone, and of uAngle together with the turn of the phone. Set in main.
vec2 angle, aim;

vec2 rotated(vec2 v, vec2 by) { return vec2(v.x * by.x - v.y * by.y, v.x * by.y + v.y * by.x); }

// The light stays where it is in the room, so when the phone turns, gradients turn the other way.
vec2 turned(vec2 v) { return rotated(v, aim); }
vec2 inLight(vec2 mm) { return turned(mm - CARD_MM * 0.5) + CARD_MM * 0.5; }

// The same from the middle of the card, where 1 is its height.
vec2 fromMiddle(vec2 mm) { return turned(mm - CARD_MM * 0.5) / CARD_MM.y; }

// A place on the foil sheet: x runs along its strips and y across them. They lean up to 60 degrees from upright.
vec2 onSheet(vec2 mm) {
    return rotated(rotated(mm - CARD_MM * 0.5, uGrain), angle) / (1.0 + uSize) + uOffset;
}

// The same for patterns that lie straight on the card: larger, smaller or turned around its middle by the sliders.
vec2 onPattern(vec2 mm) { return rotated(mm - CARD_MM * 0.5, angle) / (1.0 + uSize) + CARD_MM * 0.5; }

float luma(vec3 c) { return dot(c, vec3(0.299, 0.587, 0.114)); }

// Darkens a colour that is too bright to show, without changing its hue.
vec3 clipped(vec3 c) { return c / max(1.0, max(c.r, max(c.g, c.b))); }

// More or less colour in the light of the foil.
vec3 tinted(vec3 light) {
    vec3 grey = vec3(luma(light));
    return max(grey + (1.0 + uColor) * (light - grey), 0.0);
}

// How far v is from the nearest multiple of the period.
float centred(float v, float period) { return mod(v + 0.5 * period, period) - 0.5 * period; }

// How fast one channel of the map grows to the right and downwards, between places this many pixels apart.
vec2 rise(vec4 channel, float pixels) {
    vec2 e = pixels / CARD_PIXELS;
    return vec2(dot(texture(uMap, vUv + vec2(e.x, 0)) - texture(uMap, vUv - vec2(e.x, 0)), channel),
                dot(texture(uMap, vUv + vec2(0, e.y)) - texture(uMap, vUv - vec2(0, e.y)), channel));
}
const vec4 GREEN = vec4(0, 1, 0, 0), BLUE = vec4(0, 0, 1, 0);

float hash(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}

float noise(vec2 p) {
    vec2 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + vec2(1, 0)), f.x),
               mix(hash(i + vec2(0, 1)), hash(i + vec2(1, 1)), f.x), f.y);
}

vec3 rainbow(float t) {
    return 0.5 + 0.5 * cos(6.28318 * (t + vec3(0.0, 0.33, 0.67)));
}

// How strongly a tiny facet with a random angle catches the light at this tilt.
float glint(float angle, float sharpness) {
    return pow(0.5 + 0.5 * cos(6.28318 * angle), sharpness);
}

// How far a place is from the middle of a long lamp that lies diagonally over the card.
float fromLamp(vec2 at) { return dot(at, vec2(0.80, 0.60)) + dot(tilt, vec2(0.75, -0.65)); }

// Reflection of a long lamp that sweeps diagonally across the card as it tilts.
// slope is how far the surface leans at this point.
float lamp(vec2 mm, vec2 slope, float width) {
    float d = fromLamp(fromMiddle(mm) + slope);
    width *= 1.0 + uWidth;
    return exp(-d * d / (width * width));
}

// Which way that lamp is from here, for things that stand up from the card. y points down.
vec2 towardsLamp(vec2 mm) {
    float d = fromLamp(fromMiddle(mm));
    vec2 way = vec2(-0.80, -0.60) * clamp(d * 3.0, -1.0, 1.0);
    // Back from the turned directions to those of the card.
    return rotated(way, vec2(aim.x, -aim.y));
}

// Each function below returns how the metal lights up. 1 looks like plain ink.

// One clean rainbow, violet to red, where the light falls. The rest is quiet silver, a little darker
// than white paper. Matched to a photo of a real foil Monastery Mentor.
const float QUIET = 0.80;

vec3 traditional(vec2 mm, vec2 slope) {
    vec2 at = fromMiddle(mm) + slope * 0.6;
    float d = dot(at, vec2(0.20 - 0.45 * tilt.x, 0.98)) + dot(tilt, vec2(0.60, -0.85)) + 0.05 * (noise(mm * 0.05) - 0.5);
    // A wider rainbow needs more room until the next one.
    float width = 1.0 + uWidth, period = 1.2 * max(1.0, width);
    float u = centred(d + 0.18, period) / (0.52 * width) + 0.5;
    float inside = smoothstep(-0.20, 0.10, u) * (1.0 - smoothstep(0.95, 1.25, u));
    vec3 color = 0.10 + 1.12 * pow(rainbow(mix(0.20, 1.03, clamp(u, -0.1, 1.1))), vec3(0.9));
    return mix(vec3(QUIET), color, 0.04 + 0.74 * inside);
}

// From the Vault foil: upright bands from edge to edge. Each runs through the rainbow and the next one
// runs back, so the colours swing back and forth and never break off. The bands are straight and belong to the card:
// however it is held, they only lean a few degrees to the left or right.
vec3 vault(vec2 mm, vec2 slope) {
    const float BAND = 12.0;
    float lean = 0.14 * clamp(1.6 * tilt.x - 0.8 * uTurn.y, -1.0, 1.0);
    vec2 at = rotated(mm - CARD_MM * 0.5, angle);
    float u = (0.5 * CARD_MM.x + at.x + lean * at.y) / (BAND * (1.0 + uSize)) + slope.x * 0.8 + dot(tilt, vec2(3.4, -0.9));
    // Up and down again, a little rounded where it turns.
    float back = 0.5 - 0.5 * cos(3.14159 * u);
    float along = mix(abs(mod(u, 2.0) - 1.0), 1.0 - back, 0.35);
    vec3 color = 0.12 + 1.12 * pow(rainbow(mix(0.20, 1.00, along)), vec3(0.9));
    return mix(vec3(QUIET), color, 0.26 + 0.44 * lamp(mm, slope, 0.42)) * (1.0 + 0.25 * lamp(mm, slope, 0.25));
}

// Woodland foil: the same rainbow as traditional foil, but broken up into very large, soft, slightly
// inclined spots instead of one wide strip. Each spot is x and y of its middle in mm, size and lean.
const vec4 WOODLAND_SPOTS[8] = vec4[8](
    vec4(9.0, 7.0, 1.10, 0.35), vec4(51.0, 13.0, 0.88, 0.10), vec4(26.0, 31.0, 1.00, 0.50), vec4(59.0, 42.0, 1.12, 0.30),
    vec4(3.0, 55.0, 0.85, 0.15), vec4(36.0, 59.0, 1.20, 0.42), vec4(18.0, 84.0, 0.95, 0.20), vec4(56.0, 79.0, 0.82, 0.55));

vec3 spots(vec2 mm, vec2 slope) {
    // Uneven outlines, so they don't look drawn with a compass.
    vec2 p = mm + slope * 20.0 + 5.0 * (vec2(noise(mm * 0.11), noise(mm * 0.11 + 23.0)) - 0.5);
    float show = 0.0, ahead = 0.0;
    for (int i = 0; i < 8; i++) {
        vec4 s = WOODLAND_SPOTS[i];
        vec2 d = p - s.xy;
        float c = cos(s.w), n = sin(s.w);
        d = vec2(c * d.x + n * d.y, c * d.y - n * d.x) / (s.z * (1.0 + uSize) * vec2(15.0, 11.2));
        float spot = 1.0 - smoothstep(0.50, 1.0, length(d));
        if (spot > show) { show = spot; ahead = hash(vec2(float(i), 7.0)) - 0.5; }
    }
    // Each spot faces a slightly different way, so its rainbow is a little ahead or behind.
    vec3 light = traditional(mm, slope + vec2(0.0, 0.70 * ahead));
    return mix(vec3(QUIET), light, 0.04 + 0.96 * show);
}

// Long brushed streaks side by side, like light on silk. All of them take their colour from one wide rainbow
// that lies across them, and each is tipped a little differently, so some light up while others stay dark.
// Matched to a photo of a real Bucklebury Ferry. The last value is how much of the light is a streak.
vec4 surge(vec2 mm) {
    vec2 q = onSheet(mm);
    q.y += 1.2 * sin(q.x * 0.05) + 0.4 * sin(q.x * 0.13 + q.y * 0.10);
    // The light is spread over most of the card, and fades out at both ends of the rainbow.
    vec2 at = fromMiddle(mm);
    float d = dot(at, vec2(0.92, 0.39)) + dot(tilt, vec2(0.75, -0.65));
    float width = 1.0 + uWidth, period = 1.3 * max(1.0, width);
    float u = centred(d, period) / (0.62 * width) + 0.5;
    float inside = smoothstep(-0.25, 0.12, u) * (1.0 - smoothstep(0.88, 1.25, u));
    float travel = dot(tilt, vec2(0.8, -0.7));
    float wide = noise(vec2(q.x * 0.024, q.y * 0.17 + travel * 1.5));
    float middle = noise(vec2(q.x * 0.045 + 17.0, q.y * 0.50 - travel));
    float fine = noise(vec2(q.x * 0.10 + 5.0, q.y * 1.7));
    float streak = smoothstep(0.42, 0.80, 0.58 * wide + 0.36 * middle + 0.14 * fine + 0.08 * sin(6.28318 * travel + q.y * 0.4));
    streak *= 0.80 + 0.40 * fine;
    streak *= inside * (0.86 + 0.28 * noise(mm * 7.0));
    vec3 color = 0.04 + 1.25 * pow(rainbow(mix(0.30, 1.05, clamp(u, -0.05, 1.05))), vec3(1.15));
    return vec4(tinted(color), clamp(streak * (1.0 + uStrength), 0.0, 1.0));
}

vec3 stars(vec2 mm, float cell, float seed) {
    vec2 g = onPattern(mm) / cell, id = floor(g);
    vec3 sum = vec3(0.0);
    for (int y = -1; y <= 1; y++) for (int x = -1; x <= 1; x++) {
        vec2 c = id + vec2(x, y);
        float r1 = hash(c + seed), r2 = hash(c + seed + 41.7), r3 = hash(c + seed + 83.1);
        vec2 d = (g - c - 0.2 - 0.6 * vec2(r1, r2)) * cell;
        float size = cell * mix(0.07, 0.32, r3 * r3);
        float disc = 1.0 - smoothstep(size * 0.75, size, length(d));
        // The larger ones get four thin rays.
        float rays = step(0.72, r3) * exp(-min(abs(d.x), abs(d.y)) * 9.0) * exp(-length(d) / (size * 1.1));
        float turn = r1 + tilt.x * (0.8 + r2) - tilt.y * (0.8 + r3);
        sum += 1.5 * (disc + rays) * glint(turn, 3.0) * mix(vec3(1.0), rainbow(turn + r2), 0.55);
    }
    return sum;
}

// A soft metallic sheen with hardly any colour of its own. The stars bring the colour.
vec3 sheen(vec2 mm, vec2 slope, float strength) {
    vec3 tint = mix(vec3(1.0), 0.45 + 1.0 * rainbow(dot(inLight(mm), vec2(0.006, 0.009)) + dot(tilt, vec2(0.6, -0.8))), 0.14);
    return tint * (0.76 + strength * lamp(mm, slope, 0.34));
}

vec3 galaxy(vec2 mm, vec2 slope) {
    return sheen(mm, slope, 0.42)
         + 0.8 * (stars(mm, 9.0, 3.0) + 0.9 * stars(mm, 4.2, 19.0) + 0.7 * stars(mm, 2.0, 57.0));
}

// Clouds of coloured star dust. Only its name is documented, so this is a guess.
vec3 cosmic(vec2 mm, vec2 slope) {
    vec2 p = onPattern(mm) * 0.055 + 3.0;
    float cloud = noise(p + 1.6 * vec2(noise(p * 1.7), noise(p * 1.7 + 9.0)));
    float lit = smoothstep(0.35, 0.75, cloud);
    vec3 dust = 0.35 + 1.1 * rainbow(cloud * 1.3 + dot(tilt, vec2(0.7, -0.6)));
    return mix(sheen(mm, slope, 0.42), dust * (0.75 + 0.5 * lamp(mm, slope, 0.5)), 0.55 * lit)
         + 0.7 * (0.8 * stars(mm, 3.4, 19.0) + (0.6 + 0.9 * lit) * stars(mm, 1.5, 57.0));
}

// Light bent into rings around the black hole. Only its name is documented, so this is a guess.
vec3 singularity(vec2 mm, vec2 slope) {
    vec2 d = (mm - vec2(31.5, 38.0)) / (1.0 + uSize);
    float r = length(d), a = atan(d.y, d.x) / 6.28318;
    float ring = noise(vec2(r * 0.9, 4.0)) + 0.5 * noise(vec2(r * 2.3, 11.0));
    // Two bright sectors run around the hole as the card tilts, further ahead on the inner rings.
    float turn = 2.0 * a + 0.9 * ring + 6.0 / (r + 8.0) + dot(tilt, vec2(1.0, -0.9)) + dot(slope, vec2(0.5));
    vec3 tint = mix(vec3(1.0), 0.3 + 1.25 * rainbow(turn * 0.5 + r * 0.02), 0.6);
    return tint * (0.62 + 1.2 * glint(turn, 4.0)) * (0.8 + 0.4 * lamp(mm, slope, 0.5));
}

// Grainy metallic paint that sparkles.
vec3 etched(vec2 mm, vec2 slope) {
    vec2 at = onPattern(mm);
    float grain = noise(at * 4.5) + 0.6 * noise(at * 9.0 + 31.0);
    float sparkle = glint(grain * 1.7 + dot(tilt, vec2(1.1, -1.0)), 5.0);
    vec3 tint = mix(vec3(1.0), 0.3 + 1.2 * rainbow(grain + dot(inLight(mm), vec2(0.01)) + tilt.x), 0.35);
    return tint * (0.62 + 0.7 * lamp(mm, slope, 0.35) + 1.5 * sparkle * (0.35 + lamp(mm, slope, 0.6)));
}

// Metallic ink: the ink's own colour, brightening where the lamp hits. No rainbow.
float metallicInk(vec2 mm, vec2 slope) {
    // The thin lines on Japanese cards go all around the text box, so the light takes longer to cross them.
    vec2 fast = tilt;
    if (uFoil == METALLIC_LINES) tilt *= 0.45;
    float grain = 0.12 * (noise(mm * 7.0) - 0.5);
    float ink = 0.48 + grain + 1.6 * lamp(mm, slope * 1.5, uFoil == METALLIC_LINES ? 0.28 : 0.20) + 0.55 * lamp(mm, slope, 0.55);
    tilt = fast;
    return ink;
}

// Silver sheet with a brushed grain. It only gets lighter and darker, without any colour.
vec3 silver(vec2 mm, vec2 slope) {
    vec2 at = onPattern(mm);
    float grain = 0.22 * (noise(at * vec2(1.2, 9.0)) - 0.5) + 0.16 * (noise(at * 8.0) - 0.5);
    return vec3(0.72 + grain + 1.25 * lamp(mm, slope, 0.35));
}

// Light added by an oil slick card. Most of it stays dull grey and black. A few narrow upright beams
// cross it as it tilts, and each one changes colour from top to bottom.
vec3 oilSlick(vec2 mm, vec2 slope) {
    vec2 p = inLight(mm);
    float x = p.x + slope.x * 14.0 + 1.5 * sin(p.y * 0.05) + tilt.x * 75.0;
    vec3 sum = vec3(0.0);
    for (int i = 0; i < 3; i++) {
        float n = float(i);
        float at = i == 0 ? 20.0 : i == 1 ? 32.0 : 60.0;
        float width = i == 0 ? 3.4 : i == 1 ? 1.8 : 2.4;
        width *= 1.0 + uWidth;
        float strength = i == 0 ? 1.0 : i == 1 ? 0.30 : 0.55;
        float d = centred(x - at, 72.0);
        float beam = exp(-d * d / (width * width));
        // The beams fade in and out along their length.
        beam *= 0.35 + 0.65 * noise(vec2(n * 9.0 + tilt.y * 2.0, p.y * 0.05 + tilt.y * 3.0));
        float hue = 0.80 - 0.32 * n + p.y * 0.0045 + d * 0.010 + tilt.y * 0.9;
        sum += strength * beam * pow(rainbow(hue), vec3(1.7));
    }
    float grain = 0.75 + 0.5 * noise(mm * 6.0);
    return sum * grain + 0.05 * lamp(mm, slope, 0.35);
}

// Most of the card stays dark. The rainbow is a faint veil over the brightest part of the artwork.
vec3 stepAndCompleat(vec2 mm, vec2 slope) {
    return mix(vec3(0.62), traditional(mm, slope), 0.30);
}

// The Phyrexian mark, a circle with a line through it that ends in points, in staggered rows across the
// whole card. Size and spacing are measured from the scan of Mondrak, Glory Dominus (ONE 424).
// Each one shines in a single colour, and only some of them catch the light at a time.
vec3 phyrexianMarks(vec2 mm) {
    mm = onPattern(mm) + uOffset;
    vec2 cell = vec2(12.38, 7.80);
    float row = floor(mm.y / cell.y);
    float other = mod(row, 2.0);
    vec2 at = vec2(mm.x + 0.5 * cell.x * other, mm.y);
    vec2 id = vec2(floor(at.x / cell.x), row);
    vec2 p = at - (id + 0.5) * cell;
    float ring = abs(length(p) - 1.55) - 0.31;
    float line = abs(p.x) - 0.29 * min(1.0, (3.15 - abs(p.y)) / 0.8);
    line = max(line, abs(p.y) - 3.05);
    float mark = 1.0 - smoothstep(-0.05, 0.09, min(ring, line));
    float r1 = hash(id + 11.0), r2 = hash(id + 67.0);
    float lit = smoothstep(0.45, 0.95, glint(r1 + dot(tilt, vec2(0.55, -0.50)), 1.0));
    // Rows take turns: green to yellow, then orange to pink.
    vec3 color = pow(rainbow(mix(0.70, 0.92, other) + 0.14 * r2), vec3(1.3));
    return mark * (0.05 + 0.43 * lit) * (1.0 + uStrength) * tinted(color);
}

// Swooping bands that flow like liquid.
vec3 halo(vec2 mm, vec2 slope) {
    vec2 at = onPattern(mm), q = at * vec2(0.030, 0.014);
    float flow = noise(q + 5.0) * 2.6 + noise(q * 2.3 + 1.7) * 0.8 + at.x * 0.012;
    float turn = dot(tilt, vec2(0.7, -0.6)) + dot(slope, vec2(0.8));
    float band = glint(flow * 2.4 + turn, 4.0) + 0.6 * glint(flow * 4.1 - turn * 0.8, 9.0);
    vec3 tint = mix(vec3(1.0), 0.3 + 1.25 * rainbow(flow * 0.9 + turn * 0.8), 0.7);
    return tint * (0.62 + 1.25 * band + 0.45 * lamp(mm, slope, 0.5));
}

// Several layers of small round flakes, one over the other. All flakes of a layer lean the same way,
// give or take a little, so the layers light up one after another as the card tilts, like falling snow.
const int CONFETTI_LAYERS = 6;

vec3 confetti(vec2 mm, vec2 slope) {
    vec2 at = onSheet(mm);
    vec3 sum = vec3(0.70);
    for (int k = 0; k < CONFETTI_LAYERS; k++) {
        float n = float(k), a = 1.047 * n + 0.4;
        vec2 lean = vec2(cos(a), sin(a));
        // Each layer has a grid of its own, turned and shifted, so no grid shows.
        float c = cos(0.7 * n), s = sin(0.7 * n), cell = 1.05 + 0.13 * n;
        vec2 g = vec2(c * at.x - s * at.y, s * at.x + c * at.y) / cell + 13.7 * n, id = floor(g);
        float r1 = hash(id + 31.0 * n), r2 = hash(id + 31.0 * n + 57.0), r3 = hash(id + 31.0 * n + 91.0);
        float radius = mix(0.27, 0.45, r3);
        vec2 middle = 0.5 + (0.5 - radius) * (2.0 * vec2(r1, r2) - 1.0);
        float disc = 1.0 - smoothstep(radius - 0.07, radius, length(g - id - middle));
        float turn = n / 6.0 + 0.16 * (r1 - 0.5) + 1.5 * dot(tilt, lean) + 0.010 * dot(inLight(mm), lean) + 0.5 * dot(slope, lean);
        vec3 tint = mix(vec3(1.0), 0.3 + 1.25 * rainbow(0.17 * n + 0.25 * r2 + 0.5 * turn), 0.60);
        sum = mix(sum, tint * (0.66 + 1.9 * glint(turn, 7.0)), 0.92 * disc);
    }
    return sum * (0.8 + 0.45 * lamp(mm, slope, 0.6));
}

// Circles that spread from the points of a square grid, one around each. Where neighbours meet they join, and what is left
// between them closes to a small diamond. grown is how far they are, from 0 to 1 and over again. Returns how many mm away
// the closest one is.
float spreading(vec2 mm, float grown) {
    // The size of the squares, and how far their middle is from the corners.
    const float CELL = 52.0, FARTHEST = 36.8, ROUNDING = 1.2;
    vec2 at = mod(mm, CELL), lean = vec2(0.0);
    float sum = 0.0;
    for (int i = 0; i < 4; i++) {
        vec2 to = at - CELL * vec2(i & 1, i >> 1);
        float far = length(to), near = exp(-far / ROUNDING);
        sum += near;
        lean += near * to / max(far, 0.01);
    }
    // How far the nearest point is, without a crease halfway between two.
    float far = -ROUNDING * log(sum);
    return abs(centred(far - FARTHEST * grown, FARTHEST)) / max(length(lean) / sum, 0.45);
}

// Round specks of glitter, each with its own size, that come and go as the card tilts. The fuller, the more of them there
// are. The second value is a random number for the speck.
vec2 dust(vec2 mm, float cell, float full, float travel) {
    vec2 g = mm / cell, id = floor(g);
    float r1 = hash(id), r2 = hash(id + 31.3), r3 = hash(id + 77.9);
    float speck = 1.0 - smoothstep(0.25, 0.55, length(g - id - 0.35 - 0.3 * vec2(r1, r2)) + 0.15 * r2);
    return vec2(speck * step(r3, full) * (0.35 + 0.65 * glint(r1 + 3.0 * travel, 1.5)), r2);
}

// Two layers of spreading circles, one half a square away from the other. Each part of the card runs through the rainbow
// as it tilts and then goes dark. The last value is how much of the light is a circle.
vec4 ripple(vec2 mm) {
    vec2 q = onPattern(mm) + uOffset;
    float travel = dot(tilt, vec2(0.8, -0.75));
    float away = min(spreading(q, 1.2 * travel), spreading(q + vec2(0.0, 26.0), 1.2 * travel + 0.58)) / (1.0 + uWidth);
    // All glitter: dense in the middle, and towards the edges it falls apart into specks, fewer and fewer of them.
    float core = exp(-away * away / 2.6), around = exp(-pow(away / 2.9, 1.5));
    vec2 coarse = dust(rotated(mm, vec2(0.80, 0.60)), 0.40, 0.75 * around, travel);
    vec2 fine = dust(rotated(mm, vec2(0.92, -0.39)), 0.26, around, travel);
    float line = 0.32 * core * (0.6 + 0.8 * noise(mm * 6.5)) + max(coarse.x, fine.x) + 0.07 * around;
    float turn = centred(dot(fromMiddle(mm), vec2(0.85, 0.60)) + 0.45 * noise(q * 0.05) + 1.6 * travel, 1.5) / 1.1 + 0.5;
    // The specks are a little off in colour.
    turn += 0.30 * (fine.y - 0.5) * (1.0 - core);
    line *= 0.08 + 0.92 * smoothstep(-0.15, 0.10, turn) * (1.0 - smoothstep(0.90, 1.15, turn));
    vec3 color = 0.04 + 1.25 * pow(rainbow(mix(1.05, 0.28, clamp(turn, 0.0, 1.0))), vec3(1.15));
    return vec4(tinted(color), clamp(line * (1.0 + uStrength), 0.0, 1.0));
}

// Broken glass: every shard is flat and faces its own way.
vec3 fracture(vec2 mm, vec2 slope) {
    vec2 g = onSheet(mm) / 4.2, id = floor(g), owner = id;
    float near = 9.0, second = 9.0;
    for (int y = -1; y <= 1; y++) for (int x = -1; x <= 1; x++) {
        vec2 c = id + vec2(x, y);
        float d = length((g - c - vec2(hash(c), hash(c + 31.0))) * vec2(1.0, 0.8));
        if (d < near) { second = near; near = d; owner = c; } else if (d < second) second = d;
    }
    float r1 = hash(owner + 71.0), r2 = hash(owner + 13.0);
    float turn = r1 + dot(tilt, vec2(0.6 + r2, -1.4 + r2)) + 0.012 * dot(inLight(mm), vec2(r2, r1));
    float edge = 1.0 - smoothstep(0.02, 0.07, second - near);
    vec3 tint = mix(vec3(1.0), 0.3 + 1.25 * rainbow(turn + r2), 0.7);
    return tint * (0.50 + 1.7 * glint(turn, 2.5)) * (0.75 + 0.5 * lamp(mm, slope, 0.5)) + 0.35 * edge;
}

// Where a rainbow over the whole card is read. The Size slider stretches it.
vec2 onRainbow(vec2 mm, vec2 slope) { return turned(mm - CARD_MM * 0.5) / (1.0 + uSize) + CARD_MM * 0.5 + slope * 60.0; }

// Two rainbow layers that slide against each other.
vec3 doubleRainbow(vec2 mm, vec2 slope) {
    vec2 at = onRainbow(mm, slope);
    float a = dot(at, vec2(0.016, 0.011)) + dot(tilt, vec2(1.3, -1.0));
    float b = dot(at, vec2(-0.012, 0.019)) + dot(tilt, vec2(-0.8, -1.3)) + 0.2 * noise(mm * 0.05);
    vec3 color = 0.30 + 1.15 * rainbow(a) * (0.35 + 0.9 * rainbow(b));
    return color * (0.75 + 1.25 * lamp(mm, slope, 0.42));
}

// Like traditional foil, with stronger colours.
vec3 vivid(vec2 mm, vec2 slope) {
    vec2 at = onRainbow(mm, slope);
    float phase = dot(at, vec2(0.014, 0.009)) + dot(tilt, vec2(1.2, -0.95));
    return (0.38 + 1.1 * rainbow(phase)) * (0.62 + 1.2 * lamp(mm, slope, 0.45));
}

// Fine raised ribs that run the way the map says, like the lines of a fingerprint. Every point is near a few patches of
// ribs of its own, which mix. Returns how much the card leans here, from -1 on one side of a rib to 1 on the other.
float ribs(vec2 mm, vec2 across) {
    const float PATCH = 0.95, SPACING = 0.38;
    vec2 g = mm / PATCH, id = floor(g);
    vec2 wave = vec2(0.0);
    for (int y = -1; y <= 1; y++) for (int x = -1; x <= 1; x++) {
        vec2 c = id + vec2(x, y);
        vec2 to = g - c - vec2(hash(c + 5.1), hash(c + 63.7));
        float phase = 6.28318 * (dot(to, across) * PATCH / SPACING + hash(c + 29.3));
        wave += max(1.0 - dot(to, to) / 1.4, 0.0) * vec2(cos(phase), sin(phase));
    }
    return wave.x / max(length(wave), 0.25);
}

// Textured foil: one broad rainbow over quiet metal and a silver shine further on. Both are smooth where the ribs are
// shallow and break up where they are deep. The last value is how much of the light is one of these. flow is the
// direction of the ribs from the map, as twice its angle, and longer for deeper ribs. At 0.3 the metal is smooth. Where it is 0, in most text boxes,
// the metal is matte: a fine grain that only shines grey.
vec4 textured(vec2 mm, vec2 flow) {
    float turn = 0.5 * atan(flow.y, flow.x), depth = smoothstep(0.30, 0.95, length(flow));
    vec2 across = vec2(-sin(turn), cos(turn));
    float rib = ribs(mm / (1.0 + uSize), across);
    float speck = noise(mm * 3.6) * noise(mm * 7.0 + 9.0) * 4.0;
    vec2 toLight = vec2(0.16, 0.98), lean = turned(across) * rib * depth;
    float width = 1.0 + uWidth, period = 1.7 * max(1.0, width);
    float d = dot(fromMiddle(mm) + (0.06 + 0.05 * speck) * lean, toLight) + dot(tilt, vec2(0.75, -1.05));

    float u = centred(d + 0.10, period) / (0.44 * width) + 0.5;
    float inside = smoothstep(-0.30, 0.25, u) * (1.0 - smoothstep(0.75, 1.40, u));
    // Little green, and more yellow and orange.
    u = clamp(u, 0.0, 1.05);
    vec3 color = 0.03 + 1.28 * pow(rainbow(mix(0.40, 1.01, u) + 0.07 * sin(3.14159 * min(u * u, 1.0))), vec3(1.2));
    color = mix(color, vec3(0.95, 0.88, 0.62), 0.36 * depth);
    float flank = smoothstep(-0.9, 0.9, rib * sign(dot(turned(across), vec2(0.45, 0.89))));
    float relief = mix(1.0, (0.10 + 1.05 * flank) * (0.60 + 0.50 * speck), depth);

    float shine = 0.85 * exp(-pow(centred(d + 0.80, period) / (0.20 * width), 2.0)) + 0.10 * depth;
    shine *= mix(0.55, flank * (0.5 + 0.6 * speck), depth);
    float beam = mix(0.80, 1.0, depth) * inside * relief;
    vec3 silver = vec3(0.98, 0.92, 0.82);

    float matte = 1.0 - smoothstep(0.06, 0.20, length(flow));
    float grain = 0.40 * noise(mm * 5.0) + 0.35 * noise(rotated(mm, vec2(0.80, 0.60)) * 8.5) + 0.25 * noise(rotated(mm, vec2(0.28, 0.96)) * 13.0);
    float wide = exp(-pow(centred(d + 0.72, period) / (0.27 * width), 2.0));
    shine = mix(shine, (0.03 + 0.97 * wide) * (0.30 + 0.75 * smoothstep(0.32, 0.74, grain)), matte);
    silver = mix(silver, vec3(1.75, 1.85, 2.05), matte);
    beam *= 1.0 - 0.90 * matte;
    // Without light it is darker than print.
    float all = beam + shine + 0.50 * matte;
    return vec4(tinted((color * beam + silver * shine) / max(all, 0.001)), clamp(all * (1.0 + uStrength), 0.0, 1.0));
}

// Facet foil: the grey of the map says how a shard leans, so each one flashes at an angle of its own.
// Inside a shard the light changes in a few flat planes, like cut glass.
vec3 facets(vec2 mm, float shard) {
    float a = 6.28318 * fract(shard * 5.3), r = fract(shard * 17.7);
    vec2 lean = vec2(cos(a), sin(a)), across = vec2(-lean.y, lean.x);
    float plane = floor(dot(mm, across) * 0.16 + 0.05 * dot(mm, lean) + r * 3.0);
    float turn = r + 0.13 * hash(vec2(plane, r * 90.0)) + 1.3 * dot(tilt, lean) + 0.012 * dot(inLight(mm), lean);
    float flash = glint(turn, 4.0);
    vec3 tint = mix(vec3(1.0), 0.35 + 1.15 * rainbow(turn * 1.2 + r), 0.55);
    return tint * (0.62 + 1.5 * flash);
}

// Dazzle foil: round dots in staggered rows, 0.81 mm apart as in the scans. Each has its own colour and
// angle, so at any moment only a few are bright.
vec3 dots(vec2 mm) {
    vec2 g = onPattern(mm) / 0.81;
    float row = floor(g.y);
    g.x += 0.5 * mod(row, 2.0);
    vec2 id = vec2(floor(g.x), row);
    float disc = 1.0 - smoothstep(0.30, 0.46, length(fract(g) - 0.5));
    float r1 = hash(id + 5.0), r2 = hash(id + 49.0), a = 6.28318 * hash(id + 87.0);
    float turn = r1 + 1.6 * dot(tilt, vec2(cos(a), sin(a))) + 0.012 * dot(inLight(mm), vec2(0.6, 0.8));
    return disc * (0.04 + glint(turn, 13.0)) * (1.0 + uStrength) * tinted(mix(vec3(1.0), rainbow(r2 + 0.3 * turn), 0.70));
}

// Gold with a coarse glitter.
float glitter(vec2 mm) {
    vec2 at = onPattern(mm);
    float grain = noise(at * 5.0 + 3.0) + 0.7 * noise(at * 11.0 + 31.0);
    return glint(grain * 1.9 + dot(tilt, vec2(1.2, -1.0)), 6.0);
}

// A sheet of dark metal with the picture engraved in it: only its light and dark are left.
vec3 metalCard(float grey, vec2 mm, vec2 slope) {
    float brushed = 0.05 * (noise(mm * vec2(0.9, 14.0)) - 0.5);
    vec3 metal = mix(vec3(0.085, 0.080, 0.070), vec3(0.60, 0.56, 0.47), smoothstep(0.03, 0.95, grey));
    float shine = 0.72 + brushed * 3.0 + 0.95 * lamp(mm, slope * 0.6, 0.30) - 0.9 * dot(slope, vec2(0.45, 0.85));
    shine = max(0.72 + (1.0 + uStrength) * (shine - 0.72), 0.0);
    return metal * shine + 0.05 * (1.0 + uStrength) * lamp(mm, slope, 0.35) + brushed * 0.4;
}

float vividness(vec3 c) { return max(c.r, max(c.g, c.b)) - min(c.r, min(c.g, c.b)); }

// Thin intense beams from top to bottom, as a single lamp makes them: straight, parallel and evenly
// spaced. Each one runs through the rainbow along its length.
vec3 beams(vec2 mm, vec2 slope) {
    float spacing = 21.0 * (1.0 + uSize);
    vec2 p = inLight(mm);
    float x = p.x + slope.x * 1.5 + tilt.x * 62.0;
    float n = floor(x / spacing);
    float d = x - (n + 0.5) * spacing;
    float width = (uFoil == DRAGONSCALE ? 1.75 : 1.25) * (1.0 + uWidth);
    float beam = exp(-d * d / (width * width)) + 0.10 * exp(-d * d / (width * width * 9.0));
    // They fade in and out along their length, each at its own place.
    beam *= 0.40 + 0.60 * smoothstep(0.20, 0.55, noise(vec2(n * 7.0, p.y * 0.045 + tilt.y * 2.5)));
    return 0.85 * (1.0 + uStrength) * beam * tinted(pow(rainbow(0.06 * n + p.y * 0.013 + d * 0.04 + tilt.y * 0.8), vec3(1.8)));
}

// Quiet, fine-grained silver between the beams.
vec3 grainySilver(vec2 mm, vec2 slope) {
    return vec3(QUIET + 0.10 * (noise(mm * 9.0) - 0.5) + 0.12 * lamp(mm, slope, 0.45));
}

// How the edges of the varnish lean: away from where it is thickest.
vec2 varnishLean() { return -rise(GREEN, 1.2); }

// Clear varnish on mana foil: thin rings with a mana symbol inside, from the green of the map. It covers the whole
// card, text box and border included, and stands up from it: the edges that face the lamp are light, and those that
// turn away are in shade. The varnish lights up where the foil under it does, in the same colour.
vec3 varnished(vec3 color, vec2 mm, float strength, vec3 foil) {
    float varnish = texture(uMap, vUv).g;
    // Any room also has some light from above.
    float facing = dot(varnishLean(), towardsLamp(mm) + vec2(-0.15, -0.35));
    float near = lamp(mm, vec2(0.0), 0.50);
    color *= 1.0 - 0.20 * varnish - 0.30 * max(-facing, 0.0) * (0.4 + 0.6 * near);
    vec3 shine = strength * (vec3(0.10 * varnish * lamp(mm, vec2(0.0), 0.22) + 0.30 * max(facing, 0.0) * (0.25 + 0.75 * near))
                             + foil * (0.35 * varnish + 0.9 * max(facing, 0.0)));
    return color + shine * (1.0 - color);
}

// Notes in clear ink. From straight ahead they are nearly gone. Under the lamp they shine in pale colours.
vec3 invisibleInk(vec3 color, vec2 mm) {
    float ink = texture(uMap, vUv).g;
    float show = 0.05 + 0.95 * smoothstep(0.15, 0.75, lamp(mm, vec2(0.0), 0.22));
    vec3 shine = 0.45 + 0.50 * rainbow(dot(inLight(mm), vec2(0.007, 0.012)) + dot(tilt, vec2(0.9, -0.8)));
    return mix(color, color * tinted(shine), min(0.80 * (1.0 + uStrength) * ink * show, 1.0));
}

// Dragon scales are embossed: one side of each catches the light and the other is in shade, they lie
// at slightly different angles, and fine creases run across them.
float scaleTexture(vec2 mm, float pattern) {
    float edge = dot(rise(GREEN, 1.5), normalize(vec2(0.45, 0.80) + 1.2 * tilt));
    float lie = glint(noise(mm * 0.23 + 3.0) * 1.6 + dot(tilt, vec2(0.7, -0.6)), 1.5);
    float crease = noise(vec2(mm.x * 1.3 + mm.y * 0.6, mm.y * 5.5 - mm.x * 1.6)) - 0.5;
    float bump = noise(mm * 3.2 + 11.0) - 0.5;
    return 1.0 + 0.34 * edge + pattern * (0.24 * (lie - 0.45) + 0.34 * crease + 0.18 * bump);
}

// Shimmering gold laminate.
vec3 gold(vec2 mm, vec2 slope) {
    float shimmer = glint(noise(onPattern(mm) * vec2(0.5, 0.12)) * 2.0 + dot(tilt, vec2(1.0, -0.9)) + mm.x * 0.01, 3.0);
    vec3 tint = mix(vec3(1.25, 0.98, 0.45), 0.4 + 1.1 * rainbow(dot(inLight(mm), vec2(0.009)) + tilt.x), 0.18);
    return tint * (0.62 + 0.75 * shimmer + 1.2 * lamp(mm, slope, 0.35));
}

// Real foils show their pattern mainly where the light falls and look quiet elsewhere.
vec3 calm(vec3 light, float strength, vec2 mm) {
    return mix(vec3(QUIET), light, strength * (0.25 + 0.75 * lamp(mm, vec2(0.0), 0.40)));
}

// How far a place in mm is outside the card, negative inside. The corners have a radius of 3 mm.
float outsideCard(vec2 mm) {
    vec2 corner = abs(mm - CARD_MM * 0.5) - (CARD_MM * 0.5 - 3.0);
    return length(max(corner, 0.0)) + min(max(corner.x, corner.y), 0.0) - 3.0;
}

float coverage(float outside) { return 1.0 - smoothstep(-0.12, 0.0, outside); }

// A sticker pulled off from the bottom right corner. It rolls over a cylinder and lies on its face behind it.
struct Peel {
    float beyond;  // mm past the line where the sticker leaves the card
    vec4 back;     // the back of the sticker, with how much of it covers this place
    float shade;   // shadow of the loose part on what is under it
};
const float ROLL = 5.0;

Peel peel(vec2 mm) {
    const vec2 PULL = vec2(0.7828, 0.6223);
    float x = dot(mm, PULL) - mix(dot(CARD_MM, PULL), -ROLL, uPeel);
    float bend = asin(clamp(x / ROLL, 0.0, 1.0));
    // Along the sticker, from where it leaves the card: to the lower half of the roll, and over the top of it.
    float lower = x <= 0.0 ? x : ROLL * bend;
    float upper = x <= 0.0 ? 3.14159 * ROLL - x : ROLL * (3.14159 - bend);
    vUv = (mm + PULL * (lower - x)) / CARD_MM;
    float off = outsideCard(mm + PULL * (upper - x));
    float light = 0.80 + 0.30 * lamp(mm, PULL * 0.5 * sin(bend), 0.35) + 0.16 * sin(bend * 2.0) - 0.42 * pow(sin(bend), 4.0);
    float grain = 0.03 * (noise(mm * 7.0) - 0.5);
    Peel p;
    p.beyond = x - ROLL;
    p.back = vec4(vec3(0.86, 0.86, 0.84) * light + grain, x < ROLL ? coverage(off) : 0.0);
    // Next to the roll, and around the edge of the part that lies on its face.
    float beside = outsideCard(mm + PULL * (1.5708 * ROLL - x));
    p.shade = x < ROLL ? 0.38 * (1.0 - smoothstep(0.0, 7.0, off))
                       : 0.50 * (1.0 - smoothstep(0.0, 9.0, x - ROLL)) * (1.0 - smoothstep(-3.0, 5.0, beside));
    return p;
}

void main() {
    // The same turn as above, for a vector whose y points up.
    tilt = -vec2(uTilt.x * uTurn.x + uTilt.y * uTurn.y, uTilt.y * uTurn.x - uTilt.x * uTurn.y) * (1.0 + uSpeed);
    angle = vec2(cos(uAngle), sin(uAngle));
    aim = rotated(uTurn, angle);

    vUv = vPlace;
    Peel sticker;
    if (uPeel > 0.0) sticker = peel(vPlace * CARD_MM);
    vec2 mm = vUv * CARD_MM;
    float alpha = coverage(outsideCard(mm));

    vec3 color = texture(uCard, vUv).rgb;
    if (uFoil != NONE) {
        // Foil is as flat as the card, so more or less ink over it only makes it weaker or stronger. Paint on top of
        // the card and grooves in it have edges that lean and catch the light on one side.
        vec2 slope = 0.45 * rise(BLUE, 1.6);
        bool relief = uFoil == ETCHED || uFoil == OIL_SLICK || uFoil == GILDED || uFoil == RAISED || uFoil == METAL_CARD;
        if (!relief) slope = vec2(0.0);
        // These are bumps on the card, so they lean the other way.
        if (uFoil == GILDED) slope *= -1.6;
        if (uFoil == RAISED) slope *= -1.0;

        vec4 map = texture(uMap, vUv);
        float pattern = uFoil == DRAGONSCALE ? map.g : 0.0;

        // The grey of a shard fades out along its edge, so it is read from a little further in.
        float shard = map.g, inShard = 0.0;
        if (uFoil == FACET) {
            for (int i = 0; i < 8; i++) {
                float a = 0.7854 * float(i);
                shard = max(shard, texture(uMap, vUv + 2.0 * vec2(cos(a), sin(a)) / CARD_PIXELS).g);
            }
            inShard = shard < 0.2 ? 0.0 : smoothstep(0.30, 0.70, map.g / shard);
        }

        vec3 light;
        vec4 streaks = vec4(0.0);
        // What the foil under clear varnish throws back.
        vec3 under = vec3(0.0);
        switch (uFoil) {
            case SURGE:
            case RIPPLE:
            case TEXTURED:
                streaks = uFoil == SURGE ? surge(mm) : uFoil == RIPPLE ? ripple(mm) : textured(mm, map.gb * 2.0 - 1.0);
                light = mix(vec3(0.74), 1.45 * streaks.rgb, 0.85 * streaks.a);
                break;
            case GALAXY: light = galaxy(mm, slope); break;
            case ETCHED: light = calm(etched(mm, slope), 0.80, mm); break;
            case SILVER: light = calm(silver(mm, slope), 0.75, mm); break;
            case OIL_SLICK: light = oilSlick(mm, slope); break;
            case STEP_AND_COMPLEAT: light = stepAndCompleat(mm, slope); break;
            case HALO: light = calm(halo(mm, slope), 0.60, mm); break;
            case CONFETTI: light = calm(confetti(mm, slope), 0.36, mm); break;
            case FRACTURE: light = calm(fracture(mm, slope), 0.45, mm); break;
            case DOUBLE_RAINBOW: light = calm(doubleRainbow(mm, slope), 0.55, mm); break;
            case RAINBOW: light = calm(vivid(mm, slope), 0.50, mm); break;
            case MANA: light = grainySilver(mm, slope); break;
            case FIRST_PLACE: light = calm(gold(mm, slope), 0.70, mm); break;
            case DRAGONSCALE:
                // Green holds the scale pattern here. The scales are glossier than the lines between them.
                light = grainySilver(mm, slope) * mix(0.86, 1.0 + 0.45 * lamp(mm, vec2(0.0), 0.30), pattern) * scaleTexture(mm, pattern);
                break;
            case SPOTS: light = spots(mm, slope); break;
            case COSMIC: light = calm(cosmic(mm, slope), 0.80, mm); break;
            case SINGULARITY: light = calm(singularity(mm, slope), 0.70, mm); break;
            case FACET: light = mix(mix(vec3(QUIET), traditional(mm, slope), 0.70), facets(mm, shard), inShard); break;
            case VAULT: light = vault(mm, slope); break;
            default: light = traditional(mm, slope);
        }
        // Those with streaks have done this to them already. The light of oil slick is added to the card, so there 0 is none.
        if (uFoil != SURGE && uFoil != RIPPLE && uFoil != TEXTURED) {
            float none = uFoil == OIL_SLICK ? 0.0 : QUIET;
            light = max(none + (1.0 + uStrength) * (tinted(light) - none), 0.0);
        }

        // Ink over foil acts as a colour filter: it goes darker than print when the foil faces away
        // and much brighter when it catches the lamp. Ink over white stays matte.
        // Strong foil colour hides some of the ink's own colour.
        float grey = luma(color);
        float chroma = clamp(vividness(light), 0.0, 1.0);
        vec3 lit = mix(color, vec3(grey), 0.35 * chroma) * light + light * light * 0.02 * map.r;
        // Oil slick cards are nearly black in print, so the foil adds its light instead of tinting ink.
        // The grey drawing is a dull charcoal on the real card, much darker than in the scans.
        if (uFoil == OIL_SLICK) {
            color = mix(vec3(grey), color, smoothstep(0.10, 0.35, vividness(color))) * mix(0.50, 0.92, smoothstep(0.45, 0.70, grey));
            lit = color + 0.95 * light;
        }
        if (uFoil == MANA || uFoil == DRAGONSCALE) {
            // The beams are strong enough to show over dark ink too.
            vec3 beam = beams(mm, slope) * (uFoil == DRAGONSCALE ? mix(0.50, 1.0, pattern) : 0.90);
            // Raised edges lean, so they catch a beam that passes beside them.
            if (uFoil == MANA) under = 1.5 * beams(mm, 2.2 * varnishLean());
            lit = lit * (1.0 + 0.9 * beam) + 0.85 * beam;
        }
        // Streaks, rings and beams are bright enough to show over dark ink.
        if (uFoil == SURGE || uFoil == RIPPLE || uFoil == TEXTURED) lit += (uFoil == SURGE ? 0.42 : uFoil == TEXTURED ? mix(0.18, 0.42, grey) : mix(1.20, 0.45, grey)) * streaks.a * streaks.rgb;
        if (uFoil == EMBOSSED) under = 0.35 * max(light - QUIET, 0.0);
        // The large logo on embossed cards reflects by itself, also where the print under it is dark.
        if (uFoil == EMBOSSED) lit = mix(lit, 0.62 * lit + 0.42 * light * light, map.g * (1.0 - 0.55 * smoothstep(0.55, 0.85, grey)));
        // The shards are mirrors, brighter than any foil under ink.
        if (uFoil == FACET) lit += 0.30 * inShard * max(light - 0.9, 0.0);
        // Confetti flakes flash over dark ink too, such as the text box of borderless cards.
        if (uFoil == CONFETTI) lit += 0.30 * max(light - QUIET, 0.0) + 0.05 * light;
        lit = clipped(lit);
        // A foil card's white is a silvery grey next to paper.
        vec3 matte = color * mix(0.96, 0.82, grey);
        vec3 result = mix(matte, lit, map.r);

        // With the room light down, everything but the glowing ink goes dark and the foil stops reflecting.
        if (uFoil == NEON_INK) result = mix(matte, result, uLight) * mix(0.05, 1.0, uLight);

        // On the other foils green holds something else than metallic ink.
        bool inked = uFoil == METALLIC_INK || uFoil == GILDED || uFoil == NEON_INK || uFoil == RAISED || uFoil == METALLIC_LINES || uFoil == GOLD;
        if (map.g > 0.0 && inked) {
            vec3 special;
            if (uFoil == NEON_INK) {
                // Fluorescent ink glows in its own colour from every angle.
                special = color * 1.15 + 0.05;
            } else {
                // Gilding is flat or dark in the scans, so its colour comes from here.
                vec3 ink = uFoil == GILDED ? vec3(0.88, 0.70, 0.34) : color;
                // Past full brightness, metallic ink flashes white instead of keeping its colour.
                float m = max(0.60 + (1.0 + uStrength) * (metallicInk(mm, slope) - 0.60), 0.0);
                // Edges facing up are a little lighter wherever the lamp is, as in any room.
                if (uFoil == GILDED) m = 0.22 + 0.85 * m - 1.3 * dot(turned(slope), vec2(0.45, 0.85));
                if (uFoil == GOLD) m = 0.80 * m + 0.20 + 0.75 * glitter(mm) * (0.25 + lamp(mm, vec2(0.0), 0.5));
                // Thin lines flash in a warmer tone, or their dark colours would turn pale.
                special = ink * m + max(m - 1.0, 0.0) * (uFoil == METALLIC_LINES || uFoil == GOLD ? vec3(0.42, 0.33, 0.16) : vec3(0.55));
            }
            special = clipped(special);
            result = mix(result, special, map.g);
        }
        if (uFoil == DAZZLE) {
            vec3 dot = dots(mm);
            result = color * (0.80 + 0.10 * lamp(mm, vec2(0.0), 0.4)) * (1.0 + 0.45 * dot) + 0.34 * dot * (1.0 - color);
        }
        if (uFoil == METAL_CARD) result = metalCard(grey, mm, slope);
        color = result;
        // Raised black ink on oil slick cards has its own wet gloss.
        if (uFoil == OIL_SLICK) color += (1.0 - map.r) * 0.05 * lamp(mm, slope * 2.5, 0.22);
        color += 0.035 * lamp(mm, vec2(0.0), 0.3) * (1.0 - color) * map.r;
        if (uFoil == STEP_AND_COMPLEAT && uMarks) color += phyrexianMarks(mm) * (1.0 - color);
        if (uFoil == MANA) color = varnished(color, mm, 1.0, under);
        if (uFoil == EMBOSSED) color = varnished(color, mm, 2.0, under);
        if (uFoil == INVISIBLE_INK) color = invisibleInk(color, mm);
    }
    fragColor = vec4(color * alpha, alpha);
    if (uPeel > 0.0) {
        // What still sticks, or the shadow on the card under it.
        float stuck = coverage(sticker.beyond);
        float roll = clamp(sticker.beyond / ROLL + 1.0, 0.0, 1.0);
        vec4 face = vec4(fragColor.rgb * (1.0 - sticker.shade) * (1.0 - 0.5 * roll), fragColor.a);
        vec4 shadow = vec4(vec3(0.0), sticker.shade * coverage(outsideCard(vPlace * CARD_MM)));
        vec4 low = mix(shadow, face, stuck * alpha);
        vec4 back = vec4(sticker.back.rgb * sticker.back.a, sticker.back.a);
        // At the end the loose sticker disappears.
        fragColor = (back + low * (1.0 - back.a)) * (1.0 - smoothstep(0.80, 1.0, uPeel));
    }
}
