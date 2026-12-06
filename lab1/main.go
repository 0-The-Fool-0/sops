package main

import (
    "context"
    "encoding/json"
    "errors"
    "fmt"
    "html/template"
    "log"
    "net/http"
    "os"
    "strconv"
    "strings"
    "time"

    "github.com/jackc/pgx/v5/pgxpool"
)

type App struct {
    db   *pgxpool.Pool
    tmpl *template.Template
}

type Player struct {
    PlayerID   string    `json:"playerid"`
    Jersey     int       `json:"jersey"`
    FName      string    `json:"fname"`
    SName      string    `json:"sname"`
    Position   string    `json:"position"`
    Birthday   time.Time `json:"birthday"`
    Weight     int       `json:"weight"`
    Height     int       `json:"height"`
    BirthCity  string    `json:"birthcity"`
    BirthState string    `json:"birthstate"`
}

type Filters struct {
    Position string
    FromYear *int
    ToYear   *int
}

type UpdateRequest struct {
    BirthYear  int    `json:"birthYear"`
    BirthCity  string `json:"birthCity"`
    BirthState string `json:"birthState"`
    Position   string `json:"position"`
    FromYear   *int   `json:"fromYear"`
    ToYear     *int   `json:"toYear"`
}

func main() {
    dsn := os.Getenv("DATABASE_URL")
    if dsn == "" {
        dsn = "postgres://postgres:fool1111@localhost:5432/critters"
    }

    ctx := context.Background()

    db, err := pgxpool.New(ctx, dsn)
    if err != nil {
        log.Fatal("ошибка создания подключения к PostgreSQL: ", err)
    }
    defer db.Close()

    if err := db.Ping(ctx); err != nil {
        log.Fatal("PostgreSQL недоступен: ", err)
    }

    tmpl := template.Must(template.ParseFiles("templates/index.html"))
    app := &App{db: db, tmpl: tmpl}

    mux := http.NewServeMux()
    mux.HandleFunc("/", app.index)
    mux.Handle("/static/", http.StripPrefix("/static/", http.FileServer(http.Dir("static"))))
    mux.HandleFunc("/api/positions", app.positions)
    mux.HandleFunc("/api/roster", app.roster)
    mux.HandleFunc("/api/roster/", app.updatePlayer)

    addr := os.Getenv("LISTEN_ADDR")
    if addr == "" {
        addr = "0.0.0.0:8080"
    }

    log.Printf("Roster app listening on %s", addr)
    log.Printf("Open: http://localhost:8080")
    log.Printf("From LAN: http://<IP-НОУТБУКА>:8080")

    log.Fatal(http.ListenAndServe(addr, mux))
}

func (a *App) index(w http.ResponseWriter, r *http.Request) {
    if r.URL.Path != "/" {
        http.NotFound(w, r)
        return
    }

    if err := a.tmpl.Execute(w, nil); err != nil {
        http.Error(w, err.Error(), http.StatusInternalServerError)
    }
}

func (a *App) positions(w http.ResponseWriter, r *http.Request) {
    rows, err := a.db.Query(r.Context(), `
        SELECT DISTINCT position
        FROM roster
        WHERE position <> ''
        ORDER BY position
    `)
    if err != nil {
        http.Error(w, err.Error(), http.StatusInternalServerError)
        return
    }
    defer rows.Close()

    result := make([]string, 0)
    for rows.Next() {
        var position string
        if err := rows.Scan(&position); err != nil {
            http.Error(w, err.Error(), http.StatusInternalServerError)
            return
        }
        result = append(result, position)
    }

    if err := rows.Err(); err != nil {
        http.Error(w, err.Error(), http.StatusInternalServerError)
        return
    }

    writeJSON(w, http.StatusOK, result)
}

func parseFilters(r *http.Request) (Filters, error) {
    f := Filters{
        Position: strings.TrimSpace(r.URL.Query().Get("position")),
    }

    if s := strings.TrimSpace(r.URL.Query().Get("from")); s != "" {
        n, err := strconv.Atoi(s)
        if err != nil || n < 1800 || n > 2100 {
            return f, errors.New("некорректный год 'от'")
        }
        f.FromYear = &n
    }

    if s := strings.TrimSpace(r.URL.Query().Get("to")); s != "" {
        n, err := strconv.Atoi(s)
        if err != nil || n < 1800 || n > 2100 {
            return f, errors.New("некорректный год 'до'")
        }
        f.ToYear = &n
    }

    if f.FromYear != nil && f.ToYear != nil && *f.FromYear > *f.ToYear {
        return f, errors.New("год 'от' не может быть больше года 'до'")
    }

    return f, nil
}

