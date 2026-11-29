/*
 * Parvoz — norasmiy Telegram klienti.
 * GNU GPL v2 yoki keyingi versiya asosida tarqatiladi (LICENSE faylini qarang).
 */

package org.telegram.messenger.parvoz;

import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_account;
import org.telegram.tgnet.tl.TL_stories;

/**
 * Ghost rejim: boshqalarga ko'rinadigan "iz" qoldiradigan so'rovlarni serverga yetib bormasdan to'xtatadi.
 * Lokal holat (o'qilmaganlar soni va h.k.) odatdagidek yangilanadi, faqat server bilmaydi.
 *
 * Hamma so'rovlar ConnectionsManager.sendRequestInternal orqali o'tadi, shuning uchun bitta joyda ushlanadi.
 */
public final class ParvozGhost {

    private ParvozGhost() {
    }

    /**
     * @return true bo'lsa, so'rov yuborilmaydi va callback chaqirilmaydi.
     */
    public static boolean intercept(TLObject request) {
        if (request == null) {
            return false;
        }
        ParvozConfig.load();

        if (ParvozConfig.ghostOnline && request instanceof TL_account.updateStatus) {
            // Online belgisini hech qachon yubormaymiz: har doim "offline" deb yuboriladi.
            ((TL_account.updateStatus) request).offline = true;
            return false;
        }

        if (ParvozConfig.ghostRead && (
                request instanceof TLRPC.TL_messages_readHistory
                        || request instanceof TLRPC.TL_channels_readHistory
                        || request instanceof TLRPC.TL_messages_readDiscussion
                        || request instanceof TLRPC.TL_messages_readSavedHistory
                        || request instanceof TLRPC.TL_messages_readEncryptedHistory
                        || request instanceof TLRPC.TL_messages_readMessageContents
                        || request instanceof TLRPC.TL_channels_readMessageContents)) {
            return true;
        }

        if (ParvozConfig.ghostTyping) {
            if (request instanceof TLRPC.TL_messages_setTyping) {
                TLRPC.TL_messages_setTyping typing = (TLRPC.TL_messages_setTyping) request;
                // Guruh qo'ng'irog'ida gapirayotganlik belgisi qo'ng'iroq ishlashi uchun kerak.
                return !(typing.action instanceof TLRPC.TL_speakingInGroupCallAction);
            }
            if (request instanceof TLRPC.TL_messages_setEncryptedTyping) {
                return true;
            }
        }

        if (ParvozConfig.ghostStories && (
                request instanceof TL_stories.TL_stories_readStories
                        || request instanceof TL_stories.TL_stories_incrementStoryViews)) {
            return true;
        }

        return false;
    }
}
