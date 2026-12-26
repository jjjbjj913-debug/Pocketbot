// Race AI port for the floating Deriv MT5 terminal.
// Mirrors the native candle-bend/momentum filter, contextual Q-learning and demo-only execution.
(function () {
  if (window.__fb) return;
  var S = {};
  try { S = JSON.parse(FloatBot.getSelectors() || "{}"); } catch (_) {}
  var CFG = { pollMs: 1000, candleMs: 60000, maxCandles: 600, cooldownMs: 5000, lot: "0.01", slMultiple: 1.5 };
  var bars = [], forming = null, timer = null, teachName = "", demoServer = localStorage.getItem("floatbot.demoServer") || "";
  var lastEntry = 0, pending = null, active = null, wasOpen = false, lastProfit = null;
  var lastDiscoveryAt = 0;

  function say(s) { try { FloatBot.status(String(s)); } catch (_) {} }
  function find(n) { try { return S[n] ? document.querySelector(S[n]) : null; } catch (_) { return null; } }

  function labelOf(e) {
    return [e.getAttribute("aria-label"),e.getAttribute("title"),e.getAttribute("placeholder"),
      e.getAttribute("name"),e.id,e.getAttribute("data-testid"),e.innerText,e.textContent]
      .filter(Boolean).join(" ").replace(/\s+/g," ").trim().toLowerCase();
  }
  function remember(name,el) {
    if (!el || !shown(el)) return false;
    var selector=path(el);
    if (!selector) return false;
    try { FloatBot.saveSelector(name,selector); } catch (_) {}
    S[name]=selector;
    return true;
  }
  function firstVisible(list, test) {
    for (var i=0;i<list.length;i++) if (shown(list[i]) && test(list[i])) return list[i];
    return null;
  }
  function discoverSelectors() {
    var all=Array.prototype.slice.call(document.querySelectorAll("button,[role=button],[onclick],a,[tabindex],input,select,[contenteditable=true],table tr,tbody tr,td,span,div,svg"));
    function valid(k) { return shown(find(k)); }
    function match(re) {
      return firstVisible(all,function(e) {
        var t=labelOf(e);
        return re.test(t) && (!e.children.length || /^(buy|sell|close)/i.test(t));
      });
    }
    if(!valid("buy")) remember("buy",match(/buy by market|buy market|^buy$/i));
    if(!valid("sell")) remember("sell",match(/sell by market|sell market|^sell$/i));
    if(!valid("close")) remember("close",match(/^close|close position|close all|^×$/i));
    var fields=Array.prototype.slice.call(document.querySelectorAll("input,select,[role=spinbutton],[contenteditable=true]"));
    function field(re) { return firstVisible(fields,function(e){return re.test(labelOf(e));}); }
    if(!valid("volume")) remember("volume",field(/volume|lot size|lots/i));
    if(!valid("sl")) remember("sl",field(/stop.?loss|stop loss/i));
    if(!valid("price")) {
      var p=match(/bid|ask|current price|market price|quote price/i);
      if(!p) {
        // Prefer MT5's live red quote badge on the chart's right edge.
        // This avoids mistaking static price-axis ticks for the current quote.
        var priceNodes=Array.prototype.slice.call(document.querySelectorAll("*,svg text"));
        var redCandidates=[];
        priceNodes.forEach(function(e) {
          if(!shown(e) || (e.children && e.children.length)) return;
          var t=val(e).replace(/,/g,"").trim();
          if(!/^[0-9]{1,8}\.[0-9]{1,8}$/.test(t)) return;
          var r=e.getBoundingClientRect();
          if(r.width<=0 || r.height<=0 || r.right<window.innerWidth*0.72) return;
          var node=e, redBg=false, redText=false, depth=0;
          while(node && depth<4) {
            var cs=window.getComputedStyle(node);
            var bg=cs.backgroundColor||"", fg=cs.color||"";
            var m=bg.match(/rgba?\((\d+),\s*(\d+),\s*(\d+)/i);
            if(m && Number(m[1])>130 && Number(m[1])>Number(m[2])*1.35 && Number(m[1])>Number(m[3])*1.35) redBg=true;
            var fm=fg.match(/rgba?\((\d+),\s*(\d+),\s*(\d+)/i);
            if(fm && Number(fm[1])>130 && Number(fm[1])>Number(fm[2])*1.35 && Number(fm[1])>Number(fm[3])*1.35) redText=true;
            node=node.parentElement; depth++;
          }
          if(redBg || redText) redCandidates.push({el:e,score:(redBg?1000:0)+(redText?100:0)+r.right+(parseFloat(window.getComputedStyle(e).fontSize)||0)*4});
        });
        redCandidates.sort(function(a,b){return b.score-a.score;});
        if(redCandidates.length) p=redCandidates[0].el;
      }
      if(p) remember("price",p);
    }
    var rows=Array.prototype.slice.call(document.querySelectorAll("tr,[role=row]"));
    if(!valid("position")) {
      var row=firstVisible(rows,function(e){var t=labelOf(e);return /buy|sell/i.test(t)&&/[0-9]/.test(t)&&!/history|deal/i.test(t);});
      if(row) remember("position",row);
    }
    if(!valid("profit")) {
      var pr=match(/profit|floating p.l/i);
      if(pr) remember("profit",pr);
    }
    return ["price","buy","sell","close","volume","sl","position","profit"].filter(function(k){return !valid(k);});
  }
  function shown(e) { return !!(e && (e.offsetWidth || e.offsetHeight || e.getClientRects().length)); }
  function val(e) { return e ? String(e.value !== undefined && e.value !== "" ? e.value : e.textContent || "").trim() : ""; }
  function setVal(e, v) {
    if (!e || !shown(e)) return false;
    if (e.isContentEditable) e.textContent = String(v);
    else if ("value" in e) {
      var d = Object.getOwnPropertyDescriptor(Object.getPrototypeOf(e), "value");
      if (d && d.set) d.set.call(e, String(v)); else e.value = String(v);
    } else return false;
    e.dispatchEvent(new Event("input", { bubbles: true }));
    e.dispatchEvent(new Event("change", { bubbles: true }));
    return true;
  }
  function click(e) {
    if (!e || !shown(e)) return false;
    ["pointerdown", "mousedown", "pointerup", "mouseup", "click"].forEach(function (t) {
      e.dispatchEvent(new MouseEvent(t, { bubbles: true, cancelable: true, view: window }));
    });
    return true;
  }
  function clickName(n) {
    var e = find(n);
    if (!click(e)) { say("Missing visible " + n + " selector. Teach it again."); return false; }
    return true;
  }
  var ocrPrice = null, ocrPriceAt = 0;
  var marketPrice = null, marketPriceAt = 0, marketLastSequence = 0, marketFramesSeen = 0;
  function inspectMarketValue(value, depth) {
    if (!value || depth > 8) return;
    if (Array.isArray(value)) { value.slice(0, 300).forEach(function(x){inspectMarketValue(x,depth+1);}); return; }
    if (typeof value !== "object") return;
    var keys = Object.keys(value);
    // Accept only explicit market quote/tick fields; never infer prices from arbitrary numbers.
    var tickLike = /tick|quote|price|bid|ask|market|symbol/i.test(keys.join(" "));
    if (tickLike) {
      var n = null;
      ["quote","price","bid","ask","last"].some(function(k) {
        var v = value[k];
        if (typeof v === "number" && isFinite(v) && v > 0) { n = v; return true; }
        if (typeof v === "string" && /^\\d+(?:\\.\\d+)?$/.test(v.trim()) && Number(v) > 0) { n = Number(v); return true; }
        return false;
      });
      if (n !== null) { marketPrice = n; marketPriceAt = Date.now(); }
    }
    keys.forEach(function(k){ inspectMarketValue(value[k],depth+1); });
  }
  function consumeMarketFrames() {
    try {
      var q = window.__pocketMarketFrames || [];
      for (var i=0; i<q.length; i++) {
        var frame = q[i];
        if (!frame || typeof frame.data !== "string" || Number(frame.seq||0) <= marketLastSequence) continue;
        marketLastSequence = Number(frame.seq||marketLastSequence);
        marketFramesSeen++;
        var raw = frame.data;
        if (!/tick|quote|price|bid|ask|candle|ohlc|market/i.test(raw)) continue;
        try { inspectMarketValue(JSON.parse(raw),0); } catch (_) {}
      }
    } catch (_) {}
  }
  function priceNow() {
    consumeMarketFrames();
    if (marketPrice !== null && Date.now() - marketPriceAt < 3500) return marketPrice;
    if (ocrPrice !== null && Date.now() - ocrPriceAt < 3500) return ocrPrice;
    var e = find("price");
    if (!shown(e)) return null;
    var n = parseFloat(val(e).replace(/,/g, "").replace(/[^0-9.\\-]/g, ""));
    return isFinite(n) ? n : null;
  }
  function profitNow() {
    var e = find("profit");
    if (!shown(e)) return null;
    var a = val(e).replace(/,/g, "").match(/[-+]?\d+(?:\.\d+)?/g);
    return a && isFinite(Number(a[a.length - 1])) ? Number(a[a.length - 1]) : null;
  }
  function positionOpen() {
    var e = find("position");
    var t = shown(e) ? val(e) : "";
    return !!t && !/no open positions|no positions|empty/i.test(t);
  }
  function candleTick(p, now) {
    var b = Math.floor(now / CFG.candleMs);
    if (!forming) { forming = { b:b, open:p, high:p, low:p, close:p }; return false; }
    if (b > forming.b) {
      bars.push(forming);
      if (bars.length > CFG.maxCandles) bars.shift();
      forming = { b:b, open:p, high:p, low:p, close:p };
      return true;
    }
    if (b === forming.b) {
      forming.high = Math.max(forming.high,p);
      forming.low = Math.min(forming.low,p);
      forming.close = p;
    }
    return false;
  }
  // Estimated footprint built from observed quote direction. Deriv MT5 feed may not expose
  // exchange aggressor volume, so these are tick-count proxies, never true traded volume.
  var fp = { levels:{}, last:null, delta:0, total:0, updatedAt:0 };
  var fpPanel = null;
  function footprintStep(p) {
    var s=String(p), d=(s.split(".")[1]||"").length;
    return Math.pow(10,-Math.min(8,Math.max(2,d)));
  }
  function recordFootprint(p) {
    if (fp.last===null) { fp.last=p; return; }
    if (p===fp.last) return;
    var dir=p>fp.last?"buy":"sell", step=footprintStep(p);
    var level=(Math.round(p/step)*step).toFixed(Math.min(8,(String(step).split(".")[1]||"").length));
    var row=fp.levels[level]||(fp.levels[level]={buy:0,sell:0});
    row[dir]++; fp.delta += dir==="buy"?1:-1; fp.total++; fp.last=p; fp.updatedAt=Date.now();
    var keys=Object.keys(fp.levels);
    if(keys.length>80) {
      keys.sort(function(a,b){return Math.abs(Number(a)-p)-Math.abs(Number(b)-p);});
      var keep={}; keys.slice(0,60).forEach(function(k){keep[k]=fp.levels[k];}); fp.levels=keep;
    }
    renderFootprint();
  }
  function renderFootprint() {
    if(!fpPanel) {
      fpPanel=document.createElement("div");
      fpPanel.id="floatbot-footprint";
      fpPanel.style.cssText="position:fixed;z-index:2147483646;left:8px;bottom:42px;width:224px;max-height:190px;overflow:hidden;background:rgba(9,17,29,.94);color:#e8eef7;border:1px solid #53647b;border-radius:7px;padding:6px;font:11px/1.35 monospace;pointer-events:none;box-shadow:0 2px 12px #0008";
      (document.body||document.documentElement).appendChild(fpPanel);
    }
    var keys=Object.keys(fp.levels).sort(function(a,b){return Number(b)-Number(a);});
    var near=keys.slice(0,7), html='<div style="font-weight:bold;color:#f2b134">FOOTPRINT · EST. TICK IMBALANCE</div><div style="color:#9fb0c5">SELL  | PRICE | BUY</div>';
    near.forEach(function(k){
      var r=fp.levels[k], max=Math.max(1,r.buy,r.sell);
      var red=Math.round(r.sell/max*42), green=Math.round(r.buy/max*42);
      html+='<div style="display:flex;justify-content:space-between;gap:4px"><span style="color:#ff7777;width:38px;text-align:right">'+r.sell+'</span><span style="color:#fff">'+k+'</span><span style="color:#62df9b;width:38px">'+r.buy+'</span></div>';
    });
    html+='<div style="border-top:1px solid #53647b;margin-top:3px;padding-top:3px">Delta '+(fp.delta>=0?"+":"")+fp.delta+' ticks · '+fp.total+' updates</div>';
    fpPanel.innerHTML=html;
  }
  function candidate() {
    var x = bars.slice(-5);
    if (x.length < 4) return null;
    var prior = x.slice(0,-1), last = x[x.length-1];
    var priorMove = prior.reduce(function(s,c){return s+c.close-c.open;},0);
    var priorRange = prior.reduce(function(s,c){return s+Math.max(c.high-c.low,1e-9);},0)/prior.length;
    var lastRange = Math.max(last.high-last.low,1e-9);
    var body = last.close-last.open;
    var upper = last.high-Math.max(last.open,last.close);
    var lower = Math.min(last.open,last.close)-last.low;
    var trend = priorMove >= 0 ? 1 : -1;
    var counterBody = trend > 0 ? body < 0 : body > 0;
    var rejectionWick = trend > 0 ? lower : upper;
    var bend = Math.max(0,Math.min(1,rejectionWick/lastRange));
    var momentum = Math.max(-2,Math.min(2,priorMove/Math.max(priorRange*prior.length,1e-9)));
    var turning = counterBody && bend >= 0.30;
    // Match the native Race AI: only trade a defined bend reversal or clear momentum.
    var intended = turning ? (trend > 0 ? "SELL" : "BUY")
      : momentum > 0.08 ? "BUY" : momentum < -0.08 ? "SELL" : null;
    if (!intended) return null;
    return {
      bend:Math.min(9,Math.floor(bend*10)),
      mom:Math.min(7,Math.floor(Math.abs(momentum)*4)),
      strength:Math.max(0,Math.min(100,Math.floor(Math.abs(momentum)*35+bend*45+Math.min(20,Math.abs(fp.delta)*0.5)))),
      footprintDelta:fp.delta,
      score:Math.abs(momentum)+bend*1.5,
      intended:intended
    };
  }
  function key(state,dir,strength) {
    return "floatbot.race.DEMO|"+state+"|"+dir+"|"+(Math.floor(strength/10)*10);
  }
  function estimate(k) {
    var q=Number(localStorage.getItem(k+".q")||0), n=Number(localStorage.getItem(k+".n")||0);
    return {q:isFinite(q)?q:0,n:isFinite(n)?n:0};
  }
  function learn(k,reward) {
    if (!k || (reward !== 1 && reward !== -1)) return;
    var e=estimate(k), q=e.q+0.15*(reward-e.q);
    localStorage.setItem(k+".q",String(q));
    localStorage.setItem(k+".n",String(e.n+1));
    say("Race AI learned "+(reward>0?"PROFIT":"LOSS")+" · Q "+q.toFixed(2)+" · "+(e.n+1)+" samples");
  }
  function choose(c) {
    var state="RACE_BEND_"+c.bend+"_MOM_"+c.mom;
    var bk=key(state,"BUY",c.strength), sk=key(state,"SELL",c.strength);
    var b=estimate(bk), s=estimate(sk), total=b.n+s.n;
    // Same Race AI exploration schedule as the native learner: explore early,
    // then increasingly prefer the direction with the stronger observed reward.
    var explore=total<10 ? 0.30 : 0.12;
    var dir=(Math.random()<explore||b.q===s.q)
      ? (Math.random()<0.5?"BUY":"SELL")
      : (b.q>s.q?"BUY":"SELL");
    return {dir:dir,key:dir==="BUY"?bk:sk,b:b,s:s,bend:c.bend,mom:c.mom,intended:c.intended};
  }
  function stopLoss(p,dir) {
    var a=bars.slice(-5), avg=a.reduce(function(s,c){return s+c.high-c.low;},0)/a.length;
    if (!isFinite(avg)||avg<=0) return null;
    var raw=val(find("price")), m=raw.match(/\.(\d+)/), decimals=m?Math.min(8,m[1].length):2;
    return (dir==="BUY"?p-avg*CFG.slMultiple:p+avg*CFG.slMultiple).toFixed(decimals);
  }
  function managePosition() {
    var open=positionOpen(), p=profitNow();
    if (open) {
      wasOpen=true;
      if (p!==null) lastProfit=p;
      if (!active && pending) { active=pending; pending=null; say("MT5 position confirmed · "+active.dir+" · 0.01 lot"); }
      if (p!==null && p>0 && !(active&&active.closing)) {
        if (clickName("close")) {
          if(active) { active.closing=true; active.profitExit=true; active.exitProfit=p; }
          say("Close requested · positive floating profit "+p.toFixed(2)+" · Race AI will learn after MT5 confirms closure");
        }
      }
      return true;
    }
    if (wasOpen) {
      if (active && active.key) {
        if (active.profitExit === true && Number(active.exitProfit) > 0) {
          learn(active.key,1);
        } else if (lastProfit !== null && lastProfit < 0) {
          learn(active.key,-1);
        } else {
          say("Position closed · result not confirmed; Race AI skipped this sample");
        }
      }
      wasOpen=false; active=null; lastProfit=null;
      say("Position closed · Race AI resuming scan");
    }
    if(pending&&Date.now()-pending.at>20000) {
      say("No MT5 position confirmation. Check the terminal order result; no duplicate order sent.");
      pending=null;
    }
    return false;
  }
  function trade(p) {
    if (pending||active||positionOpen()||Date.now()-lastEntry<CFG.cooldownMs) return;
    if (!/demo/i.test(demoServer)) { say("Trading locked: connect using Deriv-Demo."); return; }
    discoverSelectors();
    if (!find("buy")||!find("sell")) { say("Waiting for MT5 New Order screen: open New Order so Buy by Market and Sell by Market are visible."); return; }
    if (!find("volume")||!find("sl")) { say("Order controls not detected safely. Open New Order and keep Volume and Stop Loss visible."); return; }
    if (!find("position")||!find("profit")||!find("close")) { say("Waiting for Trade/Positions controls before enabling an order."); return; }
    var c=candidate();
    if(!c) { say("Race AI scanning · waiting for a clear momentum or candle-bend setup"); return; }
    var d=choose(c), sl=stopLoss(p,d.dir);
    if(!sl) return;
    if(!setVal(find("volume"),CFG.lot)) { say("Cannot set 0.01 lot. Check Volume selector."); return; }
    if(!setVal(find("sl"),sl)) { say("Cannot set automatic stop loss. Check Stop Loss selector."); return; }
    if(!clickName(d.dir.toLowerCase())) return;
    lastEntry=Date.now();
    pending={at:Date.now(),dir:d.dir,key:d.key,closing:false};
    say("Race AI "+d.dir+" sent · bend "+c.bend+"/9 · momentum "+c.mom+"/7 · Q BUY "+d.b.q.toFixed(2)+" / SELL "+d.s.q.toFixed(2)+" · awaiting MT5 confirmation");
  }
  function tick() {
    // Position supervision must never depend on the quote feed. MT5 can keep an
    // open trade visible while the chart/price socket is reconnecting or delayed.
    if (managePosition() || pending) return;
    var p=priceNow();
    if(p===null) {
      // Keep selector discovery infrequent while the terminal is still loading.
      var missing=[];
      if (Date.now()-lastDiscoveryAt >= 8000) {
        missing=discoverSelectors();
        lastDiscoveryAt=Date.now();
      }
      var ws=window.__pocketMarketStats;
      var wsInfo=ws ? " · WS "+ws.textFrames+" text / "+ws.binaryFrames+" binary frames" : " · WS observer unavailable";
      say("Waiting for MT5 live price. Trade monitor remains active"+(missing.length?"; controls: "+missing.join(", "):"")+wsInfo+".");
      return;
    }
    recordFootprint(p);
    var fromWs = marketPrice !== null && Date.now()-marketPriceAt < 3500;
    var closed=candleTick(p,Date.now());
    if(closed) { say("Race AI · "+bars.length+" closed 1-minute candles · "+(fromWs?"pre-render WS":"OCR/DOM fallback")+" · "+p); trade(p); }
  }
  function path(el) {
    var a=[];
    while(el&&el.nodeType===1&&a.length<7) {
      if(el.id) { a.unshift("#"+el.id); break; }
      var tag=el.tagName.toLowerCase(), par=el.parentElement;
      if(par) { var same=Array.prototype.filter.call(par.children,function(x){return x.tagName===el.tagName;}); if(same.length>1) tag+=":nth-of-type("+(same.indexOf(el)+1)+")"; }
      a.unshift(tag); el=par;
    }
    return a.join(" > ");
  }
  document.addEventListener("click",function(ev) {
    if(!teachName) return;
    ev.preventDefault(); ev.stopPropagation(); ev.stopImmediatePropagation();
    S[teachName]=path(ev.target);
    try { FloatBot.saveSelector(teachName,S[teachName]); FloatBot.teachDone(); } catch (_) {}
    say("Saved "+teachName+". Tap Teach for the next field."); teachName="";
  },true);
  function autologin(login,password,server) {
    demoServer=String(server||""); try { localStorage.setItem("floatbot.demoServer",demoServer); } catch (_) {}
    var tries=0, timer=setInterval(function(){
      tries++;
      var inputs=Array.prototype.filter.call(document.querySelectorAll("input"),shown);
      var pw=inputs.filter(function(x){return x.type==="password";})[0];
      if(!pw){if(tries>60){clearInterval(timer);say("Login form not found. Confirm server is Deriv-Demo.");}return;}
      clearInterval(timer);
      var loginEl=inputs.filter(function(x){return /login|account|user|id/i.test((x.name||"")+" "+(x.id||"")+" "+(x.placeholder||""));})[0]||inputs[0];
      var serverEl=inputs.filter(function(x){return /server/i.test((x.name||"")+" "+(x.id||"")+" "+(x.placeholder||""));})[0];
      if(loginEl)setVal(loginEl,login); setVal(pw,password); if(serverEl)setVal(serverEl,server);
      setTimeout(function(){var b=Array.prototype.filter.call(document.querySelectorAll("button,[role=button],input[type=submit]"),function(x){return shown(x)&&/log\s?in|sign\s?in|connect/i.test(x.textContent||x.value||"");})[0];if(b)click(b);},500);
    },500);
  }
  window.__fb={
    setOcrPrice:function(v){var n=Number(v);if(isFinite(n)&&n>0){ocrPrice=n;ocrPriceAt=Date.now();}},
    needsOcrPrice:function(){
      consumeMarketFrames();
      if (marketPrice !== null && Date.now()-marketPriceAt < 3500) return false;
      if (ocrPrice !== null && Date.now()-ocrPriceAt < 3500) return false;
      var e=find("price");
      if (shown(e)) {
        var n=parseFloat(val(e).replace(/,/g,"").replace(/[^0-9.\\-]/g,""));
        if (isFinite(n) && n>0) return false;
      }
      return true;
    },

    autologin:autologin,
    teach:function(n){teachName=n||"";},
    start:function(){
      if(timer)return;
      if(!/demo/i.test(demoServer)){say("Trading locked. Connect to Deriv-Demo first.");return;}
      // One full DOM discovery pass is enough; the old duplicate pass
      // scanned the entire terminal twice whenever the bot was started.
      var missing=discoverSelectors();
      marketLastSequence = 0;
      timer=setInterval(tick,CFG.pollMs);
      var tap = window.__pocketMarketStats;
      var tapText = tap ? "Pre-render WebSocket observer active." : "Pre-render observer not detected; OCR fallback active.";
      say(tapText + " " + (missing.indexOf("price")>=0 ? "Waiting for live market price." : "Scanning; order controls are detected when New Order is open."));
    },
    stop:function(){if(timer){clearInterval(timer);timer=null;}say("Race AI stopped. Existing position left unchanged.");}
  };
})();