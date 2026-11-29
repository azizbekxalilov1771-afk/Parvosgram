/*
 * Parvoz — norasmiy Telegram klienti.
 * GNU GPL v2 yoki keyingi versiya asosida tarqatiladi (LICENSE faylini qarang).
 */

package org.telegram.messenger.parvoz;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.database.sqlite.SQLiteStatement;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.DispatchQueue;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Boshqalar o'chirgan xabarlarni saqlab qolish.
 *
 * Server "xabar o'chirildi" yangilanishini yuborganda, MessagesController uni lokal bazadan
 * o'chirmaydi (agar funksiya yoqilgan bo'lsa) — xabar va keshdagi rasmi joyida qoladi.
 * Bu klass faqat qaysi xabarlar o'chirilganini eslab qoladi, chatda "o'chirildi" belgisi chiqishi uchun.
 *
 * Kalit: kanal/superguruh xabarlari uchun (-channelId, msgId), qolganlari uchun (0, msgId) —
 * shaxsiy chat va oddiy guruhlarda xabar id'lari akkaunt bo'yicha yagona.
 */
public final class ParvozDeleted {

    private static final DispatchQueue dbQueue = new DispatchQueue("parvozDeletedQueue");
    @SuppressWarnings("unchecked")
    private static final Set<String>[] cache = new Set[UserConfig.MAX_ACCOUNT_COUNT];
    private static DbHelper helper;

    private ParvozDeleted() {
    }

    private static final class DbHelper extends SQLiteOpenHelper {
        DbHelper() {
            super(ApplicationLoader.applicationContext, "parvoz_deleted.db", null, 1);
        }

        @Override
        public void onCreate(SQLiteDatabase db) {
            db.execSQL("CREATE TABLE IF NOT EXISTS deleted (account INTEGER, dialog INTEGER, mid INTEGER, date INTEGER, PRIMARY KEY (account, dialog, mid))");
        }

        @Override
        public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        }
    }

    private static synchronized DbHelper getHelper() {
        if (helper == null) {
            helper = new DbHelper();
        }
        return helper;
    }

    private static String key(long dialog, int mid) {
        return dialog + "_" + mid;
    }

    private static Set<String> getCache(int account) {
        if (account < 0 || account >= cache.length) {
            return null;
        }
        synchronized (cache) {
            Set<String> set = cache[account];
            if (set != null) {
                return set;
            }
            set = Collections.synchronizedSet(new HashSet<>());
            Cursor cursor = null;
            try {
                cursor = getHelper().getReadableDatabase().rawQuery("SELECT dialog, mid FROM deleted WHERE account = ?", new String[]{String.valueOf(account)});
                while (cursor.moveToNext()) {
                    set.add(key(cursor.getLong(0), cursor.getInt(1)));
                }
            } catch (Throwable e) {
                FileLog.e(e);
            } finally {
                if (cursor != null) {
                    cursor.close();
                }
            }
            cache[account] = set;
            return set;
        }
    }

    /**
     * MessagesController.processUpdateArray dan chaqiriladi.
     *
     * @return true bo'lsa, xabarlar lokal bazadan o'chirilmaydi
     */
    public static boolean keep(int account, long dialog, ArrayList<Integer> ids) {
        ParvozConfig.load();
        if (!ParvozConfig.antiDelete || ids == null || ids.isEmpty()) {
            return false;
        }
        try {
            markDeleted(account, dialog, ids);
        } catch (Throwable e) {
            FileLog.e(e);
        }
        return true;
    }

    /**
     * O'chirilgan deb belgilaydi.
     *
     * @param dialog kanal uchun -channelId, boshqalar uchun 0
     */
    public static void markDeleted(int account, long dialog, ArrayList<Integer> ids) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        final ArrayList<Integer> copy = new ArrayList<>(ids);
        Set<String> set = getCache(account);
        if (set != null) {
            for (int i = 0; i < copy.size(); i++) {
                set.add(key(dialog, copy.get(i)));
            }
        }
        final int date = (int) (System.currentTimeMillis() / 1000);
        dbQueue.postRunnable(() -> {
            SQLiteDatabase db = null;
            try {
                db = getHelper().getWritableDatabase();
                db.beginTransaction();
                SQLiteStatement st = db.compileStatement("INSERT OR REPLACE INTO deleted (account, dialog, mid, date) VALUES (?, ?, ?, ?)");
                for (int i = 0; i < copy.size(); i++) {
                    st.clearBindings();
                    st.bindLong(1, account);
                    st.bindLong(2, dialog);
                    st.bindLong(3, copy.get(i));
                    st.bindLong(4, date);
                    st.executeInsert();
                }
                db.setTransactionSuccessful();
            } catch (Throwable e) {
                FileLog.e(e);
            } finally {
                if (db != null) {
                    try {
                        db.endTransaction();
                    } catch (Throwable ignore) {
                    }
                }
            }
        });
        AndroidUtilities.runOnUIThread(() -> NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.parvozMessagesMarkedDeleted, dialog, copy));
    }

    public static boolean isDeleted(MessageObject messageObject) {
        if (messageObject == null || messageObject.messageOwner == null || messageObject.getId() <= 0) {
            return false;
        }
        Set<String> set = getCache(messageObject.currentAccount);
        if (set == null || set.isEmpty()) {
            return false;
        }
        TLRPC.Peer peer = messageObject.messageOwner.peer_id;
        long dialog = peer != null && peer.channel_id != 0 ? -peer.channel_id : 0;
        return set.contains(key(dialog, messageObject.getId()));
    }

    public static int count(int account) {
        Set<String> set = getCache(account);
        return set == null ? 0 : set.size();
    }

    /** Faqat belgilarni tozalaydi. Xabarlar chatda qoladi, ularni odatdagidek qo'lda o'chirish mumkin. */
    public static void clearMarks(int account) {
        Set<String> set = getCache(account);
        if (set != null) {
            set.clear();
        }
        dbQueue.postRunnable(() -> {
            try {
                getHelper().getWritableDatabase().delete("deleted", "account = ?", new String[]{String.valueOf(account)});
            } catch (Throwable e) {
                FileLog.e(e);
            }
        });
    }
}
