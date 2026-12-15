# Публикация Листа

Пакет `io.alex.listok` · Android 15+ · MIT · support@kirshmelev.ru

[Исходники](https://github.com/kirshmelev/Listok) · [Политика конфиденциальности](https://github.com/kirshmelev/Listok/blob/main/PRIVACY.md) · [Сборки](https://github.com/kirshmelev/Listok/actions)

## Сборка

Нужны JDK 21 в PATH, Python 3.10+, ANDROID_HOME, Android SDK Platform 37.2 и Build Tools 37.0.0. Для APK достаточно команды `python3 tools/build.py`. Она не требует сети. Версия SDK компилятора может отличаться от targetSdk 37.

Для AAB скачайте [bundletool 1.18.3](https://github.com/google/bundletool/releases/download/1.18.3/bundletool-all-1.18.3.jar) за пределы репозитория. Скрипт проверит SHA-256 перед запуском. Для проверки графики установите Pillow.

```sh
python3 tools/build.py --bundletool /path/to/bundletool-all-1.18.3.jar
python3 tools/store.py
```

Артефакты GitHub Actions в build/distribution содержат неподписанные сборки и контрольные суммы. Скачивайте сборку только с проверенного коммита. Подписывайте локально. Для APK используйте apksigner, для AAB используйте jarsigner. Не публикуйте ключи и пароли.

```sh
apksigner sign --ks /path/to/signing.jks --out Listok.apk build/Listok-unsigned.apk
apksigner verify --verbose Listok.apk
jarsigner -keystore /path/to/upload.jks -signedjar Listok.aab build/Listok-unsigned.aab upload
jarsigner -verify Listok.aab
```

Замените пути и псевдоним upload на свои. При смене канала установки Android принимает обновление поверх существующего приложения только при совместимой подписи. До первой загрузки в Play определите, нужна ли совместимость с APK, подписанными локально. Для такой совместимости настройте собственный ключ подписи приложения в Play App Signing. Ключ загрузки можно и желательно хранить отдельно.

## Google Play и другие магазины

1. Создайте карточку приложения. Рекомендуемая категория — книги и справочники. Проверьте владельца, регионы и условия распространения.
2. Загрузите подписанный AAB во внутреннее тестирование. В архиве play-metadata.zip лежат локализованные файлы Fastlane с названиями до 30 символов. Для магазинов с более длинным названием используйте исходный каталог fastlane/metadata/android.
3. Укажите адрес поддержки и ссылку на политику выше. Проверьте, что URL доступен без авторизации в регионах распространения. В приложении нет рекламы, входа, интернет-разрешения и автоматической отправки данных. Учтите действия пользователя при отправке файлов и обратной связи. Проверьте анкету Data safety по фактической версии и правилам магазина.
4. Заполните декларации разработчика, доступ к приложению, возрастную аудиторию и рейтинг. Выполните требования к тестированию для своего аккаунта. Решение о публикации принимает владелец.
5. Для магазинов с поддержкой APK используйте подписанный APK, локализованные тексты, графику и адрес поддержки. Проверьте требования конкретного каталога.

## F-Droid

Скопируйте io.alex.listok.yml в metadata/ своего форка [fdroiddata](https://gitlab.com/fdroid/fdroiddata). Это рецепт для отдельного репозитория, а не файл .fdroid.yml в корне приложения. Метаданные и изображения берутся из fastlane/metadata/android на теге. В среде сборки необходимы платформа 37.2 и Build Tools 37.0.0. Проверьте наличие пакетов в актуальном образе F-Droid.

```sh
fdroid rewritemeta io.alex.listok
fdroid lint io.alex.listok
fdroid build -v -l io.alex.listok
```

Сверьте изменения и отправьте merge request в fdroiddata по [руководству](https://f-droid.org/ru/docs/Submitting_to_F-Droid_Quick_Start_Guide/). При обычной сборке F-Droid использует собственную подпись. Передавать личный ключ не требуется.

## Следующая версия

Обновите versionName и versionCode в AndroidManifest.xml, резервную версию в Main.java, CHANGELOG.md, рецепт F-Droid и файлы changelogs/<versionCode>.txt для обеих локалей. Проверьте сборку основной ветки и создайте тег v<versionName>. При отправке тега в kirshmelev/Listok отдельное задание проверяет принадлежность коммита ветке main, подписывает APK и публикует его с SHA256SUMS в GitHub Releases. Используются секреты LISTOK_KEYSTORE_BASE64 и LISTOK_KEYSTORE_PASSWORD. В обычных сборках и pull request эти секреты не используются. Отпечаток сертификата проверяется до публикации. AAB для Play подписывается локально. Автоматической загрузки в магазины нет.
