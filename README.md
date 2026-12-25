# DAM GBA

**DAM GBA** adalah aplikasi emulator **Game Boy Advance (GBA)** untuk Android yang dibangun sepenuhnya dengan **Kotlin** dan **Jetpack Compose** menggunakan arsitektur **MVVM**.

---

## Fitur Utama

- **Engine Emulator GBA Kustom (Pure Kotlin)**: Implementasi inti ARM7TDMI (mode ARM & Thumb), PPU grafis, APU audio, manajemen memori & DMA, BIOS HLE, serta dukungan *save state*.
- **Pustaka ROM Lokal**: Impor file ROM (`.gba` / `.zip`), pindai folder penyimpanan perangkat, pencarian judul, penanda favorit, dan demo bawaan (`DAM BOUNCE`).
- **Kontrol Sentuh Adaptif**: Virtual gamepad dengan *cross D-Pad* bergaya Game Boy klasik, tata letak responsif untuk mode **Portrait** dan **Landscape**, serta kontras warna otomatis (gamepad gelap di mode terang, terang di mode gelap).
- **Tema & Multibahasa**: Dukungan mode Terang / Gelap dan pilihan bahasa **English** serta **Bahasa Indonesia**.
- **Halaman Tentang**: Informasi aplikasi dengan tahun hak cipta otomatis dan kredit pengembang.

---

## Teknologi yang Digunakan

| Komponen | Teknologi / Versi |
| :--- | :--- |
| Bahasa Pemrograman | Kotlin `2.4.21` |
| UI Framework | Jetpack Compose (Compose BOM `2024.09.00`) & Material Design 3 |
| Arsitektur | MVVM (`ViewModel`, `StateFlow`, `collectAsStateWithLifecycle`) |
| Konkurensi | Kotlin Coroutines `1.10.2` (`core` & `android`) |
| Database Lokal | AndroidX Room `2.7.0` (`runtime`, `ktx`, `compiler` via KSP `2.3.14`) |
| Pemuatan Gambar | Coil Compose `2.7.0` |
| AndroidX & Lifecycle | Core KTX `1.18.0`, Activity Compose `1.10.1`, Lifecycle `2.8.7` |
| Build System | Gradle (Kotlin DSL) dengan Android Gradle Plugin `9.1.1` |
| SDK Android | `minSdk 24` (Android 7.0) · `targetSdk 36` · `compileSdk 36` |
| Pengujian | JUnit `4.13.2`, Robolectric `4.16.1`, Coroutines Test `1.10.2` |

---

## Struktur Proyek

```text
app/src/main/java/com/example/
├── MainActivity.kt             # Entry point aplikasi & navigasi antar layar
├── gba/                        # Engine emulator GBA (Pure Kotlin)
│   ├── Arm7TdmiCpu.kt          # Interpreter CPU ARM7TDMI (ARM & Thumb)
│   ├── GbaPpu.kt               # Render grafis 2D (PPU)
│   ├── GbaApu.kt               # Sintesis audio (APU)
│   ├── GbaMemory.kt            # Bus memori, DMA, timer, interupsi & SRAM
│   ├── GbaBiosHle.kt           # High-Level Emulation (HLE) BIOS
│   ├── GbaSystem.kt            # Orkestrasi frame loop & sistem emulator
│   ├── GbaSaveState.kt         # Serialisasi save state
│   ├── GbaHeader.kt            # Parser header kartrid ROM
│   ├── GbaButton.kt            # Pemetaan input tombol GBA
│   └── BuiltinDemoRom.kt       # ROM demo bawaan
├── data/                       # Persistensi data lokal (Room & Preferences)
│   ├── AppDatabase.kt
│   ├── RomDao.kt
│   ├── RomEntity.kt
│   ├── RomRepository.kt
│   └── EmulatorPreferences.kt
└── ui/                         # Lapisan antarmuka Jetpack Compose
    ├── MainViewModel.kt
    ├── components/
    │   └── VirtualGamepad.kt
    ├── screens/
    │   ├── LibraryScreen.kt
    │   ├── EmulatorScreen.kt
    │   ├── SettingsScreen.kt
    │   └── AboutScreen.kt
    └── theme/
        ├── Color.kt
        ├── Theme.kt
        └── Type.kt
```

---

## Cara Build APK

Proyek ini dapat dibuka di **Android Studio** atau dibuild lewat Gradle:

```bash
./gradlew assembleDebug
```

File APK debug akan dihasilkan di `app/build/outputs/apk/debug/app-debug.apk`.

---

## Kredit

Dikembangkan oleh **BANI ADAM** bersama **Asisten AI Gemini**.
