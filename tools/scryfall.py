import urllib.request

HEADERS = {"User-Agent": "FoilCards/0.27", "Accept": "*/*"}


def get(url):
    with urllib.request.urlopen(urllib.request.Request(url, headers=HEADERS)) as answer:
        return answer.read()
