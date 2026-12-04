# Conversation Memory: feasibility, recording capability and legal/Play checklist

Phase 0 reports 1–3. Date 2026-12-04. Sources are linked inline; nothing here is legal advice.

## 1. Feasibility summary

| Capability | Feasible with public APIs? | How Git Dailer does it |
|---|---|---|
| Record both sides of a cellular call from a third-party default dialer | **No, not on stock Android 10+.** During a voice call the platform gives ordinary apps silence ("the call audio is not shared"; see [Sharing audio input](https://developer.android.com/media/platform/sharing-audio-input)). `VOICE_CALL`/`VOICE_UPLINK`/`VOICE_DOWNLINK` need the system-only `CAPTURE_AUDIO_OUTPUT` permission. | The app does not pretend. A one-time **capability check** (user-initiated, with consent) records ≤3 s during a call and asks the platform whether the client was silenced (`AudioRecordingConfiguration.isClientSilenced()`, API 29) and whether the captured level is digital silence. The result is stored per device build and shown honestly. |
| Record **your own side** with the microphone during a call | Only where the platform does not silence the app (some OEM builds). | Same check. If not silenced, the in-call **Record** control records through a visible microphone foreground service, with a consent reminder. |
| Use the phone maker's **built-in call recorder** (Samsung, Xiaomi, OnePlus, Oppo/Realme, Vivo, Motorola in some regions, Google Phone in some regions) | Yes: the user enables it in the OEM app; files land in a shared folder. | **Recorder folder link** (Storage Access Framework, `ACTION_OPEN_DOCUMENT_TREE`, persisted read permission). New files are imported and matched to the call log by number in the file name or by time. No `MANAGE_EXTERNAL_STORAGE`. |
| Import a recording file | Yes (`ACTION_OPEN_DOCUMENT`, any audio MIME). | Import button in the library. |
| Share audio into the app | Yes (`ACTION_SEND audio/*`, already registered in the manifest). | Shared audio goes to Conversation Memory import. |
| Voice notes | Yes (`AudioRecord` + `RECORD_AUDIO` + microphone FGS). | Voice note recorder with visible indicator, pause/resume, interruption recovery. |
| On-device transcription | Yes on Android 13+ where an on-device recogniser is installed (`SpeechRecognizer.createOnDeviceSpeechRecognizer`, `EXTRA_AUDIO_SOURCE`). Language packs vary by device. | Utterance-by-utterance recognition of decoded audio so each segment has exact start/end times, a speaker cluster and the recogniser's confidence score. Never falls back to a cloud recogniser. |
| Speaker separation | No platform API. | On-device clustering of utterance features (energy, zero-crossing rate, pitch, stereo balance). Labels "Speaker 1/2" until the user assigns "Me". Confidence shown. |
| Summaries, actions, Q&A | Yes. | Deterministic extractors always run (labelled "Extracted, no AI"). Optional on-device model (Gemini Nano / Qwen3 via existing `core:ai`) rewrites summaries; every AI item must cite a transcript segment or it is dropped. |

**Conclusion.** The module is buildable and useful on every supported phone through voice notes, imports, sharing and the
recorder-folder link. Native two-sided call capture is blocked by the platform for third-party apps and the app says so.

## 2. Android recording capability matrix

| Category | Devices / builds | Status in Git Dailer |
|---|---|---|
| **A. Fully supported** | Voice notes, imported files, shared files, OEM recorder folder: every device on Android 10+ | Implemented |
| **B. Supported on selected devices** | Microphone (own side, sometimes both via speaker leakage) during a call, where the platform does not silence the default dialer. Determined **at runtime** by the capability check; never by a hard-coded device list | Implemented behind the runtime check |
| **C. Unsupported via public APIs** | Two-sided call audio capture (`VOICE_CALL` source) on stock Android 10–16; any approach using accessibility services, root, hidden APIs or silent capture | **BLOCKED BY PLATFORM** / **BLOCKED BY POLICY**. Alternative: categories A and D |
| **D. External authorised integration** | OEM built-in call recorders (user-enabled, legal in their region) writing to a folder the user links | Implemented (folder link + auto-import + call-log matching) |

What the app tells the user when category B fails (exact copy lives in `feature/memory` strings):
"This phone doesn't let apps record calls. Android silenced the microphone for Git Dailer during the call, so no recording was made.
You can still: turn on your phone's own call recorder and link its folder, import or share recordings, or record a voice note after the call."

## 3. Legal and Google Play checklist

### Play policy
- [x] No Accessibility API use for recording (banned for call recording since May 2022; [Play policy](https://support.google.com/googleplay/android-developer/answer/10964491)).
- [x] `RECORD_AUDIO` requested only when the user taps Record; rationale shown first.
- [x] Microphone foreground service (`foregroundServiceType="microphone"`, `FOREGROUND_SERVICE_MICROPHONE`), started only from a visible activity. **Owner action:** declare the microphone FGS use case ("user-initiated voice notes and call recording") in Play Console → App content → Foreground service permissions, with a video.
- [x] Persistent notification while recording, with Pause/Stop, plus the system privacy indicator.
- [x] No background-started recording; recording stops when the user stops it or the call ends.
- [x] Data safety form (**owner action**): audio, transcripts and summaries are *collected on device only*, not shared, encrypted, deletable. The only network use is the optional model download that already exists.
- [x] Privacy policy (**owner action**): add a "Conversation Memory" paragraph (on-device, encrypted, retention, no training, no upload).
- [x] No `MANAGE_EXTERNAL_STORAGE`; SAF only.

### Consent and law (not legal advice)
- India: the Indian Telegraph/IT framework is generally read as permitting a participant to record their own call; the DPDP Act 2023 exempts processing for personal or domestic purposes. Courts have treated covert recording differently in matrimonial and privacy cases. **The app recommends telling the other person every time.**
- All-party-consent jurisdictions (e.g. US states such as California, Florida, Illinois, Maryland, Massachusetts, Montana, New Hampshire, Pennsylvania, Washington; Germany treats non-public speech recording as a criminal offence without consent): the consent screen warns when the device region is one of these.
- Implemented safeguards: first-use disclosure the user must accept; per-call reminder to inform the other party; optional spoken/tone disclosure is **not possible** on stock Android (apps cannot inject audio into the uplink) and the app says so instead of offering a fake beep; a visible recording indicator; no silent or hidden recording; a per-contact "never record" switch.
- Data rights: export, delete per item, delete everything, retention timers, crypto-shredding of keys.
