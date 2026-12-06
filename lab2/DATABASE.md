# Подключение к удалённому PostgreSQL

Службы используют ту же БД PostgreSQL `critters`, что и lab1. `DATABASE_URL` задаётся в окружении процесса; пароль не нужно помещать в исходный код или коммитить в репозиторий.

Пример формата:

```text
postgresql://USER:PASSWORD@DB_HOST:5432/critters?sslmode=require
```

В URI символы `@`, `:`, `/`, `#` и `%` в имени пользователя или пароле должны быть URL-кодированы. Можно задать обычную строку Npgsql: `Host=DB_HOST;Port=5432;Database=critters;Username=USER;Password=PASSWORD;SSL Mode=Require`.

## Подготовить БД

На сервере PostgreSQL создайте базу `critters`, пользователя приложения и таблицу из `shared/schema.sql`. Разрешите входящие подключения только с адреса машины, где работает веб-служба, через сетевой экран сервера и `pg_hba.conf`. Для удалённого соединения используйте TLS. В WCF переменную окружения задайте для пула IIS и перезапустите пул; в gRPC задайте её в PowerShell или в настройках службы ОС.

## Перенести Roster из Access

На Windows с установленным Access Database Engine (ACE OLEDB) можно выполнить готовый скрипт экспорта:

```powershell
.\scripts\export-access-roster.ps1 -DatabasePath "C:\path\CRITTERS.accdb" -OutputPath .\roster.csv
```

Скрипт читает Access-таблицу `Roster`, выбирает используемые приложением поля и записывает даты в ISO-формате. Затем на компьютере с `psql` и доступом к удалённой БД импортируйте CSV:

```text
psql "host=DB_HOST port=5432 dbname=critters user=USER sslmode=require" -c "\copy roster (playerid, jersey, fname, sname, position, birthday, weight, height, birthcity, birthstate) FROM 'roster.csv' WITH (FORMAT csv, HEADER true, ENCODING 'UTF8')"
```

Если ACE OLEDB не установлен, экспортируйте `Roster` в CSV через Access с указанными заголовками. Импортёр требует, чтобы столбец `playerid` содержал уникальные значения.
