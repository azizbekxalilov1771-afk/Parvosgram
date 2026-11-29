/*
 * Parvoz — norasmiy Telegram klienti.
 * GNU GPL v2 yoki keyingi versiya asosida tarqatiladi (LICENSE faylini qarang).
 */

package org.telegram.messenger.parvoz;

import android.app.Activity;
import android.text.TextUtils;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ParvozSettingsActivity;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;

/**
 * Gemini asosidagi AI yordamchi: xabarni tarjima qilish, javob variantlari, chat xulosasi.
 * Kalit foydalanuvchining o'zida saqlanadi va so'rov to'g'ridan-to'g'ri Google serveriga ketadi.
 */
public final class ParvozAI {

    private static final String ENDPOINT = "https://generativelanguage.googleapis.com/v1beta/models/";
    private static final String GROQ_ENDPOINT = "https://api.groq.com/openai/v1/chat/completions";
    private static final int MAX_TRANSCRIPT_CHARS = 14000;
    private static final int MAX_SUMMARY_MESSAGES = 200;

    private ParvozAI() {
    }

    public interface ResultCallback {
        void onResult(String text, String error);
    }

    public static String getMessageText(MessageObject msg) {
        if (msg == null || msg.messageOwner == null) {
            return null;
        }
        String text = msg.messageOwner.message;
        if (TextUtils.isEmpty(text) && msg.messageText != null && msg.type == MessageObject.TYPE_TEXT) {
            text = msg.messageText.toString();
        }
        return TextUtils.isEmpty(text) ? null : text;
    }

    public static boolean canUseOn(MessageObject msg) {
        return msg != null && msg.messageOwner != null && msg.messageOwner.action == null && !msg.isSponsored() && getMessageText(msg) != null;
    }

    public static boolean canUseImage(MessageObject msg) {
        return msg != null && msg.messageOwner != null && !msg.isSponsored() && msg.isPhoto();
    }

    // ------------------------------------------------------------------ UI

    /** Xabar menyusidagi "AI: tarjima" va "AI: javob taklifi" bandlari. */
    public static void onMessageAction(BaseFragment fragment, MessageObject msg, boolean reply, Utilities.Callback<String> insertText) {
        final String text = getMessageText(msg);
        if (fragment == null || fragment.getParentActivity() == null || text == null) {
            return;
        }
        if (!ensureKey(fragment)) {
            return;
        }
        final String language = ParvozConfig.aiLanguage;
        final String prompt;
        final String system;
        if (reply) {
            system = "Sen Telegram chatida yordam beruvchi assistentsan. Foydalanuvchiga kelgan xabarga " +
                    "javob variantlarini yozasan. Faqat 3 ta qisqa, tabiiy javob yoz, har birini yangi qatordan, " +
                    "raqam yoki belgi qo'ymasdan. Javoblar " + language + " tilida bo'lsin, agar xabar boshqa tilda " +
                    "bo'lsa ham, xabarning ohangiga mos bo'lsin.";
            prompt = "Kelgan xabar:\n" + text;
        } else {
            system = "Sen tarjimonsan. Berilgan matnni " + language + " tiliga tarjima qil. " +
                    "Faqat tarjimani qaytar, izoh qo'shma. Matn allaqachon shu tilda bo'lsa, uni ingliz tiliga tarjima qil.";
            prompt = text;
        }
        final Activity activity = fragment.getParentActivity();
        final AlertDialog progress = new AlertDialog(activity, AlertDialog.ALERT_TYPE_SPINNER);
        final boolean[] cancelled = new boolean[1];
        progress.setOnCancelListener(d -> cancelled[0] = true);
        progress.showDelayed(150);

        request(system, prompt, (result, error) -> {
            try {
                progress.dismiss();
            } catch (Throwable ignore) {
            }
            if (cancelled[0] || fragment.getParentActivity() == null) {
                return;
            }
            if (error != null) {
                showError(fragment, error);
                return;
            }
            if (reply) {
                showReplies(fragment, result, insertText);
            } else {
                showText(fragment, "AI tarjima", result);
            }
        });
    }

