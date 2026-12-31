# Kala (`Kala-X01`)

Aplikasi Android lokal untuk menyimpan pesan, catatan, foto, video, dan musik dalam kapsul waktu tersegel. Terinspirasi dari plugin Time Capsule di Serpantinum, lalu diperluas untuk Android dengan penyimpanan media terisolasi, enkripsi di perangkat, dan segel waktu ketat.

## Fitur Utama

- Pesan multimedia lengkap: tulis catatan panjang disertai lampiran foto, video, dan berkas audio/musik.
- Penyimpanan mandiri lokal: seluruh media yang dilampirkan disalin secara streaming ke ruang privat internal aplikasi (`filesDir/kala_vault`) dengan berkas `.nomedia`. Menghapus file asli di galeri atau file manager tidak memengaruhi salinan di dalam kapsul.
- Enkripsi di perangkat: teks catatan dan setiap berkas media dienkripsi memakai `AES-256-GCM` chunked dengan kunci dari `AndroidKeyStore`.
- Segel waktu ketat: pemeriksaan waktu ditegakkan di lapisan repository (`CapsuleRepository` dan `TimeLockPolicy`), bukan sekadar menyembunyikan tombol UI. Selama waktu buka belum tiba, kapsul tidak dapat dibuka, didekripsi, diedit, maupun dihapus.
- Guard manipulasi jam: memadukan waktu sistem dengan `elapsedRealtime` dan watermark waktu tertinggi untuk menahan percobaan memajukan atau memundurkan jam perangkat.
- Jadwal fleksibel: preset Besok, 1 Minggu, 1 Bulan, 6 Bulan, 1 Tahun, Tanggal dan Jam Kustom, serta mode Kejutan (acak antara 14 sampai 365 hari dengan tanggal tersembunyi).
- Kedatangan penuh saat waktu tiba:
  - Dijadwalkan dengan `AlarmManager.setAlarmClock` dan dipulihkan otomatis setelah perangkat restart (`BOOT_COMPLETED`).
  - Langsung membuka aplikasi ke layar pesan (`FullScreenIntent`, `showWhenLocked`, `turnScreenOn`, dan dukungan buka otomatis).
  - Menembus mode Jangan Ganggu (`setBypassDnd(true)`) dengan bunyi dan getar mengikuti pengaturan dering perangkat.
  - Notifikasi terkunci (`ongoing` + `FLAG_NO_CLEAR` + guard re-post saat digeser) selama 24 jam penuh sejak kapsul tiba.
- Pemutar media bawaan: tampilan foto layar penuh, pemutar video, dan pemutar musik berbasis AndroidX Media3 (ExoPlayer).
- Pilihan pasca-buka: setelah terbuka, kapsul dapat disimpan di tab **Terbuka** atau dibakar permanen (menghapus baris database beserta seluruh file terenkripsi).

## Arsitektur Singkat

```text
app/src/main/java/com/akane/kala/
├── alarm/
│   ├── CapsuleAlarmReceiver.kt        # Penerima alarm tiba, re-post 24 jam, dan boot restore
│   ├── CapsuleAlarmScheduler.kt       # Penjadwalan AlarmClock & batas 24 jam
│   └── CapsuleNotificationManager.kt  # Channel DND-bypass, FullScreenIntent, dan haptic
├── data/
│   ├── model/CapsuleModels.kt         # Model header aman, payload terdekripsi, dan status kunci
│   ├── repository/CapsuleRepository.kt # Penegak segel ketat (tanpa API edit)
│   ├── security/VaultCipher.kt        # AES-256-GCM streaming (AndroidKeyStore & JVM test)
│   ├── storage/IsolatedMediaStore.kt  # Deep-copy media lokal + .nomedia
│   ├── storage/SqliteCapsuleStore.kt  # SQLite WAL lokal (allowBackup=false)
│   └── time/TimeLockPolicy.kt         # Evaluasi segel, tamper guard, dan kalkulasi jadwal
├── ui/
│   ├── components/EnvelopeCard.kt     # Amplop pos udara, segel lilin, dan animasi pegas
│   ├── components/MediaPlayers.kt     # Viewer foto & ExoPlayer video/audio
│   ├── screens/HomeScreen.kt          # Beranda Tersegel/Terbuka & panel izin kedatangan
│   ├── screens/ComposeCapsuleSheet.kt # Editor pesan, multi-lampiran, dan pemilih waktu
│   ├── screens/ReadCapsuleScreen.kt   # Layar baca kapsul terbuka (Simpan / Bakar)
│   └── theme/KalaTheme.kt             # Palet Midnight Navy & Warm Paper (Dark / Light)
├── KalaApp.kt
└── MainActivity.kt
```

## Teknologi

- Kotlin + Jetpack Compose + Material 3
- AndroidX Media3 (ExoPlayer)
- SQLite WAL + `AndroidKeyStore` (`AES/GCM/NoPadding`)
- Target SDK: `minSdk 26` (Android 8.0+), `targetSdk 35`, `compileSdk 37`

## Cara Build, Uji, dan Pasang

Pastikan Android SDK terkonfigurasi di `local.properties` (`sdk.dir=/path/to/Android/Sdk`), lalu jalankan:

```bash
# Menjalankan unit test (segel ketat, isolasi media, clock tamper guard, jadwal)
./gradlew testDebugUnitTest

# Merakit APK debug
./gradlew assembleDebug

# Memasang ke perangkat Android lewat ADB
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Setelah terpasang, ketuk tombol **Atur** pada banner di bagian atas beranda aplikasi untuk mengaktifkan izin Notifikasi, Alarm Tepat Waktu, Tembus Jangan Ganggu (DND), Layar Penuh, dan Buka Otomatis sesuai kebijakan Android di perangkat.

## Catatan Privasi & Batasan

Seluruh data tersimpan 100% lokal di perangkat tanpa akun atau server eksternal, dengan `android:allowBackup="false"`. Pada perangkat Android non-root, pengguna tetap dapat menghapus aplikasi atau membersihkan data lewat Setelan sistem Android.
