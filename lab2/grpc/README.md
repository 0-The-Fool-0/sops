# Вариант 2: gRPC

Реализованы три RPC: `GetPositions`, `GetRoster`, `UpdatePlayer`. Контракт определён в `Protos/roster.proto`; сервер читает и обновляет строки PostgreSQL. Пустой год в фильтре передаётся как `0`, поскольку proto3 scalar-поля без optional по умолчанию равны нулю.

## Запуск

Нужен .NET 8 SDK. Из этой папки:

```powershell
$env:DATABASE_URL="Host=localhost;Port=5432;Database=critters;Username=USER;Password=PASSWORD"
dotnet restore
$env:PORT="5080"
dotnet run
```

Сервер слушает HTTP/2 на порту 5080. Для браузера запустите [отдельное приложение](../client/Program.cs) командой `dotnet run --project ../client -- --urls http://127.0.0.1:5081`.

Для проверки методов можно использовать grpcurl:

```text
grpcurl -plaintext localhost:5080 list
grpcurl -plaintext -d '{}' localhost:5080 roster.Roster/GetPositions
grpcurl -plaintext -d '{"position":"G","fromYear":1980,"toYear":2000}' localhost:5080 roster.Roster/GetRoster
```

Редактирование вызывает `roster.Roster/UpdatePlayer`; protobuf `UpdateRequest` содержит `playerId`, `birthYear`, `birthCity`, `birthState`, фильтр позиции и границы лет.

## Анализ gRPC

В `.proto` поле имеет стабильный числовой тег и тип, что даёт компактную бинарную сериализацию protobuf. Клиентский код генерируется из схемы для выбранного языка; в отличие от WCF REST, клиенту не нужно вручную собирать URL и JSON. gRPC использует HTTP/2 и RPC имена. WSDL здесь не применяется: описание сервиса — protobuf схема.
