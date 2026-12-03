package com.gitdailer.core.smartdial.aosp;

import java.util.Locale;

/**
 * Supplies the ISO 639-2 language used to select an extra (non-Latin) keypad map. Replaces the
 * Context-based locale lookup of the original AOSP code so matching can run on the JVM.
 */
public final class SmartDialLanguage {
    private static volatile String iso3Language = safeIso3(Locale.getDefault());

    private SmartDialLanguage() {}

    public static String get() {
        return iso3Language;
    }

    public static void set(Locale locale) {
        iso3Language = safeIso3(locale);
    }

    private static String safeIso3(Locale locale) {
        try {
            return locale.getISO3Language();
        } catch (Exception e) {
            return "eng";
        }
    }
}
