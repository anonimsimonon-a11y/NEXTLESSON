# NextLesson

Android-виджет «следующий урок + ДЗ» для BilimClass (вторая смена, Asia/Almaty).

## Архитектура (без сервера, всё на телефоне)

Пакет `kz.nextlesson`:

- `data/bilim/` — `BilimClassService` (авторизация, расписание, ДЗ). Эндпоинты добавляются только после проверки на реальном аккаунте.
- `data/db/` — Room: кэш расписания и ДЗ.
- `data/auth/` — хранение токена (EncryptedSharedPreferences / Android Keystore). Пароль не хранится.
- `domain/` — чистая логика следующего урока и резервное расписание второй смены (покрывается unit-тестами).
- `sync/` — WorkManager: периодическая и ручная синхронизация, восстановление после перезагрузки.
- `widget/` — Jetpack Glance, стиль Dark Glass.
- `ui/` — Compose-экраны: главный, расписание, настройки.

## Сборка

Сборка идёт в GitHub Actions (`.github/workflows/build.yml`): после push в `main` APK появляется во вкладке Actions → артефакт `NextLesson-debug-apk`.

## Статус

Этап 2: каркас. Интеграция с BilimClass, логика и виджет — следующие этапы.
