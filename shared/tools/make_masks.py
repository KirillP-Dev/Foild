#!/usr/bin/env python3
"""Draws the region masks of the ordinary frames in shared/assets/masks. Needs Pillow.

Red = artwork, green = card frame, blue = text panels (name, type, rules), black = outer border.
Boxes are left, top, right, bottom in pixels of Scryfall's 672 x 936 "large" image, measured on card scans.
trace_masks.py draws the ones with uneven outlines.
"""
from math import cos, pi, sin
from pathlib import Path
from PIL import Image, ImageDraw

W, H, SCALE = 672, 936, 4
ART, FRAME, PANEL, BORDER = (255, 0, 0), (0, 255, 0), (0, 0, 255), (0, 0, 0)
OUT = Path(__file__).resolve().parent.parent / "assets/masks"

# Each mask is painted in order, so later shapes cover earlier ones.
# A shape is (region, box, corner radius), or (region, list of corner points, 0).
WHOLE = (0, 0, W, H)
M15_FRAME = [(FRAME, (26, 27, 646, 800), 10), (FRAME, (26, 700, 646, 866), 44)]
M15_ART = [(ART, (26, 27, 646, 800), 10), (ART, (26, 700, 646, 866), 44)]
OLD_FRAME = (FRAME, (30, 30, 643, 905), 0)
TITLE = (PANEL, (45, 47, 628, 97), 14)
# Full-art lands have a round mana symbol in the middle or at the left end of the bar at the bottom.
LAND_CENTER = [TITLE, (PANEL, (45, 770, 628, 820), 14), (PANEL, (272, 731, 400, 859), 64)]
LAND_LEFT = [(PANEL, (40, 45, 632, 99), 14), (PANEL, (32, 791, 632, 852), 24)]


def type_bar(top, text=True):
    """The type line at this height and the rules text under it."""
    return [(PANEL, (45, top, 628, top + 54), 14)] + ([(PANEL, (52, top + 62, 620, 862), 0)] if text else [])


def arched(top, text=True):
    """Tokens from before Throne of Eldraine have a stone frame around an arched picture."""
    left, right, corner, highest = 51, 620, 245, 113
    # The arch is part of a circle, flatter than half of one.
    half, rise = (right - left) / 2, corner - highest
    radius = (half ** 2 + rise ** 2) / (2 * rise)
    arch = [(x, highest + radius - (radius ** 2 - (x - left - half) ** 2) ** 0.5) for x in range(left, right + 1)]
    return M15_FRAME + [(ART, arch + [(right, top - 4), (left, top - 4)], 0), TITLE] + type_bar(top, text)


def halves(frame, rows, title, art, kind, text):
    """Both halves of a split card, which are printed sideways. Rows are heights, the rest are left and right sides."""
    shapes = list(frame)
    for (top, bottom), inset in rows:
        for region, (left, right) in ((PANEL, title), (ART, art), (PANEL, kind), (PANEL, text)):
            shapes.append((region, (left, top + inset, right, bottom - inset), 0))
    return shapes


def mirrored(points):
    """A shape from its left half, listed from the middle to the middle."""
    return points + [(W - x, y) for x, y in reversed(points)]


# What legendary cards have around the name instead of a plain plate. Its sides are longer where the frame goes on under it.
CROWN_TOP = [
    (55, 32), (67, 37), (80, 39), (109, 39), (125, 21), (140, 30), (160, 37), (178, 39), (210, 39), (272, 24), (277, 32),
    (290, 26), (310, 20), (336, 18)]
CROWN = mirrored([
    (336, 106), (200, 107), (150, 108), (105, 113), (95, 116), (46, 116), (42, 104), (34, 95), (20, 90), (20, 60), (27, 43),
    (40, 24)] + CROWN_TOP)
LONG_CROWN = mirrored([(336, 106), (40, 106), (30, 108), (24, 95), (19, 78), (26, 72), (20, 57), (27, 40), (39, 25)] + CROWN_TOP)


def m15(region, top=27):
    """The inside of the black border, which gives way to it beside the text."""
    return [(region, (26, top, 646, 770), 10), (region, mirrored([(26, 740), (26, 785), (28, 797), (33, 810), (42, 825)]), 0)]


