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

    // 旧的实现直接把容器 innerHTML 塞进阅读视图，遇到表格排版 / 多列 CSS 的站点，
    // 正文就会缩在左边一列里。这里改成「按块拍平」：只保留段落级元素，按文档顺序
    // 排成一列，既不会继承原站布局，也不会把导航、表格框带进来。
    function __ksn_inline(el) {
      var c = el.cloneNode(true);
      // 块级元素嵌套说明这个节点其实是容器，交给它自己的子节点处理
      if (c.querySelector('div,section,article,table,tr,td,th,ul,ol,form,p,h1,h2,h3,h4,h5,h6,li,blockquote,pre,figure')) {
        return null;
      }
      var all = c.querySelectorAll('*');
      for (var i = 0; i < all.length; i++) {
        var e = all[i];
        var keep = {};
        if (e.tagName === 'IMG') {
          var s = e.getAttribute('src') || '';
          if (!s || s.indexOf('data:') === 0) { e.parentNode.removeChild(e); continue; }
          keep.src = __ksn_abs(s);
          keep.alt = e.getAttribute('alt') || '';
        } else if (e.tagName === 'A') {
          var h = e.getAttribute('href') || '';
          if (h && h.indexOf('javascript:') !== 0) keep.href = __ksn_abs(h);
          else { e.removeAttribute('href'); }
        }
        var names = [];
        for (var k = 0; k < e.attributes.length; k++) names.push(e.attributes[k].name);
        for (var j = 0; j < names.length; j++) e.removeAttribute(names[j]);
        for (var key in keep) e.setAttribute(key, keep[key]);
      }
      return c.innerHTML.trim();
    }

    var out = [];
    var lastText = '';
    var nodes = root.querySelectorAll('p,h1,h2,h3,h4,h5,h6,li,blockquote,pre,figcaption,img,div');
    for (var n = 0; n < nodes.length; n++) {
      var el = nodes[n];
      var tag = el.tagName;

      if (tag === 'IMG') {
        var src0 = el.getAttribute('src') || '';
        if (!src0 || src0.indexOf('data:') === 0) continue;
        var w0 = el.naturalWidth || el.width || 0;
        var h0 = el.naturalHeight || el.height || 0;
        if (w0 && w0 < 160) continue;
        if (h0 && h0 < 80) continue;
        out.push('<img src="' + __ksn_abs(src0) + '" alt="' +
                 (el.getAttribute('alt') || '').replace(/"/g, '&quot;') + '">');
        continue;
      }

      var txt = (el.textContent || '').replace(/\s+/g, ' ').trim();
      if (!txt) continue;
      if (el.querySelector('p,div,section,article') && tag === 'DIV') continue;
      if (tag === 'DIV') {
        // 中文站点常用 div 冒充段落：只有纯文本 div 才当成段落
        if (txt.length < 40) continue;
        if (el.children.length > 3) continue;
      }
      if ((tag === 'P' || tag === 'LI') && txt.length < 12) continue;
      if (txt === lastText) continue;
      // 纯链接段落（导航、相关阅读）直接丢掉
      var links = el.getElementsByTagName('a');
      var linkLen = 0;
      for (var a = 0; a < links.length; a++) linkLen += (links[a].textContent || '').length;
      if (txt.length < 120 && linkLen > txt.length * 0.6) continue;

      var html = __ksn_inline(el);
      if (html == null) continue;
      if (!html) continue;
      lastText = txt;

      if (tag === 'DIV') html = '<p>' + html + '</p>';
      else if (tag === 'IMG') { /* 已处理 */ }
      else html = '<' + tag.toLowerCase() + '>' + html + '</' + tag.toLowerCase() + '>';
      out.push(html);
      if (out.length > 400) break;
    }

    var html = out.join('\n');
    var text = __ksn_text(root);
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
