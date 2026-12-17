# Архитектура Supernova и слоя Mods

Исходная точка: Supernova `v0.3.5` (35), ревизия `a358d1c`. Тег upstream указывает на ту же ревизию. Ниже описаны существующее устройство приложения и предварительно согласованные границы Mods.

## Сборка оригинала

- `settings.gradle.kts`: `:app` содержит приложение, `:baselineprofile` генерирует профиль производительности.
- `app/build.gradle.kts`: Kotlin, JVM 17, minSdk 28, targetSdk 36, compileSdk 37, View Binding. Зависимости централизованы в `gradle/libs.versions.toml`.
- `gradle/wrapper/gradle-wrapper.properties`: Gradle 9.7.1. `gradle/libs.versions.toml`: AGP 9.4.1. Upstream CI использует Temurin JDK 17 и устанавливает `platforms;android-37.0`. Для ветки AGP 9.4 версия SDK Build Tools по умолчанию — 36.0.0. Android 14 телефона соответствует API 34 и выше минимального API 28.
- `app/build.gradle.kts`: `:app:assembleDebug` даёт APK с подписью debug и ID `com.supernova.launcher.debug`. `:app:assembleRelease` использует R8 и сжатие ресурсов; без настроенного хранилища ключей результат не подписан. Release-упаковка в Git worktree блокируется; обычный checkout подходит.
- `app/src/main/AndroidManifest.xml`: `LauncherActivity` обслуживает домашний экран, `SettingsActivity` и `onboarding/OnboardingActivity` — отдельные экраны. Основная разметка — `app/src/main/res/layout/activity_launcher.xml`.

`.github/workflows/android.yml` (`Android checks`) запускается вручную, на PR или при push в `dev`. Он выполняет `:app:testDebugUnitTest`, `:app:lintDebug`, `:app:detekt` и через `.github/scripts/launcher-tests.sh` — `:app:connectedDebugAndroidTest` на одноразовом эмуляторе API 35. Среди инструментальных проверок есть `SmokeTest`, `LayoutEditTest`, `LauncherSystemTest` и `BackupFilesTest` в `app/src/androidTest/java/com/supernova/launcher/`. Текущий workflow выгружает только отчёты, поэтому APK из запуска скачать нельзя. Connected-тесты и генерацию baseline profile не запускаем на основном телефоне: они могут удалить лаунчер и его данные.

## Связи в приложении

Пути ниже относительно `app/src/main/java/com/supernova/launcher/`.

1. `SupernovaApp.kt` хранит `AppGraph.kt`: общие экземпляры каталога приложений, репозитория и настроек создаются по требованию.
2. `data/Store.kt`, `data/LauncherRepository.kt`, `data/LauncherPreferences.kt`: Preferences DataStore, модель рабочего стола в JSON, потоки данных.
3. `ui/LauncherViewModel.kt` объединяет модель, настройки и состояние приложений в `StateFlow<LauncherUiState>`. Экраны используют собственные ViewModel.
4. `LauncherActivity.kt` наблюдает за состоянием и связывает контроллеры поиска, ленты, списка приложений, виджетов и редактирования.

## Что уже можно расширять

| Область | Контракт и место подключения |
|---|---|
| Поиск | `search/SearchProvider.kt`, `search/SearchOrchestrator.kt`, списки в `ui/SearchController.kt` |
| Лента | `feed/CardSource.kt`, явное создание источников в `ui/FeedController.kt` |
| Жесты | `gesture/GestureAction.kt`, действия в `ui/ActionRunner.kt` |
| Настройки | `ui/settings/SettingsCatalogue.kt`, `ui/settings/SettingItem.kt` |
| Интеграции Android | `widget/SupernovaWidgetHost.kt`, `data/IconPackRepository.kt` |

Универсальная система программных плагинов при первичном осмотре не обнаружена. Открытые вопросы: границы доверия, совместимость версий, жизненный цикл, доступ к данным, отключение неисправной функции и стоимость изменений при обновлении оригинала.

## Согласованное направление Mods

- **Отдельный Kotlin-пакет `com.supernova.launcher.mods` внутри `:app`** (`app/src/main/java/com/supernova/launcher/mods/`). Связь с кодом оригинала сосредоточена в небольших адаптерах `mods.integration`. Отдельный Gradle-модуль, движок плагинов и универсальная шина событий для первого эксперимента не нужны.
- **Первый эксперимент — локальный GIF-виджет на назначенной домашней странице.** Кандидаты на точки подключения: `AppGraph.kt` для ленивой инициализации; `LauncherActivity.kt` для жизненного цикла, видимости и `onPageBound()`; `SettingsActivity.kt` для входа в настройки. Точный набор правок подтвердит прототип.
- Для GIF рассматриваем соседний слой страницы вне `WorkspaceCanvas`: исходный адаптер удаляет дочерние представления при повторной привязке, а контроллер перетаскивания обходит их как элементы. Системные виджеты остаются в штатном `AppWidgetHost`. При отключённых Mods дополнительные представления и фоновые задачи не запускаются.
- Локальные настройки храним отдельно от штатной модели. Для будущих параметров штатных элементов можно опираться на `LauncherItem.id`, учитывая отмену удаления, восстановление и смену раскладки. Номер страницы и `appWidgetId` не являются постоянными ключами. Формат общей резервной копии и JavaScript-совместимость пока открыты.
