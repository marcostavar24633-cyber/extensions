# Firefox Android — пилот выбора модели

Цель: проверить выбор модели внутри видимого DOM вместо системной плавающей панели Android. Это дополнительная сборка существующего Project Manager Pro, не новый репозиторий и не APK. Основной Android и desktop-манифест не меняются. Для телефона расширение устанавливается в Firefox отдельно штатным способом; для обычной установки нужен подписанный Mozilla XPI. Не отключать проверки подписи.

Пилот запускается только по явному действию пользователя на открытом чате ChatGPT с пустым редактором. Поддерживает точные варианты 6.2 Sol Instant и 6.2 Sol Medium/Средний при наличии однозначного видимого меню с двумя именованными элементами. Не отправляет сообщения, не читает историю, не использует API ChatGPT, не хранит данные, не имитирует системные жесты. При неизвестном ползунке, изменении страницы, перекрытии или отсутствии подтверждения — ручной выбор. Точная структура настоящего меню ещё не проверена на телефоне. Панель в DOM не зависит от Android overlay, но не гарантируется поверх модальных окон браузера/страницы.

## Сборка и проверка

Из PROJECT-MANAGER-PRO:
```sh
python3 firefox-android/build.py --output /tmp/pmp-firefox-pilot.zip
node firefox-android/tests/decision.test.cjs
node firefox-android/tests/model-picker.test.cjs
```
Тест требует Node.js, Playwright и Chromium; путь к Chromium можно задать CHROMIUM_PATH. Фикстура имитирует DOM, не обращается к реальному аккаунту. Проверка подписанного расширения Firefox Android и фактического меню ChatGPT — отдельный этап. Перед интеграцией с TOKEN OPTIMIZER сначала подтвердить настоящий интерфейс и независимую проверку модели; не автоматизировать отправку на этом этапе.


Android APK now also has a lightweight, opt-in WebView pilot with a native toolbar using the same model-picker source. See [Android browser pilot](../android/BROWSER_MODEL_PILOT.md). Neither target is accepted against the real ChatGPT menu yet.
