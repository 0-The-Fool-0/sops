# WCF REST: контракт и анализ

## Endpoint

Endpoint объявлен в `Web.config`: `webHttpBinding` + `webHttp` behavior. У него нет SOAP envelope, операции вызываются обычными HTTP-запросами; JSON формируется DataContractJsonSerializer. Контракт в `Contracts.cs`:

| HTTP | URI | Результат |
|---|---|---|
| GET | `/RosterService.svc/positions` | JSON-массив строк |
| GET | `/RosterService.svc/roster?position=G&from=1980&to=2000` | JSON-массив игроков |
| PUT | `/RosterService.svc/roster/1003` | Игрок JSON; тело содержит `birthYear`, `birthCity`, `birthState`, `position`, `fromYear`, `toYear` |

Пример вызова:

```js
const response = await fetch('/RosterService.svc/roster?position=G&from=1980&to=2000');
const players = await response.json();
```

## WSDL и proxy-класс

У REST endpoint на `WebHttpBinding` файла WSDL нет. WSDL описывает SOAP операции, binding, XML-сообщения и адреса SOAP endpoint; REST операции здесь описаны атрибутами `WebGet`/`WebInvoke`, URI templates и JSON DTO. Таким образом, `?wsdl` не является описанием REST контракта. Аналогично `svcutil` / «Добавить ссылку на службу» строит WCF SOAP proxy по WSDL, но не генерирует стандартный proxy-класс для данного REST endpoint.

В REST-клиенте роль клиентского адаптера выполняют `fetch` + JSON сериализация. Его сгенерированного класса нет; пример выше вызывает метод напрямую. Это и есть существенное отличие от SOAP-прокси: клиент сам задаёт HTTP method, URI и JSON body.

## Метаданные SOAP

В проекте есть дополнительная конечная точка SOAP. На консольном стенде откройте [живой WSDL](http://localhost:8092/RosterService.svc?wsdl). [Сохранённый WSDL](../soap/Roster.wsdl) экспортирован через WsdlExporter из контракта IRosterService и BasicHttpBinding с включёнными схемами XSD. По нему создан [прокси](../soap/RosterProxy.cs) инструментом dotnet-svcutil 8.0.0. Адрес соответствует консольному хосту. [Разбор разделов и кода](../THEORY.md).
