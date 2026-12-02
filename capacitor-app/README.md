# KAPEtid POS — Android app (Capacitor + Bluetooth SPP)

This wraps the existing web POS into an Android app and adds a **native Classic Bluetooth SPP** bridge for thermal printers like POS-5990U.

## Why
- Web Bluetooth in browser cannot talk to Classic Bluetooth SPP printers.
- Android app can use `BluetoothSocket` (SPP UUID `00001101-0000-1000-8000-00805F9B34FB`) to send ESC/POS bytes.

## What was added
- `capacitor-app/www/` — copy of web POS.
- JS bridge in `index.html`: `window.Capacitor.Plugins.KapetidPrinter.printBase64({data})` / `pickAndConnect()`.
- Native Android plugin scaffold: `android/app/src/main/java/com/kapetid/pos/KapetidPrinterPlugin.java`.
- `MainActivity` registers plugin.

## Build (on a PC with Android Studio)
1. Install Node 20+, Android Studio, Android SDK 34+, JDK 17+.
2. In `capacitor-app/`:
   ```bash
   npm install
   npx cap add android   # if android folder not fully generated
   # copy plugin/MainActivity from this repo into generated android project as needed
   npx cap sync android
   npx cap open android
   ```
3. In Android Studio, build/run APK.
4. On Android phone:
   - Pair POS-5990U in Android Bluetooth settings first (PIN usually `1234` or `0000`).
   - Open app → Settings → Printer & drawer → **Connect paired SPP printer (Android app)**.
   - Pick printer, then test print.

## Notes
- Requires `BLUETOOTH_CONNECT` permission on Android 12+.
- This container cannot build APK (no Android SDK). Build on your PC.
- Keep web POS as fallback for browser printing.
