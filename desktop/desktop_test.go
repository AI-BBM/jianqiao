package main

import (
	"context"
	"encoding/json"
	"fmt"
	"net/http"
	"net/http/httptest"
	"path/filepath"
	"strings"
	"testing"
	"time"
)

func TestParseRoomURLAndExeToken(t *testing.T) {
	const sampleTok = "0123456789abcdef01234567"

	base, tok := ParseRoomURL("https://chat.aibbm.cn/r/" + sampleTok)
	if base != "https://chat.aibbm.cn" || tok != sampleTok {
		t.Fatalf("unexpected parse: base=%q tok=%q", base, tok)
	}
	base2, tok2 := ParseRoomURL(sampleTok)
	if base2 != DefaultServerURL || tok2 != sampleTok {
		t.Fatalf("unexpected raw token parse: base=%q tok=%q", base2, tok2)
	}
	if got := ExtractTokenFromExeName(`C:\Users\alice\Downloads\jianqiao-` + sampleTok + `.exe`); got != sampleTok {
		t.Fatalf("expected exe token extracted, got %q", got)
	}
	if got := ExtractTokenFromExeName(`C:\Users\alice\Downloads\jianqiao-desktop.exe`); got != "" {
		t.Fatalf("expected empty token for generic exe name, got %q", got)
	}
}

func TestConfigLoadAndSave(t *testing.T) {
	cfgPath := filepath.Join(t.TempDir(), "config.json")
	def, existed := LoadConfig(cfgPath)
	if existed {
		t.Fatalf("expected missing config to report existed=false")
	}
	if def.ServerURL != DefaultServerURL || def.Mode != ModeRoom || def.IgnoreStaffName != "" {
		t.Fatalf("unexpected default config: %+v", def)
	}

	want := Config{
		Mode:            ModeAdmin,
		ServerURL:       "https://chat.example.com/",
		AdminPassword:   "test-secret",
		IgnoreStaffName: "Support",
		SoundEnabled:    false,
		AutoStart:       false,
	}
	if err := SaveConfig(cfgPath, want); err != nil {
		t.Fatalf("SaveConfig: %v", err)
	}
	got, existed := LoadConfig(cfgPath)
	if !existed {
		t.Fatalf("expected saved config to report existed=true")
	}
	if got.ServerURL != "https://chat.example.com" || got.Mode != ModeAdmin || got.IgnoreStaffName != "Support" || !got.IsReady() {
		t.Fatalf("unexpected loaded config: %+v", got)
	}
}

func TestBuildChimeWAV(t *testing.T) {
	wav := BuildChimeWAV()
	if len(wav) < 1000 || string(wav[0:4]) != "RIFF" || string(wav[8:12]) != "WAVE" {
		t.Fatalf("invalid WAV header: len=%d", len(wav))
	}
}

func TestListenerAdminModeSSE(t *testing.T) {
	const (
		adminPwd  = "desktop-test-pwd"
		roomToken = "0123456789abcdef01234567"
	)

	adminEvents := make(chan string, 4)
	connected := make(chan struct{}, 1)

	ts := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path != "/api/admin/events" {
			http.NotFound(w, r)
			return
		}
		if r.Header.Get("X-Admin-Password") != adminPwd {
			http.Error(w, "unauthorized", http.StatusUnauthorized)
			return
		}
		flusher, ok := w.(http.Flusher)
		if !ok {
			http.Error(w, "streaming unsupported", http.StatusInternalServerError)
			return
		}
		w.Header().Set("Content-Type", "text/event-stream")
		w.Header().Set("Cache-Control", "no-cache")
		w.WriteHeader(http.StatusOK)
		flusher.Flush()

		select {
		case connected <- struct{}{}:
		default:
		}

		for {
			select {
			case <-r.Context().Done():
				return
			case payload := <-adminEvents:
				_, _ = fmt.Fprintf(w, "data: %s\n\n", payload)
				flusher.Flush()
			}
		}
	}))
	defer ts.Close()

	gotCh := make(chan Notification, 4)
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()

	listener := NewListener(Config{}, func(n Notification) {
		gotCh <- n
	}, nil)
	listener.Restart(ctx, Config{
		Mode:            ModeAdmin,
		ServerURL:       ts.URL,
		AdminPassword:   adminPwd,
		IgnoreStaffName: "SupportStaff",
		SoundEnabled:    true,
	})
	defer listener.Stop()

	select {
	case <-connected:
	case <-time.After(2 * time.Second):
		t.Fatalf("timed out waiting for admin SSE connection")
	}

	// Self staff message should be suppressed
	selfEvent, _ := json.Marshal(map[string]any{
		"room_token": roomToken,
		"room_name":  "Demo Room",
		"workspace":  "demo-project",
		"message": map[string]any{
			"id":          101,
			"sender_role": "staff",
			"sender_name": "SupportStaff",
			"content":     "self message should be ignored",
		},
	})
	adminEvents <- string(selfEvent)

	// Customer message must trigger notification
	custEvent, _ := json.Marshal(map[string]any{
		"room_token": roomToken,
		"room_name":  "Demo Room",
		"workspace":  "demo-project",
		"message": map[string]any{
			"id":          102,
			"sender_role": "customer",
			"sender_name": "Alice",
			"content":     "Please share the report",
		},
	})
	adminEvents <- string(custEvent)

	select {
	case n := <-gotCh:
		if n.RoomName != "Demo Room" || n.SenderName != "Alice" || n.Body != "Please share the report" || n.MsgID != 102 {
			t.Fatalf("unexpected notification: %+v", n)
		}
	case <-time.After(3 * time.Second):
		t.Fatalf("timed out waiting for admin SSE notification")
	}
}

