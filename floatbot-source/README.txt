FloatBot - floating MT5 demo terminal window with a button-clicking assistant
=============================================================================
DEMO ACCOUNT ONLY. It does nothing until you write a strategy in app/src/main/assets/bot.js.

BUILD THE APP FROM YOUR PHONE (free, no PC)
1. Make a free GitHub account and create a new PRIVATE repository.
2. In the repo tap "Add file" > "Upload files" and upload floatbot.zip (one file).
3. Tap "Add file" > "Create new file". For the name type exactly:
       .github/workflows/build.yml
   (typing the slashes makes the folders). Paste the contents of build-from-zip.yml. Tap "Commit changes".
4. Open the "Actions" tab. Wait for "Build APK" to finish (3 to 6 minutes, green tick).
5. Open the finished run, scroll to "Artifacts", download "FloatBot-apk" (a zip), unzip it, and open app-debug.apk.
6. Allow "install unknown apps" for your browser/files app when Android asks.

FIRST RUN
- Open FloatBot, enter your demo login, password and server, tap Save, then Connect.
- Allow: display over other apps, notifications, and battery (so it keeps running).
- A floating window opens with the terminal and logs in. Drag the top bar to move it, the corner to resize.
- Teach: tap "Teach: -" to pick price, then tap the price number in the terminal; repeat for buy, sell and close.
- Start/Stop runs your strategy. Limits (trades per day, cooldown) are at the top of bot.js.
- The keyboard button lets you type in the page; turn it off again so other apps can use the keyboard.

LIMITS
- The window must stay on screen and the phone awake; Android pauses hidden pages.
- The terminal draws charts on a canvas, so the price must come from a text element (e.g. Market Watch quote).
- Login/button detection is best-effort and may need adjusting after the first run.
