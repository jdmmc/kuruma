// 言語。英語が既定で、選んだ言語は次のページにも持ち越す
const ja = () => document.documentElement.getAttribute('data-lang') === 'ja';

function applyLang(lang) {
  const root = document.documentElement;
  root.setAttribute('data-lang', lang);
  root.lang = lang;
  document.title = document.body.dataset[lang === 'ja' ? 'titleJa' : 'titleEn'] || document.title;
  document.querySelectorAll('img[data-alt-ja]').forEach(img => {
    if (!img.dataset.altEn) img.dataset.altEn = img.alt;
    img.alt = lang === 'ja' ? img.dataset.altJa : img.dataset.altEn;
  });
  try { localStorage.setItem('kuruma-lang', lang); } catch (e) {}
  if (typeof charts === 'function') charts();
}

// トルク曲線。KurumaMod の CarSpec#torqueAt と同じ式（最大トルク回転数を頂点にした放物線）
function torqueAt(c, rpm) {
  const x = c.rp / c.rt;
  const f = Math.min(0.9, Math.max(0.1, 1 / ((x - 1) * (3 * x - 1))));
  const o = (rpm - c.rt) / c.rt;
  return Math.max(0, c.tq * (1 - f * o * o));
}

function drawChart(el) {
  const c = { tq: +el.dataset.tq, rt: +el.dataset.rt, rp: +el.dataset.rp, red: +el.dataset.red, idle: 800 };
  const W = 720, H = 380, L = 56, R = 64, T = 24, B = 44;
  const xMax = Math.ceil((c.red + 500) / 1000) * 1000;
  const pts = [];
  let peakP = { v: 0, r: 0 };
  for (let r = c.idle; r <= c.red; r += 25) {
    const t = torqueAt(c, r), p = t * r * 2 * Math.PI / 60 / 735.5;
    pts.push([r, t, p]);
    if (p > peakP.v) peakP = { v: p, r };
  }
  const tMax = Math.ceil(c.tq * 1.25 / 100) * 100;
  const pMax = Math.ceil(peakP.v * 1.25 / 50) * 50;
  const X = r => L + (W - L - R) * r / xMax;
  const Yt = t => H - B - (H - T - B) * t / tMax;
  const Yp = p => H - B - (H - T - B) * p / pMax;
  const line = (fn) => pts.map((p, i) => `${i ? 'L' : 'M'}${X(p[0]).toFixed(1)},${fn(p).toFixed(1)}`).join('');

  let g = '';
  g += `<rect class="red" x="${X(c.red)}" y="${T}" width="${X(xMax) - X(c.red)}" height="${H - T - B}"/>`;
  for (let i = 0; i <= 4; i++) {
    const y = T + (H - T - B) * i / 4;
    g += `<line class="ax" x1="${L}" x2="${W - R}" y1="${y}" y2="${y}"/>`;
    g += `<text x="${L - 10}" y="${y + 4}" text-anchor="end">${Math.round(tMax * (4 - i) / 4)}</text>`;
    g += `<text x="${W - R + 10}" y="${y + 4}">${Math.round(pMax * (4 - i) / 4)}</text>`;
  }
  for (let r = 0; r <= xMax; r += 1000) {
    g += `<text x="${X(r)}" y="${H - B + 22}" text-anchor="middle">${r / 1000}</text>`;
  }
  g += `<text x="${(L + W - R) / 2}" y="${H - 4}" text-anchor="middle">${ja() ? 'エンジン回転数 ×1000 rpm' : 'Engine speed ×1000 rpm'}</text>`;
  g += `<text x="${L - 10}" y="${T - 10}" text-anchor="end">N·m</text>`;
  g += `<text x="${W - R + 10}" y="${T - 10}">PS</text>`;
  g += `<path class="pw" d="${line(p => Yp(p[2]))}"/>`;
  g += `<path class="tq" d="${line(p => Yt(p[1]))}"/>`;
  g += `<circle class="dot" cx="${X(c.rt)}" cy="${Yt(c.tq)}" r="5"/>`;
  g += `<text class="lbl" x="${X(c.rt)}" y="${Yt(c.tq) - 14}" text-anchor="middle">${c.tq} N·m</text>`;
  g += `<circle class="dot" cx="${X(peakP.r)}" cy="${Yp(peakP.v)}" r="5"/>`;
  g += `<text class="lbl" x="${X(peakP.r)}" y="${Yp(peakP.v) - 14}" text-anchor="middle">${Math.round(peakP.v)} PS</text>`;
  g += `<text x="${(X(c.red) + X(xMax)) / 2}" y="${T + 18}" text-anchor="middle">${ja() ? 'レッドゾーン' : 'Redline'}</text>`;

  el.querySelector('svg').innerHTML = g;
}
const charts = () => document.querySelectorAll('.chart[data-tq]').forEach(drawChart);

