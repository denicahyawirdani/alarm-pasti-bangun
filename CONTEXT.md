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
Usaha yang harus diselesaikan pengguna agar Dering benar-benar berhenti. Pengguna memilih satu atau kombinasi dari: soal matematika, goyang HP, scan QR/barcode, berjalan sejumlah langkah. Mode Tugas menentukan apakah pengguna mengerjakan satu tugas (acak atau tetap) atau semuanya berurutan; nilai awalnya satu tugas acak dari yang dipilih.
_Hindari_: captcha, tantangan, misi

**Mode Tugas**:
Aturan bagaimana Tugas Bangun dipilih untuk sebuah Dering: satu tugas acak (nilai awal), satu tugas tetap, atau semua tugas berurutan.

**Tugas Cadangan**:
Tugas berbasis layar saja (soal matematika) yang dipilih pengguna sebagai jalan keluar kalau Tugas Bangun utama mustahil dikerjakan (misal QR hilang). Kalau sebuah Alarm hanya punya satu tugas, soal matematika otomatis jadi Tugas Cadangan. Tidak ada tombol "matikan saja".

**Eskalasi**:
Dering yang makin intens (getar terus, senter berkedip, volume penuh) ketika Batas Waktu Tugas Bangun terlewati. Bisa dinyalakan atau dimatikan per Alarm; nilai awal menyala.

**Mati**:
Keadaan Alarm setelah Tugas Bangun selesai. Tidak ada jalan lain menuju Mati selama Dering berlangsung.

**Kartu QR**:
Kartu bergaya Pasti Bangun yang memuat satu Kode QR dan nama tempat, dibuat aplikasi untuk dicetak dan ditempel di tempat jauh dari kasur. Tersedia dalam tiga bentuk: landscape, lencana tali, dan dua sisi.

**Kode QR terdaftar**:
Kode QR yang diterima oleh Tugas Bangun scan QR. Bisa berasal dari Kartu QR buatan aplikasi (langsung terdaftar) atau dari kode lain yang didaftarkan dengan memindainya.

