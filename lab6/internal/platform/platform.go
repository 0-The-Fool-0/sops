// Package platform contains the HTTP and database setup shared by the services.
package platform

import (
	"context"
	"database/sql"
	"encoding/json"
	"errors"
	"log"
	"net/http"
	"os"
	"time"

	_ "github.com/lib/pq"
	"github.com/redis/go-redis/v9"
)

const Stream = "auction:events"

type Event struct {
	ID    int64     `json:"id"`
	LotID int64     `json:"lotId"`
	Kind  string    `json:"kind"`
	Title string    `json:"title"`
	Actor string    `json:"actor"`
	Price int64     `json:"price"`
	At    time.Time `json:"at"`
}

func Database(schema string) *sql.DB {
	db, err := sql.Open("postgres", os.Getenv("DATABASE_URL"))
	if err != nil {
		log.Fatal(err)
	}
	db.SetMaxOpenConns(12)
	db.SetMaxIdleConns(6)
	// On a cold cluster restart the pod can start before DNS and PostgreSQL.
	ctx, cancel := context.WithTimeout(context.Background(), 2*time.Minute)
	defer cancel()
	for {
		if err = db.PingContext(ctx); err == nil {
			break
		}
		if ctx.Err() != nil {
			log.Fatal(err)
		}
		log.Printf("waiting for postgres: %v", err)
		time.Sleep(2 * time.Second)
	}
	// One transaction serializes concurrent schema initialization by new pods.
	if _, err = db.Exec("BEGIN; SELECT pg_advisory_xact_lock(601); " + schema + " COMMIT;"); err != nil {
		log.Fatal(err)
	}
	return db
}

func Broker() *redis.Client {
	return redis.NewClient(&redis.Options{Addr: os.Getenv("REDIS_ADDR"), DialTimeout: time.Second, MaxRetries: -1})
}

func JSON(w http.ResponseWriter, code int, data any) {
	w.Header().Set("Content-Type", "application/json; charset=utf-8")
	w.WriteHeader(code)
	if err := json.NewEncoder(w).Encode(data); err != nil {
		log.Print(err)
	}
}

func Failure(w http.ResponseWriter, err error) {
	log.Print(err)
	http.Error(w, "Сервис временно недоступен", http.StatusServiceUnavailable)
}

func Serve(mux *http.ServeMux, db *sql.DB) {
	mux.HandleFunc("GET /health", func(w http.ResponseWriter, r *http.Request) {
		if db != nil {
			ctx, cancel := context.WithTimeout(r.Context(), time.Second)
			defer cancel()
			if err := db.PingContext(ctx); err != nil {
				Failure(w, err)
				return
			}
		}
		w.WriteHeader(http.StatusOK)
	})
	host, _ := os.Hostname()
	server := http.Server{Addr: ":8080", ReadHeaderTimeout: 5 * time.Second, ReadTimeout: 10 * time.Second,
		WriteTimeout: 15 * time.Second, IdleTimeout: 60 * time.Second,
		Handler: http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			if db != nil {
				w.Header().Set("X-Replica", host)
			} else {
				w.Header().Set("Cache-Control", "no-store")
			}
			mux.ServeHTTP(w, r)
		})}
	if err := server.ListenAndServe(); !errors.Is(err, http.ErrServerClosed) {
		log.Fatal(err)
	}
}
