// FloatBot Race AI strategy for the Deriv MT5 web terminal.
// Builds 1-minute candles from live terminal prices, applies the Race bend/momentum
// entry model, and learns from the observed result of each completed position.
(function () {
  if (window.__fb) return;

  var S = {};
  try { S = JSON.parse(FloatBot.getSelectors() || "{}"); } catch (e) {}

  var CFG = {
    pollMs: 1000,
    timeframeMs: 60000,
    maxCandles: 600,
    cooldownMs: 5000,
    volume: "0.01",
    stopRangeMultiple: 1.5,
    closeAbove: 0.00,
    entryTimeoutMs: 20000
  };

  var candles = [];
  var forming = null;
  var timer = null;
  var teachName = "";
  var lastEntryAt = 0;
  var pendingEntry = null;
  var activeTrade = null;
  var lastProfit = null;
  var wasOpen = false;
  var demoServer = "";

  function say(m) { try { FloatBot.status(String(m)); } catch (e) {} }
  function visible(el) {
    return !!(el && (el.offsetWidth || el.offsetHeight || el.getClientRects().length));
  }
  function find(name) {
    if (!S[name]) return null;
    try { return document.querySelector(S[name]); } catch (e) { return null; }
  }
  function textOf(el) { return el ? String(el.value !== undefined && el.value !== "" ? el.value : el.textContent || "").trim() : ""; }
  function setVal(el, value) {
    if (!el || !visible(el)) return false;
    if (el.isContentEditable) {
      el.textContent = String(value);
    } else if ("value" in el) {
      var proto = Object.getPrototypeOf(el);
      var desc = Object.getOwnPropertyDescriptor(proto, "value");
      if (desc && desc.set) desc.set.call(el, String(value)); else el.value = String(value);
    } else {
      return false;
    }
    el.dispatchEvent(new Event("input", { bubbles: true }));
    el.dispatchEvent(new Event("change", { bubbles: true }));
    el.dispatchEvent(new Event("blur", { bubbles: true }));
    return true;
  }
  function clickEl(el) {
    if (!el || !visible(el)) return false;
    ["pointerdown", "mousedown", "pointerup", "mouseup", "click"].forEach(function (t) {
      el.dispatchEvent(new MouseEvent(t, { bubbles: true, cancelable: true, view: window }));
    });
    return true;
  }
  function clickNamed(name) {
    var el = find(name);
    if (!el || !visible(el)) { say("Can't find visible '" + name + "' control. Teach it again."); return false; }
    return clickEl(el);
  }
  function readPrice() {
    var el = find("price");
    if (!el || !visible(el)) return null;
    var n = parseFloat(textOf(el).replace(/,/g, "").replace(/[^0-9.\-]/g, ""));
    return isFinite(n) ? n : null;
  }
  function readProfit() {
    var el = find("profit");
    if (!el || !visible(el)) return null;
    var raw = textOf(el).replace(/,/g, "");
    var matches = raw.match(/[-+]?\d+(?:\.\d+)?/g);
    if (!matches || !matches.length) return null;
    var n = Number(matches[matches.length - 1]);
    return isFinite(n) ? n : null;
  }
  function hasPosition() {
    var el = find("position");
    if (!el || !visible(el)) return false;
    var t = textOf(el);
    return !!t && !/no open positions|no positions|empty|symbol/i.test(t);
  }
  function decimalsFor(price) {
    var raw = textOf(find("price"));
    var m = raw.match(/\.(\d+)/);
    return m ? Math.min(8, m[1].length) : 2;
  }
  function updateCandle(price, now) {
    var bucket = Math.floor(now / CFG.timeframeMs);
    if (!forming) {
      forming = { bucket: bucket, open: price, high: price, low: price, close: price };
      return false;
    }
    if (bucket !== forming.bucket) {
      if (bucket > forming.bucket) {
        candles.push(forming);
        if (candles.length > CFG.maxCandles) candles.shift();
        forming = { bucket: bucket, open: price, high: price, low: price, close: price };
        return true;
      }
      return false;
    }
    forming.high = Math.max(forming.high, price);
    forming.low = Math.min(forming.low, price);
    forming.close = price;
    return false;
  }

  // Race AI: the prior candles form the straight; a counter candle with a rejection
  // wick is a bend. The learner chooses BUY/SELL using persisted contextual Q-values.
  function raceCandidate() {
    if (candles.length < 5) return null;
    var lastFive = candles.slice(-5);
    var prior = lastFive.slice(0, 4);
    var last = lastFive[4];
    var priorMove = prior.reduce(function (sum, c) { return sum + c.close - c.open; }, 0);
    var priorRange = prior.reduce(function (sum, c) { return sum + Math.max(c.high - c.low, 1e-9); }, 0) / prior.length;
    var lastRange = Math.max(last.high - last.low, 1e-9);
    var lastBody = last.close - last.open;
    var upperWick = last.high - Math.max(last.open, last.close);
    var lowerWick = Math.min(last.open, last.close) - last.low;
    var trend = priorMove >= 0 ? 1 : -1;
    var counterBody = trend > 0 ? lastBody < 0 : lastBody > 0;
    var rejectionWick = trend > 0 ? lowerWick : upperWick;
    var bend = Math.max(0, Math.min(1, rejectionWick / lastRange));
    var momentum = Math.max(-2, Math.min(2, priorMove / Math.max(priorRange * prior.length, 1e-9)));
    var turning = counterBody && bend >= 0.30;
    var intended = turning ? (trend > 0 ? "SELL" : "BUY") :
      momentum > 0.08 ? "BUY" : momentum < -0.08 ? "SELL" : null;
    if (!intended) return null;
    var strength = Math.max(0, Math.min(100, Math.floor(Math.abs(momentum) * 35 + bend * 45)));
    return {
      intended: intended,
      strength: strength,
      bendBucket: Math.max(0, Math.min(9, Math.floor(bend * 10))),
      momentumBucket: Math.max(0, Math.min(7, Math.floor(Math.abs(momentum) * 4))),
      score: Math.abs(momentum) + bend * 1.5
    };
  }

  function keyFor(state, direction, strength) {
    var bucket = Math.floor(Math.max(0, Math.min(100, strength)) / 10) * 10;
    return "floatbot.race.DEMO|" + state + "|" + direction + "|" + bucket;
  }
  function estimate(key) {
    var q = Number(localStorage.getItem(key + ".q") || 0);
    var n = Number(localStorage.getItem(key + ".n") || 0);
    return { q: isFinite(q) ? q : 0, n: isFinite(n) ? n : 0 };
  }
  function learn(key, won) {
    if (!key) return;
    var old = estimate(key);
    var reward = won ? 1 : -1;
    var next = old.q + 0.15 * (reward - old.q);
    localStorage.setItem(key + ".q", String(next));
    localStorage.setItem(key + ".n", String(old.n + 1));
    say("Race AI learned " + (won ? "WIN" : "LOSS") + " · Q " + next.toFixed(2) + " · " + (old.n + 1) + " samples");
  }
  function chooseDirection(candidate) {
    var state = "RACE_BEND_" + candidate.bendBucket + "_MOM_" + candidate.momentumBucket;
    var buyKey = keyFor(state, "BUY", candidate.strength);
    var sellKey = keyFor(state, "SELL", candidate.strength);
    var buy = estimate(buyKey);
    var sell = estimate(sellKey);
    var total = buy.n + sell.n;
    var explore = total < 10 ? 0.30 : 0.12;
    var direction;
    if (Math.random() < explore || buy.q === sell.q) direction = Math.random() < 0.5 ? "BUY" : "SELL";
    else direction = buy.q > sell.q ? "BUY" : "SELL";
    return {
      direction: direction,
      key: direction === "BUY" ? buyKey : sellKey,
      buy: buy,
      sell: sell,
      state: state
    };
  }
  function stopPrice(entry, direction) {
    if (candles.length < 4) return null;
    var sample = candles.slice(-5);
    var avgRange = sample.reduce(function (sum, c) { return sum + Math.max(c.high - c.low, 0); }, 0) / sample.length;
    var distance = avgRange * CFG.stopRangeMultiple;
    if (!isFinite(distance) || distance <= 0) return null;
    var decimals = decimalsFor(entry);
    var level = direction === "BUY" ? entry - distance : entry + distance;
    return level.toFixed(decimals);
  }
  function readyToTrade() {
    return !!find("buy") && !!find("sell") && !!find("volume") && !!find("sl") &&
      !!find("position") && !!find("profit") && !!find("close");
  }
  function handlePosition(price) {
    var open = hasPosition();
    var profit = readProfit();
    if (open) {
      wasOpen = true;
      if (profit !== null) lastProfit = profit;
      if (!activeTrade && pendingEntry) {
        activeTrade = pendingEntry;
        pendingEntry = null;
        say("Race AI position confirmed · " + activeTrade.direction + " · volume " + CFG.volume);
      }
      if (profit !== null && profit > CFG.closeAbove && !activeTrade?.closing) {
        if (clickNamed("close")) {
          if (activeTrade) activeTrade.closing = true;
          say("Close requested · floating P/L " + profit.toFixed(2));
        }
      }
      return true;
    }
    if (wasOpen) {
      if (activeTrade && activeTrade.key) learn(activeTrade.key, lastProfit !== null && lastProfit > 0);
      wasOpen = false;
      activeTrade = null;
      lastProfit = null;
      say("Position closed · Race AI is scanning again");
      return false;
    }
    if (pendingEntry && Date.now() - pendingEntry.at > CFG.entryTimeoutMs) {
      say("No open position confirmation. Check MT5 order result and selectors; no retry sent.");
      pendingEntry = null;
    }
    return false;
  }
  function placeRaceTrade(price) {
    if (pendingEntry || activeTrade || hasPosition()) return;
    if (!/demo/i.test(demoServer)) {
      say("Trading locked: connect with the Deriv-Demo server first.");
      return;
    }
    if (!readyToTrade()) {
      say("Race AI waiting: teach Volume, Stop Loss, open Position row and floating Profit.");
      return;
    }
    if (Date.now() - lastEntryAt < CFG.cooldownMs) return;
    var candidate = raceCandidate();
    if (!candidate) {
      say("Race AI scanning · waiting for a clear candle straight/bend setup");
      return;
    }
    var choice = chooseDirection(candidate);
    var sl = stopPrice(price, choice.direction);
    if (!sl) { say("Race AI waiting for enough candle range to calculate stop loss."); return; }
    if (!setVal(find("volume"), CFG.volume)) { say("Cannot set 0.01 lot size. Check the taught Volume field."); return; }
    if (!setVal(find("sl"), sl)) { say("Cannot set automatic stop loss. Check the taught SL field."); return; }
    var name = choice.direction.toLowerCase();
    if (!clickNamed(name)) return;
    lastEntryAt = Date.now();
    pendingEntry = {
      at: Date.now(),
      direction: choice.direction,
      key: choice.key,
      bendBucket: candidate.bendBucket,
      momentumBucket: candidate.momentumBucket,
      closing: false
    };
    say("Race AI " + choice.direction + " sent · bend " + candidate.bendBucket + "/9 · momentum " +
      candidate.momentumBucket + "/7 · Q BUY " + choice.buy.q.toFixed(2) + " / SELL " + choice.sell.q.toFixed(2) +
      " · waiting for MT5 confirmation");
  }

  function tick() {
    var price = readPrice();
    if (price === null) { say("Running, but price is unavailable. Teach Price again."); return; }
    var closed = updateCandle(price, Date.now());
    if (handlePosition(price)) return;
    if (pendingEntry) return;
    if (closed) {
      say("Race AI · " + candles.length + " closed 1-minute candles · price " + price);
      placeRaceTrade(price);
    }
  }

  function stopTeachEvents(ev) {
    if (!teachName) return;
    ev.stopPropagation();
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
  ["pointerdown", "mousedown", "touchstart", "pointerup", "mouseup", "touchend"].forEach(function (t) {
    document.addEventListener(t, function (ev) { if (teachName) ev.stopPropagation(); }, true);
  });
  document.addEventListener("click", function (ev) {
    if (!teachName) return;
    ev.preventDefault(); ev.stopPropagation(); ev.stopImmediatePropagation();
    var name = teachName;
    var selector = cssPath(ev.target);
    S[name] = selector;
    try { FloatBot.saveSelector(name, selector); FloatBot.teachDone(); } catch (e) {}
    say("Saved '" + name + "'. Tap Teach for the next required field.");
    teachName = "";
  }, true);

  function autologin(login, password, server) {
    demoServer = String(server || "");
    var tries = 0;
    var t = setInterval(function () {
      tries++;
      var visibleInputs = Array.prototype.filter.call(document.querySelectorAll("input"), visible);
      var pw = visibleInputs.filter(function (i) { return i.type === "password"; })[0];
      if (!pw) {
        if (tries > 60) { clearInterval(t); say("Login form not found (maybe already logged in). Server: " + demoServer); }
        return;
      }
      clearInterval(t);
      function label(i) { return ((i.name || "") + " " + (i.id || "") + " " + (i.placeholder || "") + " " + (i.getAttribute("aria-label") || "")).toLowerCase(); }
      var textInputs = visibleInputs.filter(function (i) { return ["text", "number", "tel", "email", ""].indexOf((i.type || "text").toLowerCase()) >= 0; });
      var loginEl = textInputs.filter(function (i) { return /login|account|user|id/.test(label(i)); })[0] || textInputs[0];
      var serverEl = textInputs.filter(function (i) { return /server/.test(label(i)); })[0] || (textInputs.length > 1 ? textInputs[1] : null);
      if (loginEl) setVal(loginEl, login);
      setVal(pw, password);
      if (serverEl && server) setVal(serverEl, server);
      setTimeout(function () {
        var btn = Array.prototype.filter.call(document.querySelectorAll("button, input[type=submit], [role=button]"), function (b) {
          return visible(b) && /log\s?in|sign\s?in|connect/i.test((b.textContent || b.value || ""));
        })[0];
        if (btn) { clickEl(btn); say("Login submitted. Confirm the terminal shows Deriv-Demo."); }
        else say("Filled the form but found no Login button. Tap it yourself.");
      }, 600);
    }, 500);
  }

  window.__fb = {
    autologin: autologin,
    teach: function (name) { teachName = name || ""; },
    start: function () {
      if (timer) return;
      if (!/demo/i.test(demoServer)) { say("Race AI is demo-only. Connect using Deriv-Demo before starting."); return; }
      if (!find("price") || !find("buy") || !find("sell") || !find("close")) {
        say("Teach the existing Price, Buy, Sell and Close controls first."); return;
      }
      timer = setInterval(tick, CFG.pollMs);
      say("Race AI started · DEMO only · 1-minute candles · one open position maximum");
    },
    stop: function () {
      if (timer) { clearInterval(timer); timer = null; }
      say("Race AI stopped. Existing open position is not force-closed.");
    }
  };
})();