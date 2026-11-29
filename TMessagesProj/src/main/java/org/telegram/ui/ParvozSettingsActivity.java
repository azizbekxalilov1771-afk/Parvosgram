/*
 * Parvoz — norasmiy Telegram klienti.
 * GNU GPL v2 yoki keyingi versiya asosida tarqatiladi (LICENSE faylini qarang).
 */

package org.telegram.ui;

import android.content.Context;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.BuildVars;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.parvoz.ParvozConfig;
import org.telegram.messenger.parvoz.ParvozDeleted;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalFragment;

import java.util.ArrayList;

/** Sozlamalar → Parvoz. */
public class ParvozSettingsActivity extends UniversalFragment {

    private static final int ID_GHOST_ALL = 1;
    private static final int ID_GHOST_READ = 2;
    private static final int ID_GHOST_ONLINE = 3;
    private static final int ID_GHOST_TYPING = 4;
    private static final int ID_GHOST_STORIES = 5;

    private static final int ID_ANTI_DELETE = 10;
    private static final int ID_CLEAR_MARKS = 11;

    private static final int ID_AI_PROVIDER = 19;
    private static final int ID_AI_KEY = 20;
    private static final int ID_AI_MODEL = 21;
    private static final int ID_AI_LANGUAGE = 22;

    private static final int ID_BULK_LIMIT = 30;

    private static final int ID_PARTNER_SET = 40;
    private static final int ID_PARTNER_CLEAR = 41;
    private static final int ID_PARTNER_SINCE = 42;

    private static final String[] LANGUAGES = {"o'zbek", "rus", "ingliz", "turk", "qozoq", "tojik", "arab"};
    private static final int[] LIMITS = {50, 100, 300, 500, 1000, 3000};

    @Override
    protected boolean useSimpleActionBar() {
        return true;
    }

    @Override
    public View createView(Context context) {
        ParvozConfig.load();
        setHasOwnBackground(true);
        fragmentView = super.createView(context);
        listView.setSections();
        listView.setSectionsDrawBackground(true);
        return fragmentView;
    }

    @Override
    protected RecyclerListView getListViewForSimpleGlass() {
        return listView;
    }

    @Override
    public boolean isSupportEdgeToEdge() {
        return true;
    }

