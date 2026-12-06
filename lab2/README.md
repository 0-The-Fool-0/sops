# Лабораторная работа 2 — сервисная архитектура

Проект переносит приложение `lab1` (ростер игроков) на отдельные веб-службы. Включены два варианта: WCF с REST (`WebHttpBinding`) и gRPC. Оба сервиса подключаются к PostgreSQL, в том числе удалённому, через переменную `DATABASE_URL`. Схема таблицы находится в `shared/schema.sql`.

## Функции

- список доступных позиций;
- выбор ростера с фильтрами `position`, `from`, `to`;
- изменение года рождения, города и штата/региона;
- проверка, что запись удовлетворяет текущим фильтрам до и после редактирования.

## WCF REST

`wcf-rest/` — проект для Windows и .NET Framework 4.8.1, размещаемый в IIS. Служба имеет REST-контракт с `WebHttpBinding`; REST URL и JSON-схемы описаны в [WCF-REST.md](wcf-rest/WCF-REST.md). Запуск: открыть `RosterWcf.sln` в Visual Studio, установить целевой пакет .NET Framework 4.8.1, назначить IIS Express и запустить. Endpoint: `/RosterService.svc`; операции: `GET /RosterService.svc/positions`, `GET /RosterService.svc/roster?...`, `PUT /RosterService.svc/roster/{id}`. Для пула IIS задайте `DATABASE_URL` с адресом PostgreSQL-сервера.

### WSDL и прокси

`WebHttpBinding` — REST/HTTP, не SOAP, поэтому REST endpoint сам по себе WSDL не публикует. Для задания в проект добавлен второй endpoint той же службы на `basicHttpBinding` с metadata publishing. Его WSDL доступен по `/RosterService.svc?wsdl`, proxy генерируется через `svcutil`; WSDL описывает только SOAP endpoint `/soap`, а REST контракт анализируется отдельно в `WCF-REST.md`.

## gRPC

`grpc/` — сервер на ASP.NET Core gRPC. Схема сообщений/методов — `Protos/roster.proto`, реализация — `Services/RosterGrpcService.cs`. На Windows с установленным .NET 8 SDK задайте `DATABASE_URL` и выполните `dotnet run`; сервер слушает `0.0.0.0:5080` по HTTP/2. Для смены порта задайте переменную `PORT`, для доступа из локальной сети откройте порт в брандмауэре. gRPC использует HTTP/2 и protobuf; это не REST и WSDL для него не создаётся. Вызывать методы можно gRPC-клиентом, сгенерированным из `.proto`.

## Удалённая БД и перенос данных

Сначала на удалённом PostgreSQL-сервере создайте базу `critters` и выполните `shared/schema.sql`. Пример строки подключения и настройки сервера приведены в [DATABASE.md](DATABASE.md). Учётные данные не хранятся в исходном коде.

При переносе Access-файла `CRITTERS.accdb` используйте PowerShell экспортёр и импорт в PostgreSQL командой `\copy` (инструкция в `DATABASE.md`). Приложение использует столбцы `playerid`, `jersey`, `fname`, `sname`, `position`, `birthday`, `weight`, `height`, `birthcity`, `birthstate`.

> В текущем контейнере установлен только .NET runtime без SDK, поэтому собрать проекты здесь нельзя. WCF также требует Windows/.NET Framework и IIS; gRPC проект рассчитан на .NET 8 SDK.
