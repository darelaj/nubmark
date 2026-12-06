# Nubmark backend

Fondasi Flask untuk layanan cloud opsional Nubmark. Endpoint yang tersedia
mencakup liveness, kesiapan database, dan autentikasi akun dengan penanganan error JSON.
Pengujian autentikasi menggunakan PostgreSQL lokal. API koleksi dan sinkronisasi
Android masih dalam rencana.

## Menjalankan dengan Docker

Jalankan Docker Desktop dalam mode Linux containers. Dari root repository:

```powershell
docker compose up --build -d --wait
Invoke-RestMethod http://127.0.0.1:8000/api/v1/health
docker compose logs -f backend
```

Backend tersedia di `http://127.0.0.1:8000`, dengan respons health
`{"status":"ok"}`. Container menggunakan Gunicorn, berjalan sebagai user non-root,
dan memiliki health check HTTP. Dependency produksi dipasang dari `uv.lock`;
virtual environment lokal, tes, dan file `.env` tidak masuk build context.
Compose menjalankan Flask tanpa database secara default. Jika
`NUBMARK_DATABASE_URL` disetel, pemeriksaan kesehatan container menggunakan
`/api/v1/ready` dan mengharuskan migrasi database sudah mutakhir.

Untuk mengganti port, set `$env:NUBMARK_BACKEND_PORT = "8080"` sebelum menjalankan
Compose. Batas request dapat diatur melalui `$env:NUBMARK_MAX_CONTENT_LENGTH`.
Port hanya dipublikasikan pada loopback perangkat lokal.

Setelah mengubah kode, jalankan kembali `docker compose up --build -d --wait`.
Tidak ada bind mount atau auto-reload pada konfigurasi ini.
Hentikan container dengan `docker compose down` dari root repository.

Dockerfile juga dapat digunakan langsung dari root repository:

```powershell
docker build -t nubmark-backend ./backend
docker run --rm -p 127.0.0.1:8000:8000 nubmark-backend
```

## Pengembangan lokal

Gunakan Python 3.12+ dan jalankan perintah dari folder `backend/`.
Dengan `uv`:

```powershell
uv sync --extra dev --locked
uv run --locked flask --app app:create_app run --debug
```

Server lokal tersedia di `http://127.0.0.1:5000`.
`GET /api/v1/health` mengembalikan `{"status":"ok"}`.
Endpoint ini hanya memeriksa liveness proses. `GET /api/v1/ready` memeriksa
koneksi PostgreSQL dan versi migrasi. Responsnya adalah `503` jika database
belum dikonfigurasi, tidak dapat dijangkau, atau perlu dimigrasikan.

Alternatif menggunakan virtual environment dan pip:

```powershell
python -m venv .venv
.\.venv\Scripts\python.exe -m pip install -e '.[dev]'
.\.venv\Scripts\python.exe -m flask --app app:create_app run --debug
```

Flag `--debug` hanya untuk pengembangan lokal. Konfigurasi menggunakan environment
variable dengan prefix `NUBMARK_`, misalnya `NUBMARK_MAX_CONTENT_LENGTH=1048576`
untuk batas body request 1 MiB. Nilai dibaca sebagai JSON bila valid. File
`.env.example` mendokumentasikan konfigurasi; `.env` tidak dimuat otomatis.

## Migrasi PostgreSQL

Setel `NUBMARK_DATABASE_URL` di shell sebelum menjalankan perintah migrasi.
Gunakan URL `postgresql+psycopg://` untuk database pengembangan. Setelah itu,
jalankan perintah berikut dari `backend/`.

```sh
uv run --locked flask --app app:create_app db upgrade
uv run --locked flask --app app:create_app db check
```

Flask tidak menjalankan migrasi saat aplikasi dimulai. Gunakan
`db upgrade --sql` untuk meninjau SQL yang akan dijalankan. Migrasi pengujian
memerlukan database kosong dengan nama berawalan `nubmark_test_` pada socket
Unix lokal. Setel URL khusus itu ke `NUBMARK_TEST_DATABASE_URL` saat menjalankan
pytest.

## Verifikasi

```powershell
uv run --locked pytest -q
uv run --locked ruff check .
uv run --locked ruff format --check .
```

## WSGI

Entrypoint WSGI adalah `wsgi:app`. Pada Linux, gunakan environment produksi:

```sh
uv sync --extra production --locked
uv run --locked gunicorn --bind 127.0.0.1:8000 wsgi:app
```

Gunicorn tidak mendukung Windows secara native. Deployment publik tetap
memerlukan reverse proxy HTTPS dan konfigurasi operasional tersendiri.

## Kontrak API

[OpenAPI](../docs/openapi.yaml) mendokumentasikan endpoint liveness, kesiapan database, dan rancangan
bentuk data untuk Cloud Beta.
Error berisi `code`, `message`, dan `requestId`; semua respons memiliki header
`X-Request-ID` yang dibuat server. Tidak ada kebijakan CORS terbuka.

Implementasi mengikuti [PLAN.md](../docs/PLAN.md) dan [AGENTS.md](../AGENTS.md).


