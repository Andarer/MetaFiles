# MetaFiles

**Нативный файловый менеджер Android · Meta ecosystem**

MetaFiles — touch-first файловый менеджер для Android. Основной интерфейс реализуется нативно на Kotlin и Jetpack Compose. WebView больше не используется как пользовательская оболочка.

## Текущий этап

- **v0.1–v0.7** — ранний SAF MVP, модели хранилищ, базовые операции и прототип двухпанельной навигации.
- **v0.8.0-native-preview** — первый переход от WebView к нативному Jetpack Compose UI.

## Что входит в native preview

- Нативный Material 3 интерфейс.
- Крупные touch-элементы и нижняя панель действий.
- Две независимо навигируемые панели с переключением между ними.
- Список реальных папок и файлов общего хранилища.
- Открытие файлов через Android Intent и установленные приложения.
- Выбор элемента долгим нажатием.
- Копирование и перемещение между панелями через существующий transfer engine.
- Проверка доступа к общему хранилищу и переход в системные настройки разрешений.
- Файловые операции выполняются в Dispatchers.IO.

## Известные ограничения preview

- На телефоне панели переключаются вкладками; одновременный split-view и drag-and-drop ещё не реализованы.
- Первый native slice работает с общим хранилищем через File API и MANAGE_EXTERNAL_STORAGE. Полноценная интеграция SAF и межпровайдерных операций остаётся следующим этапом.
- Нет очереди операций, отмены, фонового прогресса, пакетного выделения, создания/переименования/удаления через нативный интерфейс.
- Долгое нажатие выбирает один элемент; мультивыбор и контекстные жесты будут добавлены отдельно.
- Требуется ручная проверка на OPPO A74 / Android 13.

## Архитектура

- Kotlin + Jetpack Compose — пользовательский интерфейс.
- Material 3 — визуальная система.
- Kotlin storage layer — модели и операции с файлами.
- Android intents + FileProvider — открытие файлов внешними приложениями.
- WebView UI и HTML-оболочка не являются частью нового native shell.

## Сборка

Откройте каталог `android/` в Android Studio или используйте GitHub Actions.

Требования:
- JDK 17
- Android Gradle Plugin 8.2.2
- Gradle 8.2.1
- Android SDK 34
- Kotlin 1.9.22
- Jetpack Compose compiler 1.5.8

Workflow: **Actions → Android debug build**. Успешная сборка публикуется как artifact `MetaFiles-debug`.

## Пакет preview

Preview-сборки используют applicationId `com.meta.files.preview`, чтобы устанавливаться рядом с прежним пакетом `com.meta.files`. Это отдельная установка, она не обновляет старую версию и не переносит её данные.

## Структура

- `android/` — Android Studio project.
- `android/app/src/main/java/com/meta/files/MainActivity.kt` — нативный Compose UI.
- `android/app/src/main/java/com/meta/files/storage/` — модели, провайдеры и transfer engine.
- `prototype/` — HTML/SVG концепты для исследования UX, не runtime-интерфейс приложения.
- `docs/ROADMAP.md` — план развития.
- `docs/CHECKLIST.md` — критерии проверки.

Лицензия: MIT.