    /** Xabar menyusidagi "AI: husnixat" — matnni imlo/uslub jihatidan tozalab qayta yozadi. */
    public static void onPolishAction(BaseFragment fragment, MessageObject msg, Utilities.Callback<String> insertText) {
        final String text = getMessageText(msg);
        if (fragment == null || fragment.getParentActivity() == null || text == null) {
            return;
        }
        if (!ensureKey(fragment)) {
            return;
        }
        final String system = "Sen matn muharririsan. Berilgan xabarni imlo va uslub jihatidan tozalab, tabiiy va chiroyli qilib qayta yoz. "
                + "Matnning tilini va ma'nosini saqla, yangi ma'lumot qo'shma. Faqat tahrirlangan matnni qaytar, izoh yozma.";
        final Activity activity = fragment.getParentActivity();
        final AlertDialog progress = new AlertDialog(activity, AlertDialog.ALERT_TYPE_SPINNER);
        final boolean[] cancelled = new boolean[1];
        progress.setOnCancelListener(d -> cancelled[0] = true);
        progress.showDelayed(150);
        request(system, text, (result, error) -> {
            try {
                progress.dismiss();
            } catch (Throwable ignore) {
            }
            if (cancelled[0] || fragment.getParentActivity() == null) {
                return;
            }
            if (error != null) {
                showError(fragment, error);
                return;
            }
            showPolished(fragment, result, insertText);
        });
    }

