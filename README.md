# FloatLauncher — Prototype

Starter project Android sederhana untuk konsep FloatLauncher:
- Tampilan pill bergaya Dynamic Island (simulasi UI).
- Panel Control Center (kartu informasi).
- Bagian Floating Bubble Apps (masih placeholder UI).
- Kartu Robi AI (belum terhubung ke OpenAI).

## Membuka proyek
1. Ekstrak ZIP.
2. Buka folder `FloatLauncher` melalui Android Studio.
3. Tunggu Gradle Sync.
4. Jalankan ke emulator/perangkat.

## Catatan penting
Ini **prototype awal**, bukan update dari repository asli karena source code asli belum diberikan.
Tampilan pill, control center, dan bubble saat ini hanya simulasi UI; belum membaca notifikasi,
mengontrol toggle sistem, membuat overlay/jendela mengambang, atau menggantikan launcher bawaan.

Robi belum memanggil OpenAI. Untuk aplikasi yang akan dibagikan, jangan menaruh API key
langsung di APK. Gunakan backend/proxy yang aman. OpenAI API juga ditagih terpisah dari
langganan ChatGPT.

Proyek ini tidak menyertakan Gradle Wrapper; Android Studio dapat menggunakan instalasi Gradle
yang tersedia atau membuat wrapper saat konfigurasi proyek.