// モデルの絞り込み（トップ）
document.querySelectorAll('.filters button').forEach(b => b.addEventListener('click', () => {
  document.querySelectorAll('.filters button').forEach(x => x.setAttribute('aria-pressed', String(x === b)));
  const f = b.dataset.filter;
  document.querySelectorAll('.model').forEach(m => { m.hidden = f !== 'all' && !m.dataset.kind.split(' ').includes(f); });
}));



applyLang(ja() ? 'ja' : 'en');
const toggle = document.getElementById('lang-toggle');
if (toggle) toggle.addEventListener('click', () => applyLang(ja() ? 'en' : 'ja'));

// 狭い画面のメニュー。ボタンで開き、リンクを押すか Esc か外を押すと閉じる
const bar = document.querySelector('.bar');
const menuBtn = bar && bar.querySelector('.menu-btn');
if (menuBtn) {
  const setOpen = open => { bar.classList.toggle('open', open); menuBtn.setAttribute('aria-expanded', String(open)); };
  menuBtn.addEventListener('click', e => { e.stopPropagation(); setOpen(!bar.classList.contains('open')); });
  bar.querySelectorAll('.menu-links a').forEach(a => a.addEventListener('click', () => setOpen(false)));
  document.addEventListener('keydown', e => { if (e.key === 'Escape') setOpen(false); });
  document.addEventListener('click', e => { if (!bar.contains(e.target)) setOpen(false); });
}

// スクロールしたらヘッダーに黒い帯を敷く（写真の上では透明）
if (bar) {
  const onScroll = () => bar.classList.toggle('scrolled', window.scrollY > 8);
  window.addEventListener('scroll', onScroll, { passive: true });
  onScroll();
}

// ダウンロードのモーダル。#download へのリンクで開き、版とローダーを選んで落とす
const dlModal = document.getElementById('dl-modal');
if (dlModal && dlModal.showModal) {
  const builds = JSON.parse(dlModal.dataset.builds);
  const mcSel = dlModal.querySelector('#dl-mc'), loaderSel = dlModal.querySelector('#dl-loader');
  const need = dlModal.querySelector('#dl-need'), go = dlModal.querySelector('#dl-go');
  const picked = () => builds.find(b => b.mc === mcSel.value && b.loader === loaderSel.value);
  const show = () => {
    const b = picked();
    need.textContent = `${b.label} ${ja() ? b.ja : b.en} · ${b.size}`;
    go.href = 'dl/' + b.file;
    go.setAttribute('download', '');
  };
  const fillLoaders = () => {
    const keep = loaderSel.value;
    loaderSel.innerHTML = '';
    builds.filter(b => b.mc === mcSel.value).forEach(b => loaderSel.add(new Option(b.label, b.loader)));
    if ([...loaderSel.options].some(o => o.value === keep)) loaderSel.value = keep;
    show();
  };
  [...new Set(builds.map(b => b.mc))].forEach(mc => mcSel.add(new Option(mc, mc)));
  try {
    const last = JSON.parse(localStorage.getItem('kuruma-dl') || 'null');
    if (last && builds.some(b => b.mc === last.mc)) { mcSel.value = last.mc; fillLoaders(); loaderSel.value = last.loader; }
  } catch (e) {}
  fillLoaders();
  mcSel.addEventListener('change', fillLoaders);
  loaderSel.addEventListener('change', show);
  // 落としたあと（直接でも、CurseForge・Modrinth を開いたあとでも）は、同じモーダルの中でお礼と Ko-fi の案内に替える
  const ask = dlModal.querySelector('.dl-ask'), thanks = dlModal.querySelector('.dl-thanks');
  const thanksFile = dlModal.querySelector('#dl-thanks-file'), thanksVia = dlModal.querySelector('#dl-thanks-via');
  const retryRow = dlModal.querySelector('#dl-thanks-retry-row'), retry = dlModal.querySelector('#dl-thanks-retry');
  const showThanks = via => {
    thanksFile.hidden = !!via; retryRow.hidden = !!via; thanksVia.hidden = !via;
    if (via) thanksVia.querySelectorAll('b').forEach(b => { b.textContent = via === 'curseforge' ? 'CurseForge' : 'Modrinth'; });
    else { const b = picked(); retry.href = 'dl/' + b.file; retry.textContent = b.file; }
    ask.hidden = true; thanks.hidden = false;
  };
  go.addEventListener('click', () => {
    try { localStorage.setItem('kuruma-dl', JSON.stringify({ mc: mcSel.value, loader: loaderSel.value })); } catch (e) {}
    setTimeout(() => showThanks(null), 0);
  });
  const open = e => { e.preventDefault(); if (bar) bar.classList.remove('open'); ask.hidden = false; thanks.hidden = true; show(); dlModal.showModal(); };
  document.querySelectorAll('a[href$="#download"]:not([data-table]):not(#dl-go)').forEach(a => a.addEventListener('click', open));
  // 表の jar のリンクは、その版とローダーを選んだ状態で開く
  document.querySelectorAll('a[data-dl-mc]').forEach(a => a.addEventListener('click', e => {
    mcSel.value = a.dataset.dlMc;
    fillLoaders();
    loaderSel.value = a.dataset.dlLoader;
    open(e);
  }));
  // CurseForge・Modrinth は新しいタブで開き（リンクそのものの動き）、こちらはお礼に替える
  dlModal.querySelectorAll('a[data-via]').forEach(a => a.addEventListener('click', () => {
    setTimeout(() => showThanks(a.dataset.via), 0);
  }));
  // 外の暗いところを押したら閉じる。余白も dialog 自身なので、押した場所が枠の外かで見分ける
  dlModal.addEventListener('mousedown', e => {
    const r = dlModal.getBoundingClientRect();
    if (e.target === dlModal && (e.clientX < r.left || e.clientX > r.right || e.clientY < r.top || e.clientY > r.bottom)) dlModal.close();
  });
  if (toggle) toggle.addEventListener('click', show);
}

