# PocketTrader build

This Android release includes the Native MT5 companion observer for the normal MetaTrader 5 Android app.

- Uses Android Accessibility and screenshot OCR to inspect the visible MT5 screen.
- Shows a floating warning and pauses observation when MT5 loses foreground focus.
- Displays an experimental pixel-based candle-direction candidate.
- Buy/Sell controls require a fresh matching candidate, visible DEMO evidence, 0.01 lot and a Stop Loss field.
- Prevents reusing the same signal and checks for visible position details after a tap.

The visual candle detector and UI matching still require on-device validation. The order controls are user-triggered, not unattended auto-trading. DEMO accounts only; no APK should be considered production-ready until the Android build and device tests pass.
