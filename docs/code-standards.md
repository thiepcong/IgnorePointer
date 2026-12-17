# Code standards

- Kotlin official style; JVM 17; Gradle Kotlin DSL with `gradle/libs.versions.toml`.
- Lint config: `config/detekt/detekt.yml`, `config/spotless/spotless.gradle.kts` (not yet wired into the build).
- Manual DI in `di/AppGraph.kt`; state flows from `SettingsRepository`, mutations through `AppGraph.updateSettings`.
- `WindowManager` calls only in `OverlayController`, wrapped in `try/catch (IllegalStateException | BadTokenException)`; no other catch-alls.
- Bilingual strings (`values/` vi, `values-en/` en).
