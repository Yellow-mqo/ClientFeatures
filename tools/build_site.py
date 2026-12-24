"""USAGE.mdとdocs/usage/から、説明書のサイト(静的なHTML)をbuild/site/へ作ります。

使い方: py -X utf8 -I tools/build_site.py
文章は元のMarkdownだけを直し、作ったHTMLは直接編集しません。公開しない文書(仕様・更新履歴など)へのリンクを含む文は、サイトでは省きます。
"""
import html
import json
import pathlib
import re
import shutil
import struct

ROOT = pathlib.Path(__file__).resolve().parent.parent
OUT = ROOT / 'build' / 'site'
ASSETS = ROOT / 'tools' / 'site'
# 目次の並び(ファイル名、目次に出す名前)です。Rail MapはXaero Toolsの下に字下げして出します。
PAGES = [
    ('index', 'はじめに'), ('settings', '設定画面'), ('camera', 'Camera'), ('chat-layout', 'Chat Layout'), ('dawncanvas', 'DawnCanvas'),
    ('keyboard', 'Keyboard'), ('mini-f3', 'Mini F3'), ('minecraft-fixes', 'Minecraft Fixes'), ('rtm-tools', 'RTM Tools'),
    ('titlecanvas', 'TitleCanvas'), ('utilities', 'Utilities'), ('xaero-tools', 'Xaero Tools'), ('rail-map', 'Rail Map'),
    ('troubleshooting', '困ったとき・保存先'),
]
NAMES = dict(PAGES)


def slug(text):
    """GitHubと同じ決まりで、見出しからリンク先の名前を作ります。"""
    text = re.sub(r'\[([^\]]*)\]\([^)]*\)', r'\1', text).replace('`', '').strip().lower()
    return re.sub(r'[^\w\- ]', '', text).replace(' ', '-')


def target(link):
    """文書へのリンクを、サイトの中のリンクに直します。サイトにない文書ならNoneです。"""
    if link.startswith(('http://', 'https://', '#')):
        return link
    path, _, anchor = link.partition('#')
    name = pathlib.PurePosixPath(path).name
    if name == 'USAGE.md':
        page = 'index'
    elif name.endswith('.md') and name[:-3] in NAMES and '/spec/' not in path:
        page = name[:-3]
    else:
        return None
    return page + '.html' + ('#' + anchor if anchor else '')


def drop_private(text):
    """サイトにない文書へのリンクや、ビルドした人向けの説明を含む文を省きます。"""
    def private(sentence):
        return 'build/libs' in sentence or any(target(link) is None for link in re.findall(r'\]\(([^)\s]+)\)', sentence))
    return ''.join(s for s in re.findall(r'[^。]*。|[^。]+$', text) if not private(s))


def inline(text):
    codes = []

    def keep(match):
        codes.append('<code>' + html.escape(match[1], quote=False) + '</code>')
        return '\0%d\0' % (len(codes) - 1)

    text = html.escape(re.sub(r'`([^`]+)`', keep, text), quote=False)

    def link(match):
        url = target(html.unescape(match[2]))
        extra = ' target="_blank" rel="noopener"' if url.startswith('http') else ''
        return '<a href="%s"%s>%s</a>' % (html.escape(url), extra, match[1])

    text = re.sub(r'\[([^\]]+)\]\(([^)\s]+)\)', link, text)
    text = re.sub(r'\*\*(.+?)\*\*', r'<strong>\1</strong>', text)
    return re.sub('\0(\\d+)\0', lambda m: codes[int(m[1])], text)


ITEM = re.compile(r'( *)(-|\d+\.) (.*)')


def listing(lines, i):
    """箇条書きをHTMLにします。字下げした行は、前の項目の中の箇条書きです。"""
    first = ITEM.match(lines[i])
    depth, tag = len(first[1]), 'ul' if first[2] == '-' else 'ol'
    out = ['<%s>' % tag]
    while i < len(lines) and (item := ITEM.match(lines[i])) and len(item[1]) == depth and (item[2] == '-') == (tag == 'ul'):
        text, i, inner = drop_private(item[3]), i + 1, ''
        if i < len(lines) and (child := ITEM.match(lines[i])) and len(child[1]) > depth:
            inner, i = listing(lines, i)
        # 「項目: 説明」の形は、項目を太字にして探しやすくします。
        label = re.match(r'([^。`\[(（]{1,24}?): (.+)', text) if tag == 'ul' else None
        body = '<strong>%s</strong>: %s' % (inline(label[1]), inline(label[2])) if label else inline(text)
        out.append('<li>%s%s</li>' % (body, inner))
    return ''.join(out) + '</%s>' % tag, i


