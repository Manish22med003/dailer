package com.gitdailer.core.model

enum class ThemeMode { SYSTEM, LIGHT, DARK }

enum class AccentColor { SIGNAL_GREEN, AZURE, INDIGO, CORAL, AMBER, GRAPHITE, ROSE, TEAL, DYNAMIC }

enum class KeypadStyle { CIRCLE, SQUIRCLE }

enum class HapticsLevel { OFF, SUBTLE, CRISP }

/** Keypad pulled toward one thumb on big phones. */
enum class OneHanded { OFF, LEFT, RIGHT }

data class AppearanceSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val accent: AccentColor = AccentColor.SIGNAL_GREEN,
    val keypadStyle: KeypadStyle = KeypadStyle.CIRCLE,
    val haptics: HapticsLevel = HapticsLevel.SUBTLE,
    val oneHanded: OneHanded = OneHanded.OFF,
    val dtmfTones: Boolean = true,
    val highContrast: Boolean = false,
    val reducedMotion: Boolean = false,
    val seniorMode: Boolean = false,
    val glassEffects: Boolean = true,
)

data class BehaviourSettings(
    val rememberLastSim: Boolean = true,
    val roamingWarnings: Boolean = true,
    val internationalWarnings: Boolean = true,
    val confirmBeforeCalling: Boolean = false,
    val showDashboard: Boolean = false,
    val formatNumbers: Boolean = true,
    val groupCallLog: Boolean = true,
    val birthdayReminders: Boolean = true,
    /** 7 pm notification listing missed callers you haven't called back yet. */
    val missedDigest: Boolean = true,
    /** Show WhatsApp / Teams / Meet / Signal / Telegram calls in Recents (read from their call notifications, on the phone). */
    val appCalls: Boolean = true,
    /** Incoming calls: slide to answer instead of the Answer / Decline buttons (buttons are the default). */
    val slideToAnswer: Boolean = false,
    /** Package names of the apps the user turned off under "Calls from other apps". */
    val appCallsOff: Set<String> = emptySet(),
    /** The one-time "show calls from other apps?" screen was answered (Allow or Not now). */
    val appCallsAsked: Boolean = false,
    val privateLockScreen: Boolean = false,
    /** Ask for fingerprint, face or screen lock before showing Recents, call details and statistics. */
    val historyLock: Boolean = false,
    /** Speak "Call from Asha" while the phone rings. */
    val announceCallers: Boolean = false,
    val announceOnlyWithHeadphones: Boolean = false,
    /** While ringing, listen for "answer" or "decline". */
    val voiceAnswer: Boolean = false,
    val proximityAutoSpeaker: Boolean = false,
    val preferBluetooth: Boolean = true,
    /** Offer a quick (voice) note after a real conversation with a saved contact. */
    val afterCallNotes: Boolean = true,
    /** Show the phone number under a saved contact's name on the calling screen (a contact's calling card can override). */
    val showSavedNumbers: Boolean = true,
    /** Recents: show the phone number under a saved contact's name too (off: the name and "Mobile" only). */
    val recentsShowNumbers: Boolean = false,
    /** Fill the calling screen with a contact's photo when it is sharp enough. */
    val fullScreenPhotos: Boolean = true,
    /** Include settings, rules, notes and reminders in the phone's Google (Android) backup, end-to-end encrypted. */
    val googleBackup: Boolean = true,
    /** "Diagnostics to improve services": crash and error reports (numbers and names removed) go to Git Dailer. Off = nothing is sent. */
    val shareDiagnostics: Boolean = true,
    /** While a call is live and Git Dailer is in the background, float a small call pill at the top of the screen. */
    val floatingCall: Boolean = true,
)

data class ProtectionSettings(
    val enabled: Boolean = true,
    val silenceHidden: Boolean = false,
    val silenceUnknown: Boolean = false,
    val warnFailedVerification: Boolean = true,
    val warnFirstTimeCallers: Boolean = false,
    val warnRepeatedShortCalls: Boolean = true,
    /** On-device spam score (pattern model, no lookups); can only warn. */
    val spamGuard: Boolean = true,
    val quietHoursEnabled: Boolean = false,
    /** A second call from the same number within 3 minutes rings even when quiet hours or unknown-caller silencing would mute it. */
    val repeatCallersRing: Boolean = true,
    /** Minutes after midnight. */
    val quietHoursStart: Int = 22 * 60,
    val quietHoursEnd: Int = 7 * 60,
)

data class QuickResponse(val id: Long, val text: String)

/** Where calls from people who aren't saved contacts go while family mode is on. */
enum class FamilyUnknown { ASSISTANT, SILENCE }

/** How the phone owner (the speaker, never the caller) sounds in Hindi and Hinglish replies. Never guessed. */
enum class ReplyGender(val wire: String) { NEUTRAL("neutral"), MALE("male"), FEMALE("female") }

/** The language of smart replies. Chosen by the user; never taken from the phone's language. */
enum class ReplyLanguage(val wire: String) { ENGLISH("en"), HINGLISH("hinglish"), HINDI("hi") }

/** 1.3 features. Everything new starts off unless it only warns. */
data class SmartSettings(
    /** Live scam warning on the calling screen (on the phone, no recording). Pro. */
    val scamShield: Boolean = true,
    /** "Why is this person calling" card on the incoming screen. Pro. */
    val whyCard: Boolean = true,
    /** Declining with a message also sets a call-back reminder. Pro. */
    val busyReplies: Boolean = true,
    /** Tell the assistant "driving" while the phone is in car mode or on car Bluetooth. */
    val autoDriving: Boolean = false,
    /** Tell the assistant "sleeping" during sleep hours (or Do Not Disturb at night). */
    val autoSleeping: Boolean = false,
    /** Minutes after midnight. */
    val sleepStart: Int = 23 * 60,
    val sleepEnd: Int = 7 * 60,
    /** Family / elderly mode: big buttons, only contacts ring. Pro. */
    val familyMode: Boolean = false,
    val familyUnknown: FamilyUnknown = FamilyUnknown.ASSISTANT,
    val familyContactNumber: String = "",
    val familyContactName: String = "",
    /** Offer to alert the family contact when a scam call is detected. */
    val familyScamAlert: Boolean = true,
    /** Upload my spam reports to the shared list (needs consent). Off by default. */
    val shareSpam: Boolean = false,
    /** Download the shared spam list once a day (warn only). */
    val sharedSpamDownload: Boolean = true,
    /** Copy call history and contacts to the web app (needs consent). Off by default. */
    val webSync: Boolean = false,
    /** Language of smart replies on the incoming screen. Kept on the phone only. */
    val replyLanguage: ReplyLanguage = ReplyLanguage.ENGLISH,
    /** Neutral / male / female wording for Hindi and Hinglish replies. Kept on the phone only. */
    val replyGender: ReplyGender = ReplyGender.NEUTRAL,
    /**
     * Kove contract v3: answer Kove's "ask" (call counts and times for numbers it asks about) and share the family-mode
     * setup, and read Kove's. On the phone only. Off: those paths serve no rows and Kove's are not read.
     */
    val shareWithKove: Boolean = true,
    /** Shared reminders: Daysie (signed with a pinned key) may read our pending reminders. On the phone only. */
    val shareWithDaysie: Boolean = true,
)
