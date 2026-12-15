# FloatLauncher 1.4 — Robi OpenAI

Versi ini mengganti balasan offline berbasis kata kunci dengan permintaan AI online.
Aplikasi mengirim pesan ke backend milik pengguna; backend memanggil OpenAI Responses API
dan mengembalikan jawaban ke chat Robi.

## Penting sebelum digunakan
- Belum langsung aktif setelah ZIP dibuka: backend harus dipasang di hosting HTTPS.
- Isi `backendUrl` di `MainActivity.kt` dengan alamat backend HTTPS milikmu.
- API key OpenAI hanya disimpan sebagai environment variable di server. Jangan masukkan
  API key ke aplikasi Android, GitHub, atau chat.
- Penggunaan OpenAI API ditagih terpisah dari langganan ChatGPT dan dapat memerlukan
  pengaturan billing/kredit API.
- Model default backend: `gpt-6.3-astra`; dapat diganti melalui environment variable
  `OPENAI_MODEL` jika model lain tersedia untuk akun API.
- Source project ini belum dibangun atau diuji pada perangkat Android dalam proses ini.

## Isi ZIP
- `app/`: proyek Android Studio Kotlin.
- `backend/server.js`: server perantara yang menghubungkan Robi ke OpenAI.
- `backend/README.md`: petunjuk konfigurasi backend.

## Batasan prototype
Float Island, Control Center, dan Floating Bubble masih berupa prototype UI.
