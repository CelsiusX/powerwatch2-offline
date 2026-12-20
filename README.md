![PowerWatch 2 Offline](screenshot.png)

# PowerWatch 2 Offline

**Version 1.5 — Initial public release**

PowerWatch 2 Offline is an independent Android app that synchronizes the date and time of MATRIX PowerWatch 2 watches directly over Bluetooth Low Energy (BLE), without requiring the original companion app, an account, an internet connection or cloud servers.

The goal is to keep otherwise functional watches usable as standalone watches.

## Features

- Offline time and date synchronization.
- Automatic PowerWatch 2 discovery and manual Bluetooth address entry.
- Multiple-watch selection when more than one device is detected.
- Time zone based on the phone or the existing watch setting.
- 24-hour or 12-hour time format, or keep the existing format.
- Metric or imperial units, or keep the existing units.
- Czech and English user interface.
- Readback verification of time, date, time zone and selected formats.
- Copyable diagnostics.
- No advertisements, account registration or internet permission.

## Download and installation

Download **PowerWatch2-Offline-1.5.apk** from the v1.5 release in this repository's **Releases** section.

Requires Android 8 (API 26) or later and Bluetooth Low Energy.

Android may ask for permission to install the APK from a local file. The app also needs Bluetooth permissions (Nearby devices on Android 12 and later, or location permission on Android 8–11 for BLE discovery).

## How to use

1. Turn on Bluetooth and keep the watch close to the phone.
2. Select a time zone:
   - **Use watch time zone** — preserves the UTC offset stored on the watch.
   - **Use phone time zone** — uses the phone's current UTC offset, including daylight saving time.
3. Choose 24-hour or 12-hour time format and metric or imperial units, or select **Keep existing**.
4. Tap **Sync time** and select your PowerWatch 2 if multiple watches are detected.
5. Wait for synchronization and readback verification. The process typically takes about one minute.

If automatic discovery fails and you know your watch's Bluetooth address, use **Connect by Bluetooth address**. If an error occurs, open the diagnostics and copy the log.

The watch stores a fixed numeric UTC offset, not a named time zone. To update the offset after a daylight-saving transition, choose the phone time zone and synchronize again.

Synchronization is on demand, not in the background. The language switch changes the app's interface only, not the language of the watch display.

## Compatibility

The app has been tested on a physical MATRIX PowerWatch 2 with firmware **V2.8.4r2b2**. Compatibility with every watch and firmware revision has not yet been verified.

The app checks the expected Bluetooth service and characteristics before writing. It does not update firmware, perform a factory reset, delete activity logs or synchronize health data.

## Technical details

The app communicates directly with the watch using its BLE service:

| Purpose | UUID |
|---|---|
| Service | `00002760-08c2-11e1-9073-0e8ac72e1011` |
| Command write | `00002760-08c2-11e1-9073-0e8ac72e0011` |
| Data response | `00002760-08c2-11e1-9073-0e8ac72e0012` |
| Acknowledgment | `00002760-08c2-11e1-9073-0e8ac72e0013` |

- `9124` reads the watch settings. A legacy read command (`9122`) is available as a fallback; the legacy path has not yet been tested on physical hardware.
- `9002` sets the current UTC time, UTC offset and selected time/unit format flags.
- Packets are validated using CRC32.
- Read, write and verification take place in separate BLE connections with a cooldown between them.
- No write is attempted if the initial settings read cannot be validated.
- An interrupted verification can be retried without repeating the write.
- A successful readback checks UTC time accuracy, the expected offset and the selected format flags. An unconfirmed write is distinguished from a verified correct clock.

The protocol is based on observed device communication; this is not an official manufacturer SDK.

## Build from source

Requirements:

- JDK 17
- Android SDK 35
- Gradle 8.9
- Android Gradle Plugin 8.7.3

Open the project in Android Studio and build an APK, or run:

```sh
gradle :app:assembleDebug
```

The app has no third-party runtime dependencies. The release APK is signed. A self-built APK signed with a different key may require uninstalling an existing installation. The private release signing key is not included in the repository.

## Tests

Run the protocol and translation tests using a local JDK:

```sh
mkdir -p out
javac -encoding UTF-8 -d out \
  app/src/main/java/cz/powerwatch/offline/Protocol.java \
  app/src/main/java/cz/powerwatch/offline/I18n.java \
  tests/ProtocolTest.java
java -cp out ProtocolTest
```

The tests cover captured protocol packets, CRC rejection, fragmented responses, time-zone selection, signed offsets, format selection, discovery names and translations.

## Česká verze

PowerWatch 2 Offline je nezávislá aplikace pro lokální synchronizaci data a času hodinek MATRIX PowerWatch 2 přes Bluetooth. Funguje bez registrace, internetu, cloudových serverů a reklam.

### Použití

1. Stáhněte a nainstalujte APK z vydání v1.5 v sekci **Releases**.
2. Zapněte Bluetooth a povolte požadovaná oprávnění.
3. Vyberte časové pásmo podle telefonu nebo podle hodinek.
4. Nastavte 24hodinový či 12hodinový formát a metrické či imperiální jednotky, případně zvolte zachování nastavení hodinek.
5. Klepněte na **Synchronizovat čas** a počkejte na zpětné ověření výsledku.

Při přechodu na letní nebo zimní čas zvolte časové pásmo podle telefonu a synchronizaci spusťte znovu. Synchronizace neprobíhá na pozadí. Češtinu nebo angličtinu lze přepnout přímo v aplikaci.

Synchronizace byla úspěšně ověřena na MATRIX PowerWatch 2 s firmwarem V2.8.4r2b2. Kompatibilita se všemi revizemi firmwaru zatím není zaručena.

## Release history

- **v1.5** — Initial public release.

## Disclaimer

PowerWatch 2 Offline is an independent community project and is not affiliated with or endorsed by MATRIX or the original watch manufacturer. Product names are used solely to identify compatible hardware.
