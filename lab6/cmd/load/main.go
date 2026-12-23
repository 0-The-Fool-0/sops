// Command load runs a closed-loop HTTP workload and prints one JSON record.
package main

import (
	"encoding/json"
	"flag"
	"fmt"
	"io"
	"math"
	"net/http"
	"os"
	"slices"
	"sync"
	"time"
)

type report struct {
	Start    time.Time      `json:"start"`
	Clients  int            `json:"clients"`
	Duration float64        `json:"seconds"`
	OK       int            `json:"ok"`
	Errors   int            `json:"errors"`
	RPS      float64        `json:"rps"`
	P50      float64        `json:"p50_ms"`
	P95      float64        `json:"p95_ms"`
	Replicas map[string]int `json:"replicas"`
}

func main() {
	url := flag.String("url", "http://127.0.0.1:15601/api/lots", "catalogue endpoint")
	clients := flag.Int("clients", 32, "concurrent clients")
	duration := flag.Duration("duration", 15*time.Second, "test interval")
	flag.Parse()
	if *clients <= 0 || *duration <= 0 {
		flag.Usage()
		os.Exit(2)
	}
	client := http.Client{Timeout: 5 * time.Second, Transport: &http.Transport{MaxIdleConnsPerHost: *clients}}
	var lock sync.Mutex
	var wg sync.WaitGroup
	var times []time.Duration
	r := report{Start: time.Now(), Clients: *clients, Replicas: map[string]int{}}
	for range *clients {
		wg.Add(1)
		go func() {
			defer wg.Done()
			for time.Since(r.Start) < *duration {
				start := time.Now()
				res, err := client.Get(*url)
				var replica string
				if err == nil {
					data, readErr := io.ReadAll(res.Body)
					res.Body.Close()
					if readErr == nil && res.StatusCode == 200 && len(data) > 0 && data[0] == '[' && json.Valid(data) {
						replica = res.Header.Get("X-Replica")
					}
				}
				elapsed := time.Since(start)
				lock.Lock()
				if replica == "" {
					r.Errors++
				} else {
					r.Replicas[replica]++
					times = append(times, elapsed)
				}
				lock.Unlock()
			}
		}()
	}
	wg.Wait()
	r.Duration = time.Since(r.Start).Seconds()
	r.OK = len(times)
	r.RPS = float64(r.OK) / r.Duration
	if r.OK > 0 {
		slices.Sort(times)
		percentile := func(p float64) float64 { return float64(times[int(math.Ceil(p*float64(r.OK)))-1]) / 1e6 }
		r.P50, r.P95 = percentile(.5), percentile(.95)
	}
	if err := json.NewEncoder(os.Stdout).Encode(r); err != nil {
		fmt.Fprintln(os.Stderr, err)
		os.Exit(1)
	}
	if r.Errors > 0 || r.OK == 0 {
		os.Exit(1)
	}
}
