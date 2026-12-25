// FloatBot page script. Injected into the MT5 web terminal.
// 1) autologin(login, password, server)  2) teach(name)  3) start()/stop() strategy loop
(function () {
  if (window.__fb) return;

  var S = {};
  try { S = JSON.parse(FloatBot.getSelectors() || "{}"); } catch (e) {}

  // ---- safety limits (edit these) ----
  var CFG = {
    pollMs: 1000,          // how often to read the price
    maxHistory: 600,       // price points kept for the strategy
    cooldownSec: 60,       // minimum seconds between new trades
    maxTradesPerDay: 10    // hard cap on new trades per day
  };

  // ======================= YOUR STRATEGY GOES HERE =======================
  // prices: array of numbers read from the element you taught as "price" (oldest first).
  // Return "buy", "sell", "close" or null (do nothing).
  // It does nothing until you write rules.
  window.__strategy = function (prices) {
    return null;
  };
  // =======================================================================

  var hist = [];
  var timer = null;
  var teachName = "";
  var trades = 0;
  var day = new Date().toDateString();
  var lastTrade = 0;

  function say(m) { try { FloatBot.status(String(m)); } catch (e) {} }

  // ---------- helpers ----------
  function visible(el) {
    return !!(el && (el.offsetWidth || el.offsetHeight || el.getClientRects().length));
  }

  function setVal(el, v) {
    var proto = Object.getPrototypeOf(el);
    var desc = Object.getOwnPropertyDescriptor(proto, "value");
    if (desc && desc.set) desc.set.call(el, v); else el.value = v;
    el.dispatchEvent(new Event("input", { bubbles: true }));
    el.dispatchEvent(new Event("change", { bubbles: true }));
  }

  function cssPath(el) {
    var parts = [];
    while (el && el.nodeType === 1 && parts.length < 7) {
      if (el.id) { parts.unshift("#" + (window.CSS && CSS.escape ? CSS.escape(el.id) : el.id)); break; }
      var tag = el.tagName.toLowerCase();
      var parent = el.parentElement;
      if (parent) {
        var same = Array.prototype.filter.call(parent.children, function (c) { return c.tagName === el.tagName; });
        if (same.length > 1) tag += ":nth-of-type(" + (same.indexOf(el) + 1) + ")";
      }
      parts.unshift(tag);
      el = parent;
    }
    return parts.join(" > ");
  }

  function find(name) {
    if (!S[name]) return null;
    try { return document.querySelector(S[name]); } catch (e) { return null; }
  }

  function clickEl(el) {
    ["pointerdown", "mousedown", "pointerup", "mouseup", "click"].forEach(function (t) {
      el.dispatchEvent(new MouseEvent(t, { bubbles: true, cancelable: true, view: window }));
    });
  }

  function clickNamed(name) {
    var el = find(name);
    if (!el) { say("Can't find '" + name + "'. Use Teach to set it again."); return false; }
    clickEl(el);
    return true;
  }

  function readPrice() {
    var el = find("price");
    if (!el) return null;
    var t = (el.value !== undefined && el.value !== "" ? el.value : el.textContent) || "";
    var n = parseFloat(String(t).replace(/,/g, "").replace(/[^0-9.\-]/g, ""));
    return isFinite(n) ? n : null;
  }

  // ---------- login ----------
  function autologin(login, password, server) {
    var tries = 0;
    var t = setInterval(function () {
      tries++;
      var pw = Array.prototype.filter.call(document.querySelectorAll("input[type=password]"), visible)[0];
      if (!pw) {
        if (tries > 60) { clearInterval(t); say("Login form not found (maybe already logged in)."); }
        return;
      }
      clearInterval(t);
      var inputs = Array.prototype.filter.call(document.querySelectorAll("input"), function (i) {
        var ty = (i.type || "text").toLowerCase();
        return visible(i) && ["text", "number", "tel", "email", ""].indexOf(ty) >= 0;
      });
      function label(i) { return ((i.name || "") + " " + (i.id || "") + " " + (i.placeholder || "") + " " + (i.getAttribute("aria-label") || "")).toLowerCase(); }
      var loginEl = inputs.filter(function (i) { return /login|account|user|id/.test(label(i)); })[0] || inputs[0];
      var serverEl = inputs.filter(function (i) { return /server/.test(label(i)); })[0] || (inputs.length > 1 ? inputs[1] : null);
      if (loginEl) setVal(loginEl, login);
      setVal(pw, password);
      if (serverEl && server) setVal(serverEl, server);
      setTimeout(function () {
        var btn = Array.prototype.filter.call(document.querySelectorAll("button, input[type=submit], [role=button]"), function (b) {
          return visible(b) && /log\s?in|sign\s?in|connect/i.test((b.textContent || b.value || ""));
        })[0];
        if (btn) { clickEl(btn); say("Login submitted. If it didn't work, fix the Server field by hand."); }
        else say("Filled the form but found no Login button. Tap it yourself.");
      }, 600);
    }, 500);
  }

  // ---------- teach mode ----------
  function stopTeachEvents(ev) {
    if (!teachName) return;
    ev.stopPropagation();
  }
  ["pointerdown", "mousedown", "touchstart", "pointerup", "mouseup", "touchend"].forEach(function (t) {
    document.addEventListener(t, stopTeachEvents, true);
  });
  document.addEventListener("click", function (ev) {
    if (!teachName) return;
    ev.preventDefault();
    ev.stopPropagation();
    ev.stopImmediatePropagation();
    var sel = cssPath(ev.target);
    S[teachName] = sel;
    try { FloatBot.saveSelector(teachName, sel); FloatBot.teachDone(); } catch (e) {}
    say("Saved '" + teachName + "'. Teach the next one or press Start.");
    teachName = "";
  }, true);

  // ---------- strategy loop ----------
  function tick() {
    var today = new Date().toDateString();
    if (today !== day) { day = today; trades = 0; }
    var p = readPrice();
    if (p === null) { say("Running, but can't read the price. Teach 'price'."); return; }
    hist.push(p);
    if (hist.length > CFG.maxHistory) hist.shift();

    var action;
    try { action = window.__strategy(hist.slice()); }
    catch (e) { say("Strategy error: " + e.message); return; }

    if (!action) { say("Running. Price " + p + " | trades today " + trades + "/" + CFG.maxTradesPerDay); return; }
    if (action === "close") { if (clickNamed("close")) say("CLOSE sent @ " + p); return; }
    if (action !== "buy" && action !== "sell") return;
    if (trades >= CFG.maxTradesPerDay) { say("Daily trade limit reached. Not trading."); return; }
    if (Date.now() - lastTrade < CFG.cooldownSec * 1000) return;
    if (clickNamed(action)) {
      trades++;
      lastTrade = Date.now();
      say(action.toUpperCase() + " #" + trades + " @ " + p);
    }
  }

  window.__fb = {
    autologin: autologin,
    teach: function (name) { teachName = name || ""; },
    start: function () {
      if (timer) return;
      if (!find("buy") || !find("sell")) say("Warning: teach 'buy' and 'sell' before trading.");
      timer = setInterval(tick, CFG.pollMs);
      say("Started.");
    },
    stop: function () {
      if (timer) { clearInterval(timer); timer = null; }
      say("Stopped.");
    }
  };
})();
