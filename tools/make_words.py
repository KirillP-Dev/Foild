"""Makes assets/words.json from Scryfall's catalogs: what the search help offers before the app has fetched its own list."""
import json
import sys
import time

sys.path.append("../foild-core/tools")
from scryfall import get

TYPES = ["card-types", "supertypes", "creature-types", "planeswalker-types", "land-types", "artifact-types", "enchantment-types", "spell-types"]


def data(path):
    time.sleep(0.1)
    return json.loads(get(f"https://api.scryfall.com/{path}"))["data"]


words = {
    "types": list(dict.fromkeys(word for name in TYPES for word in data(f"catalog/{name}"))),
    "artists": data("catalog/artist-names"),
    "keywords": data("catalog/keyword-abilities"),
    "watermarks": data("catalog/watermarks"),
    "sets": [[s["code"], f"{s['name']} ({s['released_at'][:4]})"] for s in data("sets") if not s["digital"]],
    # "A-" are the changed cards of the digital game.
    "names": [name for name in data("catalog/card-names") if not name.startswith("A-")],
}
with open("app/src/main/assets/words.json", "w") as file:
    json.dump(words, file, ensure_ascii=False, separators=(",", ":"))
