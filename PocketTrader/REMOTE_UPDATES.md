# PocketTrader remote updates

The Android app checks `updates/channel.json` on the `fix/demo-build` branch when it starts.

Increase `configVersion` whenever publishing a new supported strategy configuration. The app prompts the user and applies the configuration through the existing TradingEngine, persisting it in the app's local strategy store.

This channel currently supports the StrategyConfig fields parsed by `ui/UpdateChecker.kt`. It does not download or execute Kotlin, Java, DEX, APK, scripts, or arbitrary code. Native Android changes still require a signed APK update.

Keep remote configuration changes conservative and test them in Demo mode before relying on them.
