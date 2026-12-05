# Conversation memory: implementation tracker

Status words mean exactly this:

| Status | Meaning |
|---|---|
| NOT STARTED | No code. |
| IN PROGRESS | Partly written; not usable end to end. |
| IMPLEMENTED | Code exists, compiles, is wired into the app. No automated test covers the behaviour, or it needs a device. |
| TESTED | IMPLEMENTED, and JVM/Robolectric tests exercise the behaviour and pass. **Not device-verified.** |
| BLOCKED BY PLATFORM | Public Android APIs do not allow it for an ordinary app. |
| BLOCKED BY LEGAL/POLICY REQUIREMENT | Possible technically, but law or Play policy rules it out. |

Nothing here has been run on a physical phone yet; this project is built in a cloud environment
with no emulator. Everything marked TESTED still needs the device checklist in
[`docs/TESTING.md`](../TESTING.md) (section "Conversation memory").

## Modules

| Required component | Where | Status |
|---|---|---|
| RecordingManager | `core/recording/RecordingManager.kt`: AudioRecord, AAC, ADTS, encrypted writer, pause/resume, 4 s flushes | IMPLEMENTED |
| RecordingCapabilityDetector | `core/recording/RecordingCapabilityDetector.kt` | Kept internally; no screen uses it since in-call recording was removed from the app |
| RecordingConsentManager | `core/recording/RecordingConsentManager.kt`: disclosure, all-party-consent regions, per-contact never-record | IMPLEMENTED (region list TESTED) |
| AudioImportManager | `core/recording/AudioImportManager.kt`: SAF import, share import, call-log matching, recorder-folder scan | IMPLEMENTED |
| AudioStorageManager | `data/memory/AudioStorageManager.kt`: chunked AES-GCM, per-file wrapped keys, crash recovery | TESTED |
| AudioPlaybackManager | `core/recording/AudioPlaybackManager.kt`: MediaPlayer over a decrypting data source; seek, speed, line ranges | IMPLEMENTED |
| TranscriptionEngine | `core/recording/TranscriptionEngine.kt`: Android on-device recogniser, one utterance at a time, no cloud fallback | IMPLEMENTED (needs Android 13+ device) |
| Offline speech engine (Vosk) | `core/recording/VoskEngine.kt`, `OfflineModelManager.kt`, `TranscriptionEngines.kt`; catalog and JSON parsing in `domain/memory/OfflineAsr.kt` | TESTED (catalog, language choice, result parsing, verified install, tamper and zip-slip rejection). Actual recognition IMPLEMENTED, needs a device |
| SpeakerDiarizationEngine | `domain/memory/SpeakerDiarizer.kt` + `FrameAnalyzer.kt` | TESTED |
| ConversationSummaryEngine | `domain/memory/SummaryBuilder.kt` (extractive A–K), `AiSummary.kt` (grounded on-device AI rewrite) | TESTED |
| ActionExtractionEngine | `domain/memory/ActionExtractor.kt`, `DateResolver.kt` | TESTED |
| PromiseTracker | `domain/memory/PromiseTracker.kt` | TESTED |
| ReminderManager | `feature/memory/pipeline/MemoryReminders.kt` over the existing `ReminderScheduler` | IMPLEMENTED |
| ContactConversationRepository | `data/memory/ConversationRepository.kt` | TESTED |
| ConversationSearchEngine | `domain/memory/ConversationSearch.kt` (BM25 + intents), `Answerer.kt` | TESTED |
| ConversationMemoryEngine | `domain/memory/MemoryFacts.kt`, `Briefs.kt`, contact memory screen | TESTED (logic) |
| PrivacyAndRetentionManager | `data/memory/PrivacyAndRetentionManager.kt`, `RetentionPolicy.kt`, `MemoryArchive.kt` | TESTED |
| Background pipeline | `feature/memory/pipeline/MemoryProcessor.kt`, `MemoryWork.kt`: resumable per utterance, pauses during calls, retries | TESTED (summarise path); audio path needs a device codec |

