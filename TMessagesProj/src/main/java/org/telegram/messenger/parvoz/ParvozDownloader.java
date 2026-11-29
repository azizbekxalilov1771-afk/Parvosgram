/*
 * Parvoz — norasmiy Telegram klienti.
 * GNU GPL v2 yoki keyingi versiya asosida tarqatiladi (LICENSE faylini qarang).
 */

package org.telegram.messenger.parvoz;

import android.Manifest;
import android.app.Activity;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.text.TextUtils;
import android.webkit.MimeTypeMap;
import android.widget.Toast;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;

/**
 * Chatdagi barcha rasm va videolarni galereyaga (Pictures/Parvoz, Movies/Parvoz) ketma-ket saqlaydi.
 * Muallif saqlashni cheklagan kontent (himoyalangan chat, bir martalik media) o'tkazib yuboriladi.
 */
public final class ParvozDownloader implements NotificationCenter.NotificationCenterDelegate {

    private static final int PAGE = 100;
    private static final long FILE_TIMEOUT_MS = 180_000;

    private static ParvozDownloader running;

    private final int account;
    private final long dialogId;
    private final BaseFragment fragment;
    private final Activity activity;
    private final int limit;

    private final ArrayList<MessageObject> queue = new ArrayList<>();
    private int offsetId;
    private int index;
    private int saved;
    private int failed;
    private int skippedProtected;
    private boolean cancelled;
    private boolean finished;

    private AlertDialog progressDialog;
    private String waitingFileName;
    private int waitingToken;

    private ParvozDownloader(BaseFragment fragment, int account, long dialogId, int limit) {
        this.fragment = fragment;
        this.activity = fragment.getParentActivity();
        this.account = account;
        this.dialogId = dialogId;
        this.limit = limit;
    }