func TestListenerRoomModeSSE(t *testing.T) {
	const roomToken = "abcdef0123456789abcdef01"

	roomEvents := make(chan string, 4)
	connected := make(chan struct{}, 1)

	ts := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		switch r.URL.Path {
		case "/api/rooms/" + roomToken:
			_ = json.NewEncoder(w).Encode(map[string]any{
				"room": map[string]any{"name": "Project Alpha"},
			})
		case "/api/rooms/" + roomToken + "/messages":
			_ = json.NewEncoder(w).Encode(map[string]any{
				"messages": []map[string]any{{"id": 10}},
			})
		case "/api/rooms/" + roomToken + "/events":
			flusher := w.(http.Flusher)
			w.Header().Set("Content-Type", "text/event-stream")
			w.WriteHeader(http.StatusOK)
			flusher.Flush()
			select {
			case connected <- struct{}{}:
			default:
			}
			for {
				select {
				case <-r.Context().Done():
					return
				case payload := <-roomEvents:
					_, _ = fmt.Fprintf(w, "data: %s\n\n", payload)
					flusher.Flush()
				}
			}
		default:
			http.NotFound(w, r)
		}
	}))
	defer ts.Close()

	gotCh := make(chan Notification, 4)
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()

	listener := NewListener(Config{}, func(n Notification) {
		gotCh <- n
	}, nil)
	listener.Restart(ctx, Config{
		Mode:         ModeRoom,
		RoomURL:      ts.URL + "/r/" + roomToken,
		SoundEnabled: true,
	})
	defer listener.Stop()

	select {
	case <-connected:
	case <-time.After(2 * time.Second):
		t.Fatalf("timed out waiting for room SSE connection")
	}

	// Duplicate/older message (id <= 10) must be skipped
	oldMsg, _ := json.Marshal(map[string]any{
		"id":          10,
		"sender_role": "staff",
		"sender_name": "Bob",
		"content":     "already seen",
	})
	roomEvents <- string(oldMsg)

	// New attachment-only message must notify with attachment label
	newMsg, _ := json.Marshal(map[string]any{
		"id":              11,
		"sender_role":     "staff",
		"sender_name":     "Bob",
		"content":         "",
		"attachment_name": "spec.pdf",
	})
	roomEvents <- string(newMsg)

	select {
	case n := <-gotCh:
		if n.RoomName != "Project Alpha" || n.SenderName != "Bob" || n.Body != "[附件] spec.pdf" || n.MsgID != 11 {
			t.Fatalf("unexpected room notification: %+v", n)
		}
	case <-time.After(3 * time.Second):
		t.Fatalf("timed out waiting for room SSE notification")
	}
}

func TestDesktopBrandJianqiaoAndVersion(t *testing.T) {
	if Version != "1.3.0" {
		t.Fatalf("desktop Version = %q, want 1.3.0", Version)
	}
	if !strings.Contains(setupHTML, "<title>舰桥 · PC 托盘提醒设置</title>") || !strings.Contains(setupHTML, "<h1>舰桥 · PC 托盘提醒设置</h1>") {
		t.Fatalf("setupHTML missing 舰桥 branding")
	}
	if strings.Contains(setupHTML, "项目沟通室") {
		t.Fatalf("setupHTML still contains legacy brand string 项目沟通室")
	}
}
