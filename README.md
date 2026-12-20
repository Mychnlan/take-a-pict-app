# Take a Pict

Remote shutter pribadi untuk Garmin Forerunner 165 dan 165 Music. Live view tetap tampil di aplikasi Kamera bawaan Android. App jam menampilkan satu tombol **Ambil Foto**, yang juga dapat ditekan dengan tombol START. Ponsel menggunakan Garmin Connect untuk menerima perintah.

## Instal di Android

1. Buka folder ini di Android Studio, dengan dukungan AGP 9.5 dan Android SDK API 36. Gunakan Gradle Wrapper bawaan proyek dan JDK bawaan Android Studio.
2. Hubungkan HP dan tekan **Run** untuk memasang build debug. Untuk memasang APK manual, jalankan `gradlew.bat :app:assembleDebug` dari terminal Windows di folder proyek dan salin `app/build/outputs/apk/debug/app-debug.apk` ke HP.
3. Pastikan Forerunner 165 sudah dipasangkan dan terhubung di Garmin Connect. Buka **Take a Pict** dan aktifkan layanannya melalui **Buka pengaturan Aksesibilitas**. Android dapat membatasi pengaktifan layanan aksesibilitas untuk APK yang dipasang manual. Jika pengaturan Android menampilkan opsi **Izinkan setelan terbatas** untuk Take a Pict, konfirmasi hanya untuk APK yang Anda bangun atau peroleh dari sumber yang Anda percayai. Pemasangan melalui Android Studio dan USB juga dapat digunakan.

## Instal di Garmin

1. Instal [Connect IQ SDK Manager](https://developer.garmin.com/connect-iq/sdk/) dan ekstensi **Monkey C** di VS Code. Dari SDK Manager, instal SDK stabil dan profil perangkat **Forerunner 165** atau **Forerunner 165 Music** sesuai model Anda.
2. Buka folder `garmin/` di VS Code. Jalankan **Monkey C: Generate a Developer Key** jika belum punya kunci pengembang. Simpan kunci secara lokal untuk build berikutnya.
3. Jalankan **Monkey C: Build for Device**. Pilih model jam Anda dan folder hasil build.
4. Sambungkan jam via USB, salin file `.prg` hasil build ke `GARMIN/APPS`, lalu lepas jam dengan aman. Buka **Take a Pict** dari daftar aplikasi jam.

## Pakai

1. Di HP, tekan **Mulai sesi dan buka Kamera**. Bila HP memiliki beberapa aplikasi kamera bawaan, pilih kamera yang akan dipakai. Biarkan kamera terbuka di **mode Foto** dengan layar HP menyala.
2. Tekan **Ambil Foto** pada jam. Status **Shutter ditekan** menunjukkan perintah klik diterima oleh Android. Periksa hasil foto di galeri HP.
3. Jika jam menampilkan **Kalibrasi di HP**, kembali ke Take a Pict dan pilih **Kalibrasi tombol shutter**. Kamera akan terbuka lagi. Sentuh persis pada tombol shutter di balik lapisan kalibrasi, lalu kembali ke Take a Pict dan mulai ulang sesi. Ulangi kalibrasi setelah perubahan orientasi atau tata letak tombol. Gunakan posisi kamera dan mode Foto yang sama agar koordinat cadangan menunjuk ke tombol yang benar.
4. Setelah selesai, tekan **Akhiri sesi** di Android.

Layanan aksesibilitas memakai label atau ID kontrol shutter bila tersedia, dan memakai titik kalibrasi hanya ketika aplikasi kamera yang dipilih sedang tampil. Live view, pemrosesan gambar, dan penyimpanan foto ditangani oleh kamera bawaan. Tidak ada server, penyimpanan foto di jam, atau publikasi ke toko aplikasi.

## Pemeriksaan di perangkat

- Tekan shutter saat kamera bawaan berada di layar dan pastikan muncul satu foto baru.
- Pindah ke aplikasi lain dan tekan shutter. Jam seharusnya meminta Anda membuka Kamera.
- Akhiri sesi dan tekan shutter. Tidak boleh ada foto baru.
- Jika pemetaan tombol otomatis gagal, ulangi pengujian setelah kalibrasi pada mode Foto.
