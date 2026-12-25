# OTG PRINT PRO (Native Android — Kotlin + Jetpack Compose)

Direct USB OTG printing application for **Canon imageRUNNER iR3225 / iR3225N / iR3225i** multifunction monochrome printers.

## Strict Connectivity Policy
- **USB OTG Host API**: REQUIRED
- **Wi-Fi / Bluetooth / Cloud / Internet**: ZERO permissions in `AndroidManifest.xml`. All document rendering, dithering, PCL encoding, and history storage occur strictly on-device.

## Verified Canon iR3225 Hardware Architecture

| Variant | Standard Printing Capability | Required Option for PCL 5e/6 | PostScript 3 |
| :--- | :--- | :--- | :--- |
| **Canon iR3225** (Base) | Proprietary **UFR II** standard | Optional **PCL Printer Kit-AA1** + license | Optional **PS Printer Kit-AA1** |
| **Canon iR3225N** | Network + UFR II standard | Typically pre-installed (**PCL 5e/6**); verify via IEEE 1284 | Optional **PS Printer Kit-AA1** |
| **Canon iR3225i** | Integrated send/network + UFR II | Typically pre-installed (**PCL 5e/6**); verify via IEEE 1284 | Optional **PS Printer Kit-AA1** |

### Paper & Resolution Specs
- **Standard Cassettes**: Dual 550-sheet cassettes + 50-sheet Stack Bypass (custom free size `99 × 148 mm` to `297 × 432 mm`)
- **Duplex**: Standard automatic trayless duplexing
- **Resolution**: Up to `1200 × 1200 dpi` (PCL 6 / UFR II); `600 × 600 dpi` (PCL 5e)

### USB Identification Facts
- **Canon USB Vendor ID**: `0x04A9` (decimal `1193`)
- **USB Interface Class**: Standard USB Printing Class (`bInterfaceClass = 0x07`, `bInterfaceSubClass = 0x01`, protocol `0x01` unidirectional or `0x02` bidirectional)
- **No Fabricated PID**: Monochrome iR3225 units register as USB Printing Class devices and report exact identity via **IEEE 1284 `GET_DEVICE_ID`** (`bmRequestType = 0xA1`, `bRequest = 0x00`).
- **Color Model Guard**: `Ieee1284Parser.kt` rejects color imageRUNNER (`iR Cxxxx`) and non-3225 models.

### Page Description Languages (PDLs)
- **UFR II**: Proprietary Canon closed-source protocol. No redistributable open-source Android driver exists; this app intentionally does not fake UFR II support.
- **PCL 5e & PCL 6 (PCL-XL / `pxlmono`)**: Open, documented, license-free languages. This project includes real Kotlin encoders (`Pcl5eEncoder.kt`, `PclXlEncoder.kt`, `PjlJobBuilder.kt`) paired with Floyd-Steinberg 1-bit dithering (`MonochromeDitherer.kt`).

## Build APK — Option A: Android Studio (Recommended)
1. Extract this ZIP and open the `OTGPrintPro-Android` folder in **Android Studio Ladybug (2024.2+)** or newer with JDK 17.
2. Wait for **Gradle Sync** to download AndroidX, Jetpack Compose BOM, and Room dependencies.
3. Click **Build → Build Bundle(s) / APK(s) → Build APK(s)**, or run from terminal:
   ```bash
   gradle testDebugUnitTest assembleDebug
   ```
   Output APK: `app/build/outputs/apk/debug/app-debug.apk`
4. Install via ADB on a USB-OTG-capable Android 8.0+ phone:
   ```bash
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```

## Build APK — Option B: GitHub Actions (No Local SDK Needed)
This project includes `.github/workflows/build-apk.yml` which compiles the APK automatically using JDK 17 + Android SDK + Gradle 8.9 (no binary `gradlew` jar required).
1. Push the extracted `OTGPrintPro-Android` folder to a GitHub repository.
2. Open the **Actions** tab and run **Build OTG PRINT PRO APK**.
3. Download the **OTG-PRINT-PRO-debug-apk** artifact (`app-debug.apk`) and sideload it onto your Android phone.

## Physical Hardware Testing Checklist
1. Connect a USB-C (or Micro-USB) **OTG adapter** to the Android phone, and attach a standard **USB-A to USB-B printer cable** directly into the Canon iR3225 USB 2.0 Hi-Speed device port.
2. Power on the Canon iR3225 and wait until the main LCD shows **Ready**.
3. On the Android phone, tap **Allow** on the USB permission prompt.
4. Open **Printer Connection** and verify the real IEEE 1284 `MFG`, `MDL`, and `CMD` strings. Confirm `PCL5E` or `PCLXL` appears in `CMD`.
5. If a **base iR3225** reports only `UFRII` or `NONE`, the optional **PCL Printer Kit-AA1** is not installed — open PCL printing is intentionally blocked until detected.
6. Print a 1-page A4 test PDF first using **PCL 5e (300 dpi)** to verify tray feed, alignment, and orientation, then test **600 dpi** and **Long-Edge Duplex**.
7. Unplug the OTG cable during a multi-page job to verify graceful `USB_DISCONNECTED` failure logging in **Print History**.
