// Fetches cards and pictures and turns them into what the renderer draws.

/** The rules shared with the Foild app: which foil and which mask a card has, and where the foil shows. Built from shared/. */
const foild = globalThis["Foild:shared"];

const API = "https://api.scryfall.com";

const asset = (path) => chrome.runtime.getURL("assets/" + path);

let nextRequest = 0;

/** Fetches a file. Undefined when it doesn't exist. Requests to Scryfall's API are spaced, because it locks out those that ask too quickly. */
async function load(url, options) {
  if (url.startsWith(API)) {
    const turn = Math.max(Date.now(), nextRequest);
    nextRequest = turn + (url.includes("/cards/search") ? 500 : 100);
    await new Promise((done) => setTimeout(done, turn - Date.now()));
  }
  const response = await fetch(url, { credentials: "omit", ...options });
  if (response.status === 404) return undefined;
  if (!response.ok) throw new Error(`HTTP ${response.status} for ${url}`);
  return response;
}

const cardObject = async (id) => (await load(`${API}/cards/${id}`))?.json();

let frames;
const specialFrames = () => (frames ??= load(asset("masks/frames.json")).then((file) => file.json()));

/** The picture of a printing that looks the same without the foil pattern, for cards that need it. */
async function cleanPicture(card) {
  if (!card.twinSet) return undefined;
  const query = encodeURIComponent(`!"${card.name}" set:${card.twinSet}`);
  const found = await load(`${API}/cards/search?q=${query}&unique=prints`);
  return found && card.plainPicture((await found.json()).data);
}

/** What the promise brings, or undefined with a line in the console when it fails. For things a card can be shown without. */
const attempt = (problem, promise) => promise.catch((error) => {
  console.warn(`Foild: ${problem}:`, error);
  return undefined;
});

async function bitmap(url) {
  const file = await load(url);
  // Masks are numbers, not colours, so they must not be fitted to the screen.
  return file && createImageBitmap(await file.blob(), { colorSpaceConversion: "none", premultiplyAlpha: "none" });
}

/** RGBA bytes of what draw paints on an empty canvas of this size. */
function painted(width, height, draw) {
  const context = new OffscreenCanvas(width, height).getContext("2d", { willReadFrequently: true });
  draw(context);
  return context.getImageData(0, 0, width, height).data;
}

/** A picture from the assets, or undefined when there is none: asking for a missing file fails instead of answering 404. */
const assetBitmap = (path) => bitmap(asset(path)).catch(() => undefined);

/** A picture from the assets, stretched to this size, or undefined when there is none. */
async function assetPixels(path, width, height) {
  const picture = await assetBitmap(path);
  return picture && painted(width, height, (context) => context.drawImage(picture, 0, 0, width, height));
}

/** The same as painted, for things placed by the pixels of Scryfall's large pictures. */
const paintedOnCard = (width, height, draw) => painted(width, height, (context) => {
  context.scale(width / 672, height / 936);
  draw(context);
});

/** The mana symbols: a pattern that repeats, starting from a random place. */
async function scatteredPixels(path, width, height) {
  const tile = await bitmap(asset(path));
  const scale = width / foild.cardWidth / foild.manaScale;
  return painted(width, height, (context) => {
    context.scale(scale, scale);
    context.translate(-Math.floor(Math.random() * tile.width), -Math.floor(Math.random() * tile.height));
    context.fillStyle = context.createPattern(tile, "repeat");
    context.fillRect(0, 0, 3 * tile.width, 3 * tile.height);
  });
}

/** A logo that isn't part of Foild, loaded from its site and drawn where it lies on the card. Follows drawLogo in CardArt.kt. */
async function logoPixels(logo, width, height) {
  const file = await load(logo.url, { referrerPolicy: "no-referrer" });
  const svg = file && (await file.text());
  return svg && paintedOnCard(width, height, (context) => {
    context.translate(logo.left, logo.top);
    context.scale(logo.scaleX, logo.scaleY);
    context.fillStyle = "#fff";
    for (const path of svg.matchAll(/<path[^>]* d="([^"]+)"/g)) context.fill(new Path2D(path[1]));
  });
}

/** The symbol behind the rules text, if the card has one. The card is shown without it when it can't be loaded. */
async function symbolPixels(card, width, height) {
  if (card.logo) {
    return attempt("no logo", logoPixels(card.logo, width, height));
  }
  return card.watermarkFile ? watermarkPixels(card.watermarkFile, width, height) : undefined;
}

async function watermarkPixels(path, width, height) {
  const picture = await assetBitmap(path);
  return picture && paintedOnCard(width, height, (context) => context.drawImage(picture, foild.watermarkLeft, foild.watermarkTop));
}

function patternPixels(card, foil, width, height) {
  const path = card.patternFile(foil);
  return path && (path === foild.manaPattern ? scatteredPixels : assetPixels)(path, width, height);
}

/** A card with one treatment, ready to draw: { image, map, foil, marks }, both pictures as ImageData. */
async function makeLayer(anyCard, foil) {
  // Without a clean printing the card is shown with its own scan.
  const clean = await attempt("no clean picture", cleanPicture(anyCard));
  const picture = await bitmap(clean || anyCard.imageUrl);
  if (!picture) throw new Error("No picture");
  const { width, height } = picture;
  let image = painted(width, height, (context) => context.drawImage(picture, 0, 0));
  if (clean) image = anyCard.withOwnBorder(image, width, height);
  const card = anyCard.fitted(image, width, height);
  const [mask, pattern, watermark] = await Promise.all([
    assetPixels(card.maskFile(foil), width, height),
    patternPixels(card, foil, width, height),
    // Only the foil needs it: the print has it already.
    foil ? symbolPixels(card, width, height) : undefined,
  ]);
  const map = card.foilMap(image, width, height, foil, mask, pattern, watermark);
  // Step-and-compleat foil gets its marks drawn only over a picture that has none.
  return { image: new ImageData(image, width, height), map: new ImageData(map, width, height), foil, marks: Boolean(clean) };
}
