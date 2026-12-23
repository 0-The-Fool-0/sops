package main

import (
	"embed"
	"io/fs"
	"log"
	"net/http"
	"net/http/httputil"
	"net/url"
	"os"
	"time"

	"sops/auction/internal/platform"
)

//go:embed static
var assets embed.FS

func proxy(key string) http.Handler {
	u, err := url.Parse(os.Getenv(key))
	if err != nil || u.Host == "" {
		log.Fatalf("invalid %s", key)
	}
	p := httputil.NewSingleHostReverseProxy(u)
	// A new upstream connection lets the Kubernetes Service balance each request.
	p.Transport = &http.Transport{DisableKeepAlives: true, ResponseHeaderTimeout: 10 * time.Second}
	p.ErrorHandler = func(w http.ResponseWriter, r *http.Request, err error) { platform.Failure(w, err) }
	return p
}

func main() {
	mux := http.NewServeMux()
	mux.Handle("/api/events", proxy("JOURNAL_URL"))
	mux.Handle("/api/", proxy("AUCTION_URL"))
	files, err := fs.Sub(assets, "static")
	if err != nil {
		log.Fatal(err)
	}
	mux.Handle("/", http.FileServer(http.FS(files)))
	platform.Serve(mux, nil)
}
