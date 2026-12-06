# Размещение WCF в IIS

Проект рассчитан на Windows, .NET Framework 4.8.1 и IIS. Создайте в IIS приложение с корнем в этой папке и включите поддержку ASP.NET 4.x/WCF HTTP Activation. Служба работает с удалённым PostgreSQL через переменную окружения `DATABASE_URL`. Перед запуском создайте базу и таблицу по инструкции в [../DATABASE.md](../DATABASE.md).

В `Web.config` настроены два endpoint одной службы: REST на `webHttpBinding` (корневой) и SOAP на `basicHttpBinding` по адресу `/soap`. SOAP endpoint добавлен для выполнения учебной части о WSDL и генерации proxy; бизнес-операции те же. REST доступен по `RosterService.svc/positions`, `RosterService.svc/roster`, `RosterService.svc/roster/{id}`.

Откройте `http://localhost/RosterService.svc?wsdl` для WSDL, а затем в Developer Command Prompt:

```text
svcutil.exe http://localhost/RosterService.svc?wsdl /out:RosterServiceProxy.cs
```

WSDL будет включать SOAP binding и SOAP endpoint `/RosterService.svc/soap`; он не описывает REST URI templates и JSON обмен. REST binding и вызовы разобраны в `WCF-REST.md`.
