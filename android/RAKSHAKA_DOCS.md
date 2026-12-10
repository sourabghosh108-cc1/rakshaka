# Rakshaka — Complete Android Emergency Response Application Documentation

## 1. Version History
| Version | Version Code | Build | APK Output | Notes |
|---|---|---|---|---|
| `0.1.0` | `1` | Initial Foundation | `C:\Users\ACER\Desktop\rakshaka\APK\Rakshaka-v0.1.apk` | Preserved |
| `1.0.0` | `2` | Complete Integrated Build | `C:\Users\ACER\Desktop\rakshaka\APK\Rakshaka-v1.0.apk` | Complete architecture, triggers, GPS, BLE, Wi-Fi Direct, Mesh, SMS/WhatsApp, LiteRT-LM AI, sherpa-onnx Voice, Telephony |

---

## 2. Preserved Desktop Assets
All original desktop assets remain completely unmodified:
- `C:\Users\ACER\Desktop\rakshaka\voice_loop.py`, `sos_server.py`, `ble_range_test.py`
- `C:\Users\ACER\Desktop\rakshaka\models\RakshakaAI-1B.litertlm` (584,417,280 bytes)
- `C:\Users\ACER\Desktop\rakshaka\stt-lab\sherpa-onnx-whisper-tiny\` (`tiny-encoder.int8.onnx`, `tiny-decoder.int8.onnx`, `tiny-tokens.txt`)
- `C:\Users\ACER\Desktop\rakshaka\tts-lab\indian-english\en_IN-dataset=spicor-english-base=ljspeech-epochs=1089.onnx` + `tokens.txt` + `espeak-ng-data`

---

## 3. Single-Trigger Central Architecture
- **START EVERYTHING**: Physical `VOLUME UP` held continuously for **5 seconds**.
- **STOP EVERYTHING**: Physical `VOLUME DOWN` held continuously for **5 seconds**.
- **Detection Layers**:
  1. `RakshakaAccessibilityService` (`FLAG_REQUEST_FILTER_KEY_EVENTS`) for background apps and awake lock screen.
  2. `MainActivity.dispatchKeyEvent` when Rakshaka is in the foreground.
  3. `RakshakaGuardianService` (Foreground Service with `PARTIAL_WAKE_LOCK` during active emergencies) + `BootAndPackageReceiver` (`BOOT_COMPLETED`, `LOCKED_BOOT_COMPLETED`, `MY_PACKAGE_REPLACED`).
- **Central State Machine**: `IDLE -> ACTIVATING -> ACTIVE -> CANCELLING -> RESOLVED` inside `EmergencyController`.

---

## 4. Subsystems Integrated
- **Hardware GPS (`HardwareLocationManager`)**: Offline satellite `GPS_PROVIDER` + `NETWORK_PROVIDER`/`FUSED_PROVIDER`, explicit `FRESH` vs `STALE` vs `UNAVAILABLE` states, Google Maps coordinate links (`https://maps.google.com/?q=lat,lon`), optional async `Geocoder`.
- **BLE (`BleEmergencyManager`)**: Legacy-compatible 20-byte `0xA911` service data frame + GATT Server (`0xA912` read/ACK) + BLE Scanner.
- **Wi-Fi Direct (`WifiDirectEmergencyManager`)**: `WifiP2pManager` peer discovery, DNS-SD `_rakshaka_sos._tcp` TXT metadata, and TCP `ServerSocket`/`Socket` exchange on port `48765`.
- **Application Mesh Relay (`MeshRelayManager`)**: `MeshPacket` (`sessionId`, `originDeviceId`, `activatedAtMs`, `originLat/Lon`, `latestLat/Lon`, `accuracyM`, `radiusM`, `seq`, `expiresAtMs`, `hopCount`, `maxHops=5`, `dedupId`, `status`, `relayTrace`), deduplication, loop prevention, geographic boundary enforcement (`Location.distanceBetween`), receiver-to-origin distance notifications, and cancellation propagation.
- **Centralized Radius Policy (`ProximityPolicyStore`)**: Testing Mode slider `5 m – 500 m` (step `5 m`), Production target `500 m`.
- **Messaging (`CommunicationOrchestrator`)**: Multipart SMS (`SmsChannel` + `SmsDeliveryReceiver` tracking `SENT`/`DELIVERED`/`FAILED`), official WhatsApp `wa.me` confirmation intent (`WhatsAppChannel`), optional free LAN/custom HTTP webhook (`SosNetworkBroadcaster`), SQLite retry queue (`MAX_ATTEMPTS = 3`).
- **Emergency Calling (`TelephonyEmergencyManager` + `RakshakaInCallService`)**: Testing Mode defaults strictly to `+917602591642` (blocks `112`/`911` and other emergency codes); Production Mode dials verified country number (`112` India, `911` US, `999` UK).
- **Rakshaka AI & Voice (`RakshakaAiManager` + `RakshakaVoiceManager`)**:
  - `com.google.ai.edge.litertlm:litertlm-android:0.19.1` (`Backend.CPU`, compiled with Android Studio JBR 21 because `0.20.1` requires JDK 25 bytecode) running `RakshakaAI-1B.litertlm` with deterministic verified-facts prompt guardrails.
  - `sherpa-onnx` AAR running Whisper Tiny INT8 (`AudioRecord` 16 kHz) + Piper `en_IN` (`AudioTrack` playback), with Android `en-IN` `TextToSpeech` fallback only when Piper ONNX is not yet copied to device.
  - Bundled `espeak-ng-data` and token files inside `assets/voice/`; large `.litertlm` / `.onnx` model binaries are loaded from `/sdcard/Android/data/com.rakshaka.app/files/models/` (push via `APK\push_models.bat` or import via Setup screen) to keep the APK lightweight for Android B.

---

## 5. Known Android Platform Restrictions (Honest Disclosure)
1. **Cellular Uplink Audio Injection**: Ordinary non-system Android applications cannot inject synthesized speech directly into the cellular `VOICE_UPLINK` stream. On `OFFHOOK`, Rakshaka sets `AudioManager.MODE_IN_COMMUNICATION` and enables speakerphone so AI voice output plays acoustically into the device microphone.
2. **Deep-Sleep Screen-Off Volume Keys**: While `AccessibilityService.onKeyEvent` captures volume keys across background apps and awake lock screens, Android OEM power management may restrict key-event delivery when the display is completely off in deep sleep without root or privileged firmware.
3. **Ordinary Phones Without Rakshaka**: Ordinary Android phones do not display system emergency popups from raw BLE advertisements or Wi-Fi Direct frames without a compatible receiver app installed.
4. **Functional Testing**: Not performed by the developer agent; left to the user on physical devices.
