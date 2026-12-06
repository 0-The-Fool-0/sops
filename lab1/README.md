# Roster Go + PostgreSQL

Структура проекта:

```text
roster-go/
├── main.go
├── go.mod
├── templates/
│   └── index.html
└── static/
    ├── app.js
    └── style.css
```

База PostgreSQL должна называться `critters`, таблица `roster` должна содержать поля:

- playerid
- jersey
- fname
- sname
- position
- birthday
- weight
- height
- birthcity
- birthstate

Запуск:

```powershell
go mod tidy
go run .
```

По умолчанию подключение:

```text
postgres://postgres:fool1111@localhost:5432/critters
```

Можно задать свой DSN:

```powershell
$env:DATABASE_URL="postgres://postgres:ПАРОЛЬ@localhost:5432/critters"
go run .
```

Приложение слушает `0.0.0.0:8080`, поэтому в локальной сети оно доступно по адресу:

```text
http://IP_НОУТБУКА:8080
```

Редактируются поля:
- год рождения;
- город рождения;
- штат/регион рождения.

При сохранении сервер сначала создаёт копию записи в памяти, проверяет её на соответствие исходным условиям фильтра, и только после успешной проверки выполняет UPDATE.
