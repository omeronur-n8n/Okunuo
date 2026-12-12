# Okunuo

Glass dark temalı, renkleri sürekli değişen Android RSS okuyucu.

- Herhangi bir site: RSS/Atom varsa o, yoksa sayfadaki yazılar takip edilir (tarayıcıdan "Paylaş → Okunuo" da çalışır)
- Sınırsız kategori, sıralama, yeniden adlandırma
- Uygulama içinde okuma (reklamsız okunabilir görünüm), yazı boyutu ayarı
- Yabancı dildeki yazıları cihaz üzerinde Türkçeye çevirme (Google ML Kit, API anahtarı gerekmez)
- Kaydetme: tam metin saklanır, çevrimdışı okunur
- Google ile giriş: kaynaklar, kategoriler ve kaydedilenler Firestore'a eşitlenir
- 2 saatte bir arka planda yenileme

## Kurulum

Kotlin + Jetpack Compose, Room, WorkManager, Jsoup, Readability4J, ML Kit, Firebase.

Google ile giriş için `app/google-services.json` gerekir (Firebase'de `com.omeronur.okunuo` paketiyle eklenen Android uygulaması).
Dosya yoksa uygulama girişsiz, yalnızca telefonda çalışır.

İmza anahtarı repoda yoktur: `app/okunuo.keystore` yerelde varsa onunla, yoksa debug anahtarıyla imzalanır.
