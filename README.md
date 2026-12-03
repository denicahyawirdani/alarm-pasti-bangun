# Pasti Bangun

Aplikasi alarm Android yang memastikan kamu benar-benar bangun. Setelah berbunyi, alarm tidak bisa mati sendiri dan tidak bisa dimatikan dengan cara biasa: kamu harus menyelesaikan **Tugas Bangun**. Satu-satunya cara menghentikan suara tanpa tugas adalah **Jeda** yang terbatas.

Tampilannya bergaya pixel lofi: kamar kecil dengan kucing, jam weker, pemutar piringan hitam, dan jendela yang mengikuti jam dan cuaca.

Dukung pengembangan Pasti Bangun! ☕

Terima kasih sudah menggunakan aplikasi ini. Jika aplikasi ini membantu kamu bangun tepat waktu, kamu bisa memberikan dukungan seikhlasnya untuk membantu pengembangan fitur baru, pilihan musik alarm, dan pengalaman yang lebih baik.

Setiap dukungan sangat berarti. Terima kasih! ❤️
https://saweria.co/denicahya

> **Status:** versi awal (0.3.x), dibuat untuk dipakai pribadi (APK, bukan Play Store). Logikanya diuji otomatis, tapi **belum diuji menyeluruh di HP sungguhan**. Jangan jadikan ini satu-satunya alarm sebelum kamu mengujinya sendiri. Lihat [Batasan yang jujur](#batasan-yang-jujur).

## Fitur

### Alarm
- Jam, hari aktif (boleh beberapa hari, atau sekali jalan), dan label.
- **Saklar Alarm** seperti alarm biasa. Mematikannya butuh konfirmasi. Begitu alarm berbunyi, saklarnya terkunci.
- Nada keras dan tegas (sirene, bip cepat, klakson, alarm digital, sonar, peluit). Semua disintesis aplikasi sendiri. Tidak ada nada lembut.
- Getar dan senter berkedip (bisa dimatikan per alarm).
- **Eskalasi**: bila batas waktu tugas terlewati, tampilan dan getar makin mendesak (bisa dimatikan per alarm).

### Tugas Bangun
- Pilihan tugas: **soal matematika**, **goyang HP**, **scan kode QR/barcode** (yang kamu pasang di tempat jauh dari kasur), dan **jalan sejumlah langkah**.
- Tiga mode per alarm:
  - **Acak satu**: satu tugas dipilih acak dari yang kamu tentukan.
  - **Pilih sendiri saat dering**: begitu alarm berbunyi, tugasmu ditampilkan dan kamu memilih satu sendiri.
  - **Semua berurutan**.
- **Kartu QR buatan sendiri**: tab *Kode QR* punya tombol **Buat kode QR** yang membuat kartu bergaya pixel lofi (kucing dan jam weker) berisi QR dan nama tempat, dalam tiga bentuk (landscape, lencana tali, dua sisi) dan dua tema (gelap atau terang untuk hemat tinta). Kartu bisa **diunduh sebagai PNG** (dengan penanda ukuran fisik) atau **dicetak** pada ukuran kartu ID asli (85,6 x 54 mm). Kode langsung terdaftar saat disimpan, diunduh, atau dicetak. Kode dari luar tetap bisa didaftarkan dengan memindainya.
- **Tugas Cadangan** (soal matematika) sebagai jalan keluar bila tugas utama mustahil dikerjakan, misalnya kode QR hilang. Tidak ada tombol "matikan saja".

### Jeda
- Durasi (nilai awal 5 menit), jumlah maksimal (nilai awal 3, boleh 0), dan apakah Jeda butuh effort kecil, semuanya diatur per alarm.
- Saat Jeda, **tugas tetap tampil dan bisa dikerjakan**. Menyelesaikannya mematikan alarm tanpa menunggu Jeda habis.

### Dering yang sulit dilewati
Foreground service, layar penuh di atas layar terkunci, volume alarm dipaksa naik, dan layar Dering dimunculkan lagi bila kamu keluar atau men-swipe aplikasi. Tombol volume diabaikan saat Dering.

### Uji Dering
Mencoba alarm tanpa risiko: ada tombol **Batalkan uji coba** sekali ketuk. Uji coba berhenti sendiri bila layarnya kamu tinggalkan.

### Suara tidur (opsional, mati secara default)
- **Musik** lofi orisinal (lima lagu bawaan yang disintesis aplikasi sendiri, bebas hak cipta, jalan offline) dan **lagu milikmu sendiri** lewat pemilih file.
- **Cuaca**: hujan, badai petir, angin, salju, malam jangkrik. Mode **Mati**, **Pilih sendiri**, atau **Acak** (bisa berganti tiap 20 menit dengan transisi memudar). Berulang tanpa jeda (loop) dan bisa berjalan bersama musik.
- Volume pengantar tidur yang disarankan, timer 15/30/60/90 menit atau tanpa batas dengan pemudaran pelan di menit terakhir.
- Pemutar piringan di meja berputar dan mengeluarkan not saat musik menyala. Jendela menampilkan hujan, kilat (disinkronkan dengan guntur di audio), salju, angin, atau kunang-kunang.
- Pengaturan berlaku langsung saat diputar, tanpa perlu stop lalu putar ulang.
- Suara tidur **berhenti otomatis begitu Dering mulai**.

Lagu lofi terkenal berhak cipta sehingga tidak disertakan. Aplikasi ini juga tidak mengklaim frekuensi tertentu membuat tidur.

### Hemat baterai di latar belakang
Saat aplikasi ditutup atau di latar belakang dan tidak ada Dering atau suara tidur, aplikasi **tidak menjalankan pekerjaan berkala apa pun**: hanya dua alarm terjadwal milik sistem, tanpa wake lock dan tanpa layanan.
- Semua loop di layar (jam Beranda, hitung mundur Jeda, animasi adegan) dan sensor tugas **hanya berjalan selagi layar terlihat** dan berhenti total begitu aplikasi ke latar belakang. Ini dijaga tes, termasuk tes yang memindai kode agar pola loop yang menyisakan pekerjaan di latar tidak muncul lagi.
- **Suara tidur** memakai pengatur waktu 1 kali per detik (250 ms hanya saat transisi cuaca) dan tidak membaca pengaturan berulang-ulang.
- **Penjaga alarm:** bila suara tidur menyala, HP tidak sedang dicas, dan baterai turun ke **20% atau kurang**, suara dihentikan dan muncul pemberitahuan, supaya HP tidak mati sebelum alarm berbunyi. Bila baterai sudah serendah itu saat dinyalakan, suara tidak dinyalakan. Pilihan timer "Tanpa batas" tetap ada.

### Lainnya
Pengingat baterai (30 menit sebelum jam tidur bila baterai di bawah 30%), panduan izin Android, antarmuka Bahasa Indonesia.

## Memasang

Belum ada rilis di GitHub. Bangun sendiri (lihat di bawah), lalu pasang `app/build/outputs/apk/debug/app-debug.apk` di HP Android 8.0+ (API 26). Izinkan "install dari sumber tidak dikenal" bila diminta.

Setelah terpasang, buka tab **Pengaturan** dan beri izin yang tertera (terutama *Tampil di atas aplikasi lain* dan *Abaikan optimasi baterai*), lalu coba **Uji Dering** sebelum mengandalkannya.

## Membangun

Kebutuhan: JDK 17 atau lebih baru, Android SDK (platform 34, build-tools 35), dan Gradle 8.14 atau lebih baru. Repo ini belum menyertakan Gradle wrapper; Android Studio akan membuatnya saat dibuka, atau jalankan dengan Gradle terpasang.

```bash
# set lokasi SDK
echo "sdk.dir=/path/ke/android-sdk" > local.properties

gradle :app:assembleDebug          # menghasilkan APK debug
gradle :engine:test                # tes aturan inti (cepat, tanpa Android)
gradle :app:testDebugUnitTest      # tes aplikasi di simulator Robolectric
```

Tes aplikasi memakai Robolectric, yang mengunduh jar Android saat pertama kali jalan (butuh internet). Untuk menjalankan tanpa internet, taruh jar `android-all-instrumented` yang sesuai di satu folder lalu set `ROBO_DIR=/folder/itu`. Tes tangkapan layar menulis gambar ke folder `SHOT_DIR` bila diisi.

## Arsitektur

```
engine/    Mesin Dering: Kotlin murni tanpa dependensi Android
app/       Aplikasi Android (Kotlin + Jetpack Compose)
prototype/ Prototype UI sekali pakai (HTML), hanya untuk acuan desain
CONTEXT.md Glosarium istilah domain
```

**`engine`** memegang semua aturan bisnis dan diuji penuh: keadaan Dering (berbunyi, Jeda, Mati), batas Jeda, ketiga mode tugas, Tugas Cadangan, Eskalasi, jadwal alarm, soal matematika, serta aturan musik dan cuaca tidur (volume, timer, pemudaran, pergantian acak). Waktu dipasok dari luar sehingga bisa diuji tanpa menunggu.

**`app`** adalah lapisan tipis di atasnya: penjadwalan (`AlarmManager.setAlarmClock`), layanan Dering dan layanan suara tidur, layar Compose, sensor, kamera (scan QR dengan CameraX dan ML Kit), penyimpanan lokal, dan sintesis suara/animasi pixel.

Istilah yang dipakai di kode dan di UI dijelaskan di [`CONTEXT.md`](CONTEXT.md).

## Pengujian

| Lapisan | Isi | Cara menjalankan |
| --- | --- | --- |
| Mesin | Aturan Dering, Jeda, mode tugas, jadwal, musik dan cuaca | `gradle :engine:test` |
| Logika aplikasi (Robolectric) | Penyimpanan, penjadwalan alarm, penerima alarm, layanan Dering, layanan suara tidur, editor, pembuatan kartu QR (termasuk pemindaian QR hasil render dan penempatan cetak) | `gradle :app:testDebugUnitTest` |
| Tampilan (Robolectric) | Tangkapan layar tiap layar, dan pemeriksaan piksel bahwa cuaca tidak bocor keluar jendela | sama, dengan `SHOT_DIR` |

Tes ini berjalan di simulator, bukan di perangkat sungguhan.

## Batasan yang jujur

- **Belum diuji menyeluruh di HP sungguhan.** Yang terbukti baru logika dan tampilan di simulator. Suara, getar, senter, kamera, sensor, serta perilaku saat layar mati atau aplikasi dimatikan sistem belum teruji.
- Dering **tidak bisa dicegah** bila HP dimatikan, baterai habis, atau aplikasi di-*force stop* lewat Pengaturan sistem. Beberapa pabrikan (Xiaomi, Oppo, Samsung, dll.) mematikan aplikasi latar belakang secara agresif walau izin baterai sudah diberikan.
- Hanya Android. iOS dan web tidak mungkin menjamin perilaku "tidak bisa dimatikan".
- **Penghematan baterai belum diukur di HP.** Perbaikannya berdasarkan audit kode dan diuji di simulator (loop berhenti di latar, sensor dilepas, penjaga baterai), tetapi konsumsi baterai sebenarnya tidak bisa diukur di sana. Bila masih terasa boros, lihat Pengaturan > Baterai > Penggunaan baterai > Pasti Bangun (layar menyala, latar belakang, atau layanan latar depan) dan laporkan angkanya.
- **Pencetakan kartu belum teruji sungguhan.** Penempatan dan ukuran kartu di halaman A4 diuji (85,6 mm tepat 242,6 titik PDF), dan QR di kartu diuji terbaca oleh pemindai ZXing termasuk setelah dikecilkan. Tapi penulisan PDF oleh Android tidak bisa diuji di simulator, dan membaca QR dari kertas cetakan dengan kamera HP pada cahaya redup belum teruji. Cetak satu kartu dan coba pindai dulu.
- Lagu dan suara cuaca bawaan disintesis dan hanya diperiksa secara angka (durasi, tidak terpotong, ada suara); enak atau tidaknya di telinga belum dinilai oleh siapa pun selain pemiliknya.
- APK dirilis dengan kunci debug, hanya untuk pemakaian pribadi.

## Spesifikasi

Spesifikasi awalnya ada di [issue #1](https://github.com/denicahyawirdani/alarm-pasti-bangun/issues/1). Fitur yang ditambahkan sesudahnya (suara tidur, cuaca, pilihan tugas saat dering, tugas saat Jeda) belum tercermin di issue itu.

## Lisensi dan atribusi

Kode ini memakai **MIT dengan syarat atribusi** (lihat [`LICENSE`](LICENSE)). Kamu boleh memakai, mengubah, dan membagikannya, termasuk untuk membuat aplikasi sendiri, dengan syarat **kredit berikut wajib dicantumkan** di tempat yang terlihat oleh pengguna (layar "Tentang" aplikasi turunan dan README atau halaman tokonya):

```
Based on Pasti Bangun by denicahyawirdani
https://github.com/denicahyawirdani/alarm-pasti-bangun
```

Kredit tidak boleh dihapus atau disembunyikan. Aplikasi ini sendiri menampilkannya di Pengaturan, bagian "Tentang".

Font (Pixelify Sans dan Press Start 2P) memakai SIL Open Font License 1.1 dan pustaka lain memakai lisensinya sendiri; rinciannya di [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md). Syarat atribusi di atas berlaku untuk kode, bukan untuk font.

> Catatan: ini bukan nasihat hukum. Syarat atribusi tambahan membuat lisensi ini bukan MIT murni, sehingga GitHub akan menampilkannya sebagai lisensi khusus. Kalau butuh kepastian hukum, konsultasikan dengan ahli.
