# Conversation Memory: architecture, schema, models, UX, estimates, roadmap

Phase 0 reports 4–9.

## 4. Architecture

New modules follow the existing layering (pure Kotlin domain, Android data, Compose feature):

```
feature/memory  (Compose UI, ViewModels, WorkManager worker, Hilt)
   │      ├── uses core/recording   (RecordingManager, RecordingService FGS, capability, consent, import, playback, ASR)
   │      ├── uses data/memory      (memory.db, encrypted audio store, repositories, retention, archive)
   │      ├── uses core/ai          (optional on-device model, existing)
   │      └── uses telecom/service  (ReminderScheduler, existing)
   └── all of the above use domain/memory (pure Kotlin: VAD, diarization, date resolver, extraction,
       summary, grounding, search, memory facts, retention rules, stream encryption)
```

| Module named in the brief | Implementation |
|---|---|
| RecordingManager | `core/recording` `RecordingManager` (AudioRecord → AAC/ADTS via MediaCodec → encrypted chunk stream) |
| RecordingCapabilityDetector | `core/recording` `RecordingCapabilityDetector` (runtime silenced check, cached per build fingerprint) |
| RecordingConsentManager | `core/recording` `RecordingConsentManager` (disclosure acceptance, region warning, per-contact never-record) |
| AudioImportManager | `core/recording` `AudioImportManager` (picker, share, recorder-folder scan, call-log match) |
| AudioStorageManager | `data/memory` `AudioStorageManager` (per-file key wrapped by Keystore, `EncryptedMediaDataSource`) |
| AudioPlaybackManager | `core/recording` `AudioPlaybackManager` (MediaPlayer on decrypted `MediaDataSource`, seek, speed) |
| TranscriptionEngine | `core/recording` `TranscriptionEngine` interface + `OnDeviceSpeechEngine` (per-utterance on-device recognition) |
| SpeakerDiarizationEngine | `domain/memory` `SpeakerDiarizer` |
| ConversationSummaryEngine | `domain/memory` `SummaryBuilder` + `AiSummaryPrompt` (grounded) |
| ActionExtractionEngine | `domain/memory` `ActionExtractor` + `DateResolver` |
| PromiseTracker | `domain/memory` `PromiseTracker` (dedupe, status, overdue) |
| ReminderManager | `feature/memory` `MemoryReminders` → existing `ReminderScheduler` |
| ContactConversationRepository | `data/memory` `ConversationRepository` |
| ConversationSearchEngine | `domain/memory` `ConversationSearch` (BM25 + intents, cited answers) |
| ConversationMemoryEngine | `domain/memory` `MemoryFacts` + `data/memory` `MemoryFactRepository` |
| PrivacyAndRetentionManager | `data/memory` `PrivacyAndRetentionManager` + `domain/memory` `RetentionPolicy` |

### Processing pipeline (12 stages)
1 capture/import → 2 encrypt at rest (no plaintext file ever written) → 3 decode to 16 kHz mono (stereo kept for diarization features) →
4 voice-activity detection → 5 utterance features → 6 speaker clustering → 7 on-device recognition per utterance (resumable, progress saved per utterance) →
8 segment storage (encrypted) → 9 extractive summary + actions + dates (always) → 10 optional on-device AI summary, validated against segments →
11 memory-fact suggestions and promise tracking → 12 retention enforcement.
Stages 3–12 run in a unique WorkManager job per conversation (`memory-process-<id>`), with `setRequiresStorageNotLow`; a crash or
reboot resumes at the last finished utterance.

### Prompt-injection protection
Transcript text is untrusted. It is only ever (a) displayed, (b) matched by deterministic extractors, or (c) placed inside a
delimited block in a prompt that tells the model it is data. Model output is parsed as data, items without a valid citation to an
existing segment whose words overlap are discarded, and nothing parsed from a transcript or a model can perform an action:
reminders, calendar entries, facts and exports all need a tap.

## 5. Database schema (`memory.db`, version 1, schema exported to `data/memory/schemas`)
Separate from the main database so that "delete everything" can drop the file and its key without touching call notes.

| Table | Key columns |
|---|---|
| `conversation` | id, title, source, contactKey, contactName, number, startedAt, zoneId, durationMs, audioPath, audioMime, audioBytes, audioKey (wrapped), waveform, transcriptState, summaryState, favourite, pinned, archived, important, retention, noteEnc, meSpeaker, callDate, interrupted, createdAt, updatedAt |
| `segment` | id, conversationId, idx, startMs, endMs, speaker, textEnc, confidence, edited |
| `summary` | conversationId (PK), detailed, jsonEnc, origin (EXTRACTED / ON_DEVICE_AI), generatedAt |
| `action_item` | id, conversationId, kind, owner, textEnc, dueAt, dueAmbiguous, dueTextEnc, segmentIdx, startMs, confidence, status, reminderId, contactKey, dedupeKey, createdAt, updatedAt |
| `memory_fact` | id, contactKey, textEnc, conversationId, segmentIdx, sourceAt, state (SUGGESTED / CONFIRMED), pinned, createdAt, updatedAt |
| `contact_policy` | contactKey (PK), locked, excludeFromAi, neverRecord |
| `processing_job` | conversationId (PK), stage, nextUtterance, attempts, error, updatedAt |

