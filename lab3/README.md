# Лабораторная № 3. Проведение торгов (тендеров)

`tender-web` показывает общий каталог и покупает доступ к методам `TenderService` по отдельности. `tender-service` сверяет токен с подтверждением в файловой H2. Пока контракт доверенного уведомления не получен, новые покупки не дают доступа к созданию и изменению тендеров.

## Сборка и запуск

Понадобятся JDK 17 и Maven. Из корня репозитория соберите оба приложения с существующими тестами:

```sh
mvn -f lab3/tender-service/pom.xml package
mvn -f lab3/tender-web/pom.xml package
```

Запустите приложения в двух терминалах из корня репозитория:

```sh
cd lab3/tender-service && java -jar target/tender-service-1.0.0.jar
```

```sh
cd lab3/tender-web && java -jar target/tender-web-1.0.0.jar
```

Откройте <http://localhost:8080>. По умолчанию веб-клиент обращается к прикладному сервису на порту 8081. База находится в `lab3/tender-service/data/`. Для живого показа предоставьте прикладному сервису доступный извне HTTPS-адрес, укажите его в `baseUrl` регистра и в переменной `TENDER_SERVICE_URL` локального веб-клиента перед запуском. Каждый процесс принимает свой `PORT`. Адреса общих сервисов по умолчанию уже настроены в [application.properties](tender-web/src/main/resources/application.properties) и переопределяются через `SERVICE_REGISTRY_URL` и `PAYMENT_SERVICE_URL`.

Для публикации на Render создайте Web Service из этого репозитория. Выберите Docker и задайте Root Directory `lab3/tender-service`. Порт приложение получает из `PORT`. После запуска откройте `/api/tenders` по выданному HTTPS-адресу. На бесплатном экземпляре файловая H2 теряет тендеры и подтверждения при перезапуске, переходе в спящий режим или повторном развёртывании. [Условия бесплатных экземпляров Render](https://render.com/docs/free)

## Однократная регистрация вручную

Откройте каталог и проверьте, зарегистрирован ли уже `TenderService`. Если запись отсутствует, откройте в Swagger операцию `POST /api/services`, нажмите **Try it out** и вставьте JSON ниже. Замените `https://tender.example.org` на публичный адрес своего сервиса. Цены 10 и 5 — пример в учебных единицах. Выполните запрос один раз. По спецификации ожидается HTTP 200 с карточкой сервиса. Схема авторизации для этой операции в OpenAPI не объявлена. Если сервер вернёт 401/403, запросите доступ у владельца регистра. [Swagger UI](https://service-registry-1fcp.onrender.com/swagger) · [OpenAPI](https://service-registry-1fcp.onrender.com/v3/api-docs)

```json
{
  "name": "TenderService",
  "baseUrl": "https://tender.example.org",
  "description": "Проведение торгов (тендеров)",
  "methods": [
    {
      "name": "createTender", "httpMethod": "POST", "path": "/api/tenders",
      "paid": true, "price": 10,
      "parameters": [
        {"name":"X-Payment-Token","type":"string","location":"header","required":true},
        {"name":"title","type":"string","location":"body","required":true},
        {"name":"organizer","type":"string","location":"body","required":true},
        {"name":"submissionDeadline","type":"date","location":"body","required":false},
        {"name":"status","type":"string","location":"body","required":true}
      ]
    },
    {
      "name": "updateTender", "httpMethod": "PUT", "path": "/api/tenders/{id}",
      "paid": true, "price": 5,
      "parameters": [
        {"name":"id","type":"integer","location":"path","required":true},
        {"name":"X-Payment-Token","type":"string","location":"header","required":true},
        {"name":"title","type":"string","location":"body","required":true},
        {"name":"organizer","type":"string","location":"body","required":true},
        {"name":"submissionDeadline","type":"date","location":"body","required":false},
        {"name":"status","type":"string","location":"body","required":true}
      ]
    }
  ]
}
```

## Оплата и подтверждение

Кнопка «Оплатить метод» вызывает `POST /api/payment/pay`. Фирма должна совпадать с полем «Организатор». Время в запросе задаётся от `T00:00:00` первого дня до `T23:59:59` последнего дня без смещения. Штатная страница оплаты проверяет HTTP-успех и поле JSON `success`, затем читает `token`. Веб-клиент сохраняет непустой токен только при HTTP 2xx и `success: true`. Ключ в серверной сессии включает фирму, сервис и метод. [Страница оплаты](https://payment-service-arvz.onrender.com/)

**Что нужно для callback.** У владельца оплаты нужен фрагмент кода отправки уведомления или спецификация, где видны источник базового URL, HTTP-метод и путь, заголовки, JSON, часовой пояс и границы оплаченного периода, а также ожидаемый успешный ответ. Для проверки подлинности нужна схема аутентификации отправителя либо документированный доверенный способ сверить токен, фирму, сервис, метод, период и статус оплаты. На публичной странице есть `GET /api/payment/check?token=…`, но она не документирует состав и смысл успешного ответа для такой сверки. В карточке AirTicketService описаны клиентские операции. Публичный обработчик уведомления в этой версии отключён. После согласования контракта обработчик должен передавать проверенное разрешение в `ConfirmedPaymentRecorder`. [Карточка AirTicketService](https://service-registry-1fcp.onrender.com/api/services/AirTicketService)

## Сценарий защиты

1. В новой сессии браузера нажмите «Загрузить каталог», раскройте сервис и покажите методы и аргументы.
2. Заполните «Новый тендер» и нажмите «Добавить». Без токена прикладной сервис вернёт 403.
3. После подключения доверенного callback и регистрации оплатите `createTender` на период, включающий сегодняшний день. Используйте ту же фирму. Дождитесь отдельного подтверждения в `tender-service` и добавьте тендер.
4. Измените название в таблице и нажмите «Сохранить». При доступе только на создание ожидается 403.
5. Отдельно оплатите `updateTender`, дождитесь подтверждения и сохраните изменение. Удалите строку без оплаты.

Первые два шага доступны сейчас. Локальный интеграционный тест проверяет шаги создания, изменения и удаления с подтверждениями, записанными через `ConfirmedPaymentRecorder`. Для проверки полной цепочки на Render нужны реальная доставка уведомления и успешные вызовы обоих платных методов.
