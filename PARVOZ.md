# Sevgigram

Sevgigram (kod nomi: Parvoz) — Telegram'ning norasmiy Android klienti. U rasmiy [Telegram Android](https://github.com/DrKLO/Telegram) kodi (13.3.1) asosida qurilgan va Telegram FZ-LLC bilan bog'liq emas. Kod GNU GPL v2 litsenziyasi bilan tarqatiladi.

## Qo'shimcha funksiyalar

Hammasi **Sozlamalar → Parvoz** bo'limida yoqiladi va o'chiriladi.

| Funksiya | Nima qiladi |
|---|---|
| Ghost rejim | Serverga "o'qildi" belgisi, online holati, "yozmoqda…" va hikoya ko'rilgani yuborilmaydi. Har bir band alohida yoqiladi. |
| O'chirilgan xabarlar | Suhbatdosh o'chirgan xabar chatda qoladi va vaqti yonida "🗑 o'chirildi" deb ko'rinadi. Oldindan yuklangan rasm va videolar ham saqlanib qoladi. |
| AI yordamchi | Xabar ustiga bosib turing: "AI: tarjima" va "AI: javob taklifi". Chat menyusida "AI: chat xulosasi" bor. **Google Gemini yoki Groq** orqali ishlaydi — provayderni sozlamada tanlaysiz, kalitni o'zingiz kiritasiz. |
| Sevgili chati | Bir chatni "sevgili" deb belgilaysiz: ro'yxatda ❤ bilan chiqadi va tepaga qadaladi. O'sha chat menyusida "❤ Sog'indim" va "📍 Jonli joylashuv" bo'ladi. Jonli joylashuv — Telegram'ning oddiy, ikki tomon ko'radigan, istalgan payt o'chiriladigan imkoniyati. |
| Ommaviy yuklash | Chat menyusidagi "Barcha mediani yuklash" chatdagi rasm va videolarni Pictures/Parvoz va Movies/Parvoz papkalariga saqlaydi. |
| Dizayn | O'z belgisi (qaldirg'och), firuza rang va birinchi ishga tushirishda o'zbek tili. |

## Cheklovlar

- Xabar yozsangiz yoki javob bersangiz, Telegram serveri chatni baribir o'qilgan deb belgilaydi.
- Kanal yoki chat egasi saqlashni taqiqlagan kontent hamda bir martalik media yuklanmaydi.
- O'chirilgan xabardagi rasm yoki video telefonga oldindan yuklanmagan bo'lsa, uni tiklab bo'lmaydi.
- Rasmiy Telegram'ning Firebase push xizmati bu build'da ishlamaydi. Bildirishnomalar o'z vaqtida kelishi uchun **Sozlamalar → Bildirishnomalar** bo'limidagi "Keep-Alive Service" va "Background Connection" bandlarini yoqing.
- O'zgartirilgan klientlardan foydalanish Telegram qoidalariga zid deb topilishi mumkin. Asosiy akkauntda ehtiyot bo'ling.

## APK'ni yig'ish (GitHub Actions)

1. Ushbu repoda **Settings → Secrets and variables → Actions** bo'limiga ikkita secret qo'shing:
   - `TG_API_ID` — my.telegram.org → API development tools sahifasidagi raqam.
   - `TG_API_HASH` — o'sha sahifadagi hash.
2. **Actions → Parvoz APK → Run workflow** tugmasini bosing yoki `master` branch'ga push qiling.
3. Build tugagach, APK **Releases** bo'limida paydo bo'ladi.

Birinchi build 1–2 soat davom etadi, chunki native kutubxonalar noldan yig'iladi. Keyingi build'lar ccache tufayli ancha tezroq bo'ladi.

### Ixtiyoriy secret'lar

| Secret | Nima uchun |
|---|---|
| `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` | APK'ni o'z kalitingiz bilan imzolash uchun. Bu secret'lar bo'lmasa, repodagi ochiq test kaliti ishlatiladi. |
| `GOOGLE_SERVICES_JSON` | O'z Firebase loyihangiz bo'lsa, `uz.parvoz.messenger` paketi uchun `google-services.json` fayli. |

## Kodda qayerda nima bor

- `TMessagesProj/src/main/java/org/telegram/messenger/parvoz/`: Parvoz klasslari (sozlamalar, ghost, o'chirilgan xabarlar, AI, yuklash).
- `TMessagesProj/src/main/java/org/telegram/ui/ParvozSettingsActivity.java`: sozlamalar ekrani.
- Rasmiy kodga qo'shilgan har bir o'zgarish yonida `// Parvoz` izohi bor (`grep -rn "Parvoz" TMessagesProj/src`).
