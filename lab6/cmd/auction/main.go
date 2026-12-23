package main

import (
	"context"
	"database/sql"
	_ "embed"
	"encoding/json"
	"errors"
	"io"
	"log"
	"net/http"
	"strconv"
	"strings"
	"time"
	"unicode/utf8"

	"sops/auction/internal/platform"
)

//go:embed schema.sql
var schema string

type lot struct {
	ID          int64     `json:"id"`
	Title       string    `json:"title"`
	Description string    `json:"description"`
	Art         string    `json:"art"`
	Starting    int64     `json:"starting"`
	Step        int64     `json:"step"`
	Price       int64     `json:"price"`
	Leader      string    `json:"leader"`
	Bids        int       `json:"bids"`
	EndsAt      time.Time `json:"endsAt"`
	Closed      bool      `json:"closed"`
}

type proposal struct {
	Title       string `json:"title"`
	Description string `json:"description"`
	Art         string `json:"art"`
	Starting    int64  `json:"starting"`
	Step        int64  `json:"step"`
	Seconds     int    `json:"seconds"`
}

type bid struct {
	Bidder string `json:"bidder"`
	Amount int64  `json:"amount"`
}

type api struct{ db *sql.DB }

const fields = "id,title,description,art,starting,step,price,leader,bids,ends_at,closed"
const maxPrice = 1_000_000_000

func readLot(row interface{ Scan(...any) error }) (lot, error) {
	var l lot
	err := row.Scan(&l.ID, &l.Title, &l.Description, &l.Art, &l.Starting, &l.Step, &l.Price, &l.Leader, &l.Bids, &l.EndsAt, &l.Closed)
	return l, err
}

func decode(w http.ResponseWriter, r *http.Request, v any) bool {
	d := json.NewDecoder(http.MaxBytesReader(w, r.Body, 8192))
	d.DisallowUnknownFields()
	if d.Decode(v) != nil || d.Decode(&struct{}{}) != io.EOF {
		http.Error(w, "Неверный формат запроса", 400)
		return false
	}
	return true
}

func (a api) list(w http.ResponseWriter, r *http.Request) {
	rows, err := a.db.QueryContext(r.Context(), "SELECT "+fields+" FROM lots ORDER BY id DESC")
	if err != nil {
		platform.Failure(w, err)
		return
	}
	defer rows.Close()
	lots := []lot{}
	for rows.Next() {
		l, err := readLot(rows)
		if err != nil {
			platform.Failure(w, err)
			return
		}
		lots = append(lots, l)
	}
	if err := rows.Err(); err != nil {
		platform.Failure(w, err)
		return
	}
	platform.JSON(w, 200, lots)
}

// The domain change and its outgoing event have the same commit point.
func commit(ctx context.Context, tx *sql.Tx, l lot, kind string) error {
	_, err := tx.ExecContext(ctx, `INSERT INTO outbox(lot_id,kind,title,actor,price)
		VALUES ($1,$2,$3,$4,$5)`, l.ID, kind, l.Title, l.Leader, l.Price)
	if err != nil {
		return err
	}
	return tx.Commit()
}

func (p proposal) valid() bool {
	switch p.Art {
	case "camera", "record", "lamp", "watch", "box":
	default:
		return false
	}
	return p.Title != "" && utf8.RuneCountInString(p.Title) <= 80 && utf8.RuneCountInString(p.Description) <= 320 &&
		p.Starting > 0 && p.Starting < maxPrice && p.Step > 0 && p.Step <= maxPrice-p.Starting &&
		p.Seconds >= 10 && p.Seconds <= 604800
}