def size(path):
    """PNGかJPEGの幅と高さを読みます。読み込み中に文章の位置がずれないよう、HTMLに書いておくためです。"""
    data = path.read_bytes()
    if data[:8] == b'\x89PNG\r\n\x1a\n':
        return struct.unpack('>II', data[16:24])
    at = 2
    while data[at] == 0xFF:
        if data[at + 1] in (0xC0, 0xC1, 0xC2):
            height, width = struct.unpack('>HH', data[at + 5:at + 9])
            return width, height
        at += 2 + struct.unpack('>H', data[at + 2:at + 4])[0]
    raise SystemExit('大きさを読めない画像です: %s' % path)


def figure(alt, path):
    """画像1枚の行をHTMLにします。押すと元の大きさで開きます。"""
    width, height = size(path)
    url = 'images/' + path.name
    return '<figure><a href="%s"><img src="%s" width="%d" height="%d" alt="%s" loading="lazy"></a><figcaption>%s</figcaption></figure>' % (
        url, url, width, height, html.escape(alt), inline(alt))


def cells(line):
    return [c.strip() for c in line.strip().strip('|').split('|')]


def convert(source, folder, images):
    """Markdownを、題・本文のHTML・見出しの一覧・検索用の文章にします。対応するのは、この文書で使う書き方だけです。"""
    lines, out, heads, index = source.split('\n'), [], [], []
    title, i = '', 0
    while i < len(lines):
        line = lines[i]
        if not line.strip():
            i += 1
            continue
        start = i
        if head := re.match(r'(#+) (.*)', line):
            level, text = len(head[1]), head[2]
            i += 1
            if level == 1:
                title = text
                index.append(['', text, ''])
                continue
            anchor = slug(text)
            heads.append((level, anchor, text))
            index.append([anchor, text, ''])
            out.append('<h%d id="%s">%s<a class="anchor" href="#%s" aria-label="この見出しへのリンク">#</a></h%d>' % (level, anchor, inline(text), anchor, level))
            continue
        if image := re.fullmatch(r'!\[([^\]]+)\]\(([^)\s]+)\)', line):
            path = (folder / image[2]).resolve()
            images.add(path)
            out.append(figure(image[1], path))
            index[-1][2] += image[1] + ' '
            i += 1
            continue
        if line.startswith('|'):
            while i < len(lines) and lines[i].startswith('|'):
                i += 1
            rows = [cells(x) for x in lines[start:i]]
            names = rows[0]
            body = ''.join('<tr>' + ''.join('<td data-label="%s">%s</td>' % (html.escape(n), inline(c)) for n, c in zip(names, row)) + '</tr>' for row in rows[2:])
            out.append('<div class="table"><table><thead><tr>%s</tr></thead><tbody>%s</tbody></table></div>' % (''.join('<th>%s</th>' % inline(c) for c in names), body))
        elif ITEM.match(line):
            block, i = listing(lines, i)
            out.append(block)
        else:
            i += 1
            text = drop_private(line)
            if text and not text.startswith('[使い方の目次へ戻る]'):
                out.append('<p>%s</p>' % inline(text))
        plain = re.sub(r'\[([^\]]*)\]\([^)]*\)', r'\1', ' '.join(drop_private(x) for x in lines[start:i]))
        index[-1][2] += re.sub(r'[`*|]|---', ' ', plain) + ' '
    return title, '\n'.join(out), heads, index