## Recording sources

| Source | Status | Notes |
|---|---|---|
| Two-sided native call recording | **BLOCKED BY PLATFORM** | `VOICE_CALL` capture needs `CAPTURE_AUDIO_OUTPUT`, which is a system permission. The Accessibility workaround is banned by Play policy and the brief. Not attempted. |
| Personal call recording (both sides where the phone allows) | IMPLEMENTED (sideload build only) | Built with `-Pgitdailer.callrec=true`: an Accessibility service that reads nothing lets Android give Git Dailer call audio. User switches it on in Accessibility settings (Conversation settings → Call recording). In-call Record button and optional auto-record; visible notification; recordings are encrypted and transcribed into notes. Quality and whether the other side is captured depend on the phone. Never in the Play build (Play policy); `CallRecordingBuildTest` guards that. Needs a device. |
| Spoken "this call is recorded" announcement | **BLOCKED BY PLATFORM** | Apps cannot inject audio into the call uplink. The recorder instead tells the user to inform the other person. |
| Phone's built-in call recorder (OEM) | IMPLEMENTED | Link its folder (SAF tree). New files are imported daily or on demand and matched to calls. Category D in the feasibility report. |
| Import a file | IMPLEMENTED | Library → Import. |
| Share to Git Dailer | IMPLEMENTED | The `SEND audio/*` intent now goes to the encrypted library instead of the old one-off Minutes screen. |
| Voice notes | IMPLEMENTED | Library → Voice note. Foreground service with a microphone notification, pause/resume/stop. |
| Silent or hidden recording | **BLOCKED BY LEGAL/POLICY REQUIREMENT** | Never built. Recording only starts from a visible button, after consent, with a notification. |

## Mandatory acceptance tests (directive §12)

| # | Test | Status | Evidence |
|---|---|---|---|
| 1 | Import an audio recording | IMPLEMENTED | Encrypt/store TESTED (`MemoryRepositoryTest`, `CryptoTest`); SAF picker needs a device |
| 2 | Share audio into Git Dailer | IMPLEMENTED | `LaunchIntentParser` → `MemoryImportScreen` |
| 3 | Create and save a voice note | IMPLEMENTED | Needs a device (AudioRecord/MediaCodec) |
| 4 | Play, pause, seek, delete audio | IMPLEMENTED | Delete TESTED; playback needs a device |
| 5 | Transcribe a recording | IMPLEMENTED | The phone's on-device recogniser (Android 13+), or on any Android 10+ phone, a downloaded offline model (English India/US, Hindi, Telugu, Gujarati). Audio is never uploaded. Needs a device. |
| 6 | Timestamped transcript segments | TESTED | Plan/segment storage in `MemoryPipelineTest`, `MemoryRepositoryTest` |
| 7 | Useful summary | TESTED | `SummaryAndGroundingTest`, `MemoryPipelineTest` |
| 8 | Decisions and commitments | TESTED | `ActionExtractorTest`, `MemoryPipelineTest` |
| 9 | Multiple action items | TESTED | `MemoryPipelineTest.summariseExtractsProposedActions…` |
| 10 | Associate with the correct contact | IMPLEMENTED | Automatic call-log match on import (by file name number, then time and duration); manual "Link to a contact" |
| 11 | Contact timeline | IMPLEMENTED | Contact page and call details → Conversations |
| 12 | Search past conversations | TESTED | `SearchMemoryRetentionTest`; the library searches transcripts |
| 13 | Ask with source references | TESTED | `Answerer` tests; every answer lists tappable sources that open at the timestamp |
| 14 | Reminder after approval | IMPLEMENTED | Proposals never schedule anything (TESTED); approval calls `ReminderScheduler` |
| 15 | Edit transcript and summary | IMPLEMENTED | Long-press a line or summary item |
| 16 | Delete audio, keep transcript and summary | TESTED | `MemoryRepositoryTest` |
| 17 | Export authorised data | TESTED | Archive round trip; "Share as text" asks first |
| 18 | Restore from backup | TESTED | `MemoryArchive` round trip, wrong passphrase rejected |
| 19 | Encryption and access controls | TESTED (crypto) | AES-GCM tamper and wrong-key tests; biometric lock IMPLEMENTED (needs a device) |
| 20 | Honest message when native recording is unsupported | IMPLEMENTED | Call recording is not offered at all, so nothing pretends to work. If Android mutes the microphone during a voice note, "Microphone in use" is shown and nothing is saved. |

