package kz.nextlesson.diag

/**
 * JS, внедряемый в страницу bilimclass.kz. Перехватывает fetch и XMLHttpRequest и передаёт в приложение
 * ТОЛЬКО структуру: метод, адрес (числа и UUID заменены, у query оставлены лишь имена параметров),
 * ИМЕНА заголовков запроса (без значений), статус и «форму» JSON (имена полей и типы).
 * Значения строк, чисел, токены и пароли наружу не передаются.
 */
object DiagScript {
    const val BRIDGE_NAME = "NLBridge"

    val SOURCE: String = """
(function () {
  if (window.__nlDiag) return;
  window.__nlDiag = true;
  var B = window.NLBridge;
  if (!B) return;

  function shape(v, d) {
    if (v === null || v === undefined) return 'null';
    var t = typeof v;
    if (t === 'boolean') return 'bool';
    if (t === 'number') return 'num';
    if (t === 'string') {
      if (/^\d{4}-\d{2}-\d{2}T/.test(v)) return 'datetime';
      if (/^\d{4}-\d{2}-\d{2}${'$'}/.test(v)) return 'date';
      if (/^\d{1,2}:\d{2}(:\d{2})?${'$'}/.test(v)) return 'time';
      return 'str(' + v.length + ')';
    }
    if (d > 7) return '...';
    if (Array.isArray(v)) {
      return v.length === 0 ? '[]' : { '_array': v.length, '_item': shape(v[0], d + 1) };
    }
    var o = {}, n = 0;
    for (var k in v) {
      if (!Object.prototype.hasOwnProperty.call(v, k)) continue;
      if (n++ >= 60) { o['_more'] = true; break; }
      var key = /^\d+${'$'}/.test(k) ? '<id>' : k;
      o[key] = shape(v[k], d + 1);
    }
    return o;
  }

  function safePath(u) {
    try {
      var a = new URL(u, location.href);
      var p = a.pathname
        .replace(/[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}/g, '{uuid}')
        .replace(/\d{3,}/g, '{n}');
      var q = [];
      a.searchParams.forEach(function (v, k) { q.push(k); });
      return a.host + p + (q.length ? '?' + q.join('&') : '');
    } catch (e) { return 'bad-url'; }
  }

  function jsonShape(text) {
    try { return shape(JSON.parse(text), 0); }
    catch (e) { return 'non-json(len ' + (text ? text.length : 0) + ')'; }
  }

  function send(m, u, status, hdrs, reqBody, ct, respText) {
    try {
      B.record(JSON.stringify({
        m: m, u: safePath(u), s: status, h: hdrs, rb: reqBody, ct: ct, b: jsonShape(respText)
      }));
    } catch (e) {}
  }

  function bodyShape(b) {
    if (b === undefined || b === null) return null;
    if (typeof b === 'string') {
      try { return shape(JSON.parse(b), 0); } catch (e) { return 'non-json-body'; }
    }
    return 'non-string-body';
  }

  var of = window.fetch;
  if (of) {
    window.fetch = function (input, init) {
      var url = (typeof input === 'string') ? input : ((input && input.url) || '');
      var method = ((init && init.method) || (input && input.method) || 'GET').toUpperCase();
      var hn = [];
      try {
        var h = (init && init.headers) || (input && input.headers);
        if (h) {
          if (Array.isArray(h)) h.forEach(function (p) { hn.push(String(p[0]).toLowerCase()); });
          else if (typeof h.forEach === 'function') h.forEach(function (v, k) { hn.push(String(k).toLowerCase()); });
          else Object.keys(h).forEach(function (k) { hn.push(k.toLowerCase()); });
        }
      } catch (e) {}
      var rb = bodyShape(init && init.body);
      return of.apply(this, arguments).then(function (r) {
        try {
          var c = r.clone();
          var ct = c.headers.get('content-type') || '';
          c.text().then(function (t) { send(method, url, r.status, hn, rb, ct, t); });
        } catch (e) {}
        return r;
      });
    };
  }

  var XO = XMLHttpRequest.prototype.open;
  var XS = XMLHttpRequest.prototype.send;
  var XH = XMLHttpRequest.prototype.setRequestHeader;
  XMLHttpRequest.prototype.open = function (m, u) {
    this.__nl = { m: String(m).toUpperCase(), u: String(u), h: [] };
    return XO.apply(this, arguments);
  };
  XMLHttpRequest.prototype.setRequestHeader = function (k, v) {
    try { this.__nl.h.push(String(k).toLowerCase()); } catch (e) {}
    return XH.apply(this, arguments);
  };
  XMLHttpRequest.prototype.send = function (body) {
    var x = this;
    try {
      x.__nl.rb = bodyShape(body);
      x.addEventListener('loadend', function () {
        try {
          var t = (x.responseType === '' || x.responseType === 'text') ? x.responseText : '';
          send(x.__nl.m, x.__nl.u, x.status, x.__nl.h, x.__nl.rb,
               x.getResponseHeader('content-type') || '', t);
        } catch (e) {}
      });
    } catch (e) {}
    return XS.apply(this, arguments);
  };
})();
""".trimIndent()
}
