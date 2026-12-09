/* 整页翻译：收集文本节点 -> 原生翻译 -> 回填 */

function __ksn_collect() {
  try {
    var skip = { SCRIPT: 1, STYLE: 1, NOSCRIPT: 1, TEXTAREA: 1, CODE: 1, PRE: 1, SVG: 1,
                 CANVAS: 1, IFRAME: 1, INPUT: 1, SELECT: 1, OPTION: 1 };
    var hasLetters = /[A-Za-z\u00C0-\u024F\u0400-\u04FF\u3040-\u30FF\uAC00-\uD7AF\u0600-\u06FF]/;
    window.__ksn_nodes = [];
    window.__ksn_orig = {};
    var out = [];
    var walker = document.createTreeWalker(
      document.body || document.documentElement, NodeFilter.SHOW_TEXT, null);
    var n;
    while ((n = walker.nextNode())) {
      var p = n.parentNode;
      if (!p || p.nodeType !== 1) continue;
      if (skip[p.tagName]) continue;
      if (p.closest) {
        var bad = p.closest('[translate="no"], .notranslate, code, pre, script, style');
        if (bad) continue;
      }
      var raw = n.nodeValue || '';
      var s = raw.trim();
      if (s.length < 2 || s.length > 1500) continue;
      if (!hasLetters.test(s)) continue;
      window.__ksn_nodes.push(n);
      window.__ksn_orig[out.length] = raw;
      out.push({ i: out.length, t: s });
      if (out.length >= 220) break;
    }
    return JSON.stringify(out);
  } catch (e) {
    return '[]';
  }
}

function __ksn_apply(arr) {
  try {
    for (var i = 0; i < arr.length; i++) {
      var it = arr[i];
      var n = window.__ksn_nodes && window.__ksn_nodes[it.i];
      if (!n) continue;
      var old = n.nodeValue || '';
      var lead = (old.match(/^\s*/) || [''])[0];
      var tail = (old.match(/\s*$/) || [''])[0];
      n.nodeValue = lead + it.t + tail;
    }
    return 'ok';
  } catch (e) {
    return 'err';
  }
}

function __ksn_restore() {
  try {
    var o = window.__ksn_orig || {};
    for (var k in o) {
      var n = window.__ksn_nodes && window.__ksn_nodes[k];
      if (n) n.nodeValue = o[k];
    }
    return 'ok';
  } catch (e) {
    return 'err';
  }
}