BORDERLESS = [
    (ART, (0, 0, W, 723), 0), (ART, mirrored([(0, 722), (5, 750), (10, 768), (18, 788), (28, 805), (41, 823)]), 0)]


def boxes(top, text=True, crown=None):
    """The plates of the name and the type, and the rules text, each with its rim. The plate of the type starts at top."""
    shapes = [(FRAME, crown, 0) if crown else (FRAME, (33, 38, 639, 103), 24), (PANEL, (40, 46, 632, 99), 18),
              (FRAME, (33, top, 639, top + 64), 24), (PANEL, (40, top + 8, 632, top + 61), 18)]
    if text:
        shapes.insert(2, (FRAME, (42, top + 40, 628, 869), 0))
        shapes.append((PANEL, (50, top + 67, 619, 861), 0))
    return shapes


def planeswalker(top, bordered=False):
    """Planeswalkers have a wide left side and a shield with the loyalty, which is solid black."""
    if bordered:
        middle = (92 + top) / 2
        ground = m15(FRAME) + [(ART, mirrored([
            (72, 92), (65, 97), (60, 115), (54, 150), (48, middle), (52, top - 58), (61, top - 14), (66, top - 6), (74, top - 3)]), 0)]
    else:
        ground = [(ART, WHOLE, 0)]
    return ground + [
        (FRAME, (35, 29, 637, 91), 20), (PANEL, (40, 34, 632, 86), 16),
        (FRAME, (36, top, 636, top + 61), 20), (FRAME, (41, top + 40, 630, 840), 0),
        (FRAME, [(41, 830), (47, 845), (62, 856), (90, 863), (175, 871), (188, 864), (483, 864), (495, 871), (560, 868), (630, 840)], 0),
        (PANEL, (40, top + 5, 632, top + 56), 16), (PANEL, (81, top + 66, 622, 840), 8),
        (PANEL, [(81, 830), (81, 838), (90, 845), (110, 852), (140, 857), (622, 857), (622, 830)], 0)] + SHIELD


SHIELD = [
    (FRAME, [(539, 836), (575, 823), (583, 833), (593, 838), (603, 833), (610, 823), (641, 836), (632, 872), (590, 886), (547, 872)], 0),
    (BORDER, [(547, 841), (573, 831), (580, 838), (593, 843), (605, 838), (612, 831), (633, 841), (627, 868), (590, 880), (553, 868)], 0)]

M15_PICTURE = [(ART, (52, 106, 620, 520), 0)]


def extended_short(top, *name):
    return m15(FRAME, top) + [(FRAME, (42, 700, 628, 869), 0), (ART, (0, 100, W, 568), 0), *name,
                         (PANEL, (45, 569, 628, 620), 0), (PANEL, (50, 626, 622, 862), 0)]


