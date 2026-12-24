# Deriv MT5 AI — standalone Android app

This project builds independently from PocketTrader and uses its own Android application ID: `com.derivmt5.mobile`.

## Current build scope
- Dedicated Android APK and app identity.
- Embedded Deriv Trader's Hub / MT5 web access.
- Credentials are entered on Deriv's own pages; the app does not collect or store them.
- The automation control is intentionally disabled until a separately consented, tested Android accessibility layer is implemented.

## Important limitation
This initial shell is a browser workspace, not an autonomous trading bot. A WebView cannot directly operate the cross-origin MT5 terminal's internal controls. Any future visual automation must be explicitly enabled by the phone owner through Android Accessibility settings, remain visible, and be tested on demo before any real account use.

## Build
GitHub Actions workflow: `.github/workflows/deriv-mt5-apk.yml`.
The workflow builds a debug APK artifact named `Deriv-MT5-AI-<run>`.
