package kz.nextlesson.diag

/**
 * JS, внедряемый в страницу bilimclass.kz. Передаёт в приложение ТОЛЬКО структуру:
 * метод, адрес (числа/UUID заменены; у query - имена параметров и тип значений),
 * имена заголовков, статус, «форму» JSON (имена полей и типы). Реальные значения передаются
 * лишь для небольшого белого списка служебных полей (статусы, типы, время, форматы дат).
 * Токен описывается только схемой (Bearer/JWT, имена полей, срок жизни), сам токен не передаётся.
 */
object DiagScript {
    const val BRIDGE_NAME = "NLBridge"

    val SOURCE: String = """
(function () {
  if (window.__nlDiag2) return;
  window.__nlDiag2 = true;
  var B = window.NLBridge;
  if (!B) return;

  var WL = { status:1, type:1, lessonFormat:1, subjectType:1, dateFormat:1, date:1, date_label:1,
             timeStart:1, timeEnd:1, isCurrent:1, isHoliday:1 };

  function merge(a, b) {
    if (a === 'null') return b;
    if (b === 'null') return a;
    if (typeof a === 'string' && typeof b === 'string') {
      if (a.indexOf('val') === 0 && b.indexOf('val') === 0) {
        var sa = a.substring(a.indexOf(':') + 1).split('|');
        var sb = b.substring(b.indexOf(':') + 1).split('|');
        sb.forEach(function (x) { if (sa.indexOf(x) < 0 && sa.length < 12) sa.push(x); });
        return 'vals:' + sa.join('|');
      }
      return a;
    }
    if (a && b && typeof a === 'object' && typeof b === 'object') {
      for (var k in b) {
        if (k === '_array') continue;
        a[k] = (k in a) ? merge(a[k], b[k]) : b[k];
      }
      return a;
    }
    return a;
  }

  function shape(v, d, k) {
    if (v === null || v === undefined) return 'null';
    var t = typeof v;
    if (k && WL[k] && (t === 'string' || t === 'number' || t === 'boolean')) {
      return 'val:' + String(v).substring(0, 24);
    }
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
      if (v.length === 0) return '[]';
      var item = shape(v[0], d + 1, null);
      for (var i = 1; i < v.length && i < 40; i++) item = merge(item, shape(v[i], d + 1, null));
      return { '_array': v.length, '_item': item };
    }
    var o = {}, n = 0;
    for (var key in v) {
      if (!Object.prototype.hasOwnProperty.call(v, key)) continue;
      if (n++ >= 60) { o['_more'] = true; break; }
      var nk = /^\d+${'$'}/.test(key) ? '<id>' : key;
      o[nk] = shape(v[key], d + 1, key);
    }
    return o;
  }

  function jsonShape(text) {
    try { return shape(JSON.parse(text), 0, null); }
    catch (e) { return 'non-json(len ' + (text ? text.length : 0) + ')'; }
  }

  function bodyShape(b) {
    if (b === undefined || b === null) return null;
    if (typeof b === 'string') {
      try { return shape(JSON.parse(b), 0, null); } catch (e) { return 'non-json-body'; }
    }
    return 'non-string-body';
  }

  function pathOf(a) {
    return a.host + a.pathname
      .replace(/[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}/g, '{uuid}')
      .replace(/\d{3,}/g, '{n}');
  }

  var QV = { date:1, role:1, lang:1, eduYear:1, dateStart:1, dateEnd:1 };
  function queryOf(a) {
    var out = [];
    a.searchParams.forEach(function (v, k) {
      if (QV[k]) out.push(k + '=' + v);
      else if (/^[0-9a-fA-F-]{36}${'$'}/.test(v)) out.push(k + ':uuid');
      else if (/^\d+${'$'}/.test(v)) out.push(k + ':num');
      else out.push(k + ':str(' + v.length + ')');
    });
    return out.join('&');
  }

  function b64(s) {
    s = s.replace(/-/g, '+').replace(/_/g, '/');
    while (s.length % 4) s += '=';
    return atob(s);
  }

  function authDesc(v) {
    if (!v) return null;
    v = String(v);
    var m = /^(\S+)\s+(.+)${'$'}/.exec(v);
    var scheme = m ? m[1] : '(no scheme)';
    var tok = m ? m[2] : v;
    var parts = tok.split('.');
    if (parts.length === 3) {
      try {
        var p = JSON.parse(b64(parts[1]));
        var ttl = (p.exp && p.iat) ? (p.exp - p.iat) : null;
        var rem = p.exp ? (p.exp - Math.floor(Date.now() / 1000)) : null;
        return scheme + ' jwt payloadKeys=' + Object.keys(p).join(',') +
               ' lifetimeSec=' + ttl + ' remainingSec=' + rem;
      } catch (e) {}
    }
    return scheme + ' opaque(len ' + tok.length + ')';
  }

  function send(m, u, status, hdrs, reqBody, ct, respText, auth) {
    try {
      var a = new URL(u, location.href);
      if (!/bilimclass\.kz|bilimland|onlinemektep/.test(a.host)) return;
      if (/translate|cdn-cgi|system\/settings|config\/microservices|sendpulse|general-banners|guest\/article|client-app-survey|static-modal|scoring_mechanics|notification|user-info|related-children|education-years|group-list/.test(a.host + a.pathname)) return;
      B.record(JSON.stringify({
        m: m, u: pathOf(a), q: queryOf(a), s: status, h: hdrs, rb: reqBody,
        ct: ct, b: jsonShape(respText), a: authDesc(auth)
      }));
      scheduleDump();
    } catch (e) {}
  }

  function hdrVal(h, name) {
    try {
      if (!h) return null;
      if (typeof h.get === 'function') return h.get(name);
      if (Array.isArray(h)) {
        for (var i = 0; i < h.length; i++) if (String(h[i][0]).toLowerCase() === name) return h[i][1];
        return null;
      }
      for (var k in h) if (k.toLowerCase() === name) return h[k];
    } catch (e) {}
    return null;
  }

  // --- хранилище страницы: только имена ключей и описание значений ---
  function describe(val) {
    if (val === null) return 'null';
    var s = String(val);
    if (s.split('.').length === 3) {
      var d = authDesc('x ' + s);
      if (d && d.indexOf('jwt') > -1) return 'jwt-like(len ' + s.length + ') ' + d;
    }
    try { return JSON.stringify(shape(JSON.parse(s), 3, null)).substring(0, 500); } catch (e) {}
    return 'str(' + s.length + ')';
  }

  var dumps = 0, timer = null, lastDump = '';
  var SKIP = /^(_ym|spPopups|_ga|sbjs|_zero|gmtx|delaySettings|cf\.turnstile|_gid|_fbp)/;
  function dump() {
    if (dumps++ > 40) return;
    var out = [];
    ['localStorage', 'sessionStorage'].forEach(function (n) {
      try {
        var st = window[n];
        for (var i = 0; i < st.length && i < 80; i++) {
          var key = st.key(i);
          if (SKIP.test(key)) continue;
          out.push(n + ': ' + key.replace(/\d{3,}/g, '{n}') + ' = ' + describe(st.getItem(key)));
        }
      } catch (e) {}
    });
    try {
      document.cookie.split(';').forEach(function (c) {
        var nm = c.split('=')[0].trim();
        if (nm && !SKIP.test(nm)) out.push('cookie(js-visible): ' + nm + ' (len ' + (c.length - nm.length - 1) + ')');
      });
    } catch (e) {}
    var joined = out.join('\n  ');
    if (joined === lastDump) return;
    lastDump = joined;
    try {
      B.record(JSON.stringify({ m: 'STORAGE', u: location.host + location.pathname.replace(/\d{3,}/g, '{n}'),
                                s: 0, x: joined || '(пусто)' }));
    } catch (e) {}
  }
  function scheduleDump() {
    if (timer) clearTimeout(timer);
    timer = setTimeout(dump, 1500);
  }

  var of = window.fetch;
  if (of) {
    window.fetch = function (input, init) {
      var url = (typeof input === 'string') ? input : ((input && input.url) || '');
      var method = ((init && init.method) || (input && input.method) || 'GET').toUpperCase();
      var hn = [], auth = null;
      try {
        var h = (init && init.headers) || (input && input.headers);
        if (h) {
          if (Array.isArray(h)) h.forEach(function (p) { hn.push(String(p[0]).toLowerCase()); });
          else if (typeof h.forEach === 'function') h.forEach(function (v, k) { hn.push(String(k).toLowerCase()); });
          else Object.keys(h).forEach(function (k) { hn.push(k.toLowerCase()); });
          auth = hdrVal(h, 'authorization');
        }
      } catch (e) {}
      var rb = bodyShape(init && init.body);
      return of.apply(this, arguments).then(function (r) {
        try {
          var c = r.clone();
          var ct = c.headers.get('content-type') || '';
          c.text().then(function (t) { send(method, url, r.status, hn, rb, ct, t, auth); });
        } catch (e) {}
        return r;
      });
    };
  }

  var XO = XMLHttpRequest.prototype.open;
  var XS = XMLHttpRequest.prototype.send;
  var XH = XMLHttpRequest.prototype.setRequestHeader;
  XMLHttpRequest.prototype.open = function (m, u) {
    this.__nl = { m: String(m).toUpperCase(), u: String(u), h: [], a: null };
    return XO.apply(this, arguments);
  };
  XMLHttpRequest.prototype.setRequestHeader = function (k, v) {
    try {
      var lk = String(k).toLowerCase();
      this.__nl.h.push(lk);
      if (lk === 'authorization') this.__nl.a = v;
    } catch (e) {}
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
               x.getResponseHeader('content-type') || '', t, x.__nl.a);
        } catch (e) {}
      });
    } catch (e) {}
    return XS.apply(this, arguments);
  };

  // --- поиск адреса обновления токена в публичном JS сайта (только строки-адреса) ---
  window.__nlScan = function () {
    try {
      var main = [].slice.call(document.scripts).map(function (e) { return e.src; })
        .filter(function (x) { try { return x && /bilimclass\.kz/.test(new URL(x).host); } catch (e) { return false; } })
        .slice(0, 30);
      var found = {}, snippets = [], seen = {}, queue = main.slice(), total = 0;
      function mask(t) { return t.replace(/[A-Za-z0-9_\-]{24,}/g, '<long>'); }
      function snip(tag, t, j) {
        if (j > -1 && snippets.length < 16) snippets.push('[' + tag + '] ' + mask(t.substring(Math.max(0, j - 200), j + 500)).replace(/\s+/g, ' '));
      }
      function scanText(t) {
        var re = /["'`]([^"'`\s]{0,100}refresh[^"'`\s]{0,100})["'`]/gi, m, n = 0;
        while ((m = re.exec(t)) && n < 10) { found[mask(m[1])] = 1; n++; }
        [[/uriTmp\s*[=:]/, 'T0'], [/uriAuthTmp\s*[=:]/, 'T1'], [/get uriTmp|get uriAuthTmp/, 'T2'],
         [/url:this\.uriRefreshToken,/, 'T3'], [/["'`]\/?api\/v2\/os["'`]/, 'T4']].forEach(function (p) {
          snip(p[1], t, t.search(p[0]));
        });
      }
      function next() {
        if (!queue.length || total >= 70) return Promise.resolve();
        var u = queue.shift();
        if (seen[u]) return next();
        seen[u] = 1; total++;
        var f = of || window.fetch;
        return f.call(window, u).then(function (r) { return r.text(); }).then(function (t) {
          scanText(t);
          var re = /["'`]([^"'`\s]{3,160}\.js)["'`]/g, m, n = 0;
          while ((m = re.exec(t)) && n < 120) {
            n++;
            try {
              var cands = [new URL(m[1], u).href];
              if (m[1].charAt(0) !== '.' && m[1].charAt(0) !== '/' && m[1].indexOf('http') !== 0) cands.push(new URL('/' + m[1], u).href);
              cands.forEach(function (h) { if (/bilimclass\.kz/.test(new URL(h).host) && !seen[h]) queue.push(h); });
            } catch (e) {}
          }
        }).catch(function () {}).then(next);
      }
      if (!main.length) { B.record(JSON.stringify({ m: 'SCAN', u: 'site-js', s: 0, x: 'scripts: 0' })); return; }
      next().then(function () {
        var x = 'scripts: ' + total + '\n  strings:\n    ' + Object.keys(found).slice(0, 40).join('\n    ') +
                '\n  snippets:\n    ' + snippets.join('\n    ---\n    ');
        B.record(JSON.stringify({ m: 'SCAN', u: 'site-js', s: 0, x: x }));
      });
    } catch (e) {}
  };

  setTimeout(dump, 3000);
})();
""".trimIndent()
}
