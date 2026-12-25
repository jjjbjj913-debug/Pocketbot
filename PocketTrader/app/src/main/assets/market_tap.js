(function () {
  if (window.__pocketMarketTapInstalled) return;
  window.__pocketMarketTapInstalled = true;
  window.__pocketMarketFrames = window.__pocketMarketFrames || [];
  window.__pocketMarketStats = { sockets: 0, textFrames: 0, binaryFrames: 0, lastAt: 0, sequence: 0 };
  try {
    var NativeWebSocket = window.WebSocket;
    function TappedWebSocket(url, protocols) {
      var socket = protocols === undefined
        ? new NativeWebSocket(url)
        : new NativeWebSocket(url, protocols);
      try {
        window.__pocketMarketStats.sockets++;
        socket.addEventListener("message", function (event) {
          try {
            var data = event.data;
            if (typeof data !== "string") {
              window.__pocketMarketStats.binaryFrames++;
              return;
            }
            window.__pocketMarketStats.textFrames++;
            window.__pocketMarketStats.lastAt = Date.now();
            // Keep a small rolling in-memory buffer. Never persist frames or credentials.
            if (data.length <= 65536) {
              var q = window.__pocketMarketFrames;
              var seq = ++window.__pocketMarketStats.sequence;\n              q.push({ seq: seq, at: Date.now(), data: data });
              if (q.length > 160) q.splice(0, q.length - 160);
            }
          } catch (_) {}
        });
      } catch (_) {}
      return socket;
    }
    TappedWebSocket.prototype = NativeWebSocket.prototype;
    Object.setPrototypeOf(TappedWebSocket, NativeWebSocket);
    ["CONNECTING", "OPEN", "CLOSING", "CLOSED"].forEach(function (k) {
      try { TappedWebSocket[k] = NativeWebSocket[k]; } catch (_) {}
    });
    window.WebSocket = TappedWebSocket;
  } catch (_) {}
})();