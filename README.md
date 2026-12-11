# Aura Hotel 1.0.4 — приложение «Гостиница»

Android-клиент на Kotlin и Jetpack Compose работает с [Hotel Booking Web Spring](https://github.com/AbdullaArzimurotov/Hotel-Booking-Web-Spring). Сайт и телефон используют одну схему `web_hotel` в PostgreSQL через Spring Boot. Мобильное API доступно по пути `/api/mobile/v1/`. Код действующего клиента находится в [aura](android/app/src/main/java/ru/arzimurotov/hotel/aura). Предыдущие реализации с Ktor и локальным каталогом для запуска Aura не нужны.

Гость выбирает даты и номер, добавляет услуги, оформляет бронирование, сохраняет PDF и просматривает историю. Оплата в приложении демонстрационная. Администратор управляет номерами и услугами, проверяет брони и клиентов. Сервер проверяет роль и доступность номера.

## Запуск на подготовленном ноутбуке

1. Установите Android Studio с SDK 36, Platform Tools и Docker Desktop. Откройте каталог `android`. Минимальная версия Android — 8.0 (API 26).
2. В соседнем проекте Spring подготовьте JAR, настройки подключения и схему PostgreSQL по инструкциям сервера. Для локального сценария нужен существующий контейнер `hotel-coursework-postgres-1` с базой `hotel_coursework` на порту 55432. Скрипт запуска не создаёт пустую базу и не восстанавливает резервную копию.
3. Подключите телефон по USB, разрешите отладку и выполните из корня проекта в PowerShell 7 команду `.\Start-Aura.ps1 -WebRoot 'D:\Projects\Hotel-Booking-Web-Spring'`, подставив свой путь. Если телефонов несколько, укажите `-PhoneSerial`. Проверьте ответ `http://127.0.0.1:8081/api/mobile/v1/health`.
4. Для телефона выберите в профиле режим USB. После переподключения повторите запуск или выполните `adb -s SERIAL reverse tcp:8081 tcp:8081`. Для стандартного эмулятора доступен адрес `10.0.2.2:8081`. Для удалённого сервера при сборке задайте `auraApiBase` с HTTPS и завершающим слешем.

## Сборка и проверка

Запускайте команды в каталоге `android`. При ошибке загрузки тестовых классов в Windows используйте путь без кириллицы для всей рабочей копии.

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
.\gradlew.bat :app:dokkaGeneratePublicationHtml
.\gradlew.bat :app:assembleRelease
```

Dokka создаёт `app/build/dokka/html/index.html`. Для подписи release нужен приватный файл свойств `auraSigningFile` либо локальный файл из настроек Gradle проекта. Обновляйте установленный APK только сборкой с той же подписью. Ключи, данные доступа и резервные копии храните вне Git.

[BookingRulesTest](android/app/src/test/java/ru/arzimurotov/hotel/aura/BookingRulesTest.kt) проверяет расчёты и ограничения заказа. Для [UI-тестов](android/app/src/androidTest/java/ru/arzimurotov/hotel/aura) используйте отдельный эмулятор. Сценарии AuraFlowTest меняют данные. Поднимите сервер с тестовой копией БД и направьте порт 8081 эмулятора на этот сервер через adb reverse. Запускайте класс с аргументами AndroidJUnitRunner `isolated=yes`, `guest`, `admin`, `pass` для временных пользователей с общим одноразовым паролем. Без флага изоляции эти сценарии пропускаются. Не используйте рабочие учётные записи.
