# Rilis Nubmark ke Google Play

Build rilis dibuat dan ditandatangani di GitHub Actions, jadi komputer lokal tidak memerlukan Android SDK. JDK hanya diperlukan sekali untuk membuat kunci.

## 1. Buat upload key (sekali saja)

Pasang JDK, lalu buka jendela PowerShell baru.

```powershell
winget install EclipseAdoptium.Temurin.21.JDK
```

Buat kunci di luar folder repositori. Perintah ini menanyakan kata sandi dan nama pemilik.

```powershell
keytool -genkeypair -v -keystore "$HOME\nubmark-upload.jks" -storetype PKCS12 -alias upload -keyalg RSA -keysize 4096 -validity 10000
```

Simpan salinan `nubmark-upload.jks` dan kata sandinya di tempat aman, misalnya pengelola kata sandi. Jangan pernah memasukkannya ke Git, karena repositori ini publik.

## 2. Simpan kunci sebagai secret GitHub (sekali saja)

Perintah kedua menanyakan kata sandi kunci.

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("$HOME\nubmark-upload.jks")) | gh secret set NUBMARK_KEYSTORE_BASE64 -R darelaj/nubmark
```

```powershell
gh secret set NUBMARK_KEYSTORE_PASSWORD -R darelaj/nubmark
```

```powershell
gh secret set NUBMARK_KEY_ALIAS -R darelaj/nubmark --body upload
```

## 3. Buat build rilis

1. Untuk setiap unggahan setelah yang pertama, naikkan `versionCode` di [app/build.gradle.kts](../app/build.gradle.kts). Play menolak nomor yang pernah dipakai. Sesuaikan juga `versionName`, yang tampil di layar Tentang Nubmark.
2. Setelah perubahan masuk ke `main`, jalankan **Actions → Android release build → Run workflow**.
3. Unduh artifact `nubmark-release`. Isinya `app-release.aab` untuk Play dan `app-release.apk` untuk dicoba langsung di HP.

Workflow menghentikan build jika tanda tangan tidak valid atau APK meminta izin internet.

Repositori ini publik, jadi pengguna GitHub lain juga bisa mengunduh artifact tersebut selama 14 hari. Kuncinya tidak ikut di dalam artifact.

## 4. Coba di HP sebelum mengunggah

Pasang `app-release.apk`. Ekspor cadangan ZIP dulu jika Nubmark versi lain sudah terpasang, karena tanda tangan yang berbeda mengharuskan aplikasi lama dicopot.

- [ ] Tambah kit dengan foto, mulai rakitan, jalankan dan hentikan pengatur waktu.
- [ ] Tutup paksa aplikasi saat pengatur waktu berjalan, lalu buka lagi.
- [ ] Ekspor ZIP, hapus data aplikasi, lalu pulihkan.
- [ ] Buka kebijakan privasi dari Profil → Tentang Nubmark.
- [ ] Jalankan kasus **Aksesibilitas** dengan TalkBack di [panduan QA](INTERNAL_QA.md#catat-hasil-per-kasus).

## 5. Siapkan Play Console

1. Buat aplikasi **Nubmark** dan aktifkan Play App Signing.
2. Isi listing dan formulir dengan teks di bawah. Nama pengembang di listing harus sama dengan nama di [kebijakan privasi](PRIVACY.md).
3. Unggah `app-release.aab` ke **Internal testing**, lalu tambahkan email penguji.

Akun pengembang pribadi yang dibuat setelah 13 November 2023 perlu menjalankan **closed test** dengan minimal 12 penguji yang terdaftar selama 14 hari berturut-turut sebelum bisa mengajukan rilis produksi ([aturan Google](https://support.google.com/googleplay/android-developer/answer/14151465)). Internal testing tidak menggantikan syarat ini.

### Listing Inggris (bawaan)

**App name:** Nubmark

**Short description:**

> Track your model kits, builds, and hobby spending. Offline, no account.

**Full description:**

> Every build leaves a mark.
>
> Nubmark keeps your plastic model kit collection and the story behind each build in one place.
>
> • Collection: see what you own, what is waiting in the backlog, and what is finished. Search and filter by status or grade.
> • Wishlist: save kits you want with a target price, then move them to your collection when you buy them.
> • Builds: follow a checklist for each kit, and rename, skip, or reorder stages to match it.
> • Journal and photos: record your progress from the box to the final shot.
> • Build timer: see how long each kit takes.
> • Expenses: log kits, paint, and tools in rupiah.
> • Backup: export everything to a ZIP file and restore it on another phone.
>
> Nubmark works offline. It has no account, ads, or tracking, and your data stays on your device.
>
> Available in English and Indonesian.
>
> Nubmark is an independent app. It is not affiliated with or endorsed by any model kit manufacturer or rights holder.

### Listing Indonesia

**Nama aplikasi:** Nubmark

**Deskripsi singkat:**

> Catat koleksi model kit, rakitan, dan biaya hobi. Offline, tanpa akun.

**Deskripsi lengkap:**

> Every build leaves a mark.
>
> Nubmark menyimpan koleksi model kit plastik dan cerita di balik setiap rakitanmu di satu tempat.
>
> • Koleksi: lihat kit yang kamu punya, yang belum dirakit, dan yang sudah selesai. Cari dan saring berdasarkan status atau grade.
> • Incaran: simpan kit yang kamu mau beserta harga targetnya, lalu pindahkan ke koleksi setelah dibeli.
> • Rakitan: ikuti daftar tahap untuk setiap kit. Tahapnya bisa diganti nama, dilewati, atau diurutkan ulang.
> • Jurnal dan foto: catat progres dari kotak sampai hasil akhir.
> • Pengatur waktu: ketahui berapa lama setiap kit dirakit.
> • Pengeluaran: catat biaya kit, cat, dan alat dalam rupiah.
> • Cadangan: ekspor semuanya ke berkas ZIP dan pulihkan di ponsel lain.
>
> Nubmark bekerja tanpa internet, akun, iklan, atau pelacakan. Datamu tetap di perangkatmu.
>
> Tersedia dalam bahasa Indonesia dan Inggris.
>
> Nubmark adalah aplikasi independen dan tidak berafiliasi dengan atau didukung oleh produsen maupun pemegang hak model kit mana pun.

### Formulir

| Bagian | Isian |
| --- | --- |
| Privacy policy | `https://github.com/darelaj/nubmark/blob/main/docs/PRIVACY.md` |
| Data safety | Tidak mengumpulkan dan tidak membagikan data pengguna. |
| Ads | Tidak ada iklan. |
| App access | Semua fitur tersedia tanpa akses khusus. |
| Category | Pilihan yang disarankan: Lifestyle. |
| Content rating dan target audience | Jawab kuesionernya sendiri sesuai kondisi aplikasi. |

### Gambar

Siapkan ikon 512 × 512, feature graphic 1024 × 500, dan minimal dua screenshot ponsel. Artifact `nubmark-screenshots` memakai gradasi warna sebagai contoh foto, jadi ambil screenshot baru dengan foto kit milik sendiri.
