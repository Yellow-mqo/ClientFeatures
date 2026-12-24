// ページ一覧の開閉、検索、目次に戻るボタン、今読んでいる見出しの表示です。
(() => {
  const menu = document.getElementById('menu'), root = document.documentElement;
  const toggle = open => { root.classList.toggle('menu-open', open); menu.setAttribute('aria-expanded', open); menu.textContent = open ? '閉じる' : 'ページ一覧'; };
  menu.addEventListener('click', () => toggle(!root.classList.contains('menu-open')));

  const input = document.getElementById('q'), hits = document.getElementById('hits');
  // 全角と半角、大文字と小文字、ひらがなとカタカナを区別しません。1文字ずつ直し、元の文章と位置を揃えます。
  const fold = text => Array.from(text, c => {
    const n = c.normalize('NFKC').toLowerCase(), one = n.length === c.length ? n : c;
    return one >= '\u3041' && one <= '\u3096' ? String.fromCharCode(one.charCodeAt(0) + 0x60) : one;
  }).join('');
  const entries = window.PAGES.map(([page, label, anchor, head, text]) => ({ page, label, anchor, head, text, foldedHead: fold(label + ' ' + head), foldedText: fold(text) }));

  const excerpt = (entry, word) => {
    const span = document.createElement('span'), at = entry.foldedText.indexOf(word);
    if (at < 0) { span.textContent = entry.text.slice(0, 70); return span; }
    const from = Math.max(0, at - 24), mark = document.createElement('mark');
    mark.textContent = entry.text.slice(at, at + word.length);
    span.append((from ? '…' : '') + entry.text.slice(from, at), mark, entry.text.slice(at + word.length, at + word.length + 50));
    return span;
  };
  const search = () => {
    const words = fold(input.value).split(/\s+/).filter(Boolean);
    hits.replaceChildren(); hits.hidden = !words.length;
    if (!words.length) return;
    const found = entries.filter(e => words.every(w => e.foldedHead.includes(w) || e.foldedText.includes(w)))
      .map(e => [words.filter(w => e.foldedHead.includes(w)).length, e]).sort((a, b) => b[0] - a[0]).slice(0, 20);
    for (const [, e] of found) {
      const item = document.createElement('li'), link = document.createElement('a'), title = document.createElement('b');
      link.href = e.page + '.html' + (e.anchor ? '#' + e.anchor : '');
      title.textContent = e.anchor ? e.label + ' › ' + e.head : e.label;
      link.append(title, excerpt(e, words.find(w => e.foldedText.includes(w)) || words[0]));
      link.addEventListener('click', () => { hits.hidden = true; });
      item.append(link); hits.append(item);
    }
    if (!found.length) {
      const item = document.createElement('li'), text = document.createElement('p');
      text.textContent = '見つかりませんでした。短い言葉か、機能の名前で試してください。'; item.append(text); hits.append(item);
    }
  };
  input.addEventListener('input', search);
  input.addEventListener('focus', search);
  document.addEventListener('click', e => { if (!e.target.closest('.search')) hits.hidden = true; });
  document.addEventListener('keydown', e => {
    if (e.key === 'Escape') { hits.hidden = true; toggle(false); }
    if ((e.key === 'ArrowDown' || e.key === 'ArrowUp') && !hits.hidden && e.target.closest('.search')) {
      const links = [...hits.querySelectorAll('a')], at = links.indexOf(document.activeElement) + (e.key === 'ArrowDown' ? 1 : -1);
      e.preventDefault(); (at < 0 ? input : links[Math.min(at, links.length - 1)])?.focus();
    }
    if (e.key === 'Enter' && e.target === input && !e.isComposing) hits.querySelector('a')?.click();
  });

  // 目次が画面の上へ隠れている間だけ、目次に戻るボタンを出します。
  const contents = document.getElementById('contents'), back = document.querySelector('.back');
  if (contents) new IntersectionObserver(([e]) => back.classList.toggle('show', !e.isIntersecting && e.boundingClientRect.top < 60), { rootMargin: '-60px 0px 0px' }).observe(contents);

  const toc = new Map([...document.querySelectorAll('.toc a')].map(a => [decodeURIComponent(a.hash.slice(1)), a]));
  const heads = [...document.querySelectorAll('main :is(h2, h3)[id]')];
  const follow = () => {
    let now = heads[0];
    for (const h of heads) if (h.getBoundingClientRect().top < 120) now = h;
    toc.forEach((a, id) => a.classList.toggle('here', now && id === now.id));
  };
  if (toc.size) { addEventListener('scroll', follow, { passive: true }); follow(); }
})();
