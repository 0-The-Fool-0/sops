package main

import (
	"net/http/httptest"
	"strings"
	"testing"
)

func TestProposalLimits(t *testing.T) {
	valid := proposal{Title: strings.Repeat("Я", 80), Description: strings.Repeat("я", 320),
		Art: "box", Starting: maxPrice - 10, Step: 10, Seconds: 10}
	if !valid.valid() {
		t.Fatal("valid boundary values rejected")
	}
	for name, change := range map[string]func(*proposal){
		"title":                 func(p *proposal) { p.Title += "я" },
		"description":           func(p *proposal) { p.Description += "я" },
		"empty":                 func(p *proposal) { p.Title = "" },
		"art":                   func(p *proposal) { p.Art = "unknown" },
		"step":                  func(p *proposal) { p.Step = 0 },
		"price":                 func(p *proposal) { p.Starting = -1 },
		"minimum bid above cap": func(p *proposal) { p.Step = 11 },
		"short":                 func(p *proposal) { p.Seconds = 9 },
		"long":                  func(p *proposal) { p.Seconds = 604801 },
	} {
		t.Run(name, func(t *testing.T) {
			p := valid
			change(&p)
			if p.valid() {
				t.Fatal("invalid lot accepted")
			}
		})
	}
}

func TestInvalidBidBody(t *testing.T) {
	for _, body := range []string{
		`{"bidder":"Анна","amount":1.5}`, `{"bidder":"Анна","amount":100}{}`,
		`{"price":100}`, `{"bidder":"  ","amount":10}`, `{"bidder":"Анна","amount":-5}`,
		`{"bidder":"` + strings.Repeat("x", 9000) + `","amount":10}`,
	} {
		req := httptest.NewRequest("POST", "/api/lots/1/bids", strings.NewReader(body))
		req.SetPathValue("action", "bids")
		req.SetPathValue("id", "1")
		rec := httptest.NewRecorder()
		api{}.change(rec, req)
		if rec.Code != 400 {
			t.Errorf("got %d, expected HTTP 400", rec.Code)
		}
	}
}