## Spec features

| Feature | Status |
|---|---|
| Start / pause / resume / stop, visible notification | IMPLEMENTED |
| Consent and disclosure flow, all-party-consent warning | IMPLEMENTED |
| Interruption recovery (crash, reboot) | TESTED (cipher reseal) / IMPLEMENTED (startup recovery) |
| Storage used and free space | IMPLEMENTED |
| Waveform, seek, speed, ±10 s | IMPLEMENTED |
| Rename, favourite, pin, archive, delete, bulk archive/delete | IMPLEMENTED |
| Filters (all, favourites, calls, voice notes, archived) | IMPLEMENTED |
| Hindi, English and Hinglish | IMPLEMENTED: language chosen per conversation; Hinglish uses the en-IN model. Telugu and Gujarati are offline models. Accuracy of the small offline models is lower than large server models; not measured on real calls yet. |
| Confidence and uncertain markers | IMPLEMENTED (shown below 0.6) |
| Summary A–K, concise/detailed, regenerate | TESTED |
| Optional on-device AI summary, grounded and cited | TESTED (grounding); model availability depends on the phone |
| Commitments vs suggestions | TESTED |
| Relative dates; ask when ambiguous | TESTED |
| Dedupe | TESTED |
| Snooze, reschedule, complete, dismiss | IMPLEMENTED |
| Calendar entry only through the calendar app (no permission) | IMPLEMENTED |
| Contact memory: facts with source and confirmation | TESTED (suggest-only until the user picks their voice and confirms) |
| Pre-call brief | IMPLEMENTED (contact memory screen) |
| Per-contact lock, keep out of AI | IMPLEMENTED (the "never record" switch was removed with in-call recording) |
| Retention presets and per-conversation override | TESTED |
| Secure delete (crypto-shred) and delete everything | TESTED |
| Encrypted backup with a passphrase | TESTED |
| No cloud, no training use | IMPLEMENTED by construction: the only network request is a user-started model download; audio and text never leave the phone |
| Prompt-injection protection | TESTED (`SummaryAndGroundingTest`, `MemoryPipelineTest.transcriptInstructionsAreDataNotCommands`) |
| Database migrations | IMPLEMENTED: schema v1 exported; no destructive migration |
| AI download never forced | IMPLEMENTED: everything works without AI |
| Calling not destabilised | IMPLEMENTED: recording runs in its own service and thread; transcription waits while a call is active |
| Offline ASR for phones without a recogniser | IMPLEMENTED (Vosk/Kaldi). Engine code ships in the app (about 10 MB native code per CPU type). Models are optional downloads from alphacephei.com (38–108 MB), size- and SHA-256-pinned, chosen in Conversation settings → Offline speech models. Speech engine: Automatic (phone first, then offline), Phone's recogniser, or Offline model. Never a cloud engine. |
| Offline model download uses the network | By design, only when the user taps Download. The model file is the only thing fetched; no audio, transcript or contact data is sent. |
| Share audio as a file | TESTED (`MemoryRepositoryTest.savedAudioIsTheOriginalBytes`): conversation menu → Save audio to Files. A warning comes first; the audio is decrypted straight into the file the user picks, so no plain copy stays in app storage. The file picker needs a device. |
| Recording calls in VoIP apps (WhatsApp, Meet, etc.) | **BLOCKED BY PLATFORM**: playback capture excludes voice-communication audio, and Android silences other apps' microphone use during those calls. Import a recording those apps save, or a voice note, instead. |
