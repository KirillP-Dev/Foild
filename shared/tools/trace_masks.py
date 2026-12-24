#!/usr/bin/env python3
"""Draws the region masks of frames with uneven outlines, from the card pictures on Scryfall. Needs Pillow and NumPy.

    trace_masks.py <folder for the pictures>

The middle value of every pixel over several cards with the same frame leaves only the frame: artwork and text differ from
card to card. The outline of the frame is where that picture stops being black. Artwork and panels are measured on it by eye.
"""
import json
import sys
import time
import urllib.parse
import urllib.request
from collections import deque
from io import BytesIO
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFilter

from make_masks import ART, FRAME, H, M15_FRAME, M15_PANELS, OUT, PANEL, W, draw, type_bar

HEADERS = {"User-Agent": "FoilCards/0.27", "Accept": "*/*"}
MOST = 24
# Parts of a frame have at least this many pixels. Letters have fewer.
SMALLEST = 600
# The planeswalker frames of Core Set 2021 are the usual frame with ornaments that stick out.
M15_WINDOW = [(ART, (52, 106, 620, 520), 0)] + M15_PANELS


def dot(x, y, radius):
    return (FRAME, (x - radius, y - radius, x + radius, y + radius), radius)


def cards(name, numbers):
    return "(" + " or ".join(f"(e:{name} cn:{n})" for n in numbers) + ")"


# A search for cards with this frame, and what to paint over its outline.
FRAMES = {
    "basri": (cards("m21", (287, 288, 289)), M15_FRAME + M15_WINDOW),
    "teferi": (cards("m21", (294, 295, 296)), M15_FRAME + M15_WINDOW),
    "liliana": (cards("m21", (298, 299, 300)), M15_FRAME + M15_WINDOW),
    "chandra": (cards("m21", (302, 303, 304)), M15_FRAME + M15_WINDOW),
    "garruk": (cards("m21", (306, 307, 308)), M15_FRAME + M15_WINDOW),
    # The picture has the shape of the Planeswalker symbol. Between its points it usually reaches over the frame.
    "emblem": ("t:emblem year>=2015 frame:2015", [
        (ART, [(100, 466), (125, 212), (166, 416), (190, 400), (236, 126), (285, 185), (338, 104), (392, 185), (443, 126),
               (488, 400), (510, 418), (552, 214), (575, 466), (505, 498), (452, 545), (422, 590), (403, 625), (275, 625),
               (254, 586), (219, 541), (163, 495)], 0),
        (PANEL, (45, 47, 628, 97), 14)] + type_bar(631)),
    "tardis": ("e:who border:borderless is:showcase", [
        (ART, [(65, 150), (275, 117), (400, 117), (612, 150), (612, 215), (622, 215), (622, 518), (53, 518), (53, 215), (65, 215)], 0),
        (PANEL, (40, 48, 634, 97), 0), (PANEL, (40, 530, 634, 578), 0), (PANEL, (53, 596, 624, 855), 0)]),
    # A window between vines that curl in at its corners.
    "multiverse_storybook": (f"{cards('mul', (4, 9, 13))} or e:mat cn:59 or e:sld cn:1263", [
        (ART, (59, 102, 617, 520), 0), dot(71, 122, 24), dot(74, 497, 27), dot(597, 497, 29), dot(594, 114, 17),
        (PANEL, (50, 44, 632, 95), 14), (PANEL, (46, 528, 630, 574), 0), (PANEL, (48, 592, 618, 852), 0)]),
    "multiverse_invocation": ("e:mul cn:43 or e:mat cn:95", [
        (ART, (74, 141, 595, 503), 0), (PANEL, (40, 48, 632, 92), 0), (PANEL, (40, 534, 632, 574), 0),
        (PANEL, (60, 597, 626, 866), 20)]),
    # The medallion lies on a metal plate.
    "medallion": ("e:mul cn:20 or (e:mat (cn:57 or cn:81)) or e:sld cn:1268", [
        (ART, (79, 98, 604, 512), 0), (PANEL, (46, 46, 640, 94), 0), (PANEL, (48, 532, 634, 578), 0),
        (PANEL, (53, 592, 624, 862), 0)]),
}

# Printings of the gilded cards of Streets of New Capenna whose gold isn't dark in the scans.
GOLDEN = "e:snc is:showcase -is:gilded -border:borderless -t:land -t:planeswalker"


def get(url):
    with urllib.request.urlopen(urllib.request.Request(url, headers=HEADERS)) as answer:
        return answer.read()


def usual(query, folder):
    """What the cards of a search have in common: the middle value of each pixel."""
    found = json.loads(get("https://api.scryfall.com/cards/search?" + urllib.parse.urlencode({"q": query, "unique": "prints"})))
    time.sleep(0.6)
    pictures = []
    for card in found["data"]:
        images = card.get("image_uris") or card["card_faces"][0].get("image_uris")
        if not images or card["image_status"] == "lowres" or len(pictures) == MOST:
            continue
        file = folder / f"{card['id']}.jpg"
        if not file.exists():
            file.write_bytes(get(images["large"]))
        pictures.append(np.asarray(Image.open(BytesIO(file.read_bytes())).convert("RGB")))
    return np.median(np.stack(pictures), 0)


