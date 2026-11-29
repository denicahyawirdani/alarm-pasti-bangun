# Alarm Pasti Bangun

Aplikasi alarm Android yang memastikan penggunanya benar-benar bangun: setelah berbunyi, alarm tidak bisa mati sendiri maupun dimatikan dengan cara biasa.

## Bahasa

**Alarm**:
Satu entri yang dibuat pengguna: punya Jadwal, Dering, aturan Jeda, dan Tugas Bangun. Bisa dinyalakan atau dimatikan.
_Hindari_: timer, pengingat

**Jadwal**:
Jam dan hari-hari (boleh banyak hari) di mana sebuah Alarm menyala.

**Saklar Alarm**:
Tombol on/off per Alarm, seperti alarm konvensional. Hanya menentukan apakah Alarm dijadwalkan; tidak berpengaruh lagi begitu Alarm sudah berbunyi.
_Hindari_: tombol matikan (ambigu dengan mematikan Alarm yang sedang berbunyi)

**Dering**:
Alarm yang sedang berbunyi, dari saat Jadwal tiba sampai Tugas Bangun selesai.

**Nada**:
Suara yang dimainkan selama Dering. Semua Nada keras dan tegas; tidak ada Nada lembut. Volume dipaksa naik oleh aplikasi.

**Jeda**:
Penghentian suara sementara selama 5 menit (nilai awal), lalu Dering berlanjut. Satu-satunya cara menghentikan suara tanpa menyelesaikan Tugas Bangun. Durasi dan jumlahnya diatur pengguna per Alarm.
_Hindari_: snooze, tunda

**Tugas Bangun**:
Usaha yang harus diselesaikan pengguna agar Dering benar-benar berhenti. Pengguna memilih satu atau kombinasi dari: soal matematika, goyang HP, scan QR/barcode, foto objek, berjalan sejumlah langkah.
_Hindari_: captcha, tantangan, misi

**Mati**:
Keadaan Alarm setelah Tugas Bangun selesai. Tidak ada jalan lain menuju Mati selama Dering berlangsung.