    @Override
    protected CharSequence getTitle() {
        return ParvozConfig.APP_NAME;
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        ParvozConfig.load();

        items.add(UItem.asHeader("Ghost rejim"));
        items.add(UItem.asCheck(ID_GHOST_ALL, "Hammasini yoqish").setChecked(ParvozConfig.ghostRead && ParvozConfig.ghostOnline && ParvozConfig.ghostTyping && ParvozConfig.ghostStories));
        items.add(UItem.asCheck(ID_GHOST_READ, "\"O'qildi\" belgisini yubormaslik").setChecked(ParvozConfig.ghostRead));
        items.add(UItem.asCheck(ID_GHOST_ONLINE, "Online ko'rinmaslik").setChecked(ParvozConfig.ghostOnline));
        items.add(UItem.asCheck(ID_GHOST_TYPING, "\"Yozmoqda…\" ko'rsatmaslik").setChecked(ParvozConfig.ghostTyping));
        items.add(UItem.asCheck(ID_GHOST_STORIES, "Hikoyalarni yashirin ko'rish").setChecked(ParvozConfig.ghostStories));
        items.add(UItem.asShadow("Chatga xabar yozsangiz yoki javob qaytarsangiz, Telegram serveri o'sha chatni baribir o'qilgan deb belgilaydi va siz bir lahzaga online ko'rinasiz."));

        items.add(UItem.asHeader("O'chirilgan xabarlar"));
        items.add(UItem.asCheck(ID_ANTI_DELETE, "O'chirilgan xabarlarni saqlash").setChecked(ParvozConfig.antiDelete));
        items.add(UItem.asButton(ID_CLEAR_MARKS, "\"O'chirildi\" belgilarini tozalash", String.valueOf(ParvozDeleted.count(currentAccount))));
        items.add(UItem.asShadow("Suhbatdosh o'chirgan xabarlar chatdan yo'qolmaydi va vaqti yonida \"o'chirildi\" deb ko'rinadi. Rasm va videolar telefoningizga oldindan yuklangan bo'lsa, ular ham qoladi. Maxfiy chatlar va o'zi o'chadigan xabarlarga ta'sir qilmaydi."));

        boolean groq = ParvozConfig.isGroq();
        items.add(UItem.asHeader("AI yordamchi"));
        items.add(UItem.asButton(ID_AI_PROVIDER, "Provayder", groq ? "Groq" : "Google Gemini"));
        if (groq) {
            items.add(UItem.asButton(ID_AI_KEY, "Groq kaliti", TextUtils.isEmpty(ParvozConfig.groqKey) ? "kiritilmagan" : mask(ParvozConfig.groqKey)));
            items.add(UItem.asButton(ID_AI_MODEL, "Groq modeli", ParvozConfig.groqModel));
        } else {
            items.add(UItem.asButton(ID_AI_KEY, "Gemini kaliti", TextUtils.isEmpty(ParvozConfig.aiKey) ? "kiritilmagan" : mask(ParvozConfig.aiKey)));
            items.add(UItem.asButton(ID_AI_MODEL, "Gemini modeli", ParvozConfig.aiModel));
        }
        items.add(UItem.asButton(ID_AI_LANGUAGE, "Javob tili", ParvozConfig.aiLanguage));
        items.add(UItem.asShadow("Bepul kalit: Gemini uchun aistudio.google.com/apikey, Groq uchun console.groq.com/keys. Xabar matni faqat siz AI bandini bosganingizda provayder serveriga yuboriladi. Xabar ustiga bosib turing → \"AI: tarjima\" yoki \"AI: javob taklifi\"; chat menyusi → \"AI: chat xulosasi\"."));

        items.add(UItem.asHeader("Sevgili chati"));
        String partnerName = partnerName();
        items.add(UItem.asButton(ID_PARTNER_SET, "Sevgili", partnerName == null ? "tanlanmagan" : partnerName));
        int days = ParvozConfig.daysTogether();
        items.add(UItem.asButton(ID_PARTNER_SINCE, "Boshlagan sana", days < 0 ? "belgilanmagan" : days + "-kun birga"));
        if (ParvozConfig.partnerId != 0) {
            items.add(UItem.asButton(ID_PARTNER_CLEAR, "Olib tashlash"));
        }
        items.add(UItem.asShadow("Tanlangan chat ro'yxatda ❤ bilan belgilanadi va tepaga qadab qo'yiladi. O'sha chatning menyusida \"❤ Sog'indim\" va \"📍 Jonli joylashuv\" tugmalari chiqadi, chat ochilganda esa necha kun birga ekaningiz ko'rinadi. Jonli joylashuv — Telegram'ning oddiy, ikki tomon ko'radigan va istalgan payt o'chiriladigan imkoniyati."));

        items.add(UItem.asHeader("Ommaviy yuklash"));
        items.add(UItem.asButton(ID_BULK_LIMIT, "Bir martada yuklash", ParvozConfig.bulkLimit + " ta"));
        items.add(UItem.asShadow("Chat menyusi → \"Barcha mediani yuklash\". Rasmlar Pictures/Parvoz, videolar Movies/Parvoz papkasiga saqlanadi. Egasi saqlashni cheklagan kontent yuklanmaydi."));

        items.add(UItem.asShadow(ParvozConfig.APP_NAME + " " + BuildVars.BUILD_VERSION_STRING + " — Telegram'ning norasmiy klienti. Telegram API asosida ishlaydi va Telegram FZ-LLC bilan bog'liq emas."));
    }

