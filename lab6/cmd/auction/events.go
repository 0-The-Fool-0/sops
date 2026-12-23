package main

import (
	"context"
	"database/sql"
	"encoding/json"
	"errors"
	"log"
	"time"

	"github.com/redis/go-redis/v9"
	"sops/auction/internal/platform"
)

// Closing a batch and recording the results is a single atomic SQL statement.
func (a api) expire() error {
	_, err := a.db.Exec(`WITH due AS (
		SELECT id FROM lots WHERE NOT closed AND ends_at<=clock_timestamp()
		ORDER BY ends_at LIMIT 100 FOR UPDATE SKIP LOCKED
	), finished AS (
		UPDATE lots SET closed=true WHERE id IN (SELECT id FROM due)
		RETURNING id,title,leader,price
	)
	INSERT INTO outbox(lot_id,kind,title,actor,price)
	SELECT id,'LotClosed',title,leader,price FROM finished`)
	return err
}

func publish(db *sql.DB, broker *redis.Client) {
	for {
		err := sendOne(db, broker)
		switch {
		case errors.Is(err, sql.ErrNoRows):
			time.Sleep(150 * time.Millisecond)
		case err != nil:
			log.Print("outbox: ", err)
			time.Sleep(time.Second)
		}
	}
}

func sendOne(db *sql.DB, broker *redis.Client) error {
	ctx, cancel := context.WithTimeout(context.Background(), 3*time.Second)
	defer cancel()
	tx, err := db.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer tx.Rollback()
	var e platform.Event
	err = tx.QueryRowContext(ctx, `SELECT id,lot_id,kind,title,actor,price,created_at
		FROM outbox ORDER BY id LIMIT 1 FOR UPDATE SKIP LOCKED`).
		Scan(&e.ID, &e.LotID, &e.Kind, &e.Title, &e.Actor, &e.Price, &e.At)
	if err != nil {
		return err
	}
	data, err := json.Marshal(e)
	if err != nil {
		return err
	}
	if err = broker.XAdd(ctx, &redis.XAddArgs{Stream: platform.Stream, Values: map[string]any{"data": data}}).Err(); err != nil {
		return err
	}
	if _, err = tx.ExecContext(ctx, "DELETE FROM outbox WHERE id=$1", e.ID); err != nil {
		return err
	}
	return tx.Commit()
}