// 配布ワールドとアドオンのモーダル。ダウンロードのボタンで開き、前提（Roads・対応する版）を見せてから落とさせる（スクリプトが無ければボタンがそのまま落とす）
document.querySelectorAll('a[data-world-modal]').forEach(a => {
  const modal = document.getElementById(a.dataset.worldModal);
  if (!modal || !modal.showModal) return;
  const ask = modal.querySelector('.world-ask'), thanks = modal.querySelector('.world-thanks');
  a.addEventListener('click', e => { e.preventDefault(); ask.hidden = false; thanks.hidden = true; modal.showModal(); });
  // ダウンロードを押したら（落とすのはリンクそのものの動き）、お礼と Ko-fi の案内に替える
  modal.querySelector('a[data-world-go]').addEventListener('click', () => { setTimeout(() => { ask.hidden = true; thanks.hidden = false; }, 0); });
  modal.addEventListener('mousedown', e => {
    const r = modal.getBoundingClientRect();
    if (e.target === modal && (e.clientX < r.left || e.clientX > r.right || e.clientY < r.top || e.clientY > r.bottom)) modal.close();
  });
});

// お礼のページ。?file= なら渡された jar を落とす（一覧に無い名前は相手にしない）。?via= なら開いたサイトの案内に替える
const thanksFile = document.getElementById('thanks-file');
if (thanksFile) {
  const query = new URLSearchParams(location.search);
  const file = query.get('file'), via = query.get('via');
  const viaText = document.getElementById('thanks-via'), viaUrl = via && viaText.dataset[via];
  const retry = document.getElementById('thanks-retry'), reopen = document.getElementById('thanks-open');
  if (viaUrl) {
    viaText.querySelectorAll('b').forEach(b => { b.textContent = via === 'curseforge' ? 'CurseForge' : 'Modrinth'; });
    reopen.href = viaUrl;
    thanksFile.remove();
    retry.remove();
  } else {
    viaText.remove();
    reopen.remove();
    if (file && JSON.parse(thanksFile.dataset.files).includes(file)) {
      retry.href = 'dl/' + file;
      document.getElementById('thanks-name').textContent = file;
      retry.setAttribute('download', '');
      const start = document.createElement('a');
      start.href = retry.href;
      start.download = '';
      document.body.appendChild(start);
      start.click();
      start.remove();
    }
  }
}

// ヒーローの背景の動画。通信量を抑える設定・動きを減らす設定のときは読み込まず、静止画（poster）のままにする。
// 狭い画面には小さいほうのファイルを渡す。
(function () {
  var v = document.querySelector('.hero video.bg[data-src]');
  if (!v) return;
  var c = navigator.connection;
  if (c && c.saveData) return;
  if (window.matchMedia('(prefers-reduced-motion: reduce)').matches) return;
  var small = window.matchMedia('(max-width: 760px)').matches;
  v.src = (small && v.dataset.srcS) || v.dataset.src;
  v.muted = true;
  var p = v.play();
  if (p && p.catch) p.catch(function () {});
})();