def connected(allowed, seeds):
    """All pixels that can be reached from the seeds without leaving the allowed ones."""
    reached = np.zeros_like(allowed)
    queue = deque()
    for y, x in seeds:
        if allowed[y, x] and not reached[y, x]:
            reached[y, x] = True
            queue.append((y, x))
    while queue:
        y, x = queue.popleft()
        for v, u in ((y - 1, x), (y + 1, x), (y, x - 1), (y, x + 1)):
            if 0 <= v < H and 0 <= u < W and allowed[v, u] and not reached[v, u]:
                reached[v, u] = True
                queue.append((v, u))
    return reached


def outline(picture):
    """True where the frame is: everything that isn't black border, artist line or power and toughness."""
    lit = Image.fromarray(((picture.max(2) > 34) * 255).astype(np.uint8))
    # Dark lines across the frame would let the border in, so they are closed.
    closed = lit.filter(ImageFilter.MaxFilter(5)).filter(ImageFilter.MinFilter(5))
    # Not at the bottom, where the letters would melt into one.
    dark = np.where(np.arange(H)[:, None] < 862, np.asarray(closed) == 0, np.asarray(lit) == 0)
    # The corners of the scans are white outside the rounded card.
    ys, xs = np.mgrid[0:H, 0:W]
    dark |= np.hypot(np.maximum(34 - np.minimum(xs, W - 1 - xs), 0), np.maximum(34 - np.minimum(ys, H - 1 - ys), 0)) > 31
    edge = [(y, x) for y in range(H) for x in (0, W - 1)] + [(y, x) for x in range(W) for y in (0, H - 1)]
    frame = ~connected(dark, edge)
    # The plate with power and toughness is added for each card, so the lower right corner is like the left one.
    left, right = np.flatnonzero(frame[300:500].mean(0) > 0.5)[[0, -1]]
    for x in range(500, W):
        other = left + right - x
        frame[800:, x] = frame[800:, other] if other >= 0 else False
    # Breaks the thin bridges to the letters below, and drops what isn't part of the frame.
    image = Image.fromarray((frame * 255).astype(np.uint8)).filter(ImageFilter.MinFilter(3))
    left = np.asarray(image) > 0
    kept = np.zeros_like(left)
    for y, x in np.argwhere(left[::4, ::4]) * 4:
        if left[y, x]:
            part = connected(left, [(y, x)])
            left = left & ~part
            if part.sum() > SMALLEST:
                kept |= part
    return Image.fromarray((kept * 255).astype(np.uint8)).filter(ImageFilter.MaxFilter(3))


def gold(picture):
    """How golden the lines of the art deco frame are, 0 to 255, without what is inside its boxes."""
    r, b = picture[..., 0], picture[..., 2]
    # The lines of the crown on top are thin and pale.
    least = np.where(np.arange(H) < 46, 15, 30)[:, None]
    amount = np.clip((r - b - least) / 40, 0, 1) * np.clip((r - 95) / 50, 0, 1)
    image = Image.fromarray((amount * 255).astype(np.uint8))
    pen = ImageDraw.Draw(image)
    for box in ((46, 55, 624, 95), (46, 533, 630, 574), (59, 594, 613, 856)):
        pen.rectangle(box, fill=0)
    pen.polygon([(68, 110), (605, 110), (618, 516), (56, 516)], fill=0)
    pen.rectangle((0, 872, W, H), fill=0)
    # Without the arc over the stamp, which Gilding.kt adds, and without the power and toughness plate.
    amount = np.asarray(image).copy()
    amount[828:872, 280:396] = amount[828:872, 270:271]
    columns = np.flatnonzero((amount[600:780] > 128).mean(0) > 0.5)
    for x in range(500, W):
        other = columns[0] + columns[-1] - x
        amount[815:872, x] = amount[815:872, other] if other >= 0 else 0
    return amount


def gilded(folder):
    """Red is the gold of ordinary cards, green that of legendary ones with their crown, blue the power and toughness plate."""
    ordinary = usual(GOLDEN + " -t:legendary", folder)
    legendary = usual(GOLDEN + " t:legendary t:creature", folder)
    layers = np.zeros((H, W, 3), np.uint8)
    layers[..., 0] = gold(ordinary)
    layers[..., 1] = gold(legendary)
    plate = Image.new("L", (W * 4, H * 4))
    ImageDraw.Draw(plate).rounded_rectangle([v * 4 for v in PLATE], 14 * 4, outline=255, width=16)
    layers[..., 2] = np.asarray(plate.resize((W, H), Image.LANCZOS))
    return Image.fromarray(layers)


PLATE = (523, 832, 630, 885)

if __name__ == "__main__":
    folder = Path(sys.argv[1])
    folder.mkdir(parents=True, exist_ok=True)
    for name, (query, shapes) in FRAMES.items():
        base = Image.new("RGB", (W, H))
        base.paste(FRAME, mask=outline(usual(query, folder)))
        draw(shapes, base).save(OUT / f"{name}.png", optimize=True)
    gilded(folder).save(OUT / "art_deco_gilded.png", optimize=True)