    /** ChatActivity menyusidan chaqiriladi (UI oqimida). */
    public static void start(BaseFragment fragment, int account, long dialogId, boolean peerNoForwards) {
        if (fragment == null || fragment.getParentActivity() == null) {
            return;
        }
        final Activity activity = fragment.getParentActivity();
        if (running != null) {
            Toast.makeText(activity, "Yuklash allaqachon davom etmoqda", Toast.LENGTH_SHORT).show();
            return;
        }
        if (peerNoForwards) {
            AlertDialog.Builder b = new AlertDialog.Builder(activity);
            b.setTitle("Saqlash cheklangan");
            b.setMessage("Bu chat egasi kontentni saqlash va uzatishni cheklagan. Parvoz bu cheklovni chetlab o'tmaydi.");
            b.setPositiveButton("OK", null);
            fragment.showDialog(b.create());
            return;
        }
        if (Build.VERSION.SDK_INT < 29 && activity.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            try {
                activity.requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE, Manifest.permission.READ_EXTERNAL_STORAGE}, 4);
            } catch (Throwable e) {
                FileLog.e(e);
            }
            Toast.makeText(activity, "Xotiraga ruxsat bering va qayta urinib ko'ring", Toast.LENGTH_LONG).show();
            return;
        }
        ParvozConfig.load();
        final int limit = Math.max(10, ParvozConfig.bulkLimit);
        AlertDialog.Builder builder = new AlertDialog.Builder(activity);
        builder.setTitle("Barcha mediani yuklash");
        builder.setMessage("Chatdagi oxirgi " + limit + " tagacha rasm va video yuklab olinib, galereyaga (Pictures/Parvoz va Movies/Parvoz) saqlanadi. Mobil internetda ko'p trafik ketishi mumkin.\n\nSonini Sozlamalar → Parvoz bo'limida o'zgartirish mumkin.");
        builder.setPositiveButton("Boshlash", (dialog, which) -> {
            if (running != null) {
                return;
            }
            running = new ParvozDownloader(fragment, account, dialogId, limit);
            running.begin();
        });
        builder.setNegativeButton("Bekor qilish", null);
        fragment.showDialog(builder.create());
    }

    private void begin() {
        NotificationCenter nc = NotificationCenter.getInstance(account);
        nc.addObserver(this, NotificationCenter.fileLoaded);
        nc.addObserver(this, NotificationCenter.fileLoadFailed);

        progressDialog = new AlertDialog(activity, AlertDialog.ALERT_TYPE_LOADING);
        progressDialog.setMessage("Ro'yxat olinmoqda…");
        progressDialog.setCanceledOnTouchOutside(false);
        progressDialog.setCancelable(true);
        progressDialog.setCancelDialog(true);
        progressDialog.setOnCancelListener(d -> {
            cancelled = true;
            finish();
        });
        try {
            progressDialog.show();
        } catch (Throwable e) {
            FileLog.e(e);
        }
        fetchPage();
    }

    // ---------------------------------------------------------------- 1. ro'yxat

    private void fetchPage() {
        if (cancelled) {
            return;
        }
        MessagesController controller = MessagesController.getInstance(account);
        TLRPC.InputPeer peer = controller.getInputPeer(dialogId);
        if (peer == null) {
            finish();
            return;
        }
        TLRPC.TL_messages_search req = new TLRPC.TL_messages_search();
        req.peer = peer;
        req.q = "";
        req.filter = new TLRPC.TL_inputMessagesFilterPhotoVideo();
        req.limit = PAGE;
        req.offset_id = offsetId;
        ConnectionsManager.getInstance(account).sendRequest(req, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            if (cancelled) {
                return;
            }
            if (!(response instanceof TLRPC.messages_Messages)) {
                if (queue.isEmpty()) {
                    showFinalMessage("Ro'yxatni olib bo'lmadi" + (error != null ? ": " + error.text : ""));
                    finish();
                } else {
                    startProcessing();
                }
                return;
            }
            TLRPC.messages_Messages res = (TLRPC.messages_Messages) response;
            controller.putUsers(res.users, false);
            controller.putChats(res.chats, false);
            int lastId = 0;
            for (int i = 0; i < res.messages.size(); i++) {
                TLRPC.Message m = res.messages.get(i);
                lastId = m.id;
                if (queue.size() >= limit) {
                    break;
                }
                TLRPC.MessageMedia media = MessageObject.getMedia(m);
                if (media == null) {
                    continue;
                }
                if (m.noforwards || media.ttl_seconds != 0) {
                    skippedProtected++;
                    continue;
                }
                MessageObject obj = new MessageObject(account, m, false, false);
                if (obj.isPhoto() || obj.isVideo()) {
                    queue.add(obj);
                }
            }
            if (progressDialog != null) {
                progressDialog.setMessage("Topildi: " + queue.size());
            }
            boolean more = res.messages.size() >= PAGE && lastId != 0 && queue.size() < limit;
            if (more) {
                offsetId = lastId;
                fetchPage();
            } else {
                startProcessing();
            }
        }));
    }

    // ---------------------------------------------------------------- 2. yuklab olish

    private void startProcessing() {
        if (queue.isEmpty()) {
            showFinalMessage(skippedProtected > 0 ? "Saqlash mumkin bo'lgan media topilmadi (" + skippedProtected + " ta himoyalangan)." : "Bu chatda rasm yoki video topilmadi.");
            finish();
            return;
        }
        index = 0;
        processNext();
    }

    private void processNext() {
        if (cancelled || finished) {
            return;
        }
        if (index >= queue.size()) {
            String text = "Galereyaga saqlandi: " + saved + " ta";
            if (failed > 0) {
                text += ", yuklanmadi: " + failed;
            }
            if (skippedProtected > 0) {
                text += ", himoyalangan: " + skippedProtected;
            }
            showFinalMessage(text);
            finish();
            return;
        }
        updateProgress();
        final MessageObject msg = queue.get(index);
        File existing = findLocalFile(msg);
        if (existing != null) {
            saveToGallery(msg, existing);
            return;
        }
        final String fileName = msg.getFileName();
        if (TextUtils.isEmpty(fileName)) {
            failed++;
            index++;
            processNext();
            return;
        }
        waitingFileName = fileName;
        final int token = ++waitingToken;
        AndroidUtilities.runOnUIThread(() -> {
            if (!finished && token == waitingToken && waitingFileName != null) {
                // juda uzoq kutdik — keyingisiga o'tamiz
                waitingFileName = null;
                failed++;
                index++;
                processNext();
            }
        }, FILE_TIMEOUT_MS);
        FileLoader loader = FileLoader.getInstance(account);
        try {
            if (msg.isPhoto()) {
                TLRPC.Photo photo = MessageObject.getMedia(msg.messageOwner).photo;
                TLRPC.PhotoSize size = FileLoader.getClosestPhotoSizeWithSize(photo.sizes, AndroidUtilities.getPhotoSize());
                loader.loadFile(ImageLocation.getForPhoto(size, photo), msg, "jpg", FileLoader.PRIORITY_HIGH, 0);
            } else {
                TLRPC.Document document = msg.getDocument();
                loader.loadFile(document, msg, FileLoader.PRIORITY_HIGH, 0);
            }
        } catch (Throwable e) {
            FileLog.e(e);
            waitingFileName = null;
            waitingToken++;
            failed++;
            index++;
            processNext();
        }
    }

    private File findLocalFile(MessageObject msg) {
        try {
            if (!TextUtils.isEmpty(msg.messageOwner.attachPath)) {
                File f = new File(msg.messageOwner.attachPath);
                if (f.exists() && f.length() > 0) {
                    return f;
                }
            }
            FileLoader loader = FileLoader.getInstance(account);
            File f = loader.getPathToMessage(msg.messageOwner);
            if (f != null && f.exists() && f.length() > 0) {
                return f;
            }
            f = loader.getPathToMessage(msg.messageOwner, true, false);
            if (f != null && f.exists() && f.length() > 0) {
                return f;
            }
        } catch (Throwable e) {
            FileLog.e(e);
        }
        return null;
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (finished || waitingFileName == null || args == null || args.length == 0) {
            return;
        }
        if (!waitingFileName.equals(args[0])) {
            return;
        }
        final MessageObject msg = queue.get(index);
        waitingFileName = null;
        waitingToken++;
        if (id == NotificationCenter.fileLoaded) {
            File file = args.length > 1 && args[1] instanceof File ? (File) args[1] : null;
            if (file == null || !file.exists()) {
                file = findLocalFile(msg);
            }
            if (file != null && file.exists()) {
                saveToGallery(msg, file);
                return;
            }
        }
        failed++;
        index++;
        processNext();
    }

    // ---------------------------------------------------------------- 3. galereyaga saqlash

    private void saveToGallery(MessageObject msg, File source) {
        final boolean video = msg.isVideo();
        final long did = dialogId;
        final int mid = msg.getId();
        Utilities.globalQueue.postRunnable(() -> {
            boolean ok = false;
            try {
                ok = copyToGallery(source, video, "parvoz_" + Math.abs(did) + "_" + mid);
            } catch (Throwable e) {
                FileLog.e(e);
            }
            final boolean finalOk = ok;
            AndroidUtilities.runOnUIThread(() -> {
                if (finished) {
                    return;
                }
                if (finalOk) {
                    saved++;
                } else {
                    failed++;
                }
                index++;
                processNext();
            });
        });
    }

    private static boolean copyToGallery(File source, boolean video, String baseName) throws Exception {
        String ext = FileLoader.getFileExtension(source);
        if (TextUtils.isEmpty(ext)) {
            ext = video ? "mp4" : "jpg";
        }
        String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext.toLowerCase());
        if (mime == null) {
            mime = video ? "video/mp4" : "image/jpeg";
        }
        String name = baseName + "." + ext;
        if (Build.VERSION.SDK_INT >= 29) {
            ContentResolver resolver = ApplicationLoader.applicationContext.getContentResolver();
            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
            values.put(MediaStore.MediaColumns.MIME_TYPE, mime);
            values.put(MediaStore.MediaColumns.RELATIVE_PATH, (video ? Environment.DIRECTORY_MOVIES : Environment.DIRECTORY_PICTURES) + "/Parvoz");
            Uri collection = video
                    ? MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                    : MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
            Uri uri = resolver.insert(collection, values);
            if (uri == null) {
                return false;
            }
            try (InputStream in = new FileInputStream(source); OutputStream out = resolver.openOutputStream(uri)) {
                if (out == null) {
                    return false;
                }
                copy(in, out);
            }
            return true;
        } else {
            File dir = new File(Environment.getExternalStoragePublicDirectory(video ? Environment.DIRECTORY_MOVIES : Environment.DIRECTORY_PICTURES), "Parvoz");
            if (!dir.exists() && !dir.mkdirs()) {
                return false;
            }
            File dest = new File(dir, name);
            try (InputStream in = new FileInputStream(source); OutputStream out = new FileOutputStream(dest)) {
                copy(in, out);
            }
            AndroidUtilities.addMediaToGallery(dest);
            return true;
        }
    }

    private static void copy(InputStream in, OutputStream out) throws Exception {
        byte[] buffer = new byte[64 * 1024];
        int read;
        while ((read = in.read(buffer)) != -1) {
            out.write(buffer, 0, read);
        }
        out.flush();
    }

    // ---------------------------------------------------------------- yakun

    private void updateProgress() {
        if (progressDialog == null) {
            return;
        }
        try {
            progressDialog.setMessage("Yuklanmoqda: " + (index + 1) + " / " + queue.size());
            progressDialog.setProgress((int) (100f * index / Math.max(1, queue.size())));
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    private void showFinalMessage(String text) {
        try {
            Toast.makeText(ApplicationLoader.applicationContext, text, Toast.LENGTH_LONG).show();
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    private void finish() {
        if (finished) {
            return;
        }
        finished = true;
        waitingFileName = null;
        waitingToken++;
        NotificationCenter nc = NotificationCenter.getInstance(account);
        nc.removeObserver(this, NotificationCenter.fileLoaded);
        nc.removeObserver(this, NotificationCenter.fileLoadFailed);
        if (progressDialog != null) {
            try {
                progressDialog.dismiss();
            } catch (Throwable ignore) {
            }
            progressDialog = null;
        }
        if (cancelled && saved > 0) {
            showFinalMessage("To'xtatildi. Saqlandi: " + saved + " ta");
        }
        if (running == this) {
            running = null;
        }
    }
}
