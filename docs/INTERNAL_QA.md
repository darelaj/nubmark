# QA internal Nubmark di perangkat fisik

Gunakan perangkat QA dan akun sintetis. Catat `git rev-parse HEAD`, model perangkat, versi Android, ukuran layar, skala teks, bahasa, dan SHA-256 APK untuk setiap hasil. Jalankan kasus lokal pada perangkat dengan Android minimum yang tersedia dan setidaknya satu perangkat Android yang lebih baru.

## Siapkan build

Jalankan dari root repositori dengan JDK 25 dan Android SDK Platform 37 serta Build Tools 37.0.0, seperti yang dipakai GitHub Actions.

```sh
./gradlew :app:assembleRelease
apksigner sign --ks /path/to/qa-only.jks --out /tmp/nubmark-local-qa.apk \
  app/build/outputs/apk/release/app-release-unsigned.apk
apksigner verify --print-certs /tmp/nubmark-local-qa.apk
adb -s "$DEVICE" install /tmp/nubmark-local-qa.apk
```

Gunakan kunci QA yang sama di kedua perangkat untuk uji transfer. Simpan APK bertanda tangan QA untuk perangkat internal. Untuk Cloud Sync, dari direktori `backend/` jalankan [backend lokal sementara](../backend/README.md#uji-kontrak-android-lewat-backend-sementara) dengan database sintetis. Pertahankan terminal ini tetap terbuka sepanjang pengujian kedua perangkat.

```sh
bash tests/run-with-postgres.sh uv run --locked --extra dev python tests/run_android_contract.py \
  bash -c 'printf "%s\n" "$NUBMARK_TEST_BACKEND_URL"; read -r'
```

Dalam terminal lain di root repositori, isi `QA_BACKEND_PORT` dengan nomor port yang tercetak. Jalankan `adb reverse` untuk setiap perangkat yang akan diuji. Port `18080` di sisi perangkat harus sama dengan port yang dibangun ke APK.

```sh
./gradlew -PnubmarkLocalCloudUrl=http://127.0.0.1:18080/ :app:assembleDebug
adb -s "$DEVICE" reverse tcp:18080 "tcp:$QA_BACKEND_PORT"
adb -s "$DEVICE" install app/build/outputs/apk/debug/app-debug.apk
```

Gunakan instalasi debug pada sesi QA Cloud Sync yang terpisah dari instalasi release lokal. Tentukan perangkat pengirim dan penerima sebelum mulai. Untuk pengujian receiver, gunakan perangkat QA dengan instalasi kosong dan tanpa data yang perlu disimpan.

Untuk cek tampilan cepat tanpa build lokal, unduh `nubmark-debug-apk` dari bagian Artifacts pada run **Android build checks** di GitHub Actions. APK ini memakai kunci debug yang berbeda di setiap run, jadi pemasangan di atas build lain bisa ditolak. Mencopot aplikasi menghapus semua datanya. Ekspor cadangan ZIP dari Profil sebelum mencopot.

Run yang sama juga menyediakan `nubmark-screenshots`, yaitu gambar layar utama dalam bahasa Inggris dan Indonesia pada ukuran teks 100% dan 200%. Gambar ini membantu cek awal, tetapi tidak menggantikan uji di perangkat fisik.

## Catat hasil per kasus

| Kasus | Cara dan hasil yang dicatat |
| --- | --- |
| Aksesibilitas | Aktifkan TalkBack. Di ukuran teks 130% dan 200%, telusuri kelima tab, buka kit dari Koleksi, baca status dan progres, lalu buka foto sampul. Catat urutan fokus, label yang dibacakan, tindakan yang bisa dijalankan, target sentuh di bawah 48 dp, serta teks terpotong atau kontras yang sulit dibaca. Ulangi rute fokus yang sama pada layar sempit dalam bahasa Inggris dan Indonesia. |
| Performa lokal | Dengan koleksi sintetis sekitar 522 kit, ukur waktu buka Koleksi sampai kartu pertama tampil dan waktu dari mengetik pencarian sampai hasil stabil. Catat satu jalur buka dingin dan tiga pengulangan dalam aplikasi yang masih terbuka. Untuk pengguliran, catat frame tersendat yang terlihat, perangkat, dan jumlah item. Bila memakai `adb shell dumpsys gfxinfo id.my.chromazone.nubmark framestats`, ambil data untuk skenario yang sama. |
| Transfer langsung Android | Pada pasangan yang mendukung transfer perangkat Android 12 atau lebih baru, buat kit dengan jurnal, sampul, dan sesi timer selesai pada pengirim. Mulai satu timer aktif terpisah. Selama setup penerima QA, pilih transfer langsung antarkeduanya dengan cadangan cloud dimatikan. Buka Koleksi dan Detail Kit, lalu verifikasi jurnal, foto sampul, serta sesi selesai. Timer aktif seharusnya tetap hanya di pengirim. Catat metode transfer OEM dan apakah Nubmark ikut ditawarkan. Gunakan ekspor ZIP pada masing-masing perangkat untuk membandingkan checksum foto dan referensinya bila tersedia. |
| Cloud Sync pada dua perangkat | Dari Profil → Cloud Sync, masuk dan setujui sinkronisasi pada pengirim, lalu unggah satu kit dengan foto sampul. Di penerima yang kosong, masuk ke akun sintetis yang sama dan beri persetujuan. Verifikasi kit di Koleksi, sampul dan foto ukuran penuh di Detail Kit, serta satu jurnal dan sesi selesai dari fixture. Catat apakah penerima pernah berisi data, berapa lama data muncul, rekaman yang cocok, dan status antreannya. Ulangi pada perangkat fisik hanya untuk bukti kompatibilitas yang belum ada dari emulator. |

Catat setiap kasus sebagai **Lulus**, **Gagal**, atau **Terblokir**. Untuk kegagalan, simpan langkah terakhir yang berhasil serta tangkapan layar atau cuplikan log bila tersedia. Untuk transfer yang tidak ditawarkan OEM atau perangkat penerima yang belum tersedia, catat model dan batasannya sebagai terblokir.
