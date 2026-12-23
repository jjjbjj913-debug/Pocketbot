# Olymp Trade Companion (Android)

A separate Android app module for opening the official Olymp Trade website in an embedded WebView.

## Current scope
- Separate Android application ID: `com.oryveka.olymptrade`
- Demo / Real selection is a local reminder only; the actual account is selected and authenticated on the official Olymp Trade website.
- Credentials are entered only on the broker's website and are not copied into this app.
- No fabricated balances, candles, trade history, or order confirmations.

## Important limitation
This build does not place trades or run an automatic trading strategy. Olymp Trade does not publish a documented public API for third-party execution. Do not treat unofficial reverse-engineered protocols as a supported or reliable route to real-money trading.

## Build
From this directory, run `gradle assembleDebug` with JDK 17 and Android SDK 34.
