// Run with: node --test, after build.sh. The shared rules have more tests of their own, in the Android app.
const { test } = require("node:test");
const assert = require("node:assert");
const fs = require("node:fs");
const path = require("node:path");
const vm = require("node:vm");

const root = path.join(__dirname, "../build/unpacked");
const read = (file) => fs.readFileSync(path.join(root, file), "utf8");
vm.runInThisContext(read("foild-chrome/src/foild.js"));
const foild = globalThis["Foild:shared"];
const frames = JSON.parse(read("foild-chrome/assets/masks/frames.json"));

const card = (extra) => foild.parseCard({
  name: "Test", set: "s", collector_number: "1", released_at: "2024-01-01", layout: "normal", type_line: "Instant", illustration_id: "a",
  border_color: "black", frame: "2015", finishes: ["foil"], image_uris: { large: "x.jpg" }, ...extra,
}, frames, false);

test("frames have their own masks", () => {
  assert.equal(card({ frame: "1997" }).mask, "classic_1997");
  assert.equal(card({ frame_effects: ["extendedart"] }).mask, "extended");
  assert.equal(card({ set: "khm", frame_effects: ["showcase"] }).mask, "viking");
  assert.equal(card({ border_color: "borderless", full_art: true }).mask, "full_bleed_text");
  assert.equal(card({ layout: "split" }).mask, "split_2015");
  assert.equal(card({ layout: "transform", type_line: "Battle — Siege" }).mask, "battle");
  assert.equal(card({ layout: "split", type_line: "Enchantment — Room" }).mask, "room");
  assert.equal(card({ layout: "token", type_line: "Token Creature — Elf" }).mask, "token");
  assert.equal(card({ layout: "emblem", type_line: "Emblem — Elspeth" }).mask, "emblem");
});

test("only treatments the printing comes in are offered", () => {
  const labels = (extra) => card(extra).treatments.map((t) => t.label);
  assert.deepEqual(labels({ finishes: ["nonfoil", "foil"] }), ["Foil", "Nonfoil"]);
  assert.deepEqual(labels({ promo_types: ["surgefoil"] }), ["Surge foil"]);
  assert.deepEqual(foild.treatmentsOf({ finishes: ["etched"], promo_types: [] }).map((t) => t.label), ["Etched foil"]);
  assert.ok(foild.isFoilPattern("surgefoil") && !foild.isFoilPattern("foil"));
});

test("patterned foils use the picture of a clean printing", () => {
  const patterned = card({ promo_types: ["manafoil"], border_color: "borderless" });
  const other = (extra) => ({ illustration_id: "a", border_color: "borderless", frame: "2015", ...extra });
  const found = [other({ illustration_id: "b", image_uris: { large: "art" } }), other({ promo_types: ["manafoil"], image_uris: { large: "pattern" } }),
    other({ finishes: ["nonfoil"], image_uris: { large: "clean" } })];
  assert.equal(patterned.plainPicture(found), "clean");
});

test("logos of Wizards and its events are loaded, other symbols come along", () => {
  const promo = card({ frame: "2003", watermark: "fnm" });
  assert.match(promo.logo.url, /^https:\/\/cdn\.jsdelivr\.net\/.*watermark-fnm\.svg$/);
  assert.ok(promo.logo.scaleX > 1);
  const guild = card({ watermark: "izzet" });
  assert.ok(!guild.logo && guild.watermarkFile === "watermarks/izzet_2015.png");
});

test("light artwork shows more foil than dark artwork, and the black border none", () => {
  const width = 60, height = 84, image = new Uint8ClampedArray(4 * width * height).fill(255), mask = image.slice();
  for (let i = 0; i < width * height; i++) {
    const x = i % width, art = x >= 10;
    image.fill(!art ? 5 : x < 35 ? 60 : 220, 4 * i, 4 * i + 3);
    mask.fill(0, 4 * i, 4 * i + 3);
    if (art) mask[4 * i] = 255;
  }
  const map = card({}).foilMap(image, width, height, 1, mask, null, null);
  const open = (x) => map[4 * (40 * width + x)];
  assert.equal(open(3), 0);
  assert.ok(open(50) > open(20) + 50);
});
