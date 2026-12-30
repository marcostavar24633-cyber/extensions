# PROJECT MANAGER PRO — Android

Native Kotlin APK, separate from Chrome extension. Main activity requests overlay permission and opens a collapsed floating control. Green means automation running, red means stopped; never report running without an active verified session. Expand inline settings; collapse protects controls. Drag handle, size and opacity, local profiles, command presets, live interval and command edits, counters and optional vibration.

## Architecture
- Overlay service: TYPE_APPLICATION_OVERLAY, foreground notification with stop action, explicit user start, no automatic sending after process restart.
- Accessibility adapter: opt-in, supported foreground packages only, semantic nodes rather than coordinates; do not overwrite drafts or send while generating. One attempt per command; uncertain result pauses. Stop on service limits or confirmation requests. No bypass of security controls.
- Session engine: immutable snapshots, one in-flight submission, apply edits at next iteration, monotonic timer, explicit stop and lifecycle cleanup.
- Android does not expose a reliable list of all running apps; show supported installed apps and observed active session, not fabricated background status. Background apps and locked screen cannot be reliably controlled via accessibility.

## Acceptance
Test overlay permission denial/revocation, drag bounds, rotation, collapse, stop, process death, manual drafts, duplicate prevention, offline recovery and unsupported UI. APK build and physical device testing required before release.

## Обновление и подпись

### Первая настройка без загрузки файлов

Только для нового ключа. Если постоянная подпись уже использовалась, сохраните прежний метод. В личном менеджере паролей создайте и сохраните 64 случайных символа из латинских букв разного регистра и цифр. Используйте отдельную запись для AutoClick Pro. Эта строка позволяет восстановить закрытый ключ, поэтому храните защищённую резервную копию отдельно. Не используйте пароль от аккаунта или придуманную фразу.