Text columns ending in `Enc` are AES-256-GCM with a Keystore key (`gitdailer.memory.v1`). Search decrypts in memory.
Future versions add explicit `Migration`s; destructive fallback is never enabled.

## 6. Model comparison (on-device first)

| Job | Option | Size | Languages | Timestamps / confidence | Licence | Decision |
|---|---|---|---|---|---|---|
| ASR | Android on-device `SpeechRecognizer` (API 33+) | 0 (system) | Device-dependent; Google's offline packs include en-IN, hi-IN and others | Per utterance via our VAD; recogniser confidence score | System | **Default** |
| ASR | Vosk (Kaldi) small models | 40–50 MB per language + ~7 MB native per ABI | en-IN, hi | Word timestamps and confidence | Apache-2.0 | Optional future engine behind `TranscriptionEngine` (APK size, needs licence-matrix entry) |
| ASR | whisper.cpp / sherpa-onnx (Whisper tiny/base, IndicConformer) | 40–150 MB | Multilingual incl. Hinglish code-switching | Segment timestamps | MIT / Apache-2.0 | Future, opt-in download only |
| Diarization | Feature clustering (in-house) | 0 | Language-independent | Per utterance confidence | Ours | **Default**; best on stereo OEM recordings |
| Diarization | pyannote/3D-Speaker embeddings via ONNX | 5–30 MB | — | — | MIT / Apache-2.0 | Future opt-in |
| Summary | Deterministic extractive + rules | 0 | English, Hindi/Hinglish keywords | Citations exact | Ours | **Always on**, labelled "Extracted (no AI)" |
| Summary | Gemini Nano (ML Kit Prompt) | system | Mostly English | Grounded by citation check | Google terms | Used if present |
| Summary | Qwen3 0.6B LiteRT-LM | 343 MB (existing optional download) | Multilingual, weak | Grounded by citation check | Apache-2.0 | Used if downloaded |
Cloud processing: **not implemented**. It would need a separate explicit opt-in, a visible indicator and a new privacy review; the
app therefore never uploads conversation data.

## 7. UX proposal (fits the existing identity: grey background, white grouped cards, Inter, green accent for calls only)
- **Entry points**: Recents top bar "Memory" icon; contact profile "Conversations" row; call details "Conversation" row when one is
  linked; Settings → Conversation Memory; in-call "Record" button (only after the capability check says allowed; otherwise the button
  opens the honest explanation); share sheet; launcher-free.
- **Library**: search field, filter chips (All, Favourites, Pinned, Pending actions, Voice notes, Imported, Archived), storage line,
  grouped by day; long-press for multi-select (archive, delete, export).
- **Conversation**: player (waveform, play/pause, ±10 s, speed 0.75–2×), tabs Summary · Transcript · Actions · Notes. Tapping a
  transcript line plays it. Low-confidence lines are tinted with a "check" marker. Speaker chips rename "Speaker 1" → "Me"/contact.
- **Actions**: proposal cards "Riya will send the quotation · due Fri 6 Dec 10:00 · from 03:12" with Accept / Edit date / Dismiss;
  ambiguous dates ask ("'kal' could mean yesterday or tomorrow").
- **Ask**: question box with example chips ("What did Rahul promise?", "Pending actions", "Decisions last month"); answers list cited
  snippets with time stamps that open the conversation at that second.
- **Pre-call brief**: on the contact page and in the outgoing-call screen's info sheet: last conversation date, open promises both
  ways, pinned facts.
- **Settings**: recording consent, capability check result + re-test, recorder folder link, transcription language, default
  retention, storage dashboard, privacy lock, per-contact controls, export/import archive, delete everything.

## 8. Storage and performance estimates
- AAC-LC mono 16 kHz 32 kbit/s ≈ **14.4 MB per hour** (0.24 MB/min); chunk-encryption overhead 28 B / 64 KB (0.04 %).
- Transcript ≈ 130 words/min ≈ 0.8 KB/min encrypted; summary ≈ 2–4 KB per conversation.
- 1 hour of calls per day for a year: ~5.3 GB audio-and-transcript; ~0.3 GB transcript-only. Hence the retention presets.
- Decoding and VAD run at ~50–100× real time on mid-range phones; on-device recognition runs at ~1× real time (it consumes audio
  in real time through the pipe), so a 10-minute call takes ~10 minutes in the background. Extraction is under 50 ms per conversation.
- No work happens while a call is active: processing jobs are deferred while the phone is ringing or off-hook.

## 9. Roadmap
1. 2026-12 (this change): phases 1–8 below, unit-tested, not yet device-verified.
2. Device verification across Samsung, Xiaomi, OnePlus, Pixel, Motorola (capability check, FGS, recogniser, folder import).
3. Optional Vosk/sherpa-onnx engine for word timestamps and Hinglish; on-device speaker embeddings.
4. Encrypted cloud backup of the memory archive using the existing Drive integration (key never leaves the device).
5. Wear OS "voice note" tile; pre-call brief on the watch.
