(function () {
  window.addEventListener('error', function (e) {
    console.error('PP_UNCAUGHT ' + (e.message || '') + ' @ ' + (e.filename || '') + ':' + e.lineno + ':' + e.colno + ' stack=' + (e.error && e.error.stack || ''));
  });
  window.addEventListener('unhandledrejection', function (e) {
    var r = e && e.reason;
    console.error('PP_UNHANDLED ' + (r && (r.stack || r.message) || r));
  });
  var origFetch = window.fetch;
  var local = window.location.origin;
  var localJsonCache = null;

  var USER_INFO = {
    userId: '10000001', nickName: 'PixelPlayer', avaUrl: '', encodeUserIdString: 'pixelplayer',
    followed: false, virtualPersonalDto: { annualName: 'PixelPlayer' }
  };

  function apiPathOf(u) {
    var p = u.pathname || '';
    if (p.indexOf('/__api__/') === 0) {
      var rest = p.slice('/__api__/'.length);
      var slash = rest.indexOf('/');
      p = slash >= 0 ? rest.slice(slash) : '/';
    }
    return p.replace(/^\/(weapi|eapi|wapi)(?=\/)/, '/api');
  }

  function isApiPath(p) {
    return p.indexOf('/api/') === 0 || p.indexOf('/weapi/') === 0 || p.indexOf('/wapi/') === 0 || p.indexOf('/eapi/') === 0;
  }

  function localApiBody(input) {
    if (!window.__PP_LOCAL_REPORT__ || !window.PixelPlayerAnnualAdapter) return null;
    var raw = typeof input === 'string' ? input : (input && input.url) || '';
    if (!raw) return null;
    var u;
    try { u = new URL(raw, window.location.href); } catch (e) { return null; }
    var p = apiPathOf(u);
    if (!isApiPath(p)) return null;
    var out;
    if (/\/activity\/summary\/annual\/(?:\d+\/)?data\/get$/.test(p)) {
      if (localJsonCache === null) {
        try { localJsonCache = window.PixelPlayerAnnualAdapter.build(window.__PP_LOCAL_REPORT__); } catch (e) {
          console.error('PP_ADAPTER_ERROR ' + (e && (e.stack || e.message) || e));
          localJsonCache = {};
        }
      }
      out = { code: 200, data: localJsonCache, message: '' };
    } else if (/\/activity\/summary\/annual\/(?:encode\/)?user\/info\/get$/.test(p)) {
      out = { code: 200, data: USER_INFO, message: '' };
    } else if (/\/activity\/summary\/annual\/unread\/get$/.test(p)) {
      out = { code: 200, data: { unreadCount: 0 }, message: '' };
    } else if (/\/activity\/summary\/annual\/playlist\/state\/query$/.test(p)) {
      out = { code: 200, data: { created: false }, message: '' };
    } else {
      out = { code: 200, data: {}, message: '' };
    }
    try { console.log('PP_API ' + p + ' => ' + (out.code || '') + ' keys=' + Object.keys(out.data || {}).length); } catch (e0) {}
    try { return JSON.stringify(out); } catch (e) { return '{"code":200,"data":{},"message":""}'; }
  }

  function mapUrl(input) {
    var raw = typeof input === 'string' ? input : (input && input.url) || '';
    if (!raw) return null;
    var u;
    try { u = new URL(raw, window.location.href); } catch (e) { return null; }
    if (u.protocol !== 'http:' && u.protocol !== 'https:') return null;
    var apiPrefix = u.pathname.indexOf('/api/') === 0 || u.pathname.indexOf('/weapi/') === 0 || u.pathname.indexOf('/wapi/') === 0 || u.pathname.indexOf('/eapi/') === 0;
    if (u.origin === local) {
      if (apiPrefix) return local + '/__api__/interface.music.163.com' + u.pathname + u.search;
      return null;
    }
    var h = u.hostname;
    if (/(^|\.)music\.163\.com$/.test(h)) {
      if (apiPrefix) {
        return local + '/__api__/' + h + u.pathname + u.search;
      }
      return 'BLOCK';
    }
    // block all analytics / third-party origins offline
    return 'BLOCK';
  }

  window.fetch = function (input, init) {
    var localBody = localApiBody(input);
    if (localBody !== null) {
      return Promise.resolve(new Response(localBody, { status: 200, headers: { 'Content-Type': 'application/json; charset=utf-8' } }));
    }
    var mapped = mapUrl(input);
    if (mapped === 'BLOCK') {
      return Promise.resolve(new Response(null, { status: 204, statusText: 'No Content' }));
    }
    if (mapped) {
      if (typeof Request !== 'undefined' && input instanceof Request) {
        input = new Request(mapped, input);
      } else {
        input = mapped;
      }
    }
    return origFetch.call(this, input, init);
  };

  var OrigXHR = window.XMLHttpRequest;
  function LocalXHR() {
    var xhr = new OrigXHR();
    var origOpen = xhr.open;
    var origSend = xhr.send;
    var origSetHeader = xhr.setRequestHeader;
    var localBlobUrl = null;
    xhr.open = function (method, url) {
      var localBody = localApiBody(url);
      if (localBody !== null) {
        try {
          if (localBlobUrl) URL.revokeObjectURL(localBlobUrl);
          localBlobUrl = URL.createObjectURL(new Blob([localBody], { type: 'application/json' }));
          xhr.setRequestHeader = function () {};
          return origOpen.apply(xhr, ['GET', localBlobUrl, true].concat([].slice.call(arguments, 3)));
        } catch (e) {}
      }
      xhr.setRequestHeader = origSetHeader;
      var mapped = mapUrl(url);
      if (mapped === 'BLOCK') url = local + '/__blocked__';
      else if (mapped) url = mapped;
      return origOpen.apply(xhr, [method, url].concat([].slice.call(arguments, 2)));
    };
    xhr.send = function (body) {
      if (localBlobUrl) {
        try { return origSend.call(xhr, null); } catch (e) {}
      }
      return origSend.call(xhr, body);
    };
    return xhr;
  }
  LocalXHR.prototype = OrigXHR.prototype;
  window.XMLHttpRequest = LocalXHR;

  if (navigator.sendBeacon) {
    navigator.sendBeacon = function (url) {
      if (localApiBody(url) !== null) return true;
      var mapped = mapUrl(url);
      if (mapped === 'BLOCK') return true;
      if (mapped) {
        try { origFetch.call(window, mapped, { method: 'POST', body: '{}' }); } catch (e) {}
      }
      return true;
    };
  }

  // Desktop convenience: convert mouse wheel into a vertical synthetic touch swipe
  var wheelLock = false;
  window.addEventListener('wheel', function (e) {
    if (wheelLock || Math.abs(e.deltaY) < 20) return;
    if (typeof Touch === 'undefined' || typeof TouchEvent === 'undefined') return;
    var target = document.elementFromPoint(window.innerWidth / 2, window.innerHeight * 0.6);
    if (!target) return;
    e.preventDefault();
    wheelLock = true;
    setTimeout(function () { wheelLock = false; }, 850);
    var x = window.innerWidth / 2;
    var up = e.deltaY > 0;
    var y1 = window.innerHeight * (up ? 0.72 : 0.22);
    var y2 = window.innerHeight * (up ? 0.2 : 0.78);
    var steps = 8;
    function mk(y) {
      return new Touch({ identifier: 20260101, target: target, clientX: x, clientY: y, pageX: x, pageY: y, screenX: x, screenY: y });
    }
    function fire(type, y, active) {
      var t = mk(y);
      target.dispatchEvent(new TouchEvent(type, {
        bubbles: true, cancelable: true,
        touches: active ? [t] : [], targetTouches: active ? [t] : [], changedTouches: [t]
      }));
    }
    fire('touchstart', y1, true);
    var i = 0;
    var timer = setInterval(function () {
      i++;
      var y = y1 + (y2 - y1) * i / steps;
      fire('touchmove', y, true);
      if (i >= steps) {
        clearInterval(timer);
        fire('touchend', y2, false);
      }
    }, 22);
  }, { passive: false });
})();