Создайте [секрет Actions](https://github.com/marcostavar24633-cyber/extensions/settings/secrets/actions/new) с именем ANDROID_SIGNING_SEED. Вставьте случайную строку в Secret и сохраните её. Другие методы подписи одновременно не включайте. При следующем push с изменениями Android CI восстановит одинаковую пару P-256 и сертификат. Установка тестируется на Android 15. Если секрет отсутствует, временный ключ не используется для выпуска. При некорректном значении выпуск останавливается.

### Альтернативная настройка с офлайн-генератором

1. Если ключ уже существует, используйте его. Новый ключ несовместим с предыдущим сертификатом Android. Не удаляйте установленную версию без сохранения данных.
2. Для первого Release скачайте артефакт AutoClick-Signing-Setup из доверенной push-сборки, распакуйте и откройте AutoClick-Signing.html локально в Chrome. Не используйте сторонние онлайн-генераторы. Сохраните зашифрованную копию и пароль отдельно. Повторно выберите файл в генераторе для проверки и запишите SHA-256 сертификата.
3. Скопируйте значение в [новый Actions secret](https://github.com/marcostavar24633-cyber/extensions/settings/secrets/actions/new) с именем ANDROID_SIGNING_BUNDLE. Это закрытый ключ. Не отправляйте его в чат и не сохраняйте в Git, Issues, переменных или отчётах. Очистите историю буфера обмена.
4. Следующий push с изменениями Android в feature/autoclicker-safe-sessions создаст project-manager-pro-release. Запуски PR используют временные ключи. Автопубликация включена в signing/AUTOCLICK_PUBLISH_RELEASE. После успешных проверок подписанный APK публикуется как последний GitHub Release. Чтобы отключить публикацию, задайте значение false в файле или в [переменной Actions](https://github.com/marcostavar24633-cyber/extensions/settings/variables/actions) AUTOCLICK_PUBLISH_RELEASE. Непустая переменная имеет приоритет над файлом.
5. Сверьте SHA-256 сертификата через apksigner verify --print-certs. Если требуется восстановление, откройте тот же генератор, введите пароль и выберите сохранённую копию. Не создавайте другой ключ.

Поддерживается прежний набор Secrets RELEASE_KEYSTORE_BASE64, RELEASE_STORE_PASSWORD, RELEASE_KEY_ALIAS, RELEASE_KEY_PASSWORD и RELEASE_CERT_SHA256. Одновременно разрешён только один способ. CI сверяет сертификат с последним опубликованным APK, если он существует. При отсутствии постоянного ключа временная пара используется только на эмуляторе и Release не выгружается.

При ручной публикации после проверки подписанного артефакта разместите project-manager-pro-<versionCode>.apk в последнем стабильном GitHub Release этого репозитория. Приложение обращается к публичному API GitHub при запуске панели, сравнивает номер в имени, при ручном обновлении проверяет digest GitHub, пакет, версию и сертификат. Установка требует подтверждения Android. Закрытые репозитории и ответы без digest не поддерживаются.

CI проверяет замену более низкой версии той же debug-сборки с сохранением файла данных. Отдельно проверяйте переход с реального предыдущего APK и сохранение избранного. На Realme проверяйте смену окна, раскрытие панели, адресную строку в режиме редактирования, черновик, исчезновение индикатора генерации и смену вкладки. Если нет доверенного адреса Chrome, WebAPK доступен только для выбора. Для нативного приложения нужны assistant_message, assistant_response или assistant_message_text.

## Проверка завершения в Chrome

На Android 9+ приложение читает дерево доступности по порядку документа. Для продолжения нужны заголовки последней пары сообщений, точное совпадение команды и кнопка оценки ответа. Для ответа между опросами дополнительно проверяется прирост числа пользовательских сообщений на одно и совпадение двух наблюдений при очищенном поле. Если Chrome не передаёт заголовки или обрезает дерево, автоматизация может не распознать ответ. Стабильность проверяется 2 или 5 секунд. Изменение ответа во время интервала останавливает сессию. На Android 8 браузерный режим не получает признак заголовка, поэтому автоматическое продолжение недоступно.

## Одно касание в Chrome

В режиме «Авто» при наличии единственной доступной кнопки отправки служба проверяет её границы дважды и один раз касается центра через Android dispatchGesture. Положение не сохраняется. Если центр закрыт панелью или другим обнаруженным окном, касание отменяется. Если кнопки нет, сохраняется прежняя возможность отправки через явно объявленное действие редактора. После любой попытки повторная отправка запрещена. Во время касания не переключайте окна. Подтверждение Android не означает доставку сообщения.

## Настройка Android и Realme UI

Нажмите «Настроить всё», разрешите показ поверх других приложений и вернитесь назад. При первой настройке Realme, OPPO и OnePlus мастер предлагает сведения о приложении после попытки выдачи разрешения. В зависимости от прошивки Android может показать меню ⋮ только после попытки включить службу в специальных возможностях. Если включение заблокировано, внимательно проверьте источник APK и системное предупреждение. Приложение не изменяет защищённые настройки. При отказе мастер не открывает тот же экран повторно.

В разделе специальных возможностей выберите «Project Manager Pro — автоматизация». После возврата мастер проверит подключение и откроет панель. Вернуться к диагностике можно через «Настроить всё · разрешения» в панели. Это остановит текущую сессию. Диагностика различает системную экономию энергии и ограничения фоновой работы. Переключатели автозапуска производителя проверяются вручную.

Восстановление панели после перезагрузки и обновления включается отдельно. Android и прошивка могут ограничить фоновый запуск. При восстановлении не возобновляются отправки и не используется старый ID окна. Последнее приложение и параметры хранятся в overlay.

### Быстрые команды при остановленном цикле

Вернитесь в ранее привязанный чат и нажмите нужную кнопку. При красном «ПУСК» выполняется только выбранная команда или очередь. После последнего ответа плашка возвращается к «ПУСК», сохраняя счётчик. Во время выполнения «СТОП» отменяет очередь. В режиме «Вручную» отправка по-прежнему требует нажатия стрелки пользователем. На экране обновления, в другом приложении и при наличии черновика ввод блокируется.
