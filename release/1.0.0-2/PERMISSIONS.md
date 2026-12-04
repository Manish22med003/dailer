# Git Dailer 1.0.0 (versionCode 2): permissions and services

Taken from the **merged release manifest** of this exact build
(`-PappVersionCode=2 -PappVersionName=1.0.0 -Pgitdailer.drive=true -Pgitdailer.signin=true -Pgitdailer.unsigned=true`).

## Phone app (`com.gitdailer.phone`, versionCode 2)

| Permission | Why |
|---|---|
| `CALL_PHONE`, `READ_PHONE_STATE` | Placing calls, SIM list, roaming |
| `READ_CALL_LOG`, `WRITE_CALL_LOG` | Recents, call details, deleting history. **Requested only while Git Dailer holds the default phone (dialer) role** (handoff 15) |
| `READ_CONTACTS`, `WRITE_CONTACTS` | Names, photos, editing, moving contacts to Google |
| `RECORD_AUDIO` | Dictating after-call notes (asked when the microphone is tapped) |
| `READ_CALENDAR` | Busy times for decline replies (optional) |
| `POST_NOTIFICATIONS` | Call, missed-call and reminder notifications |
| `USE_FULL_SCREEN_INTENT` | **Stays.** The incoming-call screen over the lock screen; allowed for calling apps |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_PHONE_CALL` | The in-call service (`phoneCall` type, only in `telecom/service`) |
| `BLUETOOTH_CONNECT` | Bluetooth headset names in the audio picker |
| `MODIFY_AUDIO_SETTINGS`, `WAKE_LOCK`, `VIBRATE` | Audio routing, proximity screen-off, haptics |
| `RECEIVE_BOOT_COMPLETED` | Re-arming reminders after a restart |
| `USE_BIOMETRIC` | Optional call-history lock |
| `INTERNET` | Google sign-in/Firebase, Drive backup, AI model download, Play update check |
| `com.google.android.apps.aicore.service.BIND_SERVICE` | Android's on-device Gemini Nano (added by ML Kit) |
| `com.google.android.providers.gsf.permission.READ_GSERVICES` | Added by Firebase Auth (normal Google permission, no prompt) |
| `com.gitdailer.phone.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` | AndroidX internal, app-private |

Not present: `ACCESS_NETWORK_STATE`, `FOREGROUND_SERVICE_DATA_SYNC`, `READ_MEDIA_AUDIO`,
`MANAGE_EXTERNAL_STORAGE`, location, SMS.

### Services and foreground-service types

| Service | `foregroundServiceType` |
|---|---|
| `com.gitdailer.telecom.GitInCallService` | **`phoneCall`** (the only FGS type in the app) |
| `com.gitdailer.telecom.ProtectionScreeningService` | none (CallScreeningService) |
| `com.gitdailer.phone.WearCallService` | none (WearableListenerService) |
| `com.gitdailer.phone.QuietHoursTile` | none (Quick Settings tile) |
| `androidx.work.impl.foreground.SystemForegroundService` | none declared (WorkManager adds no FGS type; the app starts no foreground workers) |
| `androidx.work.impl.background.systemalarm.SystemAlarmService`, `...systemjob.SystemJobService` | none |
| `androidx.room.MultiInstanceInvalidationService` | none |
| `com.google.firebase.components.ComponentDiscoveryService` | none |
| `androidx.credentials.playservices.CredentialProviderMetadataHolder` | none |
| `com.google.android.gms.auth.api.signin.RevocationBoundService` | none |
| `com.google.mlkit.common.internal.MlKitComponentDiscoveryService` | none |
| `com.google.android.datatransport.runtime.backends.TransportBackendDiscovery`, `...JobInfoSchedulerService` | none (ML Kit telemetry upload backend removed) |

**Removed in this build:** LiteRT-LM pulls in Play Asset Delivery (`play:ai-delivery` →
`asset-delivery`), which declared `ExtractionForegroundService` with **`dataSync`**, plus
`AssetPackExtractionService` and `SessionStateBroadcastReceiver`. The app never uses asset packs (it
downloads its own model), so `core/ai/src/main/AndroidManifest.xml` removes all three. The only
foreground-service type left is `phoneCall`.

## Watch app (`com.gitdailer.phone`, Wear OS, versionCode 100002)

| Permission | Why |
|---|---|
| `WAKE_LOCK` | Added by Play services Wearable |
| `com.gitdailer.phone.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` | AndroidX internal |

No foreground services, no internet, no runtime permissions.