func (a api) create(w http.ResponseWriter, r *http.Request) {
	var p proposal
	if !decode(w, r, &p) {
		return
	}
	p.Title, p.Description = strings.TrimSpace(p.Title), strings.TrimSpace(p.Description)
	if p.Art == "" {
		p.Art = "box"
	}
	if !p.valid() {
		http.Error(w, "Проверьте название, цену, шаг и срок торгов", 400)
		return
	}
	ctx := r.Context()
	tx, err := a.db.BeginTx(ctx, nil)
	if err != nil {
		platform.Failure(w, err)
		return
	}
	defer tx.Rollback()
	l, err := readLot(tx.QueryRowContext(ctx, `INSERT INTO lots(title,description,art,starting,step,price,ends_at)
		VALUES ($1,$2,$3,$4,$5,$4,clock_timestamp()+$6*interval '1 second') RETURNING `+fields,
		p.Title, p.Description, p.Art, p.Starting, p.Step, p.Seconds))
	if err == nil {
		err = commit(ctx, tx, l, "LotCreated")
	}
	if err != nil {
		platform.Failure(w, err)
		return
	}
	platform.JSON(w, 201, l)
}

func (a api) change(w http.ResponseWriter, r *http.Request) {
	id, err := strconv.ParseInt(r.PathValue("id"), 10, 64)
	if err != nil || id < 1 {
		http.Error(w, "Неверный номер лота", 400)
		return
	}
	isBid := r.PathValue("action") == "bids"
	if !isBid && r.PathValue("action") != "close" {
		http.NotFound(w, r)
		return
	}
	var b bid
	if isBid {
		if !decode(w, r, &b) {
			return
		}
		b.Bidder = strings.TrimSpace(b.Bidder)
		if b.Bidder == "" || utf8.RuneCountInString(b.Bidder) > 40 || b.Amount < 1 || b.Amount > maxPrice {
			http.Error(w, "Укажите имя и сумму от 1 до 1 000 000 000 BYN", 400)
			return
		}
	}
	ctx := r.Context()
	tx, err := a.db.BeginTx(ctx, nil)
	if err != nil {
		platform.Failure(w, err)
		return
	}
	defer tx.Rollback()
	l, err := readLot(tx.QueryRowContext(ctx, "SELECT "+fields+" FROM lots WHERE id=$1 FOR UPDATE", id))
	if errors.Is(err, sql.ErrNoRows) {
		http.Error(w, "Лот не найден", 404)
		return
	}
	if err != nil {
		platform.Failure(w, err)
		return
	}
	if l.Closed {
		http.Error(w, "Торги уже завершены", 409)
		return
	}
	kind := "LotClosed"
	if isBid {
		if b.Amount < l.Price+l.Step {
			http.Error(w, "Минимальная ставка — "+strconv.FormatInt(l.Price+l.Step, 10)+" BYN", 409)
			return
		}
		// Use database time *after* acquiring the lock, including any wait.
		l, err = readLot(tx.QueryRowContext(ctx, `UPDATE lots SET price=$2,leader=$3,bids=bids+1
			WHERE id=$1 AND ends_at>clock_timestamp() RETURNING `+fields, id, b.Amount, b.Bidder))
		if errors.Is(err, sql.ErrNoRows) {
			http.Error(w, "Время торгов истекло", 409)
			return
		}
		if err == nil {
			_, err = tx.ExecContext(ctx, "INSERT INTO bids(lot_id,bidder,amount) VALUES($1,$2,$3)", id, b.Bidder, b.Amount)
		}
		kind = "BidPlaced"
	} else {
		l.Closed = true
		err = tx.QueryRowContext(ctx, "UPDATE lots SET closed=true,ends_at=clock_timestamp() WHERE id=$1 RETURNING ends_at", id).Scan(&l.EndsAt)
	}
	if err == nil {
		err = commit(ctx, tx, l, kind)
	}
	if err != nil {
		platform.Failure(w, err)
		return
	}
	platform.JSON(w, 200, l)
}

func main() {
	db := platform.Database(schema)
	a := api{db}
	mux := http.NewServeMux()
	mux.HandleFunc("GET /api/lots", a.list)
	mux.HandleFunc("POST /api/lots", a.create)
	mux.HandleFunc("POST /api/lots/{id}/{action}", a.change)
	go func() {
		for range time.Tick(500 * time.Millisecond) {
			if err := a.expire(); err != nil {
				log.Print(err)
			}
		}
	}()
	go publish(db, platform.Broker())
	platform.Serve(mux, db)
}
