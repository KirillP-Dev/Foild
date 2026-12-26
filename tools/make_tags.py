"""Makes assets/tags.json: the tags of Scryfall's Tagger for artworks and for cards, most used ones first.

They come from Scryfall's bulk files, which are too large to be fetched by the app itself.
"""
import gzip
import json
import sys

sys.path.append("../foild-core/tools")
from scryfall import get


def tags(url, of):
    found = {tag["id"]: tag for tag in map(json.loads, gzip.decompress(get(url)).decode().splitlines())}

    def tagged(tag, seen):
        """A search for a tag also finds what has a narrower one, such as "beagle" for "dog"."""
        seen.add(tag["id"])
        cards = {tagging[of] for tagging in tag["taggings"]}
        for child in tag["child_ids"]:
            if child in found and child not in seen:
                cards |= tagged(found[child], seen)
        return cards

    counts = {tag["slug"]: (len(tagged(tag, set())), ", ".join(tag["aliases"])) for tag in found.values()}
    # A tag, and its other names where it has any.
    return [[slug, also] if also else [slug] for slug, (count, also) in sorted(counts.items(), key=lambda item: -item[1][0]) if count]


files = {file["type"]: file["jsonl_download_uri"] for file in json.loads(get("https://api.scryfall.com/bulk-data"))["data"]}
with open("app/src/main/assets/tags.json", "w") as file:
    json.dump({"art": tags(files["art_tags"], "illustration_id"), "card": tags(files["oracle_tags"], "oracle_id")}, file, ensure_ascii=False, separators=(",", ":"))
