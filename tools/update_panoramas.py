"""公式のバージョン一覧から、TitleCanvasのパノラマ一覧(panoramas.json)を更新します。

使い方(プロジェクトのフォルダーで実行):
    py -I tools/update_panoramas.py                       # 追加が必要な版を調べて反映
    py -I tools/update_panoramas.py --name "26.5=Name"    # 新しいパノラマのアップデート名を指定
    py -I tools/update_panoramas.py --dry-run             # 書き込まずに結果だけ表示

一覧にない正式版について、公式のアセット一覧からパノラマ6面のハッシュを読みます。
- 既存の版と同じ6面なら、その版の別名(aliases)として追加します。
- 新しい6面なら一覧(entries)へ追加します。公式データにはアップデート名がないため、
  --name で名前を渡します。名前のない新しいパノラマがあるときは、何も書き込みません。
通信先はMojangの公式配布先(HTTPS)だけです。
"""
import argparse
import json
import re
import sys
import urllib.parse
import urllib.request

MANIFEST = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"
HOSTS = {"piston-meta.mojang.com", "piston-data.mojang.com", "launcher.mojang.com"}
DEFAULT_FILE = "src/main/resources/assets/clientfeatures/panoramas.json"
FACE = "minecraft/textures/gui/title/background/panorama_%d.png"


def fetch(url):
    # 公式配布先以外へは接続しません。
    parts = urllib.parse.urlparse(url)
    if parts.scheme != "https" or parts.hostname not in HOSTS:
        raise SystemExit("公式配布先ではありません: " + url)
    with urllib.request.urlopen(url, timeout=60) as response:
        return json.load(response)


def key(version):
    return tuple(int(part) for part in version.split("."))


def main():
    parser = argparse.ArgumentParser(description="パノラマ一覧を公式データから更新します。")
    parser.add_argument("--name", action="append", default=[], metavar="版=名前", help="新しいパノラマのアップデート名(英語)")
    parser.add_argument("--dry-run", action="store_true", help="書き込まずに結果だけ表示します")
    parser.add_argument("--file", default=DEFAULT_FILE, help="更新するpanoramas.json")
    args = parser.parse_args()

    names = {}
    for item in args.name:
        version, separator, name = item.partition("=")
        if not separator or not name.strip() or not re.fullmatch(r"[\x20-\x7E]+", name.strip()):
            raise SystemExit("--name は「版=英語の名前」の形で指定してください: " + item)
        names[version.strip()] = name.strip()

    with open(args.file, encoding="utf-8", newline="") as stream:
        presets = json.load(stream)
    entries, aliases = presets["entries"], presets["aliases"]

    # 1.13より前は初期パノラマとして扱うため、一覧に含めません。
    releases = [item for item in fetch(MANIFEST)["versions"]
                if item["type"] == "release" and re.fullmatch(r"[0-9]+(\.[0-9]+)+", item["id"]) and key(item["id"]) >= (1, 13)]
    pending = sorted((item for item in releases if item["id"] not in aliases), key=lambda item: key(item["id"]))
    if not pending:
        print("追加が必要な版はありません。最新の正式版: " + max((item["id"] for item in releases), key=key))
        return 0

    added, linked, missing = [], [], []
    for item in pending:
        version = item["id"]
        metadata = fetch(item["url"])
        objects = fetch(metadata["assetIndex"]["url"])["objects"]
        if not all(FACE % i in objects for i in range(6)):
            print("%s: パノラマ6面がアセット一覧にないため飛ばします。" % version)
            continue
        hashes = [objects[FACE % i]["hash"] for i in range(6)]
        same = next((entry for entry in entries if entry["hashes"] == hashes), None)
        if same is not None:
            aliases[version] = same["version"]
            linked.append("%s -> %s (同じ6面)" % (version, same["version"]))
        elif version in names:
            entries.append({"hashes": hashes, "download": "assets", "version": version, "name": names[version]})
            aliases[version] = version
            added.append("%s - %s" % (version, names[version]))
        else:
            missing.append(version)

    for line in linked:
        print("別名を追加: " + line)
    for line in added:
        print("新しいパノラマを追加: " + line)
    if missing:
        print("\n新しいパノラマですが、アップデート名がありません: " + ", ".join(missing))
        print("公式の更新情報で英語の名前を確認し、次のように再実行してください(何も書き込んでいません)。")
        print("  py -I tools/update_panoramas.py " + " ".join('--name "%s=Name"' % version for version in missing))
        return 1
    if not added and not linked:
        return 0
    if args.dry_run:
        print("\n--dry-run のため書き込んでいません。")
        return 0
    with open(args.file, "w", encoding="utf-8", newline="") as stream:
        stream.write(json.dumps(presets, indent=2, ensure_ascii=False))
    print("\n%s を更新しました。" % args.file)
    if added:
        print("公式画像の取得を確かめるには、次を実行します。")
        for line in added:
            print("  CLIENTFEATURES_VERIFY_PANORAMA=%s ./gradlew test --tests '*OfficialPanoramasTest' --offline" % line.split(" - ")[0])
    return 0


if __name__ == "__main__":
    sys.exit(main())