    private static String mask(String key) {
        if (key.length() <= 8) {
            return "••••";
        }
        return key.substring(0, 4) + "••••" + key.substring(key.length() - 4);
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        switch (item.id) {
            case ID_GHOST_ALL:
                ParvozConfig.setGhostAll(!item.checked);
                break;
            case ID_GHOST_READ:
                ParvozConfig.setBool("ghost_read", !ParvozConfig.ghostRead);
                break;
            case ID_GHOST_ONLINE:
                ParvozConfig.setBool("ghost_online", !ParvozConfig.ghostOnline);
                break;
            case ID_GHOST_TYPING:
                ParvozConfig.setBool("ghost_typing", !ParvozConfig.ghostTyping);
                break;
            case ID_GHOST_STORIES:
                ParvozConfig.setBool("ghost_stories", !ParvozConfig.ghostStories);
                break;
            case ID_ANTI_DELETE:
                ParvozConfig.setBool("anti_delete", !ParvozConfig.antiDelete);
                break;
            case ID_CLEAR_MARKS: {
                AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity());
                builder.setTitle("Belgilarni tozalash");
                builder.setMessage("\"O'chirildi\" belgilari olib tashlanadi. Xabarlarning o'zi chatda qoladi.");
                builder.setPositiveButton("Tozalash", (dialog, which) -> {
                    ParvozDeleted.clearMarks(currentAccount);
                    listView.adapter.update(true);
                });
                builder.setNegativeButton("Bekor qilish", null);
                showDialog(builder.create());
                return;
            }
            case ID_AI_PROVIDER: {
                CharSequence[] names = {"Google Gemini", "Groq"};
                AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity());
                builder.setTitle("AI provayderi");
                builder.setItems(names, (dialog, which) -> {
                    ParvozConfig.setString("ai_provider", which == 1 ? ParvozConfig.PROVIDER_GROQ : ParvozConfig.PROVIDER_GEMINI);
                    listView.adapter.update(true);
                });
                builder.setNegativeButton("Bekor qilish", null);
                showDialog(builder.create());
                return;
            }
            case ID_AI_KEY:
                if (ParvozConfig.isGroq()) {
                    showInput("Groq kaliti", "gsk_…", ParvozConfig.groqKey, true, value -> ParvozConfig.setString("groq_key", value.trim()));
                } else {
                    showInput("Gemini kaliti", "AIza…", ParvozConfig.aiKey, true, value -> ParvozConfig.setString("ai_key", value.trim()));
                }
                return;
            case ID_AI_MODEL:
                if (ParvozConfig.isGroq()) {
                    showInput("Groq modeli", ParvozConfig.DEFAULT_GROQ_MODEL, ParvozConfig.groqModel, false, value -> ParvozConfig.setString("groq_model", value.trim()));
                } else {
                    showInput("Gemini modeli", ParvozConfig.DEFAULT_AI_MODEL, ParvozConfig.aiModel, false, value -> ParvozConfig.setString("ai_model", value.trim()));
                }
                return;
            case ID_AI_LANGUAGE: {
                AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity());
                builder.setTitle("Javob tili");
                builder.setItems(LANGUAGES, (dialog, which) -> {
                    ParvozConfig.setString("ai_language", LANGUAGES[which]);
                    listView.adapter.update(true);
                });
                builder.setNegativeButton("Bekor qilish", null);
                showDialog(builder.create());
                return;
            }
            case ID_BULK_LIMIT: {
                CharSequence[] names = new CharSequence[LIMITS.length];
                for (int i = 0; i < LIMITS.length; i++) {
                    names[i] = LIMITS[i] + " ta";
                }
                AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity());
                builder.setTitle("Bir martada yuklash");
                builder.setItems(names, (dialog, which) -> {
                    ParvozConfig.setBulkLimit(LIMITS[which]);
                    listView.adapter.update(true);
                });
                builder.setNegativeButton("Bekor qilish", null);
                showDialog(builder.create());
                return;
            }
            case ID_PARTNER_SET: {
                Bundle args = new Bundle();
                args.putBoolean("onlyUsers", true);
                args.putBoolean("returnAsResult", true);
                ContactsActivity contacts = new ContactsActivity(args);
                contacts.setDelegate((user, param, activity) -> {
                    if (user != null) {
                        setPartner(user.id);
                    }
                });
                presentFragment(contacts);
                return;
            }
            case ID_PARTNER_SINCE: {
                java.util.Calendar c = java.util.Calendar.getInstance();
                if (ParvozConfig.partnerSince > 0) {
                    c.setTimeInMillis(ParvozConfig.partnerSince);
                }
                android.app.DatePickerDialog dp = new android.app.DatePickerDialog(getParentActivity(), (picker, year, month, day) -> {
                    java.util.Calendar picked = java.util.Calendar.getInstance();
                    picked.set(year, month, day, 0, 0, 0);
                    picked.set(java.util.Calendar.MILLISECOND, 0);
                    ParvozConfig.setPartnerSince(picked.getTimeInMillis());
                    listView.adapter.update(true);
                }, c.get(java.util.Calendar.YEAR), c.get(java.util.Calendar.MONTH), c.get(java.util.Calendar.DAY_OF_MONTH));
                dp.getDatePicker().setMaxDate(System.currentTimeMillis());
                dp.show();
                return;
            }
            case ID_PARTNER_CLEAR: {
                long old = ParvozConfig.partnerId;
                ParvozConfig.setPartner(0);
                ParvozConfig.setPartnerSince(0);
                if (old != 0) {
                    try {
                        MessagesController.getInstance(currentAccount).pinDialog(old, false, null, 0);
                    } catch (Throwable ignore) {
                    }
                }
                break;
            }
            default:
                return;
        }
        listView.adapter.update(true);
    }

    private void setPartner(long userId) {
        ParvozConfig.setPartner(userId);
        try {
            MessagesController.getInstance(currentAccount).pinDialog(userId, true, null, 0);
        } catch (Throwable ignore) {
        }
        if (listView != null && listView.adapter != null) {
            listView.adapter.update(true);
        }
    }

    private String partnerName() {
        if (ParvozConfig.partnerId == 0) {
            return null;
        }
        TLRPC.User user = MessagesController.getInstance(currentAccount).getUser(ParvozConfig.partnerId);
        String name = user != null ? UserObject.getUserName(user) : null;
        return TextUtils.isEmpty(name) ? "Tanlangan" : name;
    }

    private interface ValueCallback {
        void run(String value);
    }

    private void showInput(String title, String hint, String current, boolean secret, ValueCallback callback) {
        Context context = getParentActivity();
        if (context == null) {
            return;
        }
        EditText editText = new EditText(context);
        editText.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        editText.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        editText.setHintTextColor(Theme.getColor(Theme.key_dialogTextHint));
        editText.setHint(hint);
        editText.setSingleLine(true);
        editText.setInputType(InputType.TYPE_CLASS_TEXT | (secret ? InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD : 0));
        if (current != null) {
            editText.setText(current);
            editText.setSelection(editText.getText().length());
        }
        FrameLayout frame = new FrameLayout(context);
        frame.addView(editText, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 24, 8, 24, 0));

        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setTitle(title);
        builder.setView(frame);
        builder.setPositiveButton("Saqlash", (dialog, which) -> {
            callback.run(editText.getText().toString());
            listView.adapter.update(true);
        });
        builder.setNegativeButton("Bekor qilish", null);
        AlertDialog dialog = builder.create();
        showDialog(dialog);
        AndroidUtilities.runOnUIThread(() -> {
            editText.requestFocus();
            AndroidUtilities.showKeyboard(editText);
        }, 200);
    }

    @Override
    protected boolean onLongClick(UItem item, View view, int position, float x, float y) {
        return false;
    }
}
