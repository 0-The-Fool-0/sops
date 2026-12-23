package main

import (
	"context"
	"database/sql"
	"encoding/json"
	"errors"
	"fmt"
	"log"
	"net/http"
	"strconv"
	"strings"
	"time"

	"github.com/redis/go-redis/v9"
	"sops/auction/internal/platform"
)

const schema = `CREATE TABLE IF NOT EXISTS journal (
	id bigint PRIMARY KEY,
	lot_id bigint NOT NULL,
	payload jsonb NOT NULL
);
CREATE INDEX IF NOT EXISTS journal_by_lot ON journal (lot_id,id DESC);`

const group = "journal"

func consume(db *sql.DB, broker *redis.Client) error {
	ctx := context.Background()
	err := broker.XGroupCreateMkStream(ctx, platform.Stream, group, "0").Err()
	if err != nil && !strings.HasPrefix(err.Error(), "BUSYGROUP") {
		return err
	}
	// One durable consumer. Drain its unacknowledged messages before reading new ones.
	offset := "0"
	for {
		result, err := broker.XReadGroup(ctx, &redis.XReadGroupArgs{
			Group: group, Consumer: "writer", Streams: []string{platform.Stream, offset},
			Count: 32, Block: 2 * time.Second,
		}).Result()
		if err != nil && !errors.Is(err, redis.Nil) {
			return err
		}
		if len(result) == 0 || len(result[0].Messages) == 0 {
			offset = ">"
			continue
		}
		for _, message := range result[0].Messages {
			payload := fmt.Sprint(message.Values["data"])
			var event platform.Event
			if err := json.Unmarshal([]byte(payload), &event); err != nil {
				return err
			}
			// A crash after INSERT or a publisher retry must not duplicate an event.
			if _, err := db.Exec(`INSERT INTO journal(id,lot_id,payload)
				VALUES($1,$2,$3) ON CONFLICT(id) DO NOTHING`, event.ID, event.LotID, payload); err != nil {
				return err
			}
			if err := broker.XAck(ctx, platform.Stream, group, message.ID).Err(); err != nil {
				return err
			}
			if err := broker.XDel(ctx, platform.Stream, message.ID).Err(); err != nil {
				return err
			}
		}
	}
}

func main() {
	db := platform.Database(schema)
	broker := platform.Broker()
	go func() {
		for {
			log.Print("stream: ", consume(db, broker))
			time.Sleep(time.Second)
		}
	}()
	mux := http.NewServeMux()
	mux.HandleFunc("GET /api/events", func(w http.ResponseWriter, r *http.Request) {
		query := "SELECT payload FROM journal"
		var args []any
		if raw := r.URL.Query().Get("lot"); raw != "" {
			id, err := strconv.ParseInt(raw, 10, 64)
			if err != nil || id < 1 {
				http.Error(w, "Неверный номер лота", 400)
				return
			}
			query += " WHERE lot_id=$1"
			args = append(args, id)
		}
		rows, err := db.QueryContext(r.Context(), query+" ORDER BY id DESC LIMIT 100", args...)
		if err != nil {
			platform.Failure(w, err)
			return
		}
		defer rows.Close()
		events := []json.RawMessage{}
		for rows.Next() {
			var event []byte
			if err := rows.Scan(&event); err != nil {
				platform.Failure(w, err)
				return
			}
			events = append(events, event)
		}
		if err := rows.Err(); err != nil {
			platform.Failure(w, err)
			return
		}
		platform.JSON(w, 200, events)
	})
	platform.Serve(mux, db)
}
