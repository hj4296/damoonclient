#!/usr/bin/env python3
"""마인크래프트 위키에서 공식 망토 목록(Texture ID)을 모으고, 실제로 받아지는지 확인합니다.

사용법: python3 tools/cape_probe.py > capes-probe.jsonl
결과: 망토마다 위키 제목, 인포박스 값, 텍스처 ID, 내려받기 결과(크기)를 JSON 줄로 출력
"""
import json
import re
import struct
import sys
import time
import urllib.parse
import urllib.request

API = "https://minecraft.wiki/api.php"
UA = {"User-Agent": "damoon-ci/1.0 (cape list check)"}


def get_json(params):
    url = API + "?" + urllib.parse.urlencode(params)
    for attempt in range(4):
        try:
            req = urllib.request.Request(url, headers=UA)
            with urllib.request.urlopen(req, timeout=40) as r:
                return json.load(r)
        except Exception as e:  # noqa: BLE001
            print(f"재시도 {attempt + 1}: {e}", file=sys.stderr)
            time.sleep(3 * (attempt + 1))
    raise SystemExit("위키 API 접속 실패")


def cape_titles():
    titles, cont = [], {}
    while True:
        r = get_json({"action": "query", "list": "embeddedin", "eititle": "Template:Infobox cape",
                      "eilimit": "500", "einamespace": "0", "format": "json", **cont})
        titles += [p["title"] for p in r["query"]["embeddedin"]]
        if "continue" not in r:
            return titles
        cont = r["continue"]


def wikitexts(titles):
    out = {}
    for i in range(0, len(titles), 40):
        batch = titles[i:i + 40]
        r = get_json({"action": "query", "prop": "revisions", "rvprop": "content", "rvslots": "main",
                      "titles": "|".join(batch), "format": "json", "formatversion": "2", "redirects": "1"})
        for p in r["query"]["pages"]:
            revs = p.get("revisions") or []
            if revs:
                out[p["title"]] = revs[0]["slots"]["main"]["content"]
    return out


def infobox(text):
    """{{Infobox cape ... }} 안의 |키 = 값 들"""
    m = re.search(r"\{\{\s*Infobox cape(.*?)\n\}\}", text, re.S | re.I)
    body = m.group(1) if m else text[:3000]
    params = {}
    for line in body.split("\n"):
        mm = re.match(r"\s*\|\s*([^=|]+?)\s*=\s*(.*)$", line)
        if mm:
            params[mm.group(1).strip()] = mm.group(2).strip()[:200]
    return params


def png_size(url):
    try:
        req = urllib.request.Request(url, headers=UA)
        with urllib.request.urlopen(req, timeout=30) as r:
            data = r.read()
        if data[:8] != b"\x89PNG\r\n\x1a\n":
            return "PNG 아님"
        w, h = struct.unpack(">II", data[16:24])
        return f"{w}x{h}"
    except Exception as e:  # noqa: BLE001
        return f"실패: {e}"


def main():
    titles = cape_titles()
    print(f"# 인포박스가 있는 망토 문서: {len(titles)}개", file=sys.stderr)
    texts = wikitexts(titles)
    for title in sorted(texts):
        params = infobox(texts[title])
        ids = sorted(set(re.findall(r"\b[0-9a-f]{64}\b", texts[title])))
        checks = {h: png_size("https://textures.minecraft.net/texture/" + h) for h in ids}
        print(json.dumps({"title": title, "params": params, "ids": checks}, ensure_ascii=False))


if __name__ == "__main__":
    main()
