/*
 * Parvoz — norasmiy Telegram klienti.
 * GNU GPL v2 yoki keyingi versiya asosida tarqatiladi (LICENSE faylini qarang).
 */

package org.telegram.messenger.parvoz;

import android.content.Context;
import android.content.SharedPreferences;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;

/**
 * Parvoz sozlamalari. Hammasi alohida "parvoz" SharedPreferences faylida saqlanadi,
 * Telegram'ning o'z sozlamalariga aralashmaydi.
 */
public final class ParvozConfig {

    public static final String APP_NAME = "Sevgigram";

    // AI provayderlari
    public static final String PROVIDER_GEMINI = "gemini";
    public static final String PROVIDER_GROQ = "groq";

    /** Gemini modeli (sozlamalardan o'zgartirish mumkin). */
    public static final String DEFAULT_AI_MODEL = "gemini-3.8-flash";
    /** Groq modeli (sozlamalardan o'zgartirish mumkin). */
    public static final String DEFAULT_GROQ_MODEL = "llama-3.3-70b-versatile";

    /** "Blue" va "Dark Blue" mavzulari uchun standart firuza accent (Theme.java dagi id). */
    public static final int DEFAULT_ACCENT_ID = 1;

    // Ghost rejim
    public static volatile boolean ghostRead;
    public static volatile boolean ghostOnline;
    public static volatile boolean ghostTyping;
    public static volatile boolean ghostStories;

    // O'chirilgan xabarlarni saqlash
    public static volatile boolean antiDelete;

    // AI yordamchi
    public static volatile String aiProvider;
    public static volatile String aiKey;
    public static volatile String aiModel;
    public static volatile String groqKey;
    public static volatile String groqModel;
    public static volatile String aiLanguage;

    // Ommaviy yuklash
    public static volatile int bulkLimit;

    // Sevgili chati (roziliq asosida — ikki tomon ham oddiy Telegram chatini ko'radi)
    public static volatile long partnerId;
    public static volatile long partnerSince; // boshlagan sana, millis (0 = o'rnatilmagan)

    private static volatile boolean loaded;

    private ParvozConfig() {
    }

    public static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences("parvoz", Context.MODE_PRIVATE);
    }

    public static void load() {
        if (loaded) {
            return;
        }
        synchronized (ParvozConfig.class) {
            if (loaded) {
                return;
            }
            if (ApplicationLoader.applicationContext == null) {
                return;
            }
            SharedPreferences p = prefs();
            ghostRead = p.getBoolean("ghost_read", false);
            ghostOnline = p.getBoolean("ghost_online", false);
            ghostTyping = p.getBoolean("ghost_typing", false);
            ghostStories = p.getBoolean("ghost_stories", false);
            antiDelete = p.getBoolean("anti_delete", true);
            aiProvider = p.getString("ai_provider", PROVIDER_GEMINI);
            aiKey = p.getString("ai_key", "");
            aiModel = p.getString("ai_model", DEFAULT_AI_MODEL);
            groqKey = p.getString("groq_key", "");
            groqModel = p.getString("groq_model", DEFAULT_GROQ_MODEL);
            aiLanguage = p.getString("ai_language", "o'zbek");
            bulkLimit = p.getInt("bulk_limit", 300);
            partnerId = p.getLong("partner_id", 0);
            partnerSince = p.getLong("partner_since", 0);
            loaded = true;
        }
    }

    public static boolean isGhostAny() {
        load();
        return ghostRead || ghostOnline || ghostTyping || ghostStories;
    }

    public static void setGhostAll(boolean value) {
        load();
        ghostRead = ghostOnline = ghostTyping = ghostStories = value;
        prefs().edit()
                .putBoolean("ghost_read", value)
                .putBoolean("ghost_online", value)
                .putBoolean("ghost_typing", value)
                .putBoolean("ghost_stories", value)
                .apply();
    }

    public static void setBool(String key, boolean value) {
        load();
        switch (key) {
            case "ghost_read":
                ghostRead = value;
                break;
            case "ghost_online":
                ghostOnline = value;
                break;
            case "ghost_typing":
                ghostTyping = value;
                break;
            case "ghost_stories":
                ghostStories = value;
                break;
            case "anti_delete":
                antiDelete = value;
                break;
        }
        prefs().edit().putBoolean(key, value).apply();
    }

    public static void setString(String key, String value) {
        load();
        if (value == null) {
            value = "";
        }
        switch (key) {
            case "ai_provider":
                aiProvider = PROVIDER_GROQ.equals(value) ? PROVIDER_GROQ : PROVIDER_GEMINI;
                value = aiProvider;
                break;
            case "ai_key":
                aiKey = value;
                break;
            case "ai_model":
                aiModel = value.isEmpty() ? DEFAULT_AI_MODEL : value;
                value = aiModel;
                break;
            case "groq_key":
                groqKey = value;
                break;
            case "groq_model":
                groqModel = value.isEmpty() ? DEFAULT_GROQ_MODEL : value;
                value = groqModel;
                break;
            case "ai_language":
                aiLanguage = value.isEmpty() ? "o'zbek" : value;
                value = aiLanguage;
                break;
        }
        prefs().edit().putString(key, value).apply();
    }

    public static boolean isGroq() {
        load();
        return PROVIDER_GROQ.equals(aiProvider);
    }

    /** Tanlangan provayderning kaliti kiritilganmi. */
    public static String activeKey() {
        load();
        return isGroq() ? groqKey : aiKey;
    }

    // --------------------------------------------------------------- Sevgili chati

    public static boolean isPartner(long dialogId) {
        load();
        return partnerId != 0 && dialogId == partnerId;
    }

    public static void setPartner(long dialogId) {
        load();
        partnerId = dialogId;
        prefs().edit().putLong("partner_id", dialogId).apply();
    }

    public static void setPartnerSince(long millis) {
        load();
        partnerSince = millis;
        prefs().edit().putLong("partner_since", millis).apply();
    }

    /** Birga bo'lgan kunlar soni, yoki -1 (sana yo'q). */
    public static int daysTogether() {
        load();
        if (partnerSince <= 0) {
            return -1;
        }
        long diff = System.currentTimeMillis() - partnerSince;
        if (diff < 0) {
            return 0;
        }
        return (int) (diff / 86_400_000L) + 1;
    }

    public static void setBulkLimit(int value) {
        load();
        bulkLimit = value;
        prefs().edit().putInt("bulk_limit", value).apply();
    }

    /**
     * Birinchi ishga tushirishda interfeysni o'zbek tiliga o'tkazadi.
     * Foydalanuvchi o'zi til tanlagan bo'lsa yoki allaqachon qo'llangan bo'lsa, hech narsa qilmaydi.
     * Tillar ro'yxati serverdan kelganidan keyin chaqiriladi.
     */
    public static void maybeApplyUzbek(int account) {
        try {
            if (ApplicationLoader.applicationContext == null) {
                return;
            }
            SharedPreferences p = prefs();
            if (p.getBoolean("uz_applied", false)) {
                return;
            }
            if (MessagesController.getGlobalMainSettings().getString("language", null) != null) {
                p.edit().putBoolean("uz_applied", true).apply();
                return;
            }
            LocaleController.LocaleInfo uz = LocaleController.getInstance().getLanguageFromDict("uz");
            if (uz == null) {
                return;
            }
            p.edit().putBoolean("uz_applied", true).apply();
            LocaleController.getInstance().applyLanguage(uz, true, false, account);
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }
}