def page(name, title, body, heads, version):
    nav = ''.join('<li%s><a href="%s.html"%s>%s</a></li>' % (' class="sub"' if n == 'rail-map' else '', n, ' aria-current="page"' if n == name else '', t) for n, t in PAGES)
    toc = ''.join('<li class="l%d"><a href="#%s">%s</a></li>' % (l, a, inline(t)) for l, a, t in heads)
    toc = '<nav class="toc" aria-label="このページの見出し"><p>このページ</p><ul>%s</ul></nav>' % toc if len(heads) > 1 else ''
    if toc:
        # 本文の先頭(最初の見出しの前)にも同じ目次を置き、画面の幅によらず使えるようにします。
        contents = toc.replace('<nav class="toc" aria-label="このページの見出し"><p>このページ</p>', '<nav class="contents" id="contents" aria-label="このページの目次"><p>このページの目次</p>')
        body = body.replace('<h2 ', contents + '\n<h2 ', 1)
    back = '<a class="back" href="#contents">↑ 目次に戻る</a>' if toc else ''
    order = [n for n, _ in PAGES]
    at = order.index(name)
    turn = ''.join('<a class="%s" href="%s.html"><span>%s</span>%s</a>' % (c, order[k], label, NAMES[order[k]])
                   for c, k, label in (('prev', at - 1, '前'), ('next', at + 1, '次')) if 0 <= k < len(order))
    banner = '<img class="banner" src="banner.jpg" width="1600" height="686" alt="Client Features">' if name == 'index' else ''
    feature, _, purpose = title.partition(': ')
    heading = '%s<small>%s</small>' % (inline(feature), inline(purpose)) if purpose else inline(title)
    return f'''<!DOCTYPE html>
<html lang="ja">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="robots" content="noindex, nofollow">
<meta name="color-scheme" content="light dark">
<title>{html.escape(NAMES[name])} - Client Featuresの使い方</title>
<link rel="stylesheet" href="style.css">
<script src="search.js" defer></script>
<script src="app.js" defer></script>
</head>
<body>
<a class="skip" href="#main">本文へ移動</a>
<header class="top">
<button id="menu" type="button" aria-expanded="false" aria-controls="side">ページ一覧</button>
<a class="brand" href="index.html">Client Features</a>
<div class="search" role="search"><input id="q" type="search" placeholder="説明書の中を検索" aria-label="説明書の中を検索" autocomplete="off"><ul id="hits" hidden></ul></div>
</header>
<div class="frame">
<aside id="side"><nav aria-label="ページ一覧"><ul>{nav}</ul></nav><p class="version">{version}に対応</p></aside>
<main id="main">
{banner}
<h1>{heading}</h1>
{body}
<nav class="turn" aria-label="前後のページ">{turn}</nav>
</main>
{toc}
</div>
{back}
</body>
</html>
'''


def main():
    version = re.search(r"^version = '([^']+)'", (ROOT / 'build.gradle').read_text(encoding='utf-8'), re.M)[1]
    built, index, images = {}, [], set()
    for name, label in PAGES:
        path = ROOT / 'USAGE.md' if name == 'index' else ROOT / 'docs' / 'usage' / (name + '.md')
        source = path.read_text(encoding='utf-8')
        if name == 'index':
            # 左の目次と同じ表は、サイトでは省きます。
            source = re.sub(r'## 目次\n.*?(?=\n## )', '', source, flags=re.S)
        title, body, heads, texts = convert(source, path.parent, images)
        built[name] = (title, body, heads)
        index += [[name, label, a, h, re.sub(r'\s+', ' ', t).strip()] for a, h, t in texts]
    missing = [p.stem for p in (ROOT / 'docs' / 'usage').glob('*.md') if p.stem not in NAMES]
    if missing:
        raise SystemExit('目次(PAGES)にないページがあります: ' + ', '.join(missing))
    anchors = {name: {a for _, a, _ in heads} for name, (_, _, heads) in built.items()}
    for name, (_, body, _) in built.items():
        for link in re.findall(r'href="([^"]+)"', body):
            if link.startswith(('http', 'images/')):
                continue
            to, _, anchor = link.partition('#')
            if anchor and anchor not in anchors[to[:-5] if to else name]:
                raise SystemExit('%s: 行き先のないリンクです: %s' % (name, link))
    shutil.rmtree(OUT, ignore_errors=True)
    (OUT / 'images').mkdir(parents=True)
    for image in images:
        shutil.copyfile(image, OUT / 'images' / image.name)
    for name, (title, body, heads) in built.items():
        (OUT / (name + '.html')).write_text(page(name, title, body, heads, version), encoding='utf-8', newline='\n')
    (OUT / 'search.js').write_text('window.PAGES=' + json.dumps(index, ensure_ascii=False, separators=(',', ':')) + ';\n', encoding='utf-8', newline='\n')
    for asset in ASSETS.iterdir():
        shutil.copyfile(asset, OUT / asset.name)
    print('%sページを%sへ書き出しました(%s)' % (len(built), OUT, version))


if __name__ == '__main__':
    main()
