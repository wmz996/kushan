package com.kushan.ai

import org.json.JSONObject
import org.json.JSONTokener

/**
 * 阅读模式：不引入第三方库，用一段脚本把正文摘出来。
 *
 * 策略是「先找容器再退化成全文段落」：
 * 1. 优先 article / main / [role=main]，同分时取段落更多、链接密度更低的
 * 2. 都找不到就在 body 里按块级元素收集，跳过导航、页脚、侧栏、脚本
 *
 * 输出纯文本，原生 TextView 渲染，所以不会带样式、不会跑脚本。
 */
object Reader {

    data class Article(
        val ok: Boolean,
        val title: String,
        val site: String,
        val text: String,
        val url: String
    )

    val EMPTY = Article(false, "", "", "", "")

    fun script(): String = """
        (function(){
          try {
            var SKIP = 'nav,header,footer,aside,script,style,noscript,form,button,svg,[aria-hidden="true"],[role="navigation"],[role="banner"],[role="complementary"]';
            function visible(el){
              if (!el) return false;
              var s = window.getComputedStyle(el);
              if (!s) return true;
              if (s.display === 'none' || s.visibility === 'hidden' || s.opacity === '0') return false;
              var r = el.getBoundingClientRect();
              return r.width > 8 && r.height > 8;
            }
            function insideSkip(el, root){
              var node = el;
              while (node && node !== root) {
                if (node.matches && node.matches(SKIP)) return true;
                node = node.parentElement;
              }
              return false;
            }
            function blocks(root){
              var out = [], seen = {};
              var list = root.querySelectorAll('h1,h2,h3,h4,p,li,pre,blockquote,figcaption');
              for (var i = 0; i < list.length; i++) {
                var el = list[i];
                if (seen[el]) continue;
                seen[el] = 1;
                if (insideSkip(el, root)) continue;
                if (!visible(el)) continue;
                var t = (el.innerText || '').replace(/\s+\n/g, '\n').trim();
                if (!t || t.length < 2) continue;
                var tag = el.tagName;
                if (tag === 'H1') t = '# ' + t;
                else if (tag === 'H2') t = '## ' + t;
                else if (tag === 'H3' || tag === 'H4') t = '### ' + t;
                else if (tag === 'LI') t = '· ' + t;
                else if (tag === 'BLOCKQUOTE') t = '> ' + t;
                out.push(t);
              }
              return out;
            }
            function score(root){
              var ps = blocks(root);
              var text = ps.join('\n\n');
              var links = root.querySelectorAll('a').length || 0;
              var density = links / Math.max(1, text.length / 120);
              return { text: text, score: text.length * (1 / (1 + density)) };
            }
            var candidates = [document.querySelector('article'), document.querySelector('main'), document.querySelector('[role="main"]'), document.body];
            var best = null;
            for (var c = 0; c < candidates.length; c++) {
              var root = candidates[c];
              if (!root) continue;
              var r = score(root);
              if (!best || r.score > best.score) best = r;
              if (best && best.text.length > 1200) break;
            }
            var text = best ? best.text : '';
            if (!text) {
              return JSON.stringify({ ok: false, title: document.title || '', site: location.hostname, url: location.href, text: '' });
            }
            var meta = document.querySelector('meta[property="og:site_name"]');
            return JSON.stringify({
              ok: true,
              title: (document.querySelector('h1') && document.querySelector('h1').innerText) || document.title || '',
              site: (meta && meta.getAttribute('content')) || location.hostname,
              url: location.href,
              text: text.slice(0, 120000)
            });
          } catch (e) {
            return JSON.stringify({ ok: false, title: '', site: '', url: '', text: '' });
          }
        })();
    """.trimIndent()

    fun parse(raw: String?): Article {
        if (raw.isNullOrBlank() || raw == "null") return EMPTY
        val obj = unwrap(raw) ?: return EMPTY
        val text = obj.optString("text")
        if (text.isBlank()) return EMPTY
        return Article(
            ok = obj.optBoolean("ok", true),
            title = obj.optString("title").ifBlank { obj.optString("site") },
            site = obj.optString("site"),
            text = text,
            url = obj.optString("url")
        )
    }

    private fun unwrap(raw: String): JSONObject? {
        val first = try {
            JSONTokener(raw).nextValue()
        } catch (e: Exception) {
            return null
        }
        return when (first) {
            is JSONObject -> first
            is String -> try {
                (JSONTokener(first).nextValue() as? JSONObject)
            } catch (e: Exception) {
                null
            }
            else -> null
        }
    }
}