    private static void showPolished(BaseFragment fragment, String result, Utilities.Callback<String> insertText) {
        if (fragment.getParentActivity() == null) {
            return;
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(fragment.getParentActivity());
        builder.setTitle("AI husnixat");
        builder.setMessage(result);
        builder.setPositiveButton("Yozish maydoniga", (dialog, which) -> {
            if (insertText != null) {
                insertText.run(result);
            }
        });
        builder.setNeutralButton("Nusxa olish", (dialog, which) -> AndroidUtilities.addToClipboard(result));
        builder.setNegativeButton("Yopish", null);
        fragment.showDialog(builder.create());
    }

    /** Xabar menyusidagi "AI: rasmdagi matn" — rasmni o'qib, matnni ajratib tarjima qiladi. */
    public static void onImageAction(BaseFragment fragment, int account, MessageObject msg) {
        if (fragment == null || fragment.getParentActivity() == null || msg == null) {
            return;
        }
        if (!ensureKey(fragment)) {
            return;
        }
        File file = null;
        try {
            if (!TextUtils.isEmpty(msg.messageOwner.attachPath)) {
                File f = new File(msg.messageOwner.attachPath);
                if (f.exists() && f.length() > 0) {
                    file = f;
                }
            }
            if (file == null) {
                File f = FileLoader.getInstance(account).getPathToMessage(msg.messageOwner);
                if (f != null && f.exists() && f.length() > 0) {
                    file = f;
                }
            }
        } catch (Throwable e) {
            FileLog.e(e);
        }
        if (file == null) {
            showText(fragment, "AI rasm", "Rasm hali telefonga yuklanmagan. Avval rasmni ochib, keyin qayta urinib ko'ring.");
            return;
        }
        final File imageFile = file;
        final String language = ParvozConfig.aiLanguage;
        final String system = "Sen rasmlardan matn ajratuvchi yordamchisan. Rasmda matn bo'lsa, uni o'qib ber va keyin " + language
                + " tiliga tarjima qil. Matn bo'lmasa, rasmda nima tasvirlanganini " + language + " tilida qisqa aytib ber. Faqat natijani qaytar.";
        final Activity activity = fragment.getParentActivity();
        final AlertDialog progress = new AlertDialog(activity, AlertDialog.ALERT_TYPE_SPINNER);
        final boolean[] cancelled = new boolean[1];
        progress.setOnCancelListener(d -> cancelled[0] = true);
        progress.showDelayed(150);
        requestImage(system, "Rasmni tahlil qil.", imageFile, (result, error) -> {
            try {
                progress.dismiss();
            } catch (Throwable ignore) {
            }
            if (cancelled[0] || fragment.getParentActivity() == null) {
                return;
            }
            if (error != null) {
                showError(fragment, error);
            } else {
                showText(fragment, "AI rasm", result);
            }
        });
    }

    /** Chat menyusidagi "AI: chat xulosasi". messages — ChatActivity.messages (eng yangisi boshida). */
    public static void summarizeChat(BaseFragment fragment, int account, ArrayList<MessageObject> messages) {
        if (fragment == null || fragment.getParentActivity() == null) {
            return;
        }
        if (!ensureKey(fragment)) {
            return;
        }
        final String transcript = buildTranscript(account, messages);
        if (TextUtils.isEmpty(transcript)) {
            showText(fragment, "AI xulosa", "Xulosa qilish uchun matnli xabarlar topilmadi. Chatni biroz yuqoriga aylantirib, qayta urinib ko'ring.");
            return;
        }
        final String language = ParvozConfig.aiLanguage;
        final String system = "Sen Telegram chatlarini qisqacha xulosa qiluvchi assistentsan. " + language +
                " tilida yoz. Avval 1-2 gaplik umumiy xulosa, keyin asosiy mavzular ro'yxati (har biri '• ' bilan), " +
                "oxirida esa kelishuvlar, savollar yoki bajarilishi kerak bo'lgan ishlar bo'lsa, ularni alohida yoz. " +
                "Ortiqcha gap qo'shma.";
        final Activity activity = fragment.getParentActivity();
        final AlertDialog progress = new AlertDialog(activity, AlertDialog.ALERT_TYPE_SPINNER);
        final boolean[] cancelled = new boolean[1];
        progress.setOnCancelListener(d -> cancelled[0] = true);
        progress.showDelayed(150);

        request(system, "Chat yozishmasi (eskidan yangiga):\n\n" + transcript, (result, error) -> {
            try {
                progress.dismiss();
            } catch (Throwable ignore) {
            }
            if (cancelled[0] || fragment.getParentActivity() == null) {
                return;
            }
            if (error != null) {
                showError(fragment, error);
            } else {
                showText(fragment, "AI xulosa", result);
            }
        });
    }

    private static String buildTranscript(int account, ArrayList<MessageObject> messages) {
        if (messages == null || messages.isEmpty()) {
            return null;
        }
        MessagesController controller = MessagesController.getInstance(account);
        ArrayList<String> lines = new ArrayList<>();
        int total = 0;
        for (int i = 0; i < messages.size() && lines.size() < MAX_SUMMARY_MESSAGES; i++) {
            MessageObject msg = messages.get(i);
            if (msg == null || msg.getId() <= 0 || msg.isSponsored()) {
                continue;
            }
            String text = getMessageText(msg);
            if (text == null) {
                continue;
            }
            text = text.replace('\n', ' ');
            if (text.length() > 600) {
                text = text.substring(0, 600) + "…";
            }
            String name;
            if (msg.isOutOwner()) {
                name = "Men";
            } else {
                long fromId = msg.getFromChatId();
                if (fromId > 0) {
                    TLRPC.User user = controller.getUser(fromId);
                    name = user != null ? UserObject.getUserName(user) : "Foydalanuvchi";
                } else {
                    TLRPC.Chat chat = controller.getChat(-fromId);
                    name = chat != null ? chat.title : "Kanal";
                }
            }
            String line = name + ": " + text;
            if (total + line.length() > MAX_TRANSCRIPT_CHARS) {
                break;
            }
            total += line.length();
            lines.add(line);
        }
        if (lines.isEmpty()) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = lines.size() - 1; i >= 0; i--) {
            sb.append(lines.get(i)).append('\n');
        }
        return sb.toString();
    }