MASKS = {
    "classic_1993": [
        (FRAME, (28, 30, 644, 905), 0), (ART, (77, 86, 596, 512), 0),
        (PANEL, (77, 560, 597, 836), 0)],
    "classic_1997": [
        (FRAME, (34, 38, 639, 899), 0), (ART, (79, 84, 594, 505), 0),
        (PANEL, (77, 562, 597, 832), 0)],
    "modern_2003": [
        (FRAME, (30, 30, 643, 905), 0), (PANEL, (45, 48, 626, 96), 14), (ART, (56, 106, 616, 515), 0),
        (PANEL, (45, 526, 626, 577), 14), (PANEL, (54, 588, 618, 845), 0)],
    "m15": m15(FRAME) + M15_PICTURE + boxes(519),
    "m15_legendary": m15(FRAME, 100) + M15_PICTURE + boxes(519, crown=LONG_CROWN),
    "m15_extended": m15(FRAME) + [(ART, (0, 100, W, 584), 0)] + boxes(519),
    "m15_extended_legendary": m15(FRAME, 100) + [(ART, (0, 100, W, 584), 0)] + boxes(519, crown=CROWN),
    "borderless": BORDERLESS + boxes(519),
    "borderless_legendary": BORDERLESS + boxes(519, crown=CROWN),
    "planeswalker_borderless": planeswalker(522),
    # With more abilities the text box is taller.
    "planeswalker_borderless_tall": planeswalker(458),
    "planeswalker": planeswalker(522, bordered=True),
    "saga": M15_FRAME + [
        (PANEL, (45, 47, 628, 97), 14), (PANEL, (52, 107, 337, 782), 0),
        (ART, (337, 107, 620, 782), 0), (PANEL, (45, 789, 628, 841), 14)],
    "future": [
        (FRAME, (30, 30, 642, 905), 20), (PANEL, (80, 42, 626, 108), 20),
        (ART, [(66, 118), (590, 118), (640, 160), (640, 528), (152, 528), (100, 460), (64, 370)], 0),
        (PANEL, (72, 534, 626, 584), 0), (PANEL, (55, 590, 614, 828), 0)],
    "full_art": [(ART, (26, 27, 646, 870), 10)],
    "full_bleed": [(ART, (0, 0, 672, 936), 0)],

    # Tokens and full-art cards, by how much rules text they have.
    "token_tall": m15(ART) + boxes(519),
    "token_short": m15(ART) + boxes(623),
    "token_textless": m15(ART) + boxes(755, text=False),
    "token_tall_borderless": BORDERLESS + boxes(519),
    "token_short_borderless": BORDERLESS + boxes(623),
    "token_textless_borderless": BORDERLESS + boxes(755, text=False),
    "token_tall_arched": arched(527),
    "token_short_arched": arched(631),
    "token_textless_arched": arched(763, False),
    # Two roles on one token, the second one upside down.
    "token_roles": [
        (FRAME, (26, 27, 646, 868), 10), (PANEL, (32, 33, 640, 98), 14), (PANEL, (32, 106, 640, 164), 14),
        (ART, (26, 165, 247, 448), 0), (PANEL, (250, 165, 632, 440), 0), (ART, (425, 460, 646, 741), 0),
        (PANEL, (40, 467, 424, 741), 0), (PANEL, (32, 745, 640, 803), 14), (PANEL, (32, 809, 640, 866), 14)],

    # The type line of most extended cards is lower and black.
    "m15_extended_short": extended_short(27, TITLE),
    "m15_extended_short_legendary": extended_short(100, (FRAME, CROWN, 0), TITLE),
    # Expeditions have the type line under the rules text.
    "expedition": M15_FRAME + [(ART, (50, 104, 622, 536), 0), TITLE, (PANEL, (50, 550, 622, 760), 0), (PANEL, (45, 764, 628, 818), 14)],
    # Lands on the backs of the cards of Ixalan.
    "map": M15_FRAME + [(ART, (26, 112, 646, 520), 0), (PANEL, (115, 526, 560, 576), 0), (PANEL, (60, 590, 612, 860), 0)],
    "wanted": [(PANEL, WHOLE, 0), (ART, (72, 215, 600, 570), 0)],
    "borderless_short": BORDERLESS + boxes(646),
    "borderless_short_legendary": BORDERLESS + boxes(646, crown=CROWN),
    "land_center": M15_FRAME + [(ART, (47, 101, 626, 766), 0)] + LAND_CENTER,
    "land_center_borderless": [(ART, WHOLE, 0)] + LAND_CENTER,
    "land_left": M15_ART + LAND_LEFT,
    "land_left_borderless": [(ART, WHOLE, 0)] + LAND_LEFT,

    "split_2015": halves([(FRAME, (26, 27, 600, 442), 40), (FRAME, (26, 456, 600, 868), 40), (FRAME, (380, 40, 645, 428), 0),
                          (FRAME, (380, 470, 645, 854), 0)], [((42, 426), 0), ((470, 854), 0)],
                         (44, 92), (105, 360), (365, 400), (406, 640)),
    "split_2003": halves([(FRAME, (31, 31, 641, 454), 0), (FRAME, (31, 482, 641, 903), 0)], [((48, 438), 0), ((499, 887), 0)],
                         (42, 88), (96, 371), (375, 413), (417, 601)),
    "split_1997": halves([(FRAME, (35, 37, 638, 450), 0), (FRAME, (35, 487, 638, 900), 0)], [((64, 424), 0), ((514, 870), 0)],
                         (42, 74), (78, 322), (330, 358), (363, 573)),
    "aftermath": [
        (FRAME, (26, 27, 646, 502), 24), TITLE, (ART, (50, 106, 624, 314), 0), (PANEL, (45, 321, 628, 373), 14),
        (PANEL, (50, 380, 624, 502), 0), (FRAME, (26, 514, 646, 868), 44), (PANEL, (50, 525, 305, 857), 0),
        (PANEL, (312, 520, 362, 852), 14), (ART, (370, 525, 565, 857), 0), (PANEL, (570, 520, 622, 852), 14)],
    "room": [
        (FRAME, (26, 27, 590, 868), 40), (FRAME, (440, 45, 645, 424), 0), (FRAME, (440, 474, 645, 850), 0),
        (BORDER, (440, 424, 646, 474), 0), (ART, (95, 50, 358, 846), 0),
        (PANEL, (33, 47, 82, 427), 14), (PANEL, (33, 477, 82, 852), 14), (PANEL, (362, 47, 464, 852), 0),
        (PANEL, (471, 47, 641, 420), 0), (PANEL, (471, 477, 641, 846), 0)],
    "battle": M15_ART + [
        (FRAME, (380, 40, 645, 850), 14), (PANEL, (36, 54, 90, 835), 14), (PANEL, (392, 54, 443, 835), 14),
        (PANEL, (448, 64, 636, 832), 0)],
    "class": M15_FRAME + [
        TITLE, (ART, (50, 106, 336, 782), 0), (PANEL, (340, 106, 620, 782), 0), (PANEL, (45, 789, 628, 843), 14)],
    "flip_2003": [
        OLD_FRAME, (PANEL, (45, 51, 626, 109), 14), (PANEL, (59, 122, 614, 229), 0), (PANEL, (45, 235, 626, 285), 14),
        (ART, (57, 292, 616, 616), 0), (PANEL, (45, 622, 626, 676), 14), (PANEL, (59, 687, 614, 793), 0),
        (PANEL, (45, 799, 626, 855), 14)],
    # With more abilities the text box is taller.
    "planeswalker_tall": planeswalker(458, bordered=True),
    "planeswalker_2003": [
        (FRAME, (32, 30, 641, 780), 16),
        (FRAME, mirrored([(32, 760), (36, 785), (47, 805), (47, 835), (50, 850), (60, 862), (110, 873), (125, 866), (150, 861)]), 0),
        (PANEL, (45, 38, 626, 86), 14),
        (ART, mirrored([(76, 91), (68, 96), (62, 130), (52, 314), (55, 480), (61, 525), (74, 537)]), 0),
        (PANEL, (45, 541, 626, 589), 14), (PANEL, (88, 597, 618, 848), 10)] + SHIELD,
    "saga_borderless": BORDERLESS + [(FRAME, (42, 90, 336, 800), 0), (PANEL, (50, 107, 331, 776), 0)] + boxes(781, text=False),
    # Sagas that are creatures too have a text box at the bottom.
    "saga_creature": m15(FRAME) + [
        (PANEL, (52, 107, 620, 189), 0), (PANEL, (52, 107, 335, 703), 0), (ART, (338, 193, 620, 703), 0)] + boxes(706),
    "saga_creature_borderless": BORDERLESS + [(FRAME, (42, 90, 336, 720), 0), (PANEL, (50, 107, 331, 700), 0)] + boxes(706),

    # Star Trek: computer screens, film posters and Klingon.
    "starship": [
        (FRAME, (21, 14, 652, 870), 20), (PANEL, (88, 31, 648, 93), 0), (ART, (21, 119, 650, 492), 0),
        (PANEL, (96, 522, 632, 566), 0), (PANEL, (88, 569, 640, 853), 0)],
    "starship_land": [
        (FRAME, (21, 14, 652, 870), 20), (PANEL, (96, 20, 652, 102), 0), (ART, (20, 119, 656, 768), 0), (PANEL, (108, 782, 650, 853), 0)],
    "poster": [
        (ART, WHOLE, 0), (FRAME, (0, 40, W, 96), 0), (PANEL, (48, 44, 628, 92), 0),
        (FRAME, [(0, 548), (W, 500), (W, H), (0, H)], 0), (PANEL, (48, 552, 560, 594), 0), (PANEL, (52, 601, 618, 857), 0)],
    "klingon": [
        (ART, WHOLE, 0), (FRAME, (10, 36, 644, 104), 0), (PANEL, (40, 42, 630, 100), 0),
        (FRAME, [(15, 518), (450, 518), (480, 498), (650, 498), (640, 868), (32, 868), (0, 700)], 0),
        (PANEL, (45, 528, 628, 584), 0), (PANEL, (32, 592, 632, 862), 0)],
    "scaly": [
        (ART, WHOLE, 0), (FRAME, (0, 30, W, 120), 30), (PANEL, (45, 47, 628, 104), 14),
        (FRAME, [(0, 200), (40, 260), (75, 420), (50, 512), (W, 512), (W, H), (0, H)], 0), (FRAME, (606, 90, W, 512), 0),
        (PANEL, (45, 522, 628, 576), 14), (PANEL, (38, 592, 634, 862), 20)],
    "sewer": [
        (FRAME, WHOLE, 0), (ART, (12, 105, 660, 513), 0), (PANEL, (45, 41, 628, 104), 0), (PANEL, (45, 520, 628, 576), 0),
        (PANEL, (47, 586, 622, 864), 0)],
    "columns": [
        (ART, WHOLE, 0), (FRAME, (0, 0, W, 34), 0), (FRAME, (0, 512, W, H), 0), (FRAME, [(0, 420), (45, 440), (80, 512), (0, 512)], 0),
        (FRAME, [(W, 420), (W - 45, 440), (W - 80, 512), (W, 512)], 0), (PANEL, (45, 40, 628, 97), 14),
        (PANEL, (45, 517, 628, 576), 14), (PANEL, (55, 588, 622, 862), 0)],
    "bending": [
        (ART, WHOLE, 0), (FRAME, (10, 20, 662, 106), 10), (FRAME, (0, 512, W, H), 0), (FRAME, (0, 424, 118, 542), 59),
        (PANEL, (45, 45, 628, 99), 14), (PANEL, (45, 524, 628, 580), 14), (PANEL, (50, 586, 624, 864), 0)],
    "comic": [
        (ART, WHOLE, 0), (PANEL, (22, 32, 650, 100), 0), (PANEL, (22, 505, 650, 573), 0), (PANEL, (31, 580, 634, 864), 0)],
    # Art between two slanted corners of the frame, under a low arch.
    "stained_glass": [
        (FRAME, (26, 26, 646, 160), 12),
        (FRAME, [(335 + 172 * cos(a * pi / 40), 38 - 20 * sin(a * pi / 40)) for a in range(41)], 0),
        (ART, [(28, 168), (37, 146), (49, 126), (60, 113), (72, 103), (600, 103), (612, 113), (623, 126), (635, 146),
               (644, 168), (644, 521), (28, 521)], 0),
        (FRAME, (22, 522, 650, 586), 12), (FRAME, (26, 560, 646, 855), 0), (FRAME, (24, 855, 648, 868), 0),
        (PANEL, (41, 48, 631, 93), 8), (PANEL, (39, 532, 633, 578), 8), (PANEL, (38, 588, 634, 861), 0)],
    # Edge of Eternities lands: a window above, and the text on plain black.
    "window": [(ART, (0, 0, W, 585), 60), (PANEL, (45, 605, 628, 850), 0)],
}

def draw(shapes, base=None):
    image = base.resize((W * SCALE, H * SCALE)) if base else Image.new("RGB", (W * SCALE, H * SCALE), BORDER)
    pen = ImageDraw.Draw(image)
    for region, shape, radius in shapes:
        if isinstance(shape, list):
            pen.polygon([(x * SCALE, y * SCALE) for x, y in shape], fill=region)
            continue
        left, top, right, bottom = shape
        box = (left * SCALE, top * SCALE, right * SCALE - 1, bottom * SCALE - 1)
        pen.rounded_rectangle(box, radius * SCALE, fill=region)
    return image.resize((W, H), Image.LANCZOS)


if __name__ == "__main__":
    for name, shapes in MASKS.items():
        draw(shapes).save(OUT / f"{name}.png", optimize=True)
