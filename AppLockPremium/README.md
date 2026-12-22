# AppLock Premium

`design/seyf-login.html` dizayni asosida Android ilova qulfi.

## APK yig'ish

**Kompyutersiz (GitHub orqali)**
1. GitHub'da yangi **private** repozitoriy oching va shu papka ichidagi hamma narsani (`.github` bilan) yuklang.
2. **Actions → APK → Run workflow**.
3. Tugagach, `AppLockPremium-apk` faylini yuklab oling va telefonga o'rnating.

**Android Studio'da**
1. Papkani **Open** qiling va Gradle sync tugashini kuting.
2. **Build → Build APK(s)**. Natija: `app/build/outputs/apk/debug/`.

Loyihada Gradle wrapper yo'q. Android Studio so'rasa, Gradle 8.11.1 tanlang.

## Birinchi ishga tushirish
1. 8 xonali PIN yarating va tasdiqlang.
2. **Ilovalar** bo'limida ikkita ruxsatni bering: Foydalanish ma'lumotlari va Boshqa ilovalar ustida chiqish.
3. Qulflanadigan ilovalarni yoqing.

Android 13+ da APK'ni fayldan o'rnatsangiz, ruxsat tugmasi kulrang bo'lishi mumkin.
Sozlamalar → Ilovalar → AppLock Premium → ⋮ → "Cheklangan sozlamalarga ruxsat berish".

## Tuzilishi
- `domain/` — autentifikatsiya va qulflash qoidalari (Android'ga bog'liq emas)
- `security/` — Keystore, biometriya, fayl shifrlash
- `data/` — sozlamalar, media seyfi, tarix
- `ui/` — ViewModel va Compose ekranlar
- `service/` — ilovalarni kuzatuvchi servis

Bog'liqliklar `App.kt` ichidagi `AppContainer` orqali beriladi (Hilt ishlatilmagan).

## HTML'dan farqlar (xavfsizlik uchun)
- Demo kod `66256646` ilovada yo'q. Har kim o'z PIN'ini yaratadi.
- Raqamlar `●` bilan yashiriladi va xato xabarida kiritilgan kod ko'rsatilmaydi.
- "Qaytadan" faqat ekranni tozalaydi, urinishlar hisobini tiklamaydi.
- 3 ta xatodan keyin 30 soniya bloklanadi, keyingi safar muddat ikki barobar oshadi.
- Asl HTML'da alohida kirish tugmasi yo'q: PIN 8-raqamda o'zi tekshiriladi.

## Cheklovlar
- PIN unutilsa tiklab bo'lmaydi. Ilova ma'lumotlarini tozalash seyfdagi fayllarni ham o'chiradi.
- Ilovani o'chirib tashlashga qarshi himoya yo'q. "Sozlamalar" ilovasini ham qulflab qo'ying.
- Telefon soatini oldinga surish bloklash vaqtini qisqartiradi.
- Ba'zi telefonlar (Xiaomi, Huawei va boshqalar) fon servisini o'chiradi. Batareya cheklovini olib tashlang.
- Qulf ekrani ilova ochilgandan keyin chiqadi, qisqa lahza ichkarisi ko'rinishi mumkin.
- Yuz orqali kirish faqat telefon uni "kuchli biometriya" deb bilsa ishlaydi.
- Google Play'ga joylashda maxsus ruxsatlar va `specialUse` servisi uchun izoh talab qilinadi.