## Pengujian autentikasi akun

Gunakan database pengujian lokal dan migrasi terbaru. Rute `/api/v1/auth`
mencakup `register`, `login`, `refresh`, `logout`, dan `me`. Kontraknya
tersedia di [OpenAPI](../docs/openapi.yaml). Validasi email bersifat sintaksis
dan tidak memerlukan DNS. Uji dengan data sintetis melalui pytest.

Operasi POST berbagi batas 12 permintaan per menit untuk alamat sumber yang
diterima WSGI. Header `X-Forwarded-For` tidak dipercaya. Konfigurasi proxy
tepercaya, pembatasan di sisi infrastruktur, dan pembersihan data sesi dan
pembatasan yang kedaluwarsa masih menjadi pekerjaan sebelum akses publik.


## Penyimpanan foto privat untuk pengembangan

Di Linux, buat direktori khusus dengan izin `0700`. Setel `NUBMARK_PHOTO_ROOT`
ke path absolut direktori tersebut. Gunakan path yang dapat ditulis oleh user
backend. Pada container, mount direktori khusus dengan izin yang sesuai.
Rute foto memerlukan akun dan kit milik akun tersebut. File JPEG dan PNG
diperiksa dan disimpan sebagai pasangan JPEG penuh dan thumbnail privat.
Path perangkat dan nama object internal tidak dikirim ke klien.

Gunakan direktori khusus untuk database pengembangan ini. Periksa foto lokal
tanpa referensi aktif dengan `flask --app app:create_app reconcile-photos`.
Jalankan kembali dengan `--apply` untuk menghapus hasil pemeriksaan. File
yang masih direferensikan tetap tersedia. Object storage dan penjadwalan
pembersihan untuk produksi masih dalam rencana.


## Hubungkan build debug Android ke backend lokal

Gunakan database dan akun sintetis. Dengan backend pengembangan berjalan di
loopback pada port 8000, teruskan port ke emulator dengan
`adb reverse tcp:8000 tcp:8000`. Dari root repositori, gunakan
`./gradlew -PnubmarkLocalCloudUrl=http://127.0.0.1:8000/ assembleDebug`.
Menu Sinkronisasi Cloud muncul pada tab Profil. Build debug menerima HTTP
hanya ke alamat loopback tersebut. Build release tidak memiliki URL cloud
atau izin jaringan.


## Uji kontrak Android lewat backend sementara

Jalankan dari direktori `backend/` pada Linux dengan PostgreSQL pengujian
dan Android SDK terpasang. Harness membuat database sintetis sementara dan
membuka HTTP hanya pada loopback.

```sh
bash tests/run-with-postgres.sh uv run --locked --extra dev python tests/run_android_contract.py
```

Dua klien JVM akan membuat akun sintetis, membaca perubahan yang dibuat
klien lain, menguji pengulangan operasi, dan memeriksa pemisahan sesi.
Harness menghentikan backend dan menghapus database sementara saat selesai.

Untuk menguji transfer foto dari Android, pasang APK debug dan APK pengujian
pada emulator yang disiapkan untuk QA. Atur `ANDROID_SERIAL` ke ID emulator
itu sebelum menjalankan perintah berikut dari direktori `backend/`. Harness
meneruskan port loopback sementara dan menutupnya setelah pengujian.

```sh
bash tests/run-with-postgres.sh uv run --locked --extra dev python tests/run_android_contract.py \
  sh -ec '
    case "${ANDROID_SERIAL:-}" in emulator-*) ;; *) exit 2 ;; esac
    port=${NUBMARK_TEST_BACKEND_URL#http://127.0.0.1:}
    port=${port%/}
    adb reverse "tcp:$port" "tcp:$port"
    cleanup() { adb reverse --remove "tcp:$port"; }
    trap cleanup EXIT
    app=id.my.chromazone.nubmark
    adb shell am instrument -w -r -e nubmarkBackendUrl "$NUBMARK_TEST_BACKEND_URL" \
      -e class "$app.data.sync.RoomCloudPhotoBackendTest" \
      "$app.test/androidx.test.runner.AndroidJUnitRunner"
  '
```

Untuk uji pemulihan WorkManager, build APK debug dengan
`-PnubmarkLocalCloudUrl=http://127.0.0.1:18080/` dan jalankan harness dengan
`NUBMARK_ANDROID_RECOVERY_FIXTURE=1`. Pada perintah ADB di atas, gunakan
`adb reverse tcp:18080 "tcp:$port"` dan hapus aturan itu setelah pengujian.
Jalankan metode `offlineEditSurvivesAnOutageAndExpiredAccessBeforeAnotherClientReadsIt`
di kelas `id.my.chromazone.nubmark.data.sync.CloudSyncWorkerBackendTest` dengan
argumen instrumentasi `-e nubmarkWorkerUrl http://127.0.0.1:18080/`. Fixture
ini memakai satu sesi sintetis untuk pemadaman sementara dan kedaluwarsa
token, serta sesi lain untuk membaca perubahan dari database Room terpisah.
