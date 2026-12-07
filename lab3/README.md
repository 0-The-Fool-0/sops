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

Откройте <http://localhost:8080>. По умолчанию веб-клиент обращается к прикладному сервису на порту 8081. База находится в `lab3/tender-service/data/`. Каждый процесс принимает свой `PORT`. Адреса общих сервисов по умолчанию уже настроены в [application.properties](tender-web/src/main/resources/application.properties) и переопределяются через `SERVICE_REGISTRY_URL` и `PAYMENT_SERVICE_URL`.

Для показа с опубликованным `tender-service` запустите только веб-клиент из корня репозитория:

```sh
TENDER_SERVICE_URL=https://tender-service-0iux.onrender.com java -jar lab3/tender-web/target/tender-web-1.0.0.jar
```

В Render сервис использует Docker с Root Directory `lab3/tender-service` и получает порт из `PORT`. Публичный REST API возвращает список тендеров по адресу <https://tender-service-0iux.onrender.com/api/tenders>. На бесплатном экземпляре файловая H2 теряет тендеры и подтверждения при перезапуске, переходе в спящий режим или повторном развёртывании. [Условия бесплатных экземпляров Render](https://render.com/docs/free)

## Однократная регистрация вручную

Сервис зарегистрирован однократно. На `POST /api/services` регистр ответил `201 Created` и присвоил карточке ID 14. Стоимость создания — 10 учебных единиц, изменения — 5. Для защиты достаточно открыть существующую карточку. [TenderService в регистре](https://service-registry-1fcp.onrender.com/api/services/TenderService)

Ниже приведено отправленное тело запроса. Если каталог будет сброшен, сначала проверьте отсутствие карточки, затем один раз выполните `POST /api/services` с этим JSON через **Try it out**. [Swagger UI](https://service-registry-1fcp.onrender.com/swagger)

```json
{
  "name": "TenderService",
  "baseUrl": "https://tender-service-0iux.onrender.com",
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

**Как приходит уведомление.** PaymentService берёт `baseUrl` из карточки сервиса и отправляет `POST {baseUrl}/internal/payment-token`, `Content-Type: application/json`. Тело содержит `token`, `methodName`, `validFrom`, `validTo`. Даты имеют тип `LocalDateTime` без смещения. Отправитель считает успешным любой ответ 2xx. В уведомлении отсутствуют фирма и подпись. [Отправитель](https://github.com/tatttti/payment-service/blob/2493bac5317835673797bc7d3a9a67b67ec6d612/src/main/java/by/lab/payment_service/service/RegistryClient.java) · [Формат уведомления](https://github.com/tatttti/payment-service/blob/2493bac5317835673797bc7d3a9a67b67ec6d612/src/main/java/by/lab/payment_service/dto/PaymentDtos.java)

**Почему приём отключён.** Отправка выполняется внутри транзакции покупки. При ошибке доставки сервис возвращает клиенту `success: false` и токен, а транзакция всё равно сохраняет запись. Последующий `GET /api/payment/check?token=…` может вернуть эту запись с HTTP 200. В ней нет признака успешной доставки. Для включения приёма нужен согласованный с владельцем оплаты способ проверки, например подпись уведомления, которая охватывает токен, фирму, сервис, метод и период с явным часовым поясом. [Транзакция покупки](https://github.com/tatttti/payment-service/blob/2493bac5317835673797bc7d3a9a67b67ec6d612/src/main/java/by/lab/payment_service/service/PaymentService.java) · [Обработчик проверки](https://github.com/tatttti/payment-service/blob/2493bac5317835673797bc7d3a9a67b67ec6d612/src/main/java/by/lab/payment_service/api/PaymentController.java)

## Сценарий защиты

1. В новой сессии браузера нажмите «Загрузить каталог», раскройте сервис и покажите методы и аргументы.
2. Заполните «Новый тендер» и нажмите «Добавить». Без токена прикладной сервис вернёт 403.
3. После подключения доверенного callback оплатите `createTender` на период, включающий сегодняшний день. Используйте ту же фирму. Дождитесь отдельного подтверждения в `tender-service` и добавьте тендер.
4. Измените название в таблице и нажмите «Сохранить». При доступе только на создание ожидается 403.
5. Отдельно оплатите `updateTender`, дождитесь подтверждения и сохраните изменение. Удалите строку без оплаты.

Первые два шага доступны сейчас. Локальный интеграционный тест проверяет шаги создания, изменения и удаления с подтверждениями, записанными через `ConfirmedPaymentRecorder`. Для проверки полной цепочки на Render нужны реальная доставка уведомления и успешные вызовы обоих платных методов.
