# Подключение к удалённому PostgreSQL

## Стенд на Render

База `sops-lab2-critters` в регионе Frankfurt работает на PostgreSQL 16. На бесплатном тарифе срок действия заканчивается 13 января 2027 года. В таблице `roster` восстановлены 24 игрока из файла `CRITTERS.accdb`. Контрольные количества по позициям — C 5, D 8, G 3, LW 4, RW 4.

Скрипт `bash lab2/scripts/demo.sh --remote` читает одну строку Npgsql из `~/.config/sops-lab2/database-url` и передаёт её службам через `DATABASE_URL`. Пользователь `lab2_app` может читать таблицу и менять только `birthday`, `birthcity` и `birthstate`. При смене внешнего IP обновите разрешённый адрес в разделе Networking базы на Render. Для одного IPv4 используйте маску /32.

## Резервная копия на Linux

В каталоге `~/.local/share/sops-lab2` хранятся исходный экспорт `roster.csv`, снимок `critters.dump` и закрытый файл настроек `admin.env`. Для сохранения последующих правок выполните

```bash
(
  umask 077
  cd ~/.local/share/sops-lab2 || exit 1
  source admin.env
  pg_dump -Fc -O -x -t public.roster -f "critters-$(date +%F-%H%M%S).dump"
)
```

Для переноса в новую пустую БД настройте подключение к ней в `psql` и выполните `pg_restore --exit-on-error --no-owner --no-acl -d ИМЯ_НОВОЙ_БД ~/.local/share/sops-lab2/critters.dump`. Роли в снимок не входят. Выдайте пользователю службы права на чтение и изменение трёх полей, затем обновите файл `database-url`. Не публикуйте файлы с паролями.

## Общие настройки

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
