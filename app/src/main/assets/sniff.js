/* 资源嗅探：扫描当前页面的图片 / 音视频 / 直链文件 */

function __ksn_abs(u) {
  try { return new URL(u, location.href).href; } catch (e) { return ''; }
}

function __ksn_scan(o) {
  o = o || {};
  var minW = o.minW || 0, minH = o.minH || 0;
  var seen = {}, out = [];

  function add(url, kind, w, h, extra) {
    if (!url) return;
    if (url.indexOf('data:') === 0 && url.length < 512) return;
    if (url.indexOf('blob:') === 0) return;
    if (seen[url]) return;
    seen[url] = 1;
    out.push({ u: url, k: kind, w: w || 0, h: h || 0, x: extra || '' });
  }

  var imgs = document.images || [];
  for (var i = 0; i < imgs.length; i++) {
    var im = imgs[i];
    var w = im.naturalWidth || im.width || 0;
    var h = im.naturalHeight || im.height || 0;
    if (w && minW && w < minW) continue;
    if (h && minH && h < minH) continue;
    add(__ksn_abs(im.currentSrc || im.src), 'image', w, h, im.alt || '');
  }

  var srcs = document.querySelectorAll('picture source[srcset], source[srcset]');
  for (var j = 0; j < srcs.length; j++) {
    var ss = srcs[j].getAttribute('srcset');
    if (!ss) continue;
    var parts = ss.split(',');
    for (var p = 0; p < parts.length; p++) {
      var u = parts[p].trim().split(/\s+/)[0];
      if (u) add(__ksn_abs(u), 'image', 0, 0, '');
    }
  }

  var med = document.querySelectorAll('video, audio');
  for (var m = 0; m < med.length; m++) {
    var el = med[m];
    var k = el.tagName.toLowerCase();
    add(__ksn_abs(el.currentSrc || el.getAttribute('src') || ''), k,
        el.videoWidth || 0, el.videoHeight || 0, '');
    var cs = el.querySelectorAll('source');
    for (var c = 0; c < cs.length; c++) {
      add(__ksn_abs(cs[c].getAttribute('src') || ''), k, 0, 0, '');
    }
  }

  try {
    var nodes = document.querySelectorAll('div,span,a,li,section,header,figure,article');
    var lim = Math.min(nodes.length, 5000);
    for (var b = 0; b < lim; b++) {
      var bg = getComputedStyle(nodes[b]).backgroundImage;
      if (bg && bg !== 'none' && bg.indexOf('url(') >= 0) {
        var mm = bg.match(/url\(["']?(.*?)["']?\)/);
        if (mm && mm[1]) add(__ksn_abs(mm[1]), 'image', 0, 0, 'bg');
      }
    }
  } catch (e) {}

  var exts = /\.(pdf|zip|rar|7z|apk|docx?|xlsx?|pptx?|epub|mobi|azw3?|mp3|mp4|m4a|flac|wav|ogg|webm|mkv|mov|avi|torrent|dmg|exe|iso)(\?|#|$)/i;
  var links = document.querySelectorAll('a[href]');
  for (var l = 0; l < links.length; l++) {
    var href = links[l].href || '';
    if (exts.test(href)) {
      add(href, href.split('?')[0].split('.').pop().toLowerCase(), 0, 0,
          (links[l].textContent || '').trim().slice(0, 60));
    }
  }

  return JSON.stringify({ url: location.href, title: document.title || '', items: out });
}

/* ---------- 阅读模式 ---------- */

function __ksn_text(node) {
  var out = '';
  var block = { P: 1, DIV: 1, BR: 1, LI: 1, H1: 1, H2: 1, H3: 1, H4: 1, H5: 1, H6: 1,
                TR: 1, SECTION: 1, ARTICLE: 1, BLOCKQUOTE: 1, PRE: 1, FIGCAPTION: 1 };
  var walk = function (n) {
    for (var i = 0; i < n.childNodes.length; i++) {
      var c = n.childNodes[i];
      if (c.nodeType === 3) out += c.nodeValue;
      else if (c.nodeType === 1) {
        var t = c.tagName;
        if (t === 'SCRIPT' || t === 'STYLE' || t === 'NOSCRIPT') continue;
        var b = block[t];
        if (b) out += '\n';
        walk(c);
        if (b) out += '\n';
      }
    }
  };
  walk(node);
  return out.replace(/[ \t\u00a0]+/g, ' ').replace(/\n{3,}/g, '\n\n').trim();
}

function __ksn_reader() {
  try {
    var doc = document.cloneNode(true);
    var strip = doc.querySelectorAll(
      'script,style,noscript,iframe,svg,canvas,form,button,select,input,nav,header,footer,aside,' +
      '[role=navigation],[aria-hidden=true],.ad,.ads,.advert,.advertisement,.comment,.comments,' +
      '.sidebar,.side-bar,.share,.social,.related,.toolbar,.breadcrumb,.nav,.menu,.footer,.header,.modal,.popup'
    );
    for (var i = 0; i < strip.length; i++) {
      if (strip[i].parentNode) strip[i].parentNode.removeChild(strip[i]);
    }

    var cands = doc.querySelectorAll('article, main, [role=main], div, section, td');
    var best = null, bestScore = 0;
    for (var c = 0; c < cands.length; c++) {
      var el = cands[c];
      var ps = el.getElementsByTagName('p');
      if (ps.length < 2) continue;
      var len = 0;
      for (var p = 0; p < ps.length; p++) len += (ps[p].textContent || '').trim().length;
      if (len < 220) continue;
      var as = el.getElementsByTagName('a');
      var linkLen = 0;
      for (var a = 0; a < as.length; a++) linkLen += (as[a].textContent || '').length;
      var density = linkLen / (len + linkLen + 1);
      var divs = el.getElementsByTagName('div').length;
      var score = len * (1 - density * 1.6) / (1 + Math.log(1 + divs) * 0.12);
      if (el.tagName === 'ARTICLE') score *= 1.5;
      if (el.tagName === 'MAIN') score *= 1.2;
      if (score > bestScore) { bestScore = score; best = el; }
    }

    var root = best || doc.body;
    if (!root) return JSON.stringify({ ok: false });

    var all = root.querySelectorAll('*');
    for (var n = 0; n < all.length; n++) {
      var e = all[n];
      var tag = e.tagName;
      if (tag === 'SCRIPT' || tag === 'STYLE' || tag === 'NOSCRIPT') { e.remove(); n--; continue; }
      var attrs = [];
      for (var k = 0; k < e.attributes.length; k++) attrs.push(e.attributes[k].name);
      for (var k2 = 0; k2 < attrs.length; k2++) {
        var an = attrs[k2];
        if (an === 'href' || an === 'src' || an === 'alt' || an === 'title' ||
            an === 'colspan' || an === 'rowspan') continue;
        e.removeAttribute(an);
      }
      if (tag === 'IMG') {
        var src = e.getAttribute('src') || '';
        if (src && src.indexOf('data:') !== 0) e.setAttribute('src', __ksn_abs(src));
        else e.remove();
      }
      if (tag === 'A') {
        var h = e.getAttribute('href') || '';
        if (h) e.setAttribute('href', __ksn_abs(h));
      }
    }

    // Rebuild the article from semantic blocks. This drops source-site grid,
    // float and multi-column wrappers while preserving text, links and images.
    var normalized = document.createElement('div');
    var blockTags = {
      P:1,H1:1,H2:1,H3:1,H4:1,H5:1,H6:1,UL:1,OL:1,LI:1,
      BLOCKQUOTE:1,PRE:1,FIGURE:1,IMG:1,TABLE:1,HR:1,DL:1,DT:1,DD:1
    };
    function appendBlocks(parent, source) {
      for (var child = source.firstChild; child; child = child.nextSibling) {
        if (child.nodeType === 3) {
          if ((child.nodeValue || '').trim()) parent.appendChild(doc.createTextNode(child.nodeValue));
          continue;
        }
        if (child.nodeType !== 1) continue;
        var tag = child.tagName;
        if (blockTags[tag]) {
          parent.appendChild(child.cloneNode(true));
        } else {
          appendBlocks(parent, child);
        }
      }
    }
    appendBlocks(normalized, root);
    var html = normalized.innerHTML || '';
    var text = __ksn_text(normalized);
    var title = (document.title || '').trim();
    var h1 = doc.querySelector('h1');
    if (h1 && (h1.textContent || '').trim().length > 6) title = (h1.textContent || '').trim();

    return JSON.stringify({
      ok: true,
      title: title,
      url: location.href,
      html: html,
      text: text,
      words: text.length
    });
  } catch (e) {
    return JSON.stringify({ ok: false, err: String(e) });
  }
}

/* ---------- 正文纯文本（给导出用） ---------- */

function __ksn_article_text() {
  var r = JSON.parse(__ksn_reader());
  return JSON.stringify({ title: r.title || document.title, text: r.text || '', url: location.href });
}
