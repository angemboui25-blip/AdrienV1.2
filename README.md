# Adrien v1.2 — Android Studio (Kotlin / Jetpack Compose)

Base locale 100 % hors ligne, sans GitHub Actions ni CI/CD externe.

## Structure
- `data/business/` — Room uniquement (tâches, rappels, journal 7 j, dernier contexte « À reprendre ») et `BackupManager` (export/import manuel JSON & texte).
- `data/preferences/` — Jetpack DataStore + `Flow<ThemeProfile>` (thème, accent, heures calmes), strictement séparé du métier.
- `domain/DailyRemindersScheduler.kt` — rappels locaux hors ligne (`+15 min` / `+1 h`) et silence automatique nocturne.
- `ui/AdrienViewModel.kt` — expose deux `StateFlow` séparés (`themeProfile` et `businessState`).
- `ui/theme/AdrienTheme.kt` — thème Material 3 alimenté uniquement par `ThemeProfile`.
- `ui/screens/` — `HomeScreen` (3 actions rapides max, « À reprendre », progression), `RemindersScreen`, `JournalScreen` (30 s, report à demain, 7 jours), `BackupSettingsScreen` (SAF JSON/texte + `ThemeProfile`).
- `MainActivity.kt` — point d’entrée Compose.

## Ouverture
Ouvrir directement le dossier `android-v1.2/` dans Android Studio (JDK 17, compileSdk 35, minSdk 26). Aucun workflow GitHub Actions n’est requis.
