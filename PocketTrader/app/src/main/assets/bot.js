// Random-learning port for the floating Deriv MT5 terminal.
// Uses closed 1-minute candles, candle-bend/momentum scoring and persistent Q-learning.
(function () {
  if (window.__fb) return;
  var S = {};
  try { S = JSON.parse(FloatBot.getSelectors() || "{}"); } catch (_) {}
  var CFG = { pollMs: 1000, candleMs: 60000, maxCandles: 600, cooldownMs: 5000, lot: "0.01", slMultiple: 1.5 };
  var bars = [], forming = null, timer = null, teachName = "", demoServer = localStorage.getItem("floatbot.demoServer") || "";
  var lastEntry = 0, pending = null, active = null, wasOpen = false, lastProfit = null;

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
    function valid(k) { var e=find(k); return shown(e); }
    function textMatch(re) {
      var hit=firstVisible(all,function(e){
        var t=labelOf(e);
        return re.test(t) && (!e.children.length || /^(buy|sell|close)/i.test(t));
      });
      if(!hit) return null;
      var p=hit;
      for(var n=0;n<4&&p&&!/^(BUTTON|A|INPUT)$/.test(p.tagName)&&!p.getAttribute("role")&&!p.hasAttribute("onclick");n++) p=p.parentElement;
      return p||hit;
    }
    if(!valid("buy")) remember("buy",textMatch(/buy\\s+by\\s+market|^buy(?:\\s+market)?(?:\\b|$)/i));
    if(!valid("sell")) remember("sell",textMatch(/sell\\s+by\\s+market|^sell(?:\\s+market)?(?:\\b|$)/i));
    if(!valid("close")) remember("close",textMatch(/^close(?:\\s+(?:position|by market|all))?(?:\\b|$)|^×$/i));
    var fields=Array.prototype.slice.call(document.querySelectorAll("input,select,[role=spinbutton],[contenteditable=true]"));
    function fieldMatch(re) {
      return firstVisible(fields,function(e){
        var t=labelOf(e), lab=e.id?document.querySelector('label[for="'+e.id.replace(/"/g,'\\\"')+'"]'):null;
        return re.test(t+" "+(lab?labelOf(lab):""));
      });
    }
    if(!valid("volume")) remember("volume",fieldMatch(/\\b(volume|lot size|lots)\\b/i));
    if(!valid("sl")) remember("sl",fieldMatch(/\\b(stop.?loss|stop loss)\\b/i));
    if(!valid("price")) {
      var priceEl=firstVisible(all,function(e){
        if(e.children.length>2) return false;
        var t=[e.getAttribute("aria-label"),e.getAttribute("title"),e.getAttribute("data-testid")].filter(Boolean).join(" ");
        return /\\b(bid|ask|current price|market price|quote price)\\b/i.test(t);
      });
      if(!priceEl) {
        var nums=all.filter(function(e){
          if(!shown(e)||e.children.length||e.closest("button,a,input,table")) return false;
          var t=val(e).replace(/,/g,"");
          if(!/^\\d{1,8}\\.\\d{1,8}$/.test(t)) return false;
          var r=e.getBoundingClientRect(), cs=window.getComputedStyle?window.getComputedStyle(e):null;
          return r.width>0&&r.height>0&&r.right>window.innerWidth*0.55&&cs&&cs.color!=="rgb(128, 128, 128)";
        });
        nums.sort(function(a,b){
          var ar=a.getBoundingClientRect(),br=b.getBoundingClientRect();
          return (parseFloat(window.getComputedStyle(b).fontSize)||0)-(parseFloat(window.getComputedStyle(a).fontSize)||0) || br.right-ar.right;
        });
        priceEl=nums[0]||null;
      }
      if(priceEl) remember("price",priceEl);
    }
    var rows=Array.prototype.slice.call(document.querySelectorAll("tr,[role=row]"));
    if(!valid("position")) {
      var row=firstVisible(rows,function(e){
        var t=labelOf(e);
        return /\\b(buy|sell)\\b/.test(t)&&/\\b\\d+(?:\\.\\d+)?\\b/.test(t)&&!/history|deal/i.test(t);
      });
      if(row) remember("position",row);
    }
    if(!valid("profit")) {
      var profitEl=textMatch(/profit|floating p\\/?l/i);
      if(profitEl) remember("profit",profitEl);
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
  function priceNow() {
    var e = find("price");
    if (!shown(e)) return null;
    var n = parseFloat(val(e).replace(/,/g, "").replace(/[^0-9.\-]/g, ""));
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
  function candidate() {
    if (bars.length < 5) return null;
    var x = bars.slice(-5), prior = x.slice(0,4), last = x[4];
    var move = prior.reduce(function(s,c){return s+c.close-c.open;},0);
    var avg = prior.reduce(function(s,c){return s+Math.max(c.high-c.low,1e-9);},0)/4;
    var range = Math.max(last.high-last.low,1e-9), body = last.close-last.open;
    var upper = last.high-Math.max(last.open,last.close);
    var lower = Math.min(last.open,last.close)-last.low;
    var trend = move >= 0 ? 1 : -1;
    var counter = trend > 0 ? body < 0 : body > 0;
    var bend = Math.max(0,Math.min(1,(trend > 0 ? lower : upper)/range));
    var momentum = Math.max(-2,Math.min(2,move/Math.max(avg*4,1e-9)));
    var turning = counter && bend >= 0.30;
    // Every completed candle creates a learning state, even without a directional signal.
    return {
      bend:Math.min(9,Math.floor(bend*10)),
      mom:Math.min(7,Math.floor(Math.abs(momentum)*4)),
      strength:Math.max(0,Math.min(100,Math.floor(Math.abs(momentum)*35+bend*45))),
      score:Math.abs(momentum)+bend*1.5
    };
  }
  function key(state,dir,strength) {
    return "floatbot.race.DEMO|"+state+"|"+dir+"|"+(Math.floor(strength/10)*10);
  }
  function estimate(k) {
    var q=Number(localStorage.getItem(k+".q")||0), n=Number(localStorage.getItem(k+".n")||0);
    return {q:isFinite(q)?q:0,n:isFinite(n)?n:0};
  }
  function learn(k,win) {
    if (!k) return;
    var e=estimate(k), q=e.q+0.15*((win?1:-1)-e.q);
    localStorage.setItem(k+".q",String(q)); localStorage.setItem(k+".n",String(e.n+1));
    say("Race AI learned "+(win?"WIN":"LOSS")+" · Q "+q.toFixed(2)+" · "+(e.n+1)+" samples");
  }
  function choose(c) {
    var state="RACE_BEND_"+c.bend+"_MOM_"+c.mom;
    var bk=key(state,"BUY",c.strength), sk=key(state,"SELL",c.strength);
    var b=estimate(bk), s=estimate(sk), n=b.n+s.n;
    // Random exploration first; after experience, retain exploration while preferring
    // the direction with the better learned reward for this candle context.
    var explore=(b.n<10 || s.n<10) ? 1.0 : 0.25;
    var dir=(Math.random()<explore||b.q===s.q)
      ? (Math.random()<0.5?"BUY":"SELL")
      : (b.q>s.q?"BUY":"SELL");
    return {dir:dir,key:dir==="BUY"?bk:sk,b:b,s:s,bend:c.bend,mom:c.mom};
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
        if (clickName("close")) { if(active) active.closing=true; say("Close requested · floating profit "+p.toFixed(2)); }
      }
      return true;
    }
    if (wasOpen) {
      if(active&&active.key) learn(active.key,lastProfit!==null&&lastProfit>0);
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
    if (!find("volume")||!find("sl")||!find("position")||!find("profit")||!find("close")) {
      say("Race AI needs Teach: Volume, Stop Loss, open Position row and floating Profit field."); return;
    }
    var c=candidate();
    if(!c) { say("Random-learning mode scanning for next closed candle"); return; }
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
    var p=priceNow();
    if(p===null) { var missing=discoverSelectors(); say("Price unavailable. Auto-scanning MT5 controls"+(missing.length?": "+missing.join(", "):"")+"."); return; }
    var closed=candleTick(p,Date.now());
    if(managePosition()||pending) return;
    if(closed) { say("Race AI · "+bars.length+" closed 1-minute candles · "+p); trade(p); }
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
    autologin:autologin,
    teach:function(n){teachName=n||"";},
    start:function(){
      if(timer)return;
      if(!/demo/i.test(demoServer)){say("Trading locked. Connect to Deriv-Demo first.");return;}
      discoverSelectors();
      var required=["price","buy","sell","close"].filter(function(n){return !find(n);});
      if(required.length){
        say("MT5 auto-scan could not identify: "+required.join(", ")+". Keep the chart and Trade/Positions panel visible, then press Start again. No teaching is required.");
        return;
      }
      timer=setInterval(tick,CFG.pollMs);
      say("Automatic MT5 discovery complete. Random learning mode started · DEMO only · 0.01 lot");
    },
    stop:function(){if(timer){clearInterval(timer);timer=null;}say("Race AI stopped. Existing position left unchanged.");}
  };
})();