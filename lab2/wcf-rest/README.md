# Запуск WCF

Для демонстрации без IIS подходит [консольный хост](../wcf-host/Program.cs). Он запускает одну реализацию с REST на порту 8091 и SOAP на 8092. [Инструкция для обоих вариантов](../README.md).

## Windows и IIS

Установите .NET Framework 4.8.1, SDK .NET 8, компоненты IIS для ASP.NET 4.x, Static Content и WCF HTTP Activation. В PowerShell из корня проекта соберите сайт в пустую папку.

```powershell
.\lab2\scripts\prepare-iis.ps1 -SitePath C:\inetpub\Roster
```

В IIS добавьте приложение с псевдонимом Roster и этой физической папкой. Для пула выберите CLR v4.0, настройте [DATABASE_URL](../DATABASE.md) и перезапустите пул. Откройте `http://localhost/Roster/index.html`. В этой конфигурации страница вызывает REST напрямую на том же сайте. В [Web.config](Web.config) REST занимает корень службы, SOAP — путь `/soap`.

Метаданные доступны по `http://localhost/Roster/RosterService.svc?wsdl`. Для отдельного экспорта из IIS запустите в Developer PowerShell с установленным svcutil.exe:

```powershell
.\lab2\scripts\export-soap.ps1 -OutputDirectory .\export
```

Консольный стенд и сайт IIS имеют разные адреса. Готовые [WSDL](../soap/Roster.wsdl) и [SOAP-прокси](../soap/RosterProxy.cs) относятся к консольному стенду. Для проверки IIS используйте `dotnet run --project lab2/soap -- http://localhost/Roster/RosterService.svc/soap`.
