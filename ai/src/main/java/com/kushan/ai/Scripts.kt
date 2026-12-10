package com.kushan.ai

import org.json.JSONArray
import org.json.JSONObject

/**
 * 注入页面的脚本生成器。选择器全部以 JSON 数组传入，避免拼接引号出错。
 * 文本统一用 JSONObject.quote 转义，杜绝中文引号/换行导致的语法错误。
 */
object Scripts {

    private fun selectors(list: List<String>): String {
        val array = JSONArray()
        list.forEach { array.put(it) }
        return array.toString()
    }

    private fun quoted(text: String): String = try {
        JSONObject.quote(text)
    } catch (e: Exception) {
        "\"\""
    }

    /** 找到输入框、填入文本、点发送。返回 {ok, filled, reason, url}。 */
    fun send(adapter: SiteAdapter, text: String): String =
        SEND_TEMPLATE
            .replace("__TEXT__", quoted(text))
            .replace("__COMPOSER__", selectors(adapter.composer))
            .replace("__SEND__", selectors(adapter.send))

    /** 读取最后一条回复。返回 {ok,text,count,streaming,approximate,title,url}。 */
    fun collect(adapter: SiteAdapter): String =
        COLLECT_TEMPLATE
            .replace("__REPLY__", selectors(adapter.reply))
            .replace("__STOP__", selectors(adapter.streaming))

    private val SEND_TEMPLATE = """
(function(){
  var TEXT = __TEXT__;
  function visible(el){
    if(!el) return false;
    var r = el.getBoundingClientRect();
    if (r.width < 2 || r.height < 2) return false;
    var s = window.getComputedStyle(el);
    if (!s) return true;
    return s.visibility !== 'hidden' && s.display !== 'none' && s.opacity !== '0';
  }
  function pick(list){
    for (var i=0;i<list.length;i++){
      var nodes;
      try { nodes = document.querySelectorAll(list[i]); } catch(e){ continue; }
      for (var j=nodes.length-1;j>=0;j--){ if (visible(nodes[j])) return nodes[j]; }
    }
    return null;
  }
  function setText(box){
    try { box.focus(); } catch(e){}
    if (box.tagName === 'TEXTAREA' || box.tagName === 'INPUT') {
      try {
        var proto = box.tagName === 'TEXTAREA' ? HTMLTextAreaElement.prototype : HTMLInputElement.prototype;
        var desc = Object.getOwnPropertyDescriptor(proto, 'value');
        if (desc && desc.set) { desc.set.call(box, TEXT); } else { box.value = TEXT; }
      } catch(e) { box.value = TEXT; }
      box.dispatchEvent(new Event('input', {bubbles:true}));
      box.dispatchEvent(new Event('change', {bubbles:true}));
      return (box.value || '').length > 0;
    }
    var done = false;
    try {
      var sel = window.getSelection();
      var range = document.createRange();
      range.selectNodeContents(box);
      sel.removeAllRanges();
      sel.addRange(range);
      done = document.execCommand('insertText', false, TEXT);
    } catch(e) { done = false; }
    var current = (box.innerText || box.textContent || '').trim();
    if (!done || current.length < TEXT.trim().length * 0.5) {
      try {
        box.textContent = TEXT;
        box.dispatchEvent(new InputEvent('input', {bubbles:true, data:TEXT, inputType:'insertText'}));
        done = true;
      } catch(e) { done = false; }
    }
    return done;
  }
  var box = pick(__COMPOSER__);
  if (!box) { return JSON.stringify({ok:false, reason:'no-composer', url:location.href}); }
  var filled = setText(box);
  var clicked = 0;
  function clickSend(){
    var btn = pick(__SEND__);
    if (!btn) return false;
    var disabled = btn.disabled === true || btn.getAttribute('aria-disabled') === 'true';
    if (disabled) return false;
    try { btn.click(); clicked++; } catch(e) { return false; }
    return true;
  }
  function pressEnter(){
    if (clicked > 0) return;
    try {
      var ev = new KeyboardEvent('keydown', {key:'Enter', code:'Enter', keyCode:13, which:13, bubbles:true, cancelable:true});
      box.dispatchEvent(ev);
    } catch(e) {}
  }
  if (!clickSend()) {
    setTimeout(clickSend, 300);
    setTimeout(clickSend, 800);
    setTimeout(pressEnter, 1400);
  }
  return JSON.stringify({ok:true, filled:filled, clicked:clicked, url:location.href});
})()
""".trimIndent()

    private val COLLECT_TEMPLATE = """
(function(){
  var REPLY = __REPLY__;
  var STOP = __STOP__;
  function visible(el){
    if(!el) return false;
    var r = el.getBoundingClientRect();
    if (r.width < 2 || r.height < 2) return false;
    var s = window.getComputedStyle(el);
    if (!s) return true;
    return s.visibility !== 'hidden' && s.display !== 'none';
  }
  function textOf(el){
    if (!el) return '';
    var t = el.innerText || el.textContent || '';
    return t.replace(/[ \t]+\n/g, '\n').trim();
  }
  var chosen = null;
  var count = 0;
  for (var i=0;i<REPLY.length;i++){
    var nodes;
    try { nodes = document.querySelectorAll(REPLY[i]); } catch(e){ continue; }
    if (!nodes || nodes.length === 0) continue;
    var vis = [];
    for (var j=0;j<nodes.length;j++){ if (visible(nodes[j])) vis.push(nodes[j]); }
    if (vis.length === 0) continue;
    chosen = vis;
    count = nodes.length;
    break;
  }
  var text = '';
  var approximate = false;
  if (chosen) {
    text = textOf(chosen[chosen.length-1]);
    if (text.length < 24 && chosen.length > 1) { text = textOf(chosen[chosen.length-2]); }
  }
  if (!text || text.length < 24) {
    approximate = true;
    var body = document.body ? (document.body.innerText || '') : '';
    body = body.trim();
    text = body.length > 4000 ? body.slice(body.length - 4000) : body;
  }
  var streaming = false;
  for (var k=0;k<STOP.length;k++){
    var sl;
    try { sl = document.querySelectorAll(STOP[k]); } catch(e){ continue; }
    for (var m=0;m<sl.length;m++){ if (visible(sl[m])) { streaming = true; break; } }
    if (streaming) break;
  }
  return JSON.stringify({
    ok: text.length > 0,
    text: text,
    count: count,
    streaming: streaming,
    approximate: approximate,
    title: document.title || '',
    url: location.href
  });
})()
""".trimIndent()
}
