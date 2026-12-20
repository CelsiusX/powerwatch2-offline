# PowerWatch 2 Offline 1.5

Nezávislá aplikace pro lokální synchronizaci času MATRIX PowerWatch 2. Bez účtu, serveru, oprávnění INTERNET a reklamy. Česká nebo anglická verze rozhraní (přepínač vpravo nahoře). Android 8 a novější (API 26–35+). Není produktem původního výrobce.

## Použití (CZ)
1. Ukončete spojení v nRF Connect či jiné aplikaci používající hodinky.
2. Nainstalujte podepsané APK. Verze 1.5 má stejný certifikát jako 1.2–1.4 a je možné ji nainstalovat přes předchozí verzi.
3. Povolte Bluetooth a oprávnění Zařízení v okolí, případně polohu na Androidu 8–11 (systémové omezení BLE skenování).
4. Vyberte **Podle hodinek** (výchozí; zachová časové pásmo uložené v hodinkách) nebo **Podle telefonu** (přenese aktuální offset telefonu včetně letního času).
5. Zvolte **Formát času: 24 h** (výchozí), 12 h nebo zachovat; a **Jednotky: metrické** (výchozí), imperiální nebo zachovat. Klepněte na **Synchronizovat čas**. Pokud je v dosahu více hodinek, vyberte zařízení. Pokud je aplikace nenajde, použijte ruční Bluetooth adresu z nRF Connect.
6. Aplikace načte původní nastavení, provede zápis v novém spojení a ověří datum, čas, pásmo a vybrané formáty v dalším spojení. Poslední odečet ukazuje čas v pásmu hodinek. Při chybě lze kopírovat diagnostiku.

Hodinky ukládají offset v minutách od UTC, nikoli název časové zóny. Pokud uložený offset zůstal ze zimního/letního času, zvolte **Podle telefonu**. Synchronizace je ruční, neprobíhá na pozadí. Při změně pásma nebo letního času je třeba synchronizaci znovu spustit. Přepínač jazyka mění pouze aplikaci, nikoliv jazyk displeje hodinek. Nastavení jazyka a režimu pásma se ukládají lokálně. Při změně jazyka se již vytvořené řádky diagnostiky nepřekládají zpětně.

## Usage (EN)
An independent Android app for locally synchronizing MATRIX PowerWatch 2. No accounts, servers, internet permission or advertising. Android 8 or later.
1. Disconnect nRF Connect or other watch apps. Install the signed APK and allow Bluetooth/Nearby devices (location permission on Android 8–11).
2. Select **Use watch time zone** (default; preserves the stored UTC offset) or **Use phone time zone** (uses the phone's current UTC offset, including daylight saving).
3. Choose 24-hour (default), 12-hour or keep existing, and metric (default), imperial or keep existing. Tap **Sync time** and select your watch if multiple devices are discovered. If scanning fails, enter the Bluetooth address manually.
4. The app reads the existing settings, writes the time in a separate connection, then verifies it in a third connection. The last reading shows the watch's local date, time and offset. Copy diagnostics if something fails.

The watch stores a fixed numeric UTC offset, not a named time zone. Select the phone option and sync again after a daylight-saving transition if the watch's stored offset is stale. Sync is on demand, not in the background. The language switch changes the app only, not the watch display language. Language and time-zone preference are saved locally; earlier diagnostic entries remain in their original language.

## Protocol / compatibility
- Service `00002760-08c2-11e1-9073-0e8ac72e1011`; write `...0011`, data `...0012`, ACK `...0013`. Device discovery uses the PowerWatch 2 name (including variants) or the service UUID, then validates the service and characteristics. No device-specific Bluetooth address is compiled into the app.
- `9124` reads settings (32-byte body). A legacy read command `9122` (31-byte body) is attempted in a new connection if the first read fails, as the original app uses different commands for protocol generations. Invalid response size, flags, offset, or CRC are rejected. The legacy branch is not yet hardware-tested.
- `9002` is the tested short 18-byte time-setting packet; it carries the two selected format flags (or existing flags if Keep existing is selected), current UTC Unix seconds and either the watch's existing or phone's current offset. No long profile write `9024`, factory reset, firmware update or log deletion.
- DTP frame: 2-byte length, 2-byte type 0x1040 (LE), 2-byte command (BE), payload, CRC32 of command and payload (LE). Time is unsigned 32-bit Unix seconds (BE); offset is signed 16-bit minutes (BE).
- Read, write and verification each take place in a fresh BLE connection. After a response, the app waits 200 ms, sends ACK on 0013, allows the first read session to end naturally for up to 12 seconds (other commands: 800 ms), disconnects, and waits 15 seconds before connecting again. An interrupted readback is retried once without repeating the write. An uncertain write is verified without resending the write. Verification requires readback UTC accuracy within 10 seconds, expected offset and selected format flags. Without E200, the app explicitly labels the time as verified but the write itself as unconfirmed. No settings are written if the initial settings read cannot be validated.
- The 9002/9124 protocol and version 1.2 were physically tested on firmware V2.8.4r2b2. Version 1.4 physically demonstrated the successful read/write/readback flow with the longer session cooldown, including E200 and correct UTC offset. Version 1.5 adds explicit flags; the 1/1 packet was physically verified in version 1.2. Other firmware revisions also need physical testing. Universal discovery does not guarantee compatibility with every firmware revision.

## Build
Open in Android Studio (JDK 17, Android SDK 35, Gradle 8.9, Android Gradle Plugin 8.7.3) and select Build > Build APK(s), or use local Gradle 8.9: `gradle :app:assembleDebug`.
The supplied APK was built without third-party dependencies using Android SDK Build Tools 35.0.1, Eclipse Java Compiler (ECJ) 3.40.0 and D8. It is signed with the same local signing certificate as the prior versions. The key is not included in this archive; a self-built APK signed with another key may require uninstalling the previous app.

## Tests
```sh
mkdir -p out
javac -encoding UTF-8 -d out app/src/main/java/cz/powerwatch/offline/{Protocol,I18n}.java tests/ProtocolTest.java
java -cp out ProtocolTest
```
Tests validate captured 9002/9124/ACK packets, CRC rejection, split responses, legacy read packet, timezone selection, signed offsets, format preservation, model recognition, and English translations.

## Changes in 1.4
A physical 1.3 log showed a valid settings response, followed by ACK but no 9002 response and remote GATT disconnect (19). Version 1.4 allows the read session to end on its own for up to 12 seconds, pauses 15 seconds between connections, and retries an interrupted verification once (read-only). No further 9002 command is sent automatically.

## Changes in 1.5
The version 1.4 log shows that the watch stored 0/0 format flags, so it faithfully preserved them. Version 1.5 adds persistent format and unit choices, defaulting to 24 h / metric (1/1), with 12 h, imperial, and keep-existing options. The written flags are now verified against the selection, rather than against the old settings. Connection timing is unchanged from the successful physical 1.4 test.
