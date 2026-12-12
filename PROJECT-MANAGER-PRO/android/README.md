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

Для push в feature/autoclicker-safe-sessions настройте GitHub Actions Secrets RELEASE_KEYSTORE_BASE64, RELEASE_STORE_PASSWORD, RELEASE_KEY_ALIAS, RELEASE_KEY_PASSWORD и RELEASE_CERT_SHA256 (строчные hex без разделителей из apksigner verify --print-certs). Используйте постоянный защищённый ключ и храните резервную копию вне Git. Отпечаток сверяйте с первой доверенной версией. Не передавайте ключ в PR. APK_KEYSTORE_BASE64 относится к старой debug-сборке. Если сертификат установленной версии отличается, Android не поддерживает обычную установку поверх неё. Не удаляйте приложение без резервной копии данных.

После проверки подписанного артефакта опубликуйте project-manager-pro-<versionCode>.apk в последнем стабильном GitHub Release этого репозитория. Приложение обращается к публичному API GitHub при запуске панели, сравнивает номер в имени, при ручном обновлении проверяет digest GitHub, пакет, версию и сертификат. Установка требует подтверждения Android. Закрытые репозитории и ответы без digest не поддерживаются.

CI проверяет замену более низкой версии той же debug-сборки с сохранением файла данных. Отдельно проверяйте переход с реального предыдущего APK и сохранение избранного. На Realme проверяйте смену окна, раскрытие панели, адресную строку в режиме редактирования, черновик, исчезновение индикатора генерации и смену вкладки. Если нет доверенного адреса Chrome, WebAPK доступен только для выбора. Для нативного приложения нужны assistant_message, assistant_response или assistant_message_text.

## Проверка завершения в Chrome

На Android 9+ приложение читает дерево доступности по порядку документа. Для продолжения нужны заголовки последней пары сообщений, точное совпадение команды и кнопка оценки ответа. Для ответа между опросами дополнительно проверяется прирост числа пользовательских сообщений на одно и совпадение двух наблюдений при очищенном поле. Если Chrome не передаёт заголовки или обрезает дерево, автоматизация может не распознать ответ. Стабильность проверяется 2 или 5 секунд. Изменение ответа во время интервала останавливает сессию. На Android 8 браузерный режим не получает признак заголовка, поэтому автоматическое продолжение недоступно.

## Одно касание в Chrome

В режиме «Авто» при наличии единственной доступной кнопки отправки служба проверяет её границы дважды и один раз касается центра через Android dispatchGesture. Положение не сохраняется. Если центр закрыт панелью или другим обнаруженным окном, касание отменяется. Если кнопки нет, сохраняется прежняя возможность отправки через явно объявленное действие редактора. После любой попытки повторная отправка запрещена. Во время касания не переключайте окна. Подтверждение Android не означает доставку сообщения.

## Настройка Android и Realme UI

Нажмите «Настроить всё», разрешите показ поверх других приложений и вернитесь назад. При первой настройке Realme, OPPO и OnePlus мастер предлагает сведения о приложении после попытки выдачи разрешения. В зависимости от прошивки Android может показать меню ⋮ только после попытки включить службу в специальных возможностях. Если включение заблокировано, внимательно проверьте источник APK и системное предупреждение. Приложение не изменяет защищённые настройки. При отказе мастер не открывает тот же экран повторно.

В разделе специальных возможностей выберите «Project Manager Pro — автоматизация». После возврата мастер проверит подключение и откроет панель. Вернуться к диагностике можно через «Настроить всё · разрешения» в панели. Это остановит текущую сессию. Диагностика различает системную экономию энергии и ограничения фоновой работы. Переключатели автозапуска производителя проверяются вручную.

Восстановление панели после перезагрузки и обновления включается отдельно. Android и прошивка могут ограничить фоновый запуск. При восстановлении не возобновляются отправки и не используется старый ID окна. Последнее приложение и параметры хранятся в overlay.