func (a *App) roster(w http.ResponseWriter, r *http.Request) {
    f, err := parseFilters(r)
    if err != nil {
        http.Error(w, err.Error(), http.StatusBadRequest)
        return
    }

    conditions := []string{"TRUE"}
    args := make([]any, 0, 3)
    n := 1

    if f.Position != "" {
        conditions = append(conditions, fmt.Sprintf("position = $%d", n))
        args = append(args, f.Position)
        n++
    }

    if f.FromYear != nil {
        conditions = append(conditions, fmt.Sprintf("EXTRACT(YEAR FROM birthday)::int >= $%d", n))
        args = append(args, *f.FromYear)
        n++
    }

    if f.ToYear != nil {
        conditions = append(conditions, fmt.Sprintf("EXTRACT(YEAR FROM birthday)::int <= $%d", n))
        args = append(args, *f.ToYear)
        n++
    }

    query := `
        SELECT
            playerid,
            jersey,
            fname,
            sname,
            position,
            birthday,
            weight,
            height,
            birthcity,
            birthstate
        FROM roster
        WHERE ` + strings.Join(conditions, " AND ") + `
        ORDER BY playerid
    `

    rows, err := a.db.Query(r.Context(), query, args...)
    if err != nil {
        http.Error(w, err.Error(), http.StatusInternalServerError)
        return
    }
    defer rows.Close()

    result := make([]Player, 0)
    for rows.Next() {
        var p Player
        if err := rows.Scan(
            &p.PlayerID,
            &p.Jersey,
            &p.FName,
            &p.SName,
            &p.Position,
            &p.Birthday,
            &p.Weight,
            &p.Height,
            &p.BirthCity,
            &p.BirthState,
        ); err != nil {
            http.Error(w, err.Error(), http.StatusInternalServerError)
            return
        }
        result = append(result, p)
    }

    if err := rows.Err(); err != nil {
        http.Error(w, err.Error(), http.StatusInternalServerError)
        return
    }

    writeJSON(w, http.StatusOK, result)
}

func (a *App) updatePlayer(w http.ResponseWriter, r *http.Request) {
    if r.Method != http.MethodPut {
        http.Error(w, "метод не поддерживается", http.StatusMethodNotAllowed)
        return
    }

    id := strings.TrimPrefix(r.URL.Path, "/api/roster/")
    if id == "" || strings.Contains(id, "/") {
        http.Error(w, "неверный playerid", http.StatusBadRequest)
        return
    }

    var req UpdateRequest
    if err := json.NewDecoder(r.Body).Decode(&req); err != nil {
        http.Error(w, "неверный JSON", http.StatusBadRequest)
        return
    }

    if req.BirthYear < 1800 || req.BirthYear > 2100 {
        http.Error(w, "некорректный год рождения", http.StatusBadRequest)
        return
    }

    req.BirthCity = strings.TrimSpace(req.BirthCity)
    req.BirthState = strings.TrimSpace(req.BirthState)

    if req.BirthCity == "" {
        http.Error(w, "город рождения не может быть пустым", http.StatusBadRequest)
        return
    }

    if req.BirthState == "" {
        http.Error(w, "штат/регион рождения не может быть пустым", http.StatusBadRequest)
        return
    }

    if req.FromYear != nil && req.ToYear != nil && *req.FromYear > *req.ToYear {
        http.Error(w, "некорректный диапазон лет", http.StatusBadRequest)
        return
    }

    // 1. Загружаем исходную запись.
    var old Player
    err := a.db.QueryRow(
        r.Context(),
        `
        SELECT
            playerid,
            jersey,
            fname,
            sname,
            position,
            birthday,
            weight,
            height,
            birthcity,
            birthstate
        FROM roster
        WHERE playerid = $1
        `,
        id,
    ).Scan(
        &old.PlayerID,
        &old.Jersey,
        &old.FName,
        &old.SName,
        &old.Position,
        &old.Birthday,
        &old.Weight,
        &old.Height,
        &old.BirthCity,
        &old.BirthState,
    )

    if err != nil {
        http.Error(w, "запись не найдена", http.StatusNotFound)
        return
    }

    // 2. Проверяем, что исходная запись всё ещё входит в исходную выборку.
    if !matches(old, req.Position, req.FromYear, req.ToYear) {
        http.Error(w, "исходная запись больше не соответствует фильтру", http.StatusConflict)
        return
    }

    // 3. Создаём копию записи и применяем изменения только к ней.
    edited := old

    edited.Birthday = time.Date(
        req.BirthYear,
        old.Birthday.Month(),
        old.Birthday.Day(),
        0, 0, 0, 0,
        time.UTC,
    )
    edited.BirthCity = req.BirthCity
    edited.BirthState = req.BirthState

    // 4. Проверяем изменённую копию теми же условиями.
    if !matches(edited, req.Position, req.FromYear, req.ToYear) {
        http.Error(
            w,
            "изменения отменены: запись после редактирования не соответствует исходным условиям запроса",
            http.StatusUnprocessableEntity,
        )
        return
    }

    // 5. Только после проверки записываем изменения в БД.
    _, err = a.db.Exec(
        r.Context(),
        `
        UPDATE roster
        SET
            birthday = $1,
            birthcity = $2,
            birthstate = $3
        WHERE playerid = $4
        `,
        edited.Birthday,
        edited.BirthCity,
        edited.BirthState,
        edited.PlayerID,
    )
    if err != nil {
        http.Error(w, err.Error(), http.StatusInternalServerError)
        return
    }

    writeJSON(w, http.StatusOK, edited)
}

func matches(p Player, position string, from, to *int) bool {
    if position != "" && p.Position != position {
        return false
    }

    year := p.Birthday.Year()

    if from != nil && year < *from {
        return false
    }

    if to != nil && year > *to {
        return false
    }

    return true
}

func writeJSON(w http.ResponseWriter, status int, v any) {
    w.Header().Set("Content-Type", "application/json; charset=utf-8")
    w.WriteHeader(status)
    _ = json.NewEncoder(w).Encode(v)
}
