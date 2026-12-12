# Readability4J ve jsoup: yansıma kullanmaz ama güvenli tarafta kal
-keep class net.dankito.readability4j.** { *; }
-dontwarn org.slf4j.**
-dontwarn org.jspecify.**
-dontwarn com.google.re2j.**
# XML ayrıştırıcı (Android'in kendi xmlpull'u)
-dontwarn org.xmlpull.**
-keep class org.xmlpull.** { *; }
# Google ile giriş (Credential Manager sağlayıcısı yansıma ile yüklenir)
-if class androidx.credentials.CredentialManager
-keep class androidx.credentials.playservices.** { *; }
-keep class com.google.android.libraries.identity.googleid.** { *; }
