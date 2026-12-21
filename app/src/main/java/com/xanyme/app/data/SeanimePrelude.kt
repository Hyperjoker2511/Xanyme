package com.xanyme.app.data

/**
 * JavaScript prelude for the Seanime sandbox
 * (Patch 3), clean-room from the documented host
 * contract: fetch, LoadDoc, CryptoJS subset,
 * $getUserPreference, $store, $sleep, console,
 * ChromeDP (plain unsupported), $habari basics.
 * Everything is synchronous — host answers are
 * values, not promises (see SeanimeTsStrip).
 *
 * The section sign stands in for the dollar sign in
 * host names so Kotlin string templates stay out of
 * the script; it is replaced before evaluation.
 */
internal val SEANIME_PRELUDE: String =
    SEANIME_PRELUDE_RAW.replace("§", "$")

private const val SEANIME_PRELUDE_RAW = """
var globalThis = this;
var self = globalThis;
var window = globalThis;
var navigator = { userAgent: "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/135.0.0.0 Mobile Safari/537.36" };

// Job trampoline: timer callbacks and promise
// reactions run from this queue, drained
// iteratively. Running them inline (the old shim)
// made a provider that reschedules itself — or a
// long .then chain — recurse until the stack
// overflowed. The queue is bounded: a provider
// that keeps rescheduling forever is stopped with
// a plain error instead.
var __jobQueue = [];
var __jobHead = 0;
var __jobDraining = false;
var __timerSleepTotal = 0;
function __enqueueJob(fn) {
  __jobQueue.push(fn);
  __drainJobs();
}
function __drainJobs() {
  if (__jobDraining) return;
  __jobDraining = true;
  __timerSleepTotal = 0;
  var ran = 0;
  try {
    while (__jobHead < __jobQueue.length) {
      if (++ran > 5000) {
        throw new Error("Provider kept rescheduling work and was stopped");
      }
      var job = __jobQueue[__jobHead++];
      job();
    }
  } finally {
    __jobQueue.length = 0;
    __jobHead = 0;
    __jobDraining = false;
  }
}

// Provider results cross to the host as JSON.
// Circular or pathologically nested data would
// overflow the engine's own stringify recursion;
// walk it iteratively first and refuse plainly.
function __checkResultShape(value) {
  // Ancestors only: an object shared between two
  // branches (a headers object reused per source)
  // is fine JSON; only a true cycle is refused.
  var ancestors = [];
  var stack = [[value, 0, false]];
  var nodes = 0;
  while (stack.length) {
    var item = stack.pop();
    var v = item[0], depth = item[1], exiting = item[2];
    if (!v || typeof v !== "object") continue;
    if (exiting) {
      ancestors.pop();
      continue;
    }
    if (depth > 64) {
      throw new Error("Provider returned data nested too deep to use");
    }
    if (ancestors.indexOf(v) !== -1) {
      throw new Error("Provider returned circular data");
    }
    if (++nodes > 20000) {
      throw new Error("Provider returned too much data at once");
    }
    ancestors.push(v);
    stack.push([v, depth, true]);
    if (Array.isArray(v)) {
      for (var i = 0; i < v.length; i++) {
        stack.push([v[i], depth + 1, false]);
      }
    } else {
      for (var k in v) stack.push([v[k], depth + 1, false]);
    }
  }
}

function __xanymeCall(method, arg, arg2) {
  try {
    var fn = __provider[method];
    if (typeof fn !== "function") {
      return JSON.stringify({ ok: false, error: "Provider has no " + method + " method" });
    }
    var value = (arg === undefined) ? fn.call(__provider)
      : (arg2 === undefined ? fn.call(__provider, arg)
                            : fn.call(__provider, arg, arg2));
    if (value && typeof value.then === "function") {
      var settled = undefined, failed = undefined, done = false;
      value.then(function (v) { settled = v; done = true; },
                 function (e) { failed = e; done = true; });
      if (!done) {
        return JSON.stringify({ ok: false, error: method + " did not finish (async work the sandbox cannot wait for)" });
      }
      if (failed !== undefined) throw failed;
      value = settled;
    }
    __checkResultShape(value);
    return JSON.stringify({ ok: true, value: value === undefined ? null : value });
  } catch (e) {
    var msg = (e && e.message) ? e.message : String(e);
    if (/maximum call stack|stack overflow|too much recursion|call stack size exceeded/i.test(msg)) {
      msg = "Provider ran in circles and was stopped (stack overflow)";
    }
    return JSON.stringify({ ok: false, error: msg });
  }
}

// Synchronous Promise shim: explicit Promise use in
// provider code settles on sync host answers, but
// reactions run through the job trampoline above —
// a long .then chain or a self-rescheduling
// provider iterates instead of recursing into a
// stack overflow. Native async functions are
// stripped to plain functions before evaluation.
function __newSyncPromise() {
  var p = Object.create(__SyncPromise.prototype);
  p._state = "pending"; p._value = undefined;
  p._error = undefined; p._reactions = [];
  return p;
}
function __settlePromise(p, state, value) {
  if (p._state !== "pending") return;
  if (state === "fulfilled" && value &&
      typeof value.then === "function" && value !== p) {
    // Adopting a thenable is a queued job, never a
    // recursive then() call.
    __enqueueJob(function () {
      value.then(
        function (v) { __settlePromise(p, "fulfilled", v); },
        function (e) { __settlePromise(p, "rejected", e); });
    });
    return;
  }
  p._state = state;
  if (state === "fulfilled") p._value = value;
  else p._error = value;
  var reactions = p._reactions;
  p._reactions = [];
  reactions.forEach(function (r) {
    __enqueueJob(function () { __runReaction(p, r); });
  });
}
function __runReaction(p, r) {
  try {
    if (p._state === "fulfilled") {
      __settlePromise(r.child, "fulfilled",
        typeof r.onOk === "function" ? r.onOk(p._value) : p._value);
    } else if (typeof r.onErr === "function") {
      __settlePromise(r.child, "fulfilled", r.onErr(p._error));
    } else {
      __settlePromise(r.child, "rejected", p._error);
    }
  } catch (e) {
    __settlePromise(r.child, "rejected", e);
  }
}
function __SyncPromise(executor) {
  this._state = "pending"; this._value = undefined;
  this._error = undefined; this._reactions = [];
  var selfP = this;
  function resolve(v) { __settlePromise(selfP, "fulfilled", v); }
  function reject(e) { __settlePromise(selfP, "rejected", e); }
  try { executor(resolve, reject); } catch (e) { reject(e); }
}
__SyncPromise.prototype.then = function (onOk, onErr) {
  var child = __newSyncPromise();
  var reaction = { onOk: onOk, onErr: onErr, child: child };
  if (this._state === "pending") {
    this._reactions.push(reaction);
  } else {
    var selfP = this;
    __enqueueJob(function () { __runReaction(selfP, reaction); });
  }
  return child;
};
__SyncPromise.prototype.catch = function (onErr) { return this.then(null, onErr); };
__SyncPromise.prototype.finally = function (cb) {
  return this.then(function (v) { if (cb) cb(); return v; },
                   function (e) { if (cb) cb(); throw e; });
};
__SyncPromise.resolve = function (v) {
  if (v instanceof __SyncPromise) return v;
  return new __SyncPromise(function (r) { r(v); });
};
__SyncPromise.reject = function (e) {
  return new __SyncPromise(function (r, j) { j(e); });
};
__SyncPromise.all = function (items) {
  var out = [];
  for (var i = 0; i < items.length; i++) {
    var p = __SyncPromise.resolve(items[i]);
    if (p._state === "rejected") return __SyncPromise.reject(p._error);
    if (p._state !== "fulfilled") {
      return __SyncPromise.reject(new Error("Promise.all did not settle"));
    }
    out.push(p._value);
  }
  return __SyncPromise.resolve(out);
};
__SyncPromise.race = function (items) {
  if (!items.length) return __SyncPromise.reject(new Error("Promise.race with nothing"));
  for (var i = 0; i < items.length; i++) {
    var p = __SyncPromise.resolve(items[i]);
    if (p._state !== "pending") return p;
  }
  return __SyncPromise.resolve(items[0]);
};
__SyncPromise.allSettled = function (items) {
  var out = [];
  for (var i = 0; i < items.length; i++) {
    var p = __SyncPromise.resolve(items[i]);
    if (p._state === "fulfilled") {
      out.push({ status: "fulfilled", value: p._value });
    } else if (p._state === "rejected") {
      out.push({ status: "rejected", reason: p._error });
    } else {
      out.push({ status: "rejected",
                 reason: new Error("Promise did not settle in the sandbox") });
    }
  }
  return __SyncPromise.resolve(out);
};
var Promise = __SyncPromise;

// Timers ride the same trampoline: a callback that
// schedules itself again iterates (bounded by the
// job cap and a total sleep budget per drain)
// instead of recursing into a stack overflow.
// clearTimeout really cancels a queued callback.
var __timerSeq = 0;
var __timers = {};
function setTimeout(cb, ms) {
  var id = ++__timerSeq;
  if (typeof cb !== "function") return id;
  var timer = { cancelled: false };
  __timers[id] = timer;
  __enqueueJob(function () {
    delete __timers[id];
    if (timer.cancelled) return;
    if (ms && ms > 0 && __timerSleepTotal < 10000) {
      var wait = Math.min(ms, 10000 - __timerSleepTotal);
      __timerSleepTotal += wait;
      __xanymeHost.sleepMs(wait);
    }
    if (!timer.cancelled) cb();
  });
  return id;
}
function clearTimeout(id) {
  if (__timers[id]) __timers[id].cancelled = true;
  delete __timers[id];
}
// An interval can never finish in a synchronous
// sandbox, so it is registered and never run —
// the same honest limit as before, with a real id.
function setInterval(cb, ms) {
  var id = ++__timerSeq;
  __timers[id] = { cancelled: false };
  return id;
}
function clearInterval(id) { clearTimeout(id); }
function queueMicrotask(cb) {
  if (typeof cb === "function") __enqueueJob(cb);
}

// RegExp stack-overflow recovery (row 349): the
// embedded QuickJS regexp engine recurses over long
// quantifier spans, so a provider pattern like
// /<a href="(\/series\/[^"]+)" class="mse">.*?<h2>/
// over a big search page (AnimeGG "demon": 100
// results) died with "ran in circles" and zero
// results, while the same payload answers fine in
// a desktop engine. The native road runs first and
// untouched; only a stack-overflow RangeError
// retries here, in bounded windows from the match
// position. A match that ends inside its window is
// accepted exactly; a window with no match advances
// by half a window (overlap keeps ordinary matches
// whole); a span too long for any window is skipped
// past, so later results still arrive instead of
// the whole search failing. Bounded throughout.
var __nativeRegExpExec = RegExp.prototype.exec;
function __isStackOverflowError(e) {
  var msg = (e && e.message) ? e.message : String(e);
  return /maximum call stack|stack overflow|too much recursion|call stack size exceeded/i.test(msg);
}
function __execRecover(re, str) {
  var start = (re.global || re.sticky)
    ? (re.lastIndex | 0) : 0;
  if (start < 0) start = 0;
  if (start > str.length) {
    if (re.global || re.sticky) re.lastIndex = 0;
    return null;
  }
  var pos = start;
  var windowSize = 16384;
  var guard = 0;
  // Reviewer P1: widening into a window size that
  // already overflowed at this pos, then halving on
  // the overflow, oscillated until the guard threw
  // (long-span match). Remember overflowed windows;
  // a span needing one is skipped past, as promised.
  var overflowedWindows = {};
  while (pos <= str.length) {
    if (++guard > 20000) {
      throw new Error(
        "Provider search pattern was stopped " +
        "(too many steps)");
    }
    var end = Math.min(str.length, pos + windowSize);
    var slice = str.slice(pos, end);
    var clone = new RegExp(re.source, re.flags);
    clone.lastIndex = 0;
    var m = null;
    try {
      m = __nativeRegExpExec.call(clone, slice);
    } catch (e) {
      if (!__isStackOverflowError(e)) throw e;
      overflowedWindows[pos + ":" + windowSize] = true;
      if (windowSize > 1024) {
        windowSize = Math.floor(windowSize / 2);
        continue;
      }
      // Even a small window recurses too deep:
      // skip this chunk, later matches still count.
      pos += 1024;
      windowSize = 16384;
      continue;
    }
    if (m) {
      var matchStart = pos + m.index;
      var matchEnd = matchStart + m[0].length;
      if (matchEnd < end || end === str.length) {
        m.index = matchStart;
        m.input = str;
        if (re.global || re.sticky) {
          // Empty match advances one char in the
          // recovery road only, so an exec loop
          // can never spin forever here.
          re.lastIndex = matchEnd === matchStart
            ? matchEnd + 1 : matchEnd;
        }
        return m;
      }
      // Match touches the window edge: it may be
      // truncated, so widen before accepting —
      // unless that wider window already overflowed
      // here: the span is too long, skip past it.
      if (windowSize < 262144 &&
          !overflowedWindows[
            pos + ":" + (windowSize * 2)]) {
        windowSize *= 2;
        continue;
      }
      pos = matchStart + 1;
      windowSize = 16384;
      continue;
    }
    if (end === str.length) {
      if (re.global || re.sticky) re.lastIndex = 0;
      return null;
    }
    if (re.sticky) {
      // Sticky must match at pos; a match spanning
      // past the window gets wider windows first.
      if (windowSize < 262144 &&
          !overflowedWindows[
            pos + ":" + (windowSize * 2)]) {
        windowSize *= 2;
        continue;
      }
      re.lastIndex = 0;
      return null;
    }
    pos += Math.floor(windowSize / 2);
  }
  if (re.global || re.sticky) re.lastIndex = 0;
  return null;
}
RegExp.prototype.exec = function (str) {
  var text = String(str);
  try {
    return __nativeRegExpExec.call(this, text);
  } catch (e) {
    if (!__isStackOverflowError(e)) throw e;
    return __execRecover(this, text);
  }
};
RegExp.prototype.test = function (str) {
  return this.exec(String(str)) !== null;
};
// String roads providers run over whole pages:
// match / matchAll / search ride the recovering
// exec; replace only leaves the native road when
// native replace itself overflows, then rebuilds
// from exec matches with the usual $ substitutions.
var __nativeStringMatch = String.prototype.match;
var __nativeStringSearch = String.prototype.search;
var __nativeStringReplace = String.prototype.replace;
function __isRegExpValue(v) {
  return v !== null && typeof v === "object" &&
    v instanceof RegExp;
}
String.prototype.match = function (re) {
  var text = String(this);
  if (!__isRegExpValue(re)) {
    return __nativeStringMatch.call(text, re);
  }
  if (!re.global) return re.exec(text);
  var out = [];
  var m;
  re.lastIndex = 0;
  while ((m = re.exec(text)) !== null) {
    out.push(m[0]);
    if (m[0] === "" && re.lastIndex === m.index) re.lastIndex++;
    if (out.length > 20000) break;
  }
  re.lastIndex = 0;
  return out.length ? out : null;
};
String.prototype.matchAll = function (re) {
  var text = String(this);
  if (!__isRegExpValue(re)) {
    throw new TypeError(
      "String.prototype.matchAll called with a " +
      "non-RegExp argument");
  }
  if (!re.global) {
    throw new TypeError(
      "String.prototype.matchAll called with a " +
      "non-global RegExp argument");
  }
  var clone = new RegExp(re.source, re.flags);
  clone.lastIndex = re.lastIndex | 0;
  var done = false;
  var iterator = {};
  iterator.next = function () {
    if (done) return { value: undefined, done: true };
    var m = clone.exec(text);
    if (m === null) {
      done = true;
      return { value: undefined, done: true };
    }
    if (m[0] === "" && clone.lastIndex === m.index) clone.lastIndex++;
    return { value: m, done: false };
  };
  if (typeof Symbol !== "undefined" &&
      Symbol.iterator) {
    iterator[Symbol.iterator] = function () {
      return iterator;
    };
  }
  return iterator;
};
String.prototype.search = function (re) {
  var text = String(this);
  if (!__isRegExpValue(re)) {
    return __nativeStringSearch.call(text, re);
  }
  var clone = new RegExp(
    re.source, re.flags.replace(/[gy]/g, ""));
  var m = clone.exec(text);
  return m ? m.index : -1;
};
function __replaceSubstitution(template, m, text) {
  return String(template).replace(
    /\$\$|\$&|\$`|\$'|\$(\d{1,2})|\$<([^>]+)>/g,
    function (whole, num, name) {
      if (whole === "$$") return "$";
      if (whole === "$&") return m[0];
      if (whole === "$`") {
        return text.slice(0, m.index);
      }
      if (whole === "$'") {
        return text.slice(m.index + m[0].length);
      }
      if (name !== undefined) {
        var groups = m.groups;
        if (!groups) return whole;
        var named = groups[name];
        return named === undefined ? "" : String(named);
      }
      var n = parseInt(num, 10);
      if (n >= 1 && n < m.length) {
        return m[n] === undefined ? "" : String(m[n]);
      }
      if (num.length === 2) {
        var first = parseInt(num.charAt(0), 10);
        if (first >= 1 && first < m.length) {
          return (m[first] === undefined
            ? "" : String(m[first])) +
            num.charAt(1);
        }
      }
      return whole;
    });
}
String.prototype.replace = function (search, replacement) {
  var text = String(this);
  try {
    return __nativeStringReplace.call(
      text, search, replacement);
  } catch (e) {
    if (!__isStackOverflowError(e) ||
        !__isRegExpValue(search) ||
        typeof replacement === "function") {
      // A function replacement is never re-run:
      // the overflow may be the callback's own,
      // and repeating it would double its effects.
      throw e;
    }
  }
  var clone = new RegExp(search.source, search.flags);
  clone.lastIndex = 0;
  var out = "";
  var lastEnd = 0;
  var m;
  var steps = 0;
  while ((m = clone.exec(text)) !== null) {
    if (++steps > 20000) {
      throw new Error(
        "Provider replace pattern was stopped " +
        "(too many steps)");
    }
    out += text.slice(lastEnd, m.index);
    out += __replaceSubstitution(
      replacement, m, text);
    lastEnd = m.index + m[0].length;
    if (m[0] === "" && clone.lastIndex === m.index) clone.lastIndex++;
    if (!clone.global) break;
  }
  out += text.slice(lastEnd);
  return out;
};

var console = {
  log: function () { __xanymeHost.log("log", Array.prototype.join.call(arguments, " ")); },
  info: function () { __xanymeHost.log("info", Array.prototype.join.call(arguments, " ")); },
  warn: function () { __xanymeHost.log("warn", Array.prototype.join.call(arguments, " ")); },
  error: function () { __xanymeHost.log("error", Array.prototype.join.call(arguments, " ")); },
  debug: function () { __xanymeHost.log("debug", Array.prototype.join.call(arguments, " ")); }
};

function §sleep(ms) { __xanymeHost.sleepMs(ms | 0); }
function §getUserPreference(name) {
  var out = JSON.parse(__xanymeHost.pref(String(name)));
  return out.value;
}
var §store = {
  get: function (key) {
    var out = JSON.parse(__xanymeHost.storeGet(String(key)));
    if (out.value === null || out.value === undefined) return undefined;
    try { return JSON.parse(out.value); } catch (e) { return out.value; }
  },
  set: function (key, value) {
    __xanymeHost.storeSet(String(key), JSON.stringify(value === undefined ? null : value));
  },
  remove: function (key) { __xanymeHost.storeSet(String(key), "null"); }
};
var ChromeDP = {
  newBrowser: function () {
    throw new Error("ChromeDP needs a desktop browser — not supported on Android");
  }
};
function §habari(title) {
  var text = String(title || "");
  var ep = text.match(/[- ](\d{1,4})(?:v\d)?\s*(?:\[|\()/);
  return { title: text, episodeNumber: ep ? parseInt(ep[1], 10) : undefined };
}

// fetch: synchronous host road, shared cookie jar
// and User-Agent, private hosts refused host-side.
function __abortError(signal) {
  var reason = signal && signal.reason;
  if (reason !== undefined) return reason;
  var e = new Error("The operation was aborted");
  e.name = "AbortError";
  return e;
}
function __bodyToText(body, headers) {
  if (body === undefined || body === null) return null;
  if (typeof body === "string") return body;
  if (typeof URLSearchParams !== "undefined" &&
      body instanceof URLSearchParams) {
    var hasCt = Object.keys(headers).some(function (n) {
      return n.toLowerCase() === "content-type";
    });
    if (!hasCt) {
      headers["Content-Type"] =
        "application/x-www-form-urlencoded";
    }
    return String(body);
  }
  if (typeof FormData !== "undefined" &&
      body instanceof FormData) {
    var boundary = "----xanyme" +
      Math.floor(Math.random() * 1e9).toString(16);
    headers["Content-Type"] =
      "multipart/form-data; boundary=" + boundary;
    var out = "";
    body.forEach(function (value, key) {
      out += "--" + boundary + "\r\n" +
        "Content-Disposition: form-data; name=\"" +
        key + "\"\r\n\r\n" + String(value) + "\r\n";
    });
    out += "--" + boundary + "--\r\n";
    return out;
  }
  if (typeof Blob !== "undefined" && body instanceof Blob) {
    if (body.type && !Object.keys(headers).some(
        function (n) {
          return n.toLowerCase() === "content-type";
        })) {
      headers["Content-Type"] = body.type;
    }
    return body._text();
  }
  if (body instanceof ArrayBuffer ||
      (typeof ArrayBuffer !== "undefined" &&
       ArrayBuffer.isView && ArrayBuffer.isView(body))) {
    var bytes = __viewBytes(body);
    var text = "";
    for (var i = 0; i < bytes.length; i++) {
      text += String.fromCharCode(bytes[i]);
    }
    return text;
  }
  return JSON.stringify(body);
}
function __viewBytes(input) {
  // Exact view bounds: byteOffset/byteLength honoured
  // (a subarray must not decode its whole buffer).
  if (input instanceof ArrayBuffer) {
    return new Uint8Array(input);
  }
  if (typeof ArrayBuffer !== "undefined" &&
      ArrayBuffer.isView && ArrayBuffer.isView(input)) {
    return new Uint8Array(
      input.buffer, input.byteOffset, input.byteLength);
  }
  if (Array.isArray(input)) return new Uint8Array(input);
  if (input && typeof input.length === "number") {
    return new Uint8Array(input);
  }
  return new Uint8Array(0);
}
function fetch(url, opts) {
  opts = opts || {};
  if (opts.signal && opts.signal.aborted) {
    throw __abortError(opts.signal);
  }
  var headers = {};
  var rawHeaders = opts.headers || {};
  if (rawHeaders && typeof rawHeaders.forEach === "function") {
    rawHeaders.forEach(function (v, k) { headers[k] = v; });
  } else if (rawHeaders && typeof rawHeaders.entries === "function") {
    var entries = rawHeaders.entries();
    for (var pair = entries.next(); !pair.done; pair = entries.next()) {
      headers[pair.value[0]] = String(pair.value[1]);
    }
  } else if (Array.isArray(rawHeaders)) {
    rawHeaders.forEach(function (pair) {
      if (pair && pair.length >= 2) {
        headers[String(pair[0])] = String(pair[1]);
      }
    });
  } else {
    for (var k in rawHeaders) headers[k] = String(rawHeaders[k]);
  }
  var body = __bodyToText(opts.body, headers);
  var res = JSON.parse(__xanymeHost.fetch(JSON.stringify({
    url: String(url),
    method: String(opts.method || "GET"),
    headers: headers,
    body: body
  })));
  if (opts.signal && opts.signal.aborted) {
    throw __abortError(opts.signal);
  }
  if (res.error) throw new Error(res.error);
  var headerMap = res.headers || {};
  return {
    ok: res.status >= 200 && res.status < 300,
    status: res.status,
    statusText: "",
    url: res.url,
    headers: {
      get: function (name) {
        var v = headerMap[String(name).toLowerCase()];
        return v === undefined ? null : v;
      },
      has: function (name) {
        return headerMap[String(name).toLowerCase()] !== undefined;
      },
      forEach: function (cb) {
        for (var name in headerMap) cb(headerMap[name], name);
      }
    },
    text: function () { return res.body; },
    json: function () { return JSON.parse(res.body); },
    clone: function () { return this; }
  };
}

// LoadDoc: jQuery/goquery-shaped subset over jsoup.
function __docElements(html, selector) {
  var rows = JSON.parse(__xanymeHost.docQuery(html, selector));
  return rows.map(function (r) { return __docElement(r); });
}
function __docElement(row) {
  return {
    _row: row,
    tagName: row.tag,
    attr: function (name) {
      var v = row.attrs[String(name).toLowerCase()];
      if (v === undefined) v = row.attrs[String(name)];
      return v === undefined ? undefined : v;
    },
    text: function () { return row.text; },
    html: function () { return row.html; },
    outerHtml: function () { return row.outer; },
    find: function (selector) {
      return __docCollection(__docElements(row.outer, selector));
    },
    children: function (selector) {
      return __docCollection(__docElements(row.outer, selector ? ("> " + selector) : "> *"));
    }
  };
}
function __docCollection(elements) {
  var col = { length: elements.length, _els: elements };
  for (var i = 0; i < elements.length; i++) col[i] = elements[i];
  col.each = function (cb) {
    for (var i = 0; i < elements.length; i++) {
      if (cb(i, elements[i]) === false) break;
    }
    return col;
  };
  col.map = function (cb) {
    var out = [];
    for (var i = 0; i < elements.length; i++) out.push(cb(i, elements[i]));
    return out;
  };
  col.first = function () {
    return __docCollection(elements.length ? [elements[0]] : []);
  };
  col.last = function () {
    return __docCollection(elements.length ? [elements[elements.length - 1]] : []);
  };
  col.eq = function (i) {
    var idx = i < 0 ? elements.length + i : i;
    return __docCollection(elements[idx] ? [elements[idx]] : []);
  };
  col.get = function (i) { return elements[i]; };
  col.toArray = function () { return elements.slice(); };
  col.text = function () {
    return elements.map(function (e) { return e.text(); }).join("");
  };
  col.html = function () {
    return elements.length ? elements[0].html() : undefined;
  };
  col.attr = function (name) {
    return elements.length ? elements[0].attr(name) : undefined;
  };
  col.find = function (selector) {
    var out = [];
    elements.forEach(function (e) {
      e.find(selector)._els.forEach(function (x) { out.push(x); });
    });
    return __docCollection(out);
  };
  col.children = function (selector) {
    var out = [];
    elements.forEach(function (e) {
      e.children(selector)._els.forEach(function (x) { out.push(x); });
    });
    return __docCollection(out);
  };
  col.parent = function () { return __docCollection([]); };
  return col;
}
function LoadDoc(html) {
  var source = String(html || "");
  var doc = function (selector) {
    return __docCollection(__docElements(source, String(selector)));
  };
  doc.find = function (selector) {
    return __docCollection(__docElements(source, String(selector)));
  };
  doc.html = function () { return source; };
  doc.text = function () {
    var rows = JSON.parse(__xanymeHost.docQuery(source, "body"));
    return rows.length ? rows[0].text : "";
  };
  return doc;
}

// base64 + UTF-8 helpers (QuickJS has no atob/btoa
// or TextEncoder in this version).
var __B64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
function btoa(input) {
  var str = String(input), out = "", i = 0;
  while (i < str.length) {
    var a = str.charCodeAt(i++) & 0xFF;
    var b = i < str.length ? str.charCodeAt(i++) & 0xFF : NaN;
    var c = i < str.length ? str.charCodeAt(i++) & 0xFF : NaN;
    out += __B64.charAt(a >> 2);
    out += __B64.charAt(((a & 3) << 4) | (isNaN(b) ? 0 : b >> 4));
    out += isNaN(b) ? "=" : __B64.charAt(((b & 15) << 2) | (isNaN(c) ? 0 : c >> 6));
    out += isNaN(c) ? "=" : __B64.charAt(c & 63);
  }
  return out;
}
function atob(input) {
  var str = String(input).replace(/[^A-Za-z0-9+\/=]/g, ""), out = "", i = 0;
  while (i < str.length) {
    var a = __B64.indexOf(str.charAt(i++));
    var b = __B64.indexOf(str.charAt(i++));
    var c = __B64.indexOf(str.charAt(i++));
    var d = __B64.indexOf(str.charAt(i++));
    out += String.fromCharCode((a << 2) | (b >> 4));
    if (c >= 0 && str.charAt(i - 2) !== "=") {
      out += String.fromCharCode(((b & 15) << 4) | (c >> 2));
    }
    if (d >= 0 && str.charAt(i - 1) !== "=") {
      out += String.fromCharCode(((c & 3) << 6) | d);
    }
  }
  return out;
}
function __utf8Bytes(str) {
  var encoded = unescape(encodeURIComponent(String(str)));
  var bytes = [];
  for (var i = 0; i < encoded.length; i++) bytes.push(encoded.charCodeAt(i) & 0xFF);
  return bytes;
}
function __utf8String(bytes) {
  var encoded = "";
  for (var i = 0; i < bytes.length; i++) encoded += String.fromCharCode(bytes[i] & 0xFF);
  try { return decodeURIComponent(escape(encoded)); } catch (e) { return encoded; }
}
function TextEncoder() {}
TextEncoder.prototype.encode = function (str) {
  var bytes = __utf8Bytes(str || "");
  var out = new Uint8Array(bytes.length);
  for (var i = 0; i < bytes.length; i++) out[i] = bytes[i];
  return out;
};

// URL / URLSearchParams subset.
function URLSearchParams(init) {
  this._pairs = [];
  if (typeof init === "string") {
    var q = init.replace(/^\?/, "");
    if (q) q.split("&").forEach(function (part) {
      var eq = part.indexOf("=");
      var k = eq >= 0 ? part.substring(0, eq) : part;
      var v = eq >= 0 ? part.substring(eq + 1) : "";
      this._pairs.push([decodeURIComponent(k.replace(/\+/g, " ")),
                        decodeURIComponent(v.replace(/\+/g, " "))]);
    }, this);
  } else if (init && typeof init === "object") {
    for (var key in init) this._pairs.push([key, String(init[key])]);
  }
}
URLSearchParams.prototype.get = function (name) {
  for (var i = 0; i < this._pairs.length; i++) {
    if (this._pairs[i][0] === name) return this._pairs[i][1];
  }
  return null;
};
URLSearchParams.prototype.has = function (name) { return this.get(name) !== null; };
URLSearchParams.prototype.set = function (name, value) {
  this.delete(name); this._pairs.push([name, String(value)]);
};
URLSearchParams.prototype.append = function (name, value) {
  this._pairs.push([name, String(value)]);
};
URLSearchParams.prototype.delete = function (name) {
  this._pairs = this._pairs.filter(function (p) { return p[0] !== name; });
};
URLSearchParams.prototype.toString = function () {
  return this._pairs.map(function (p) {
    return encodeURIComponent(p[0]) + "=" + encodeURIComponent(p[1]);
  }).join("&");
};
URLSearchParams.prototype.forEach = function (cb) {
  this._pairs.forEach(function (p) { cb(p[1], p[0]); });
};
function URL(url, base) {
  var href = String(url);
  if (base && !/^[a-zA-Z][a-zA-Z0-9+.-]*:/.test(href)) {
    var b = new URL(base);
    if (href.indexOf("//") === 0) href = b.protocol + href;
    else if (href.charAt(0) === "/") href = b.origin + href;
    else href = b.origin + b.pathname.replace(/[^/]*$/, "") + href;
  }
  var m = href.match(/^([a-zA-Z][a-zA-Z0-9+.-]*:)\/\/([^/?#]*)([^?#]*)(\?[^#]*)?(#.*)?$/);
  if (!m) throw new Error("Invalid URL: " + href);
  this.protocol = m[1].toLowerCase();
  this.host = m[2];
  var colon = this.host.lastIndexOf(":");
  this.hostname = colon >= 0 ? this.host.substring(0, colon) : this.host;
  this.port = colon >= 0 ? this.host.substring(colon + 1) : "";
  this.pathname = m[3] || "/";
  this.search = m[4] || "";
  this.hash = m[5] || "";
  this.origin = this.protocol + "//" + this.host;
  this.href = href;
  this.searchParams = new URLSearchParams(this.search);
}
URL.prototype.toString = function () {
  var q = this.searchParams.toString();
  return this.origin + this.pathname + (q ? "?" + q : "") + this.hash;
};

// CryptoJS subset: encoders, digests, HMAC, AES
// CBC/ECB with Pkcs7/Zero/No padding, OpenSSL
// passphrase format. Other modes/paddings fail
// plainly instead of guessing.
function __WordArray(bytes) {
  this._bytes = bytes || [];
  this.sigBytes = this._bytes.length;
  this.words = [];
  for (var i = 0; i < this._bytes.length; i += 4) {
    var w = 0;
    for (var j = 0; j < 4; j++) {
      w = (w << 8) | (this._bytes[i + j] || 0);
    }
    this.words.push(w | 0);
  }
}
__WordArray.prototype.toString = function (encoder) {
  if (encoder && encoder.stringify) return encoder.stringify(this);
  return __encHex.stringify(this);
};
__WordArray.prototype.concat = function (other) {
  return new __WordArray(this._bytes.concat(__toBytes(other)));
};
function __toBytes(value) {
  if (value === null || value === undefined) return [];
  if (value instanceof __WordArray) return value._bytes.slice();
  if (typeof value === "string") return __utf8Bytes(value);
  if (value && value._bytes) return value._bytes.slice();
  return __utf8Bytes(String(value));
}
function __bytesToB64(bytes) {
  var bin = "";
  for (var i = 0; i < bytes.length; i++) bin += String.fromCharCode(bytes[i] & 0xFF);
  return btoa(bin);
}
function __b64ToBytes(b64) {
  var bin = atob(String(b64).replace(/\s/g, ""));
  var bytes = [];
  for (var i = 0; i < bin.length; i++) bytes.push(bin.charCodeAt(i) & 0xFF);
  return bytes;
}
var __encHex = {
  stringify: function (wa) {
    return __toBytes(wa).map(function (b) {
      return ("0" + (b & 0xFF).toString(16)).slice(-2);
    }).join("");
  },
  parse: function (hex) {
    var bytes = [], str = String(hex);
    for (var i = 0; i + 1 < str.length; i += 2) {
      bytes.push(parseInt(str.substring(i, i + 2), 16));
    }
    return new __WordArray(bytes);
  }
};
var __encBase64 = {
  stringify: function (wa) { return __bytesToB64(__toBytes(wa)); },
  parse: function (b64) { return new __WordArray(__b64ToBytes(b64)); }
};
var __encUtf8 = {
  stringify: function (wa) { return __utf8String(__toBytes(wa)); },
  parse: function (str) { return new __WordArray(__utf8Bytes(str)); }
};
var __encLatin1 = {
  stringify: function (wa) {
    return __toBytes(wa).map(function (b) {
      return String.fromCharCode(b & 0xFF);
    }).join("");
  },
  parse: function (str) {
    var bytes = [];
    for (var i = 0; i < String(str).length; i++) {
      bytes.push(String(str).charCodeAt(i) & 0xFF);
    }
    return new __WordArray(bytes);
  }
};
function __cryptoCall(req) {
  var res = JSON.parse(__xanymeHost.crypto(JSON.stringify(req)));
  if (res.error) throw new Error(res.error);
  return res;
}
function __digest(algo) {
  return function (message) {
    var res = __cryptoCall({ op: "digest", algo: algo,
      data: __bytesToB64(__toBytes(message)) });
    return new __WordArray(__b64ToBytes(res.b64));
  };
}
function __hmac(algo) {
  return function (message, key) {
    var res = __cryptoCall({ op: "hmac", algo: algo,
      key: __bytesToB64(__toBytes(key)),
      data: __bytesToB64(__toBytes(message)) });
    return new __WordArray(__b64ToBytes(res.b64));
  };
}
var CryptoJS = {
  enc: { Hex: __encHex, Base64: __encBase64, Utf8: __encUtf8,
         Latin1: __encLatin1 },
  lib: { WordArray: { create: function (words) {
    if (words instanceof __WordArray) return words;
    if (typeof words === "string") return __encUtf8.parse(words);
    return new __WordArray([]);
  } } },
  mode: { CBC: "CBC", ECB: "ECB", CFB: "CFB", OFB: "OFB", CTR: "CTR" },
  pad: { Pkcs7: "Pkcs7", NoPadding: "NoPadding",
         ZeroPadding: "ZeroPadding" },
  MD5: __digest("MD5"),
  SHA1: __digest("SHA-1"),
  SHA256: __digest("SHA-256"),
  SHA512: __digest("SHA-512"),
  SHA384: __digest("SHA-384"),
  HmacMD5: __hmac("HmacMD5"),
  HmacSHA1: __hmac("HmacSHA1"),
  HmacSHA256: __hmac("HmacSHA256"),
  HmacSHA512: __hmac("HmacSHA512"),
  AES: {
    encrypt: function (message, key, cfg) {
      cfg = cfg || {};
      var data = __toBytes(message);
      var keyBytes, ivBytes = cfg.iv ? __toBytes(cfg.iv) : [], salt = null;
      if (typeof key === "string") {
        salt = [];
        for (var i = 0; i < 8; i++) salt.push((Math.random() * 256) | 0);
        var derived = __cryptoCall({ op: "evp",
          password: __bytesToB64(__utf8Bytes(key)),
          salt: __bytesToB64(salt), keyLen: 32, ivLen: 16 });
        keyBytes = __b64ToBytes(derived.key);
        ivBytes = __b64ToBytes(derived.iv);
      } else {
        keyBytes = __toBytes(key);
      }
      var res = __cryptoCall({ op: "aes", encrypt: true,
        mode: cfg.mode || "CBC", pad: cfg.padding || "Pkcs7",
        key: __bytesToB64(keyBytes), iv: __bytesToB64(ivBytes),
        data: __bytesToB64(data) });
      var cipherBytes = __b64ToBytes(res.b64);
      return {
        ciphertext: new __WordArray(cipherBytes),
        key: new __WordArray(keyBytes),
        iv: new __WordArray(ivBytes),
        salt: salt ? new __WordArray(salt) : undefined,
        toString: function () {
          if (salt) {
            return __bytesToB64(__utf8Bytes("Salted__").concat(salt).concat(cipherBytes));
          }
          return __bytesToB64(cipherBytes);
        }
      };
    },
    decrypt: function (cipher, key, cfg) {
      cfg = cfg || {};
      var cipherBytes, salt = null;
      if (typeof cipher === "string") {
        cipherBytes = __b64ToBytes(cipher);
      } else if (cipher && cipher.ciphertext) {
        cipherBytes = __toBytes(cipher.ciphertext);
        if (cipher.salt) salt = __toBytes(cipher.salt);
      } else {
        cipherBytes = __toBytes(cipher);
      }
      if (cipherBytes.length > 16 &&
          __utf8String(cipherBytes.slice(0, 8)) === "Salted__") {
        salt = cipherBytes.slice(8, 16);
        cipherBytes = cipherBytes.slice(16);
      }
      var keyBytes, ivBytes = cfg.iv ? __toBytes(cfg.iv) : [];
      if (typeof key === "string") {
        if (!salt) throw new Error("CryptoJS passphrase decrypt needs the OpenSSL salted format");
        var derived = __cryptoCall({ op: "evp",
          password: __bytesToB64(__utf8Bytes(key)),
          salt: __bytesToB64(salt), keyLen: 32, ivLen: 16 });
        keyBytes = __b64ToBytes(derived.key);
        ivBytes = __b64ToBytes(derived.iv);
      } else {
        keyBytes = __toBytes(key);
      }
      var res = __cryptoCall({ op: "aes", encrypt: false,
        mode: cfg.mode || "CBC", pad: cfg.padding || "Pkcs7",
        key: __bytesToB64(keyBytes), iv: __bytesToB64(ivBytes),
        data: __bytesToB64(cipherBytes) });
      return new __WordArray(__b64ToBytes(res.b64));
    }
  }
};

// Row 334 harness completeness: globals providers
// commonly touch. All inside the isolate; eval stays
// isolate-only, no host/file/token access added.
function AbortSignal() {
  this.aborted = false;
  this.reason = undefined;
  this._listeners = [];
}
AbortSignal.prototype.addEventListener = function (type, cb) {
  if (type === "abort" && typeof cb === "function") {
    this._listeners.push(cb);
  }
};
AbortSignal.prototype.removeEventListener = function (type, cb) {
  this._listeners = this._listeners.filter(function (f) {
    return f !== cb;
  });
};
AbortSignal.prototype.throwIfAborted = function () {
  if (this.aborted) throw __abortError(this);
};
function AbortController() {
  this.signal = new AbortSignal();
}
AbortController.prototype.abort = function (reason) {
  if (this.signal.aborted) return;
  this.signal.aborted = true;
  this.signal.reason = reason;
  var listeners = this.signal._listeners.slice();
  this.signal._listeners = [];
  listeners.forEach(function (cb) {
    try { cb({ type: "abort" }); } catch (e) {}
  });
};
function TextDecoder(label) {
  this.encoding = String(label || "utf-8").toLowerCase();
}
TextDecoder.prototype.decode = function (input) {
  if (!input) return "";
  var bytes = __viewBytes(input);
  if (this.encoding.indexOf("utf-16") === 0) {
    var out16 = "";
    var le = this.encoding !== "utf-16be";
    for (var i = 0; i + 1 < bytes.length; i += 2) {
      out16 += String.fromCharCode(le
        ? (bytes[i] | (bytes[i + 1] << 8))
        : ((bytes[i] << 8) | bytes[i + 1]));
    }
    return out16;
  }
  var arr = [];
  for (var j = 0; j < bytes.length; j++) arr.push(bytes[j]);
  return __utf8String(arr);
};
function Headers(init) {
  this._map = {};
  if (!init) return;
  var self = this;
  if (Array.isArray(init)) {
    init.forEach(function (pair) {
      if (pair && pair.length >= 2) {
        self.append(String(pair[0]), String(pair[1]));
      }
    });
  } else if (typeof init.forEach === "function") {
    init.forEach(function (v, k) { self.set(k, v); });
  } else if (typeof init.entries === "function") {
    var entries = init.entries();
    for (var pair = entries.next(); !pair.done;
         pair = entries.next()) {
      self.append(String(pair.value[0]),
                  String(pair.value[1]));
    }
  } else {
    for (var k in init) this.set(k, init[k]);
  }
}
Headers.prototype.get = function (k) {
  var v = this._map[String(k).toLowerCase()];
  return v === undefined ? null : v;
};
Headers.prototype.set = function (k, v) {
  this._map[String(k).toLowerCase()] = String(v);
};
Headers.prototype.append = function (k, v) {
  var old = this.get(k);
  this.set(k, old ? old + ", " + v : v);
};
Headers.prototype.has = function (k) {
  return this.get(k) !== null;
};
Headers.prototype.delete = function (k) {
  delete this._map[String(k).toLowerCase()];
};
Headers.prototype.forEach = function (cb) {
  for (var k in this._map) cb(this._map[k], k, this);
};
Headers.prototype.entries = function () {
  var pairs = [];
  for (var k in this._map) pairs.push([k, this._map[k]]);
  var i = 0;
  return { next: function () {
    return i < pairs.length
      ? { value: pairs[i++], done: false }
      : { value: undefined, done: true };
  } };
};
Headers.prototype.keys = function () {
  var keys = Object.keys(this._map), i = 0;
  return { next: function () {
    return i < keys.length
      ? { value: keys[i++], done: false }
      : { value: undefined, done: true };
  } };
};
Headers.prototype.values = function () {
  var map = this._map;
  var vals = Object.keys(map).map(function (k) {
    return map[k];
  }), i = 0;
  return { next: function () {
    return i < vals.length
      ? { value: vals[i++], done: false }
      : { value: undefined, done: true };
  } };
};
function Blob(parts, opts) {
  this._parts = parts || [];
  this.type = (opts && opts.type) || "";
  var size = 0;
  this._parts.forEach(function (part) {
    if (typeof part === "string") {
      size += __utf8Bytes(part).length;
    } else if (part instanceof Blob) {
      size += part.size;
    } else if (part instanceof ArrayBuffer ||
        (ArrayBuffer.isView && ArrayBuffer.isView(part))) {
      size += __viewBytes(part).length;
    } else {
      size += __utf8Bytes(String(part)).length;
    }
  });
  this.size = size;
}
Blob.prototype._text = function () {
  return this._parts.map(function (part) {
    if (typeof part === "string") return part;
    if (part instanceof Blob) return part._text();
    if (part instanceof ArrayBuffer ||
        (ArrayBuffer.isView && ArrayBuffer.isView(part))) {
      var bytes = __viewBytes(part), out = "";
      for (var i = 0; i < bytes.length; i++) {
        out += String.fromCharCode(bytes[i]);
      }
      return out;
    }
    return String(part);
  }).join("");
};
Blob.prototype.text = function () {
  return __SyncPromise.resolve(this._text());
};
Blob.prototype.arrayBuffer = function () {
  var bytes = __utf8Bytes(this._text());
  var buffer = new ArrayBuffer(bytes.length);
  var view = new Uint8Array(buffer);
  for (var i = 0; i < bytes.length; i++) view[i] = bytes[i];
  return __SyncPromise.resolve(buffer);
};
Blob.prototype.slice = function (start, end, type) {
  var text = this._text();
  return new Blob(
    [text.slice(start || 0,
                end === undefined ? text.length : end)],
    { type: type || this.type });
};
function FormData() { this._entries = []; }
FormData.prototype.append = function (k, v) {
  this._entries.push([String(k),
    v instanceof Blob ? v._text() : String(v)]);
};
FormData.prototype.set = function (k, v) {
  this.delete(k);
  this.append(k, v);
};
FormData.prototype.get = function (k) {
  for (var i = 0; i < this._entries.length; i++) {
    if (this._entries[i][0] === String(k)) {
      return this._entries[i][1];
    }
  }
  return null;
};
FormData.prototype.getAll = function (k) {
  return this._entries.filter(function (e) {
    return e[0] === String(k);
  }).map(function (e) { return e[1]; });
};
FormData.prototype.has = function (k) {
  return this.get(k) !== null;
};
FormData.prototype.delete = function (k) {
  this._entries = this._entries.filter(function (e) {
    return e[0] !== String(k);
  });
};
FormData.prototype.forEach = function (cb) {
  this._entries.forEach(function (e) { cb(e[1], e[0]); });
};
FormData.prototype.entries = function () {
  var entries = this._entries.slice(), i = 0;
  return { next: function () {
    return i < entries.length
      ? { value: entries[i++], done: false }
      : { value: undefined, done: true };
  } };
};
// Monotonic performance.now: never goes backwards
// even if the wall clock does.
var __perfLast = 0;
var __perfStart = Date.now();
var performance = {
  now: function () {
    var elapsed = Date.now() - __perfStart;
    if (elapsed <= __perfLast) {
      __perfLast += 0.001;
    } else {
      __perfLast = elapsed;
    }
    return __perfLast;
  },
  timeOrigin: __perfStart
};
var navigator = {
  userAgent: "Mozilla/5.0 (Linux; Android 10; K) " +
    "AppleWebKit/537.36 (KHTML, like Gecko) " +
    "Chrome/135.0.0.0 Mobile Safari/537.36",
  language: "en"
};
var crypto = {
  getRandomValues: function (arr) {
    if (!arr || typeof arr.length !== "number" ||
        !(arr instanceof Uint8Array ||
          arr instanceof Int8Array ||
          arr instanceof Uint8ClampedArray ||
          arr instanceof Int16Array ||
          arr instanceof Uint16Array ||
          arr instanceof Int32Array ||
          arr instanceof Uint32Array)) {
      throw new Error(
        "crypto.getRandomValues needs an integer typed array");
    }
    if (arr.byteLength > 65536) {
      throw new Error(
        "crypto.getRandomValues quota exceeded");
    }
    var bytes = new Uint8Array(
      arr.buffer, arr.byteOffset, arr.byteLength);
    for (var i = 0; i < bytes.length; i++) {
      bytes[i] = Math.floor(Math.random() * 256);
    }
    return arr;
  },
  randomUUID: function () {
    return "xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx"
      .replace(/[xy]/g, function (c) {
        var r = Math.random() * 16 | 0;
        return (c === "x" ? r : (r & 0x3 | 0x8))
          .toString(16);
      });
  }
};
function structuredClone(value) {
  // Honest limits: functions/symbols/host objects
  // cannot clone — plain error, never a silent
  // JSON-shaped loss. Date/RegExp/Map/Set/typed
  // arrays/ArrayBuffer clone as themselves.
  var seen = [];
  function clone(v) {
    if (v === null || v === undefined) return v;
    var type = typeof v;
    if (type === "function" || type === "symbol") {
      throw new Error(
        "structuredClone cannot clone " + type + " values");
    }
    if (type !== "object") return v;
    if (v instanceof Date) return new Date(v.getTime());
    if (v instanceof RegExp) {
      return new RegExp(v.source, v.flags);
    }
    if (v instanceof ArrayBuffer) return v.slice(0);
    if (ArrayBuffer.isView && ArrayBuffer.isView(v)) {
      if (typeof DataView !== "undefined" &&
          v instanceof DataView) {
        return new DataView(
          v.buffer.slice(
            v.byteOffset, v.byteOffset + v.byteLength));
      }
      return new v.constructor(v);
    }
    if (seen.indexOf(v) !== -1) {
      throw new Error(
        "structuredClone cannot clone circular data in this sandbox");
    }
    seen.push(v);
    try {
      if (Array.isArray(v)) return v.map(clone);
      if (typeof Map !== "undefined" && v instanceof Map) {
        var map = new Map();
        v.forEach(function (val, key) {
          map.set(clone(key), clone(val));
        });
        return map;
      }
      if (typeof Set !== "undefined" && v instanceof Set) {
        var set = new Set();
        v.forEach(function (val) { set.add(clone(val)); });
        return set;
      }
      var out = {};
      for (var k in v) out[k] = clone(v[k]);
      return out;
    } finally {
      seen.pop();
    }
  }
  return clone(value);
}

// Explicit globals: later evaluate() calls must
// find these whatever the engine's script
// scoping does with top-level declarations.
globalThis.fetch = fetch;
globalThis.LoadDoc = LoadDoc;
globalThis.CryptoJS = CryptoJS;
globalThis.console = console;
globalThis.Promise = __SyncPromise;
globalThis.setTimeout = setTimeout;
globalThis.setInterval = setInterval;
globalThis.clearTimeout = clearTimeout;
globalThis.clearInterval = clearInterval;
globalThis.§getUserPreference = §getUserPreference;
globalThis.§store = §store;
globalThis.§sleep = §sleep;
globalThis.§habari = §habari;
globalThis.ChromeDP = ChromeDP;
globalThis.__xanymeCall = __xanymeCall;
globalThis.AbortController = AbortController;
globalThis.AbortSignal = AbortSignal;
globalThis.TextDecoder = TextDecoder;
globalThis.TextEncoder = TextEncoder;
globalThis.Headers = Headers;
globalThis.Blob = Blob;
globalThis.FormData = FormData;
globalThis.performance = performance;
globalThis.navigator = navigator;
globalThis.crypto = crypto;
globalThis.structuredClone = structuredClone;
globalThis.URL = URL;
globalThis.URLSearchParams = URLSearchParams;
globalThis.atob = atob;
globalThis.btoa = btoa;
globalThis.queueMicrotask = queueMicrotask;

"""