    private static boolean ensureKey(BaseFragment fragment) {
        ParvozConfig.load();
        if (!TextUtils.isEmpty(ParvozConfig.activeKey())) {
            return true;
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(fragment.getParentActivity());
        builder.setTitle("AI kaliti kerak");
        String where = ParvozConfig.isGroq()
                ? "AI yordamchi Groq orqali ishlaydi. console.groq.com/keys sahifasidan bepul kalit oling"
                : "AI yordamchi Google Gemini orqali ishlaydi. aistudio.google.com/apikey sahifasidan bepul kalit oling";
        builder.setMessage(where + " va uni Sozlamalar → " + ParvozConfig.APP_NAME + " → AI kaliti bo'limiga kiriting.");
        builder.setPositiveButton("Sozlamalarni ochish", (dialog, which) -> fragment.presentFragment(new ParvozSettingsActivity()));
        builder.setNegativeButton("Bekor qilish", null);
        fragment.showDialog(builder.create());
        return false;
    }

    private static void showText(BaseFragment fragment, String title, String text) {
        if (fragment.getParentActivity() == null) {
            return;
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(fragment.getParentActivity());
        builder.setTitle(title);
        builder.setMessage(text);
        builder.setPositiveButton("Nusxa olish", (dialog, which) -> AndroidUtilities.addToClipboard(text));
        builder.setNegativeButton("Yopish", null);
        fragment.showDialog(builder.create());
    }

    private static void showReplies(BaseFragment fragment, String result, Utilities.Callback<String> insertText) {
        ArrayList<String> options = new ArrayList<>();
        for (String line : result.split("\n")) {
            String t = line.trim();
            // modeli baribir raqam qo'ysa, olib tashlaymiz
            t = t.replaceFirst("^([0-9]+[.)]|[-•*])\\s*", "").trim();
            if (t.length() > 1 && t.length() < 1000) {
                options.add(t);
            }
            if (options.size() >= 5) {
                break;
            }
        }
        if (options.isEmpty()) {
            showText(fragment, "AI javob taklifi", result);
            return;
        }
        final CharSequence[] items = options.toArray(new CharSequence[0]);
        AlertDialog.Builder builder = new AlertDialog.Builder(fragment.getParentActivity());
        builder.setTitle("Javobni tanlang");
        builder.setItems(items, (dialog, which) -> {
            if (insertText != null && which >= 0 && which < items.length) {
                insertText.run(items[which].toString());
            }
        });
        builder.setNegativeButton("Yopish", null);
        fragment.showDialog(builder.create());
    }

    private static void showError(BaseFragment fragment, String error) {
        showText(fragment, "AI xatosi", error);
    }

    // ------------------------------------------------------------------ tarmoq

    /** Fon oqimida so'rov yuboradi, natijani UI oqimiga qaytaradi. Provayderga qarab Gemini yoki Groq. */
    public static void request(String systemInstruction, String userText, ResultCallback callback) {
        ParvozConfig.load();
        final boolean groq = ParvozConfig.isGroq();
        final String key = groq ? ParvozConfig.groqKey : ParvozConfig.aiKey;
        final String model = groq
                ? (TextUtils.isEmpty(ParvozConfig.groqModel) ? ParvozConfig.DEFAULT_GROQ_MODEL : ParvozConfig.groqModel)
                : (TextUtils.isEmpty(ParvozConfig.aiModel) ? ParvozConfig.DEFAULT_AI_MODEL : ParvozConfig.aiModel);
        Utilities.globalQueue.postRunnable(() -> {
            String result = null;
            String error = null;
            HttpURLConnection connection = null;
            try {
                URL url;
                JSONObject body = new JSONObject();
                if (groq) {
                    JSONArray messages = new JSONArray();
                    if (!TextUtils.isEmpty(systemInstruction)) {
                        messages.put(new JSONObject().put("role", "system").put("content", systemInstruction));
                    }
                    messages.put(new JSONObject().put("role", "user").put("content", userText));
                    body.put("model", model);
                    body.put("messages", messages);
                    url = new URL(GROQ_ENDPOINT);
                } else {
                    if (!TextUtils.isEmpty(systemInstruction)) {
                        JSONObject sys = new JSONObject();
                        sys.put("parts", new JSONArray().put(new JSONObject().put("text", systemInstruction)));
                        body.put("systemInstruction", sys);
                    }
                    JSONObject content = new JSONObject();
                    content.put("role", "user");
                    content.put("parts", new JSONArray().put(new JSONObject().put("text", userText)));
                    body.put("contents", new JSONArray().put(content));
                    url = new URL(ENDPOINT + URLEncoder.encode(model, "UTF-8") + ":generateContent");
                }

                connection = (HttpURLConnection) url.openConnection();
                connection.setRequestMethod("POST");
                connection.setConnectTimeout(20000);
                connection.setReadTimeout(90000);
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                if (groq) {
                    connection.setRequestProperty("Authorization", "Bearer " + key);
                } else {
                    connection.setRequestProperty("x-goog-api-key", key);
                }
                byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);
                try (OutputStream os = connection.getOutputStream()) {
                    os.write(payload);
                }
                int code = connection.getResponseCode();
                InputStream is = code >= 200 && code < 300 ? connection.getInputStream() : connection.getErrorStream();
                String response = readAll(is);
                if (code < 200 || code >= 300) {
                    error = describeError(code, response, model, groq);
                } else {
                    result = groq ? parseGroq(response) : parseText(response);
                    if (TextUtils.isEmpty(result)) {
                        error = "AI bo'sh javob qaytardi. Ehtimol xabar xavfsizlik filtri tufayli bloklangan.";
                    }
                }
            } catch (Throwable e) {
                FileLog.e(e);
                error = "Ulanib bo'lmadi: " + e.getMessage();
            } finally {
                if (connection != null) {
                    connection.disconnect();
                }
            }
            final String finalResult = result == null ? null : result.trim();
            final String finalError = error;
            AndroidUtilities.runOnUIThread(() -> callback.onResult(finalResult, finalError));
        });
    }

    /** Rasm bilan so'rov (ko'p modalli). */
    public static void requestImage(String systemInstruction, String userText, File imageFile, ResultCallback callback) {
        ParvozConfig.load();
        final boolean groq = ParvozConfig.isGroq();
        final String key = groq ? ParvozConfig.groqKey : ParvozConfig.aiKey;
        final String model = groq
                ? (TextUtils.isEmpty(ParvozConfig.groqModel) ? ParvozConfig.DEFAULT_GROQ_MODEL : ParvozConfig.groqModel)
                : (TextUtils.isEmpty(ParvozConfig.aiModel) ? ParvozConfig.DEFAULT_AI_MODEL : ParvozConfig.aiModel);
        Utilities.globalQueue.postRunnable(() -> {
            String result = null;
            String error = null;
            HttpURLConnection connection = null;
            try {
                String base64 = readFileBase64(imageFile);
                final String mime = "image/jpeg";
                URL url;
                JSONObject body = new JSONObject();
                if (groq) {
                    JSONArray messages = new JSONArray();
                    if (!TextUtils.isEmpty(systemInstruction)) {
                        messages.put(new JSONObject().put("role", "system").put("content", systemInstruction));
                    }
                    JSONArray parts = new JSONArray();
                    parts.put(new JSONObject().put("type", "text").put("text", userText));
                    parts.put(new JSONObject().put("type", "image_url").put("image_url",
                            new JSONObject().put("url", "data:" + mime + ";base64," + base64)));
                    messages.put(new JSONObject().put("role", "user").put("content", parts));
                    body.put("model", model);
                    body.put("messages", messages);
                    url = new URL(GROQ_ENDPOINT);
                } else {
                    if (!TextUtils.isEmpty(systemInstruction)) {
                        body.put("systemInstruction", new JSONObject().put("parts",
                                new JSONArray().put(new JSONObject().put("text", systemInstruction))));
                    }
                    JSONArray parts = new JSONArray();
                    parts.put(new JSONObject().put("inline_data", new JSONObject().put("mime_type", mime).put("data", base64)));
                    parts.put(new JSONObject().put("text", userText));
                    JSONObject content = new JSONObject().put("role", "user").put("parts", parts);
                    body.put("contents", new JSONArray().put(content));
                    url = new URL(ENDPOINT + URLEncoder.encode(model, "UTF-8") + ":generateContent");
                }

                connection = (HttpURLConnection) url.openConnection();
                connection.setRequestMethod("POST");
                connection.setConnectTimeout(20000);
                connection.setReadTimeout(90000);
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                if (groq) {
                    connection.setRequestProperty("Authorization", "Bearer " + key);
                } else {
                    connection.setRequestProperty("x-goog-api-key", key);
                }
                try (OutputStream os = connection.getOutputStream()) {
                    os.write(body.toString().getBytes(StandardCharsets.UTF_8));
                }
                int code = connection.getResponseCode();
                InputStream is = code >= 200 && code < 300 ? connection.getInputStream() : connection.getErrorStream();
                String response = readAll(is);
                if (code < 200 || code >= 300) {
                    error = describeError(code, response, model, groq);
                } else {
                    result = groq ? parseGroq(response) : parseText(response);
                    if (TextUtils.isEmpty(result)) {
                        error = "AI bo'sh javob qaytardi.";
                    }
                }
            } catch (Throwable e) {
                FileLog.e(e);
                error = "Ulanib bo'lmadi: " + e.getMessage();
            } finally {
                if (connection != null) {
                    connection.disconnect();
                }
            }
            final String finalResult = result == null ? null : result.trim();
            final String finalError = error;
            AndroidUtilities.runOnUIThread(() -> callback.onResult(finalResult, finalError));
        });
    }

    private static String readFileBase64(File file) throws Exception {
        try (InputStream in = new FileInputStream(file); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[16384];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
        }
    }

    private static String parseGroq(String response) throws Exception {
        JSONObject json = new JSONObject(response);
        JSONArray choices = json.optJSONArray("choices");
        if (choices == null || choices.length() == 0) {
            return null;
        }
        JSONObject message = choices.getJSONObject(0).optJSONObject("message");
        return message == null ? null : message.optString("content", "");
    }

    private static String readAll(InputStream is) throws Exception {
        if (is == null) {
            return "";
        }
        try (InputStream in = is; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static String parseText(String response) throws Exception {
        JSONObject json = new JSONObject(response);
        JSONArray candidates = json.optJSONArray("candidates");
        if (candidates == null || candidates.length() == 0) {
            return null;
        }
        JSONObject content = candidates.getJSONObject(0).optJSONObject("content");
        if (content == null) {
            return null;
        }
        JSONArray parts = content.optJSONArray("parts");
        if (parts == null) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length(); i++) {
            JSONObject part = parts.optJSONObject(i);
            if (part == null || part.optBoolean("thought", false)) {
                continue;
            }
            String t = part.optString("text", "");
            sb.append(t);
        }
        return sb.toString();
    }

    private static String describeError(int code, String response, String model, boolean groq) {
        String message = null;
        try {
            JSONObject json = new JSONObject(response);
            Object errObj = json.opt("error");
            if (errObj instanceof JSONObject) {
                message = ((JSONObject) errObj).optString("message", null);
            } else if (errObj instanceof String) {
                message = (String) errObj;
            }
        } catch (Throwable ignore) {
        }
        final String settings = "Sozlamalar → " + ParvozConfig.APP_NAME;
        String hint;
        if (code == 400 || code == 401 || code == 403) {
            hint = "Kalit noto'g'ri yoki faol emas. " + settings + " → AI kalitini tekshiring.";
        } else if (code == 404) {
            hint = "\"" + model + "\" modeli topilmadi. " + settings + " → AI modeli bo'limida boshqa model nomini kiriting.";
        } else if (code == 429) {
            hint = "So'rovlar limiti tugadi. Birozdan keyin qayta urinib ko'ring.";
        } else {
            hint = "Server xatosi (" + code + ").";
        }
        return message != null ? hint + "\n\n" + message : hint;
    }
}
