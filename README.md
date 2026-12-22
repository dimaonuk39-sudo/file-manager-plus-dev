# Файловый менеджер + (Dev Edition)

[![Android CI](https://github.com/PuskSoft/file-manager-plus-dev/actions/workflows/android.yml/badge.svg)](https://github.com/PuskSoft/file-manager-plus-dev/actions/workflows/android.yml)

**PuskSoft** — корпорация-разработчик. © 2026 PuskSoft. Лицензия MIT.

Продвинутый файловый менеджер для разработчиков на **Kotlin + Jetpack Compose + Material 3**.
Интерфейс полностью на русском языке. Дизайн главного экрана повторяет референс: тёмно-графитовый
TopAppBar `#1F1F1F`, оранжевая корона `#FFA000`, белый фон и сетка из 14 плиток с векторными иконками.

## Возможности

- **Главный экран**: 14 плиток (Основная память, SD-карта, Система, Загрузки, Фото, Аудио, Видео, Документы,
  Программы, Новые файлы, Облако, Удалённые следы, Доступ из сети, Корзина), реальные данные о занятом месте.
- **Проводник**: навигация по папкам, хлебные крошки, рекурсивный поиск, сортировка (имя/дата/размер/тип),
  создание папок и файлов, копирование, перемещение, переименование, удаление в корзину, буфер обмена.
- **Корзина**: восстановление по исходному пути, удаление навсегда, очистка корзины.
- **Редактор кода**: моноширинный шрифт, JSON / HTML / SH / JS / XML / TXT / Kotlin и др., счётчик строк,
  защита от выхода с несохранёнными изменениями.
- **Терминал**: `ls`, `cd`, `pwd`, `cat`, `mkdir`, `touch`, `rm`, `echo`, `whoami`, `curl`/`http`,
  `shizuku status|perm|exec`, `pm list packages`, `getprop`, `su -c`, история команд, быстрые кнопки.
- **HTTP/HTTPS-клиент** (OkHttp): GET/POST/PUT/DELETE/PATCH/HEAD, заголовки, тело, время ответа,
  статус, заголовки и тело ответа, сохранение ответа в `/sdcard/Download/`.
- **Удалённые подключения**: HTTP/HTTPS (веб-серверы, индексы каталогов, API), WebDAV, FTP, FTPS, SFTP,
  SMB/Samba, анонимный вход (Anonymous/Guest). Добавление, редактирование и удаление профилей;
  просмотр каталогов, скачивание в Download, загрузка, создание папок, переименование, удаление.
- **Shizuku SDK** (`dev.rikka.shizuku:api` + `provider`): статус службы, запрос разрешения,
  отображение UID 2000, выполнение команд через `Shizuku.newProcess`.
- **Настройки**: выдача доступа ко всем файлам, SAF-хранилище, пасхалка «Номер сборки» (7 быстрых нажатий
  с Toast-обратным отсчётом) и скрытые разделы:
  - **Для разработчиков**: показ скрытых/системных файлов, расширенное логирование HTTP и Shizuku, статус Shizuku.
  - **Root функции**: переключатель `su` с проверкой доступности, использование root для файловых операций
    и терминала, проверка `su -c id`, быстрый переход в `/system`, `/data`, `/data/local/tmp`, `/proc`, `/vendor`, `/etc`.
- **Хранение**: локальные файлы через `java.io.File` + `MANAGE_EXTERNAL_STORAGE`, SAF через `DocumentFile`,
  медиакатегории через `MediaStore`, настройки — в Jetpack DataStore.

## Разработчик

Проект развивается корпорацией **PuskSoft**. Copyright © 2026 PuskSoft, лицензия [MIT](LICENSE).

## Структура проекта

```
app/src/main/java/com/fmplus/dev/
├── App.kt                         # Application: репозитории, проброс настроек в Data-слой
├── MainActivity.kt                # Единая Activity с Compose
├── data/
│   ├── model/Models.kt            # FileItem, FileKind, SortMode, FileCategory, RemoteProfile, TrashItem, ...
│   ├── prefs/SettingsRepository.kt# DataStore: настройки и JSON-сериализация профилей
│   ├── file/FileRepository.kt     # Листинг, сортировка, поиск, категории, копирование/перемещение/удаление, root-fallback
│   ├── file/TrashRepository.kt    # Корзина (index.json + приватный каталог)
│   ├── net/HttpRepository.kt      # OkHttp: запросы, форматирование, сохранение в Download
│   ├── net/RemoteClient.kt        # HTTP/WebDAV, FTP/FTPS, SFTP, SMB клиенты
│   ├── root/RootManager.kt        # su: проверка доступности и выполнение команд
│   ├── shizuku/ShizukuManager.kt  # Shizuku: состояние, разрешение, выполнение команд
│   └── terminal/TerminalEngine.kt # Реализация команд терминала
└── ui/
    ├── AppNav.kt                  # Навигация (Navigation Compose) и боковое меню
    ├── theme/Theme.kt             # Цветовая схема Material 3 (графит/оранжевый/белый)
    ├── components/Common.kt       # FmTopBar, диалоги, иконки типов файлов
    └── screens/
        ├── HomeScreen.kt          # Главный экран (14 плиток)
        ├── ExplorerScreen.kt + ExplorerViewModel.kt
        ├── EditorScreen.kt        # Встроенный редактор
        ├── TrashScreen.kt + TrashViewModel
        ├── TerminalScreen.kt + TerminalViewModel
        ├── HttpClientScreen.kt + HttpViewModel
        ├── RemoteScreens.kt       # Профили + удалённый браузер
        ├── SettingsScreen.kt + SettingsViewModel
        └── SafScreen.kt + SafViewModel
```

Ресурсы:
- `res/drawable/ic_tile_*.xml` — 14 векторных иконок плиток главного экрана;
- `res/drawable/ic_crown.xml` — корона в TopAppBar;
- `res/drawable-xhdpi-v4/*.png`, `res/drawable-mdpi-v4/*.png` — дополнительные иконки файлов из архива `file_manager_plus_icons.zip`.

> Примечание: XML-файлы внутри `file_manager_plus_icons.zip` являются скомпилированным бинарным XML из APK
> и не могут использоваться как исходники ресурсов, поэтому они не копировались в `res/drawable`.

## Сборка

Требования: JDK 17, Android SDK Platform 33, Build-Tools 33.0.2.

```powershell
# Windows
.\gradlew.bat assembleDebug

# Linux / macOS
./gradlew assembleDebug
```

Готовый APK: `app/build/outputs/apk/debug/app-debug.apk`.

Альтернатива: открыть папку проекта в Android Studio (Giraffe / Hedgehog или новее) и запустить конфигурацию `app`.
В `local.properties` укажите путь к SDK (`sdk.dir=...`).

### Примечание о пути проекта

Если путь к папке содержит кириллицу (как `D:\Документ\...`), в `gradle.properties` включён
`android.overridePathCheck=true`. При странных ошибках сборки на Windows надёжнее переместить проект
в путь без кириллицы (например, `D:\projects\fmplus`).

## Права и доступ

- `MANAGE_EXTERNAL_STORAGE` — полноценный доступ к памяти; на Android 11+ выдаётся вручную:
  Настройки → «Разрешить доступ ко всем файлам» (или системные настройки).
- `READ/WRITE_EXTERNAL_STORAGE` — для Android 10 и ниже.
- `INTERNET` — HTTP-клиент, терминал (`curl`/`http`), удалённые подключения.
- SAF-хранилище работает без `MANAGE_EXTERNAL_STORAGE` через системный выбор папки.

## Shizuku

1. Установите приложение Shizuku и запустите службу (через ADB: `adb shell sh /sdcard/Android/data/moe.shizuku.privileged.api/start.sh` или через root).
2. Откройте «Настройки» → «Для разработчиков» (после 7 нажатий на «Номер сборки») → «Запросить разрешение».
3. В терминале: `shizuku status`, `shizuku exec pm list packages`.

## Root

Раздел «Root функции» доступен после разблокировки скрытых разделов. При включении переключателя
приложение проверяет `su -c id`. Команды терминала вне встроенных выполняются через `su`, если включён
пункт «Использовать root для файловых операций и терминала»; файловые операции (создание, удаление,
переименование, сохранение) получают fallback через `su` при нехватке прав.

## Архитектура

`UI (Compose) → ViewModel (StateFlow) → Data (репозитории и менеджеры)`. ViewModel не содержат
Android-контекстных зависимостей, кроме `AndroidViewModel` для доступа к `Application`; вся блокирующая
работа выполняется на `Dispatchers.IO`.

## Публикация на GitHub

Репозиторий уже инициализирован (`git init`, ветка `main`, первый коммит). Осталось создать удалённый
репозиторий и отправить код:

1. Создайте организацию **PuskSoft** на GitHub (если её ещё нет: аватар → Your organizations → New organization) —
   либо используйте личный аккаунт, тогда в ссылках ниже замените `PuskSoft` на свой логин.
2. Создайте в ней пустой публичный репозиторий `file-manager-plus-dev`
   (без README, .gitignore и лицензии — они уже есть в проекте).
3. Привяжите его и отправьте ветку:

```powershell
git remote add origin https://github.com/PuskSoft/file-manager-plus-dev.git
git push -u origin main
```

### CI и релизы

В проекте есть workflow `.github/workflows/android.yml`:

- при каждом push / pull request в `main` GitHub Actions собирает `app-debug.apk`
  и выкладывает его артефактом `file-manager-plus-debug` (вкладка **Actions** → последний запуск → Artifacts);
- при push тега вида `v*` дополнительно создаётся **GitHub Release** с прикреплённым APK:

```powershell
git tag v1.0.0
git push origin v1.0.0
```

### Что стоит добавить перед публикацией

- Release-подпись APK (сейчас собирается debug-сборка; для публикации в Google Play нужен release-keystore,
  его нельзя коммитить в репозиторий);
- скриншоты экранов в `docs/screenshots/` и вставку их в README;
- при желании — `gh` CLI для создания репозитория одной командой (`gh repo create file-manager-plus-dev --public --source=. --push`).

