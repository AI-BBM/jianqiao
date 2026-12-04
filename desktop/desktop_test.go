package main

import (
	"context"
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"net/http/httptest"
	"path/filepath"
	"strings"
	"sync"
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
	if Version != "2.3.0" {
		t.Fatalf("desktop Version = %q, want 2.3.0", Version)
	}
	if !strings.Contains(setupHTML, "<title>舰桥 · PC 托盘提醒设置</title>") || !strings.Contains(setupHTML, "<h1>舰桥 · PC 托盘提醒设置</h1>") {
		t.Fatalf("setupHTML missing 舰桥 branding")
	}
	if strings.Contains(setupHTML, "项目沟通室") {
		t.Fatalf("setupHTML still contains legacy brand string 项目沟通室")
	}
	if !strings.Contains(setupHTML, "手机号验证码登录") {
		t.Fatalf("setupHTML missing 手机号验证码登录 tab")
	}
	if !strings.Contains(setupHTML, "手机扫码登录") {
		t.Fatalf("setupHTML missing 手机扫码登录 tab")
	}
	if strings.Contains(setupHTML, "adminPwd") || strings.Contains(setupHTML, "管理后台密码") {
		t.Fatalf("setupHTML must not contain legacy admin password input")
	}
}

func TestConfigUserModeLoadSaveAndClear(t *testing.T) {
	cfgPath := filepath.Join(t.TempDir(), "config.json")
	want := Config{
		Mode:              ModeUser,
		ServerURL:         "https://chat.aibbm.cn/",
		UserSessionToken:  "usr_tok_123456",
		UserID:            "u_42",
		UserPhoneMasked:   "138****8000",
		UserNickname:      "张三",
		AdminSessionToken: "adm_tok_999",
		SoundEnabled:      true,
		AutoStart:         true,
	}
	if !want.IsReady() {
		t.Fatalf("expected ModeUser config with token to be ready")
	}
	if err := SaveConfig(cfgPath, want); err != nil {
		t.Fatalf("SaveConfig: %v", err)
	}
	got, existed := LoadConfig(cfgPath)
	if !existed {
		t.Fatalf("expected saved ModeUser config to exist")
	}
	if got.Mode != ModeUser || got.UserSessionToken != "usr_tok_123456" || got.UserID != "u_42" ||
		got.UserPhoneMasked != "138****8000" || got.UserNickname != "张三" || got.AdminSessionToken != "adm_tok_999" {
		t.Fatalf("unexpected loaded ModeUser config: %+v", got)
	}
	if got.DisplayUserIdentity() != "张三" {
		t.Fatalf("unexpected DisplayUserIdentity: %q", got.DisplayUserIdentity())
	}

	got.UserSessionToken = ""
	if got.IsReady() {
		t.Fatalf("expected ModeUser config without token not to be ready")
	}

	admOnlyToken := Config{
		Mode:              ModeAdmin,
		ServerURL:         "https://chat.aibbm.cn",
		AdminSessionToken: "adm_tok_only",
	}
	if !admOnlyToken.IsReady() {
		t.Fatalf("expected ModeAdmin config with AdminSessionToken to be ready")
	}
}

func TestSetupServerSmsProxyAndLogout(t *testing.T) {
	var logoutCalled bool
	var logoutSessionHeader string

	upstream := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json; charset=utf-8")
		switch r.URL.Path {
		case "/api/users/sms/send":
			var body struct {
				Phone string `json:"phone"`
			}
			_ = json.NewDecoder(r.Body).Decode(&body)
			if body.Phone == "13900000000" {
				w.WriteHeader(http.StatusTooManyRequests)
				_ = json.NewEncoder(w).Encode(map[string]any{
					"ok":          false,
					"code":        "SMS_COOLDOWN",
					"error":       "发送过于频繁，请 35 秒后重试",
					"retry_after": 35,
				})
				return
			}
			if !IsValidChinaMobile(body.Phone) {
				w.WriteHeader(http.StatusBadRequest)
				_ = json.NewEncoder(w).Encode(map[string]any{
					"ok":    false,
					"code":  "INVALID_PHONE",
					"error": "手机号格式不正确",
				})
				return
			}
			_ = json.NewEncoder(w).Encode(map[string]any{
				"ok":               true,
				"cooldown_seconds": 60,
				"expires_in":       300,
				"phone_masked":     "138****8000",
			})
		case "/api/users/sms/login":
			var body struct {
				Phone    string `json:"phone"`
				Code     string `json:"code"`
				Nickname string `json:"nickname"`
			}
			_ = json.NewDecoder(r.Body).Decode(&body)
			if body.Code != "123456" {
				w.WriteHeader(http.StatusUnauthorized)
				_ = json.NewEncoder(w).Encode(map[string]any{
					"ok":    false,
					"code":  "SMS_CODE_INVALID",
					"error": "验证码错误或已过期",
				})
				return
			}
			_ = json.NewEncoder(w).Encode(map[string]any{
				"ok":            true,
				"created":       false,
				"session_token": "usr_sess_proxy_ok",
				"user": map[string]any{
					"user_id":      "u_100",
					"phone_masked": "138****8000",
					"nickname":     body.Nickname,
				},
				"rooms": []any{},
			})
		case "/api/users/logout":
			logoutCalled = true
			logoutSessionHeader = r.Header.Get("X-User-Session")
			_ = json.NewEncoder(w).Encode(map[string]any{"ok": true})
		default:
			http.NotFound(w, r)
		}
	}))
	defer upstream.Close()

	var applied Config
	srv, err := StartSetupServer(DefaultConfig(), func(c Config) error {
		applied = c
		return nil
	})
	if err != nil {
		t.Fatalf("StartSetupServer: %v", err)
	}

	// 1. Send SMS success
	resp, err := http.Post(srv.URL()+"/api/sms/send", "application/json",
		strings.NewReader(fmt.Sprintf(`{"server_url":%q,"phone":"13800138000"}`, upstream.URL)))
	if err != nil {
		t.Fatalf("sms send proxy failed: %v", err)
	}
	var sendOut map[string]any
	_ = json.NewDecoder(resp.Body).Decode(&sendOut)
	_ = resp.Body.Close()
	if resp.StatusCode != http.StatusOK || sendOut["ok"] != true || sendOut["phone_masked"] != "138****8000" {
		t.Fatalf("unexpected sms send response: status=%d body=%v", resp.StatusCode, sendOut)
	}

	// 2. Send SMS 429 cooldown passthrough
	respCD, err := http.Post(srv.URL()+"/api/sms/send", "application/json",
		strings.NewReader(fmt.Sprintf(`{"server_url":%q,"phone":"13900000000"}`, upstream.URL)))
	if err != nil {
		t.Fatalf("sms cooldown proxy failed: %v", err)
	}
	var cdOut map[string]any
	_ = json.NewDecoder(respCD.Body).Decode(&cdOut)
	_ = respCD.Body.Close()
	if respCD.StatusCode != http.StatusTooManyRequests || cdOut["code"] != "SMS_COOLDOWN" || cdOut["retry_after"] != float64(35) {
		t.Fatalf("unexpected cooldown response: status=%d body=%v", respCD.StatusCode, cdOut)
	}

	// 3. SMS login invalid code -> 401
	respBad, err := http.Post(srv.URL()+"/api/sms/login", "application/json",
		strings.NewReader(fmt.Sprintf(`{"server_url":%q,"phone":"13800138000","code":"000000","nickname":"张三","sound_enabled":true,"auto_start":false}`, upstream.URL)))
	if err != nil {
		t.Fatalf("sms login bad code failed: %v", err)
	}
	_ = respBad.Body.Close()
	if respBad.StatusCode != http.StatusUnauthorized {
		t.Fatalf("expected 401 for wrong code, got %d", respBad.StatusCode)
	}

	// 4. SMS login success -> persists ModeUser and calls onApply
	respOk, err := http.Post(srv.URL()+"/api/sms/login", "application/json",
		strings.NewReader(fmt.Sprintf(`{"server_url":%q,"phone":"13800138000","code":"123456","nickname":"张三","sound_enabled":true,"auto_start":false}`, upstream.URL)))
	if err != nil {
		t.Fatalf("sms login ok failed: %v", err)
	}
	var loginOut map[string]any
	_ = json.NewDecoder(respOk.Body).Decode(&loginOut)
	_ = respOk.Body.Close()
	if respOk.StatusCode != http.StatusOK || loginOut["ok"] != true {
		t.Fatalf("unexpected sms login response: status=%d body=%v", respOk.StatusCode, loginOut)
	}
	if applied.Mode != ModeUser || applied.UserSessionToken != "usr_sess_proxy_ok" || applied.UserPhoneMasked != "138****8000" || applied.UserNickname != "张三" || applied.UserID != "u_100" {
		t.Fatalf("unexpected applied config after sms login: %+v", applied)
	}

	// 5. GET /api/config returns masked user info and does NOT leak raw token
	cfgResp, err := http.Get(srv.URL() + "/api/config")
	if err != nil {
		t.Fatalf("get config failed: %v", err)
	}
	var cfgView map[string]any
	_ = json.NewDecoder(cfgResp.Body).Decode(&cfgView)
	_ = cfgResp.Body.Close()
	if cfgView["mode"] != ModeUser || cfgView["has_user_session"] != true || cfgView["user_phone_masked"] != "138****8000" {
		t.Fatalf("unexpected /api/config response: %v", cfgView)
	}
	if _, leaked := cfgView["user_session_token"]; leaked {
		t.Fatalf("raw user_session_token must not be exposed by /api/config")
	}

	// 6. Logout clears session
	logoutResp, err := http.Post(srv.URL()+"/api/user/logout", "application/json", strings.NewReader("{}"))
	if err != nil {
		t.Fatalf("logout failed: %v", err)
	}
	_ = logoutResp.Body.Close()
	if logoutResp.StatusCode != http.StatusOK || !logoutCalled || logoutSessionHeader != "usr_sess_proxy_ok" {
		t.Fatalf("expected upstream logout with X-User-Session, got status=%d called=%v hdr=%q", logoutResp.StatusCode, logoutCalled, logoutSessionHeader)
	}
	if applied.UserSessionToken != "" || applied.IsReady() {
		t.Fatalf("expected user session cleared after logout: %+v", applied)
	}
}

func TestListenerUserModeSSEAndAuthExpired(t *testing.T) {
	const (
		userToken = "usr_live_sse_tok"
		roomToken = "11223344556677889900aabb"
	)

	userEvents := make(chan string, 4)
	connected := make(chan struct{}, 1)
	var gotHeader string

	ts := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path != "/api/users/events" {
			http.NotFound(w, r)
			return
		}
		gotHeader = r.Header.Get("X-User-Session")
		if gotHeader != userToken {
			http.Error(w, "unauthorized", http.StatusUnauthorized)
			return
		}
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
			case payload := <-userEvents:
				_, _ = fmt.Fprint(w, payload)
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
		Mode:             ModeUser,
		ServerURL:        ts.URL,
		UserSessionToken: userToken,
		UserID:           "u_self",
		UserPhoneMasked:  "138****8000",
		SoundEnabled:     true,
	})
	defer listener.Stop()

	select {
	case <-connected:
	case <-time.After(2 * time.Second):
		t.Fatalf("timed out waiting for user SSE connection")
	}

	// Self customer message must be suppressed
	selfEv, _ := json.Marshal(map[string]any{
		"room_token": roomToken,
		"room_name":  "客户项目群",
		"message": map[string]any{
			"id":          201,
			"sender_role": "customer",
			"sender_id":   "u_self",
			"sender_name": "张三",
			"content":     "我自己发的",
		},
	})
	userEvents <- "event: message\ndata: " + string(selfEv) + "\n\n"

	// event: read must NOT notify
	userEvents <- `event: read` + "\n" + `data: {"room_token":"` + roomToken + `","last_read_msg_id":201,"unread_count":0}` + "\n\n"

	// Staff reply must trigger notification
	staffEv, _ := json.Marshal(map[string]any{
		"room_token": roomToken,
		"room_name":  "客户项目群",
		"message": map[string]any{
			"id":          202,
			"sender_role": "staff",
			"sender_name": "小旭",
			"content":     "您的方案已更新",
		},
	})
	userEvents <- "event: message\ndata: " + string(staffEv) + "\n\n"

	select {
	case n := <-gotCh:
		if n.MsgID != 202 || n.RoomName != "客户项目群" || n.SenderName != "小旭" || n.Body != "您的方案已更新" || !strings.HasSuffix(n.TargetURL, "/r/"+roomToken) {
			t.Fatalf("unexpected user SSE notification: %+v", n)
		}
	case <-time.After(3 * time.Second):
		t.Fatalf("timed out waiting for user SSE notification")
	}

	// Verify 401 session expiry invokes onAuthExpired callback
	expiredCh := make(chan string, 1)
	listener2 := NewListener(Config{}, nil, func(ok bool, detail string) {
		if !ok && strings.Contains(detail, "过期") {
			select {
			case expiredCh <- detail:
			default:
			}
		}
	})
	authExpiredCalled := make(chan struct{}, 1)
	listener2.SetOnAuthExpired(func() {
		select {
		case authExpiredCalled <- struct{}{}:
		default:
		}
	})
	listener2.Restart(ctx, Config{
		Mode:             ModeUser,
		ServerURL:        ts.URL,
		UserSessionToken: "expired_token",
	})
	defer listener2.Stop()

	select {
	case <-authExpiredCalled:
	case <-time.After(2 * time.Second):
		t.Fatalf("expected onAuthExpired callback on 401")
	}
	select {
	case <-expiredCh:
	case <-time.After(2 * time.Second):
		t.Fatalf("expected expired status detail on 401")
	}
}

func TestSetupServerQrLoginAdminAndUser(t *testing.T) {
	fakePNG := []byte{0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3, 4}
	statusStep := 0
	currentRole := "admin"

	upstream := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		switch r.URL.Path {
		case "/api/auth/qr/create":
			w.Header().Set("Content-Type", "application/json")
			_ = json.NewEncoder(w).Encode(map[string]any{
				"ok":           true,
				"qr_id":        "qr_test_12345678",
				"poll_secret":  "sec_never_expose_to_browser",
				"qr_content":   "jianqiao://qr-login?id=qr_test_12345678",
				"qr_image_url": "/api/auth/qr/image?qr_id=qr_test_12345678&poll_secret=sec_never_expose_to_browser",
				"expires_in":   120,
			})
		case "/api/auth/qr/image":
			if r.URL.Query().Get("qr_id") != "qr_test_12345678" || r.URL.Query().Get("poll_secret") != "sec_never_expose_to_browser" {
				http.Error(w, "forbidden", http.StatusForbidden)
				return
			}
			w.Header().Set("Content-Type", "image/png")
			_, _ = w.Write(fakePNG)
		case "/api/auth/qr/status":
			if r.URL.Query().Get("poll_secret") != "sec_never_expose_to_browser" {
				http.Error(w, "forbidden", http.StatusForbidden)
				return
			}
			w.Header().Set("Content-Type", "application/json")
			statusStep++
			switch statusStep {
			case 1:
				_ = json.NewEncoder(w).Encode(map[string]any{"ok": true, "status": "pending", "expires_in": 115})
			case 2:
				_ = json.NewEncoder(w).Encode(map[string]any{"ok": true, "status": "scanned", "expires_in": 110, "role": currentRole, "display_name": "小旭"})
			default:
				if currentRole == "admin" {
					_ = json.NewEncoder(w).Encode(map[string]any{
						"ok":            true,
						"status":        "confirmed",
						"role":          "admin",
						"session_token": "adm_qr_secret_token_999",
						"staff_name":    "小旭",
					})
				} else {
					_ = json.NewEncoder(w).Encode(map[string]any{
						"ok":            true,
						"status":        "confirmed",
						"role":          "user",
						"session_token": "usr_qr_secret_token_888",
						"user": map[string]any{
							"user_id":      "u_qr_7",
							"phone_masked": "138****8000",
							"nickname":     "李四",
						},
					})
				}
			}
		default:
			http.NotFound(w, r)
		}
	}))
	defer upstream.Close()

	var applied Config
	srv, err := StartSetupServer(DefaultConfig(), func(c Config) error {
		applied = c
		return nil
	})
	if err != nil {
		t.Fatalf("StartSetupServer: %v", err)
	}

	// 1. Create QR
	createResp, err := http.Post(srv.URL()+"/api/qr/create", "application/json",
		strings.NewReader(fmt.Sprintf(`{"server_url":%q}`, upstream.URL)))
	if err != nil {
		t.Fatalf("qr create failed: %v", err)
	}
	createRaw, _ := io.ReadAll(createResp.Body)
	_ = createResp.Body.Close()
	if createResp.StatusCode != http.StatusOK {
		t.Fatalf("qr create status=%d body=%s", createResp.StatusCode, string(createRaw))
	}
	if strings.Contains(string(createRaw), "sec_never_expose_to_browser") {
		t.Fatalf("poll_secret must not be leaked to browser: %s", string(createRaw))
	}
	var createOut map[string]any
	_ = json.Unmarshal(createRaw, &createOut)
	qrID, _ := createOut["qr_id"].(string)
	imgPath, _ := createOut["qr_image_url"].(string)
	if qrID != "qr_test_12345678" || !strings.HasPrefix(imgPath, "/api/qr/image?") {
		t.Fatalf("unexpected qr create out: %v", createOut)
	}

	// 2. Fetch QR image PNG via proxy
	imgResp, err := http.Get(srv.URL() + imgPath)
	if err != nil {
		t.Fatalf("qr image proxy failed: %v", err)
	}
	imgBytes, _ := io.ReadAll(imgResp.Body)
	_ = imgResp.Body.Close()
	if imgResp.StatusCode != http.StatusOK || !strings.HasPrefix(imgResp.Header.Get("Content-Type"), "image/png") || len(imgBytes) != len(fakePNG) {
		t.Fatalf("unexpected qr image response: status=%d ct=%q len=%d", imgResp.StatusCode, imgResp.Header.Get("Content-Type"), len(imgBytes))
	}

	// 3. Poll pending -> scanned -> confirmed (admin)
	for _, wantStatus := range []string{"pending", "scanned", "confirmed"} {
		stResp, err := http.Get(srv.URL() + "/api/qr/status?qr_id=" + qrID + "&sound_enabled=true&auto_start=false")
		if err != nil {
			t.Fatalf("qr status failed: %v", err)
		}
		stRaw, _ := io.ReadAll(stResp.Body)
		_ = stResp.Body.Close()
		if strings.Contains(string(stRaw), "adm_qr_secret_token_999") || strings.Contains(string(stRaw), "session_token") {
			t.Fatalf("session_token must NEVER be leaked to browser: %s", string(stRaw))
		}
		var stOut map[string]any
		_ = json.Unmarshal(stRaw, &stOut)
		if stOut["status"] != wantStatus {
			t.Fatalf("expected status %q, got %v", wantStatus, stOut)
		}
	}
	if applied.Mode != ModeAdmin || applied.AdminSessionToken != "adm_qr_secret_token_999" || applied.AdminStaffName != "小旭" || !applied.IsReady() {
		t.Fatalf("unexpected applied admin QR config: %+v", applied)
	}

	// 4. Repeat QR flow for role == "user"
	currentRole = "user"
	statusStep = 2 // next poll goes straight to confirmed
	createResp2, err := http.Post(srv.URL()+"/api/qr/create", "application/json",
		strings.NewReader(fmt.Sprintf(`{"server_url":%q}`, upstream.URL)))
	if err != nil {
		t.Fatalf("qr create user failed: %v", err)
	}
	_ = createResp2.Body.Close()
	stResp2, err := http.Get(srv.URL() + "/api/qr/status?qr_id=" + qrID + "&sound_enabled=true&auto_start=true")
	if err != nil {
		t.Fatalf("qr status user failed: %v", err)
	}
	stRaw2, _ := io.ReadAll(stResp2.Body)
	_ = stResp2.Body.Close()
	if strings.Contains(string(stRaw2), "usr_qr_secret_token_888") || strings.Contains(string(stRaw2), "session_token") {
		t.Fatalf("user session_token must NEVER be leaked to browser: %s", string(stRaw2))
	}
	if applied.Mode != ModeUser || applied.UserSessionToken != "usr_qr_secret_token_888" || applied.UserPhoneMasked != "138****8000" || applied.UserNickname != "李四" || applied.UserID != "u_qr_7" {
		t.Fatalf("unexpected applied user QR config: %+v", applied)
	}
}

func TestListenerAdminModeXAdminSessionAndExpired(t *testing.T) {
	const (
		adminToken = "adm_qr_sse_tok"
		roomToken  = "aabbccddeeff001122334455"
	)

	adminEvents := make(chan string, 4)
	connected := make(chan struct{}, 1)

	ts := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path != "/api/admin/events" {
			http.NotFound(w, r)
			return
		}
		if r.Header.Get("X-Admin-Session") != adminToken {
			http.Error(w, "unauthorized", http.StatusUnauthorized)
			return
		}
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
			case payload := <-adminEvents:
				_, _ = fmt.Fprint(w, payload)
				flusher.Flush()
			}
		}
	}))
	defer ts.Close()

	gotCh := make(chan Notification, 2)
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()

	listener := NewListener(Config{}, func(n Notification) {
		gotCh <- n
	}, nil)
	listener.Restart(ctx, Config{
		Mode:              ModeAdmin,
		ServerURL:         ts.URL,
		AdminSessionToken: adminToken,
		AdminStaffName:    "小旭",
	})
	defer listener.Stop()

	select {
	case <-connected:
	case <-time.After(2 * time.Second):
		t.Fatalf("timed out waiting for admin X-Admin-Session SSE connection")
	}

	ev, _ := json.Marshal(map[string]any{
		"room_token": roomToken,
		"room_name":  "扫码管理员测试群",
		"message": map[string]any{
			"id":          301,
			"sender_role": "customer",
			"sender_name": "客户甲",
			"content":     "收到扫码登录测试消息",
		},
	})
	adminEvents <- "event: message\ndata: " + string(ev) + "\n\n"

	select {
	case n := <-gotCh:
		if n.MsgID != 301 || n.RoomName != "扫码管理员测试群" {
			t.Fatalf("unexpected admin X-Admin-Session notification: %+v", n)
		}
	case <-time.After(3 * time.Second):
		t.Fatalf("timed out waiting for admin X-Admin-Session notification")
	}

	// Verify 401 with expired AdminSessionToken triggers onAuthExpired
	expiredCalled := make(chan struct{}, 1)
	l2 := NewListener(Config{}, nil, nil)
	l2.SetOnAuthExpired(func() {
		select {
		case expiredCalled <- struct{}{}:
		default:
		}
	})
	l2.Restart(ctx, Config{
		Mode:              ModeAdmin,
		ServerURL:         ts.URL,
		AdminSessionToken: "expired_adm_tok",
	})
	defer l2.Stop()

	select {
	case <-expiredCalled:
	case <-time.After(2 * time.Second):
		t.Fatalf("expected onAuthExpired callback for expired admin session token")
	}
}

func TestSetupServerSmsLoginAdminRoleAndSessionIsolation(t *testing.T) {
	upstream := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json; charset=utf-8")
		if r.URL.Path != "/api/users/sms/login" {
			http.NotFound(w, r)
			return
		}
		var body struct {
			Phone string `json:"phone"`
			Code  string `json:"code"`
		}
		_ = json.NewDecoder(r.Body).Decode(&body)
		if body.Phone == "15000002747" && body.Code == "654321" {
			_ = json.NewEncoder(w).Encode(map[string]any{
				"ok":            true,
				"role":          "admin",
				"session_token": "adm_sms_secret_tok_210",
				"staff_name":    "小旭",
				"phone_masked":  "150****2747",
			})
			return
		}
		_ = json.NewEncoder(w).Encode(map[string]any{
			"ok":            true,
			"role":          "user",
			"created":       false,
			"session_token": "usr_sms_secret_tok_210",
			"user": map[string]any{
				"user_id":      "u_210",
				"phone_masked": "138****8000",
				"nickname":     "客户甲",
			},
		})
	}))
	defer upstream.Close()

	initial := DefaultConfig()
	initial.Mode = ModeUser
	initial.UserSessionToken = "old_stale_user_tok"

	var applied Config
	srv, err := StartSetupServer(initial, func(c Config) error {
		applied = c
		return nil
	})
	if err != nil {
		t.Fatalf("StartSetupServer: %v", err)
	}

	// 1. Admin phone SMS login -> switches to ModeAdmin, sets AdminSessionToken, clears stale UserSessionToken
	respAdm, err := http.Post(srv.URL()+"/api/sms/login", "application/json",
		strings.NewReader(fmt.Sprintf(`{"server_url":%q,"phone":"15000002747","code":"654321","sound_enabled":true,"auto_start":true}`, upstream.URL)))
	if err != nil {
		t.Fatalf("admin sms login failed: %v", err)
	}
	rawAdm, _ := io.ReadAll(respAdm.Body)
	_ = respAdm.Body.Close()
	if respAdm.StatusCode != http.StatusOK {
		t.Fatalf("expected 200 for admin sms login, got %d body=%s", respAdm.StatusCode, string(rawAdm))
	}
	if strings.Contains(string(rawAdm), "adm_sms_secret_tok_210") || strings.Contains(string(rawAdm), "session_token") {
		t.Fatalf("admin session_token must NEVER be leaked to browser: %s", string(rawAdm))
	}
	if applied.Mode != ModeAdmin || applied.AdminSessionToken != "adm_sms_secret_tok_210" ||
		applied.AdminStaffName != "小旭" || applied.IgnoreStaffName != "小旭" || applied.AdminPhoneMasked != "150****2747" {
		t.Fatalf("unexpected applied admin SMS config: %+v", applied)
	}
	if applied.UserSessionToken != "" {
		t.Fatalf("expected stale UserSessionToken cleared on admin SMS login, got %q", applied.UserSessionToken)
	}

	// 2. Customer phone SMS login -> switches to ModeUser, sets UserSessionToken, clears stale AdminSessionToken
	respUsr, err := http.Post(srv.URL()+"/api/sms/login", "application/json",
		strings.NewReader(fmt.Sprintf(`{"server_url":%q,"phone":"13800138000","code":"123456","sound_enabled":true,"auto_start":false}`, upstream.URL)))
	if err != nil {
		t.Fatalf("user sms login failed: %v", err)
	}
	rawUsr, _ := io.ReadAll(respUsr.Body)
	_ = respUsr.Body.Close()
	if respUsr.StatusCode != http.StatusOK {
		t.Fatalf("expected 200 for user sms login, got %d body=%s", respUsr.StatusCode, string(rawUsr))
	}
	if strings.Contains(string(rawUsr), "usr_sms_secret_tok_210") || strings.Contains(string(rawUsr), "session_token") {
		t.Fatalf("user session_token must NEVER be leaked to browser: %s", string(rawUsr))
	}
	if applied.Mode != ModeUser || applied.UserSessionToken != "usr_sms_secret_tok_210" ||
		applied.UserID != "u_210" || applied.UserPhoneMasked != "138****8000" {
		t.Fatalf("unexpected applied user SMS config: %+v", applied)
	}
	if applied.AdminSessionToken != "" {
		t.Fatalf("expected stale AdminSessionToken cleared on user SMS login, got %q", applied.AdminSessionToken)
	}
}

func TestJianqiaoWindowTitleMatching(t *testing.T) {
	// Standalone app windows (Edge/Chrome --app mode) must match accurately
	chatMatches := []string{
		"舰桥",
		"舰桥管理台",
		"舰桥 · 项目沟通",
		"舰桥 - 对话列表",
	}
	for _, title := range chatMatches {
		if !isJianqiaoChatWindowTitle(title) {
			t.Errorf("expected chat window match for %q", title)
		}
		if isJianqiaoSetupWindowTitle(title) {
			t.Errorf("expected setup window NOT to match chat title %q", title)
		}
	}

	setupMatches := []string{
		"舰桥 · PC 托盘提醒设置",
		"  舰桥 · PC 托盘提醒设置  ",
	}
	for _, title := range setupMatches {
		if !isJianqiaoSetupWindowTitle(title) {
			t.Errorf("expected setup window match for %q", title)
		}
		if isJianqiaoChatWindowTitle(title) {
			t.Errorf("expected chat window NOT to match setup title %q", title)
		}
	}

	// Normal multi-tab Edge/Chrome browser windows must NEVER be hijacked
	normalBrowserTitles := []string{
		"舰桥管理台 - 个人 - Microsoft Edge",
		"舰桥 - Google Chrome",
		"舰桥 · PC 托盘提醒设置 - Microsoft Edge",
		"舰桥 · PC 托盘提醒设置 - Google Chrome",
		"舰桥 - Work - Chromium",
		"舰桥 — Mozilla Firefox",
		"GitHub - AI-BBM/jianqiao",
		"",
		"   ",
	}
	for _, title := range normalBrowserTitles {
		if isJianqiaoChatWindowTitle(title) {
			t.Errorf("normal browser or unrelated window %q must NOT match chat window", title)
		}
		if isJianqiaoSetupWindowTitle(title) {
			t.Errorf("normal browser or unrelated window %q must NOT match setup window", title)
		}
	}
}

type fakeWindowOps struct {
	mu            sync.Mutex
	alive         map[uintptr]bool
	discovered    map[WindowKind]uintptr
	snapshot      map[uintptr]struct{}
	focused       []uintptr
	launchedURLs  []string
	nextNewHwnd   uintptr
	autoAppear    bool
}

func newFakeWindowOps() *fakeWindowOps {
	return &fakeWindowOps{
		alive:      make(map[uintptr]bool),
		discovered: make(map[WindowKind]uintptr),
		snapshot:   make(map[uintptr]struct{}),
	}
}

func (f *fakeWindowOps) isWindowAlive(hwnd uintptr) bool {
	f.mu.Lock()
	defer f.mu.Unlock()
	return f.alive[hwnd]
}

func (f *fakeWindowOps) focusWindow(hwnd uintptr) bool {
	f.mu.Lock()
	defer f.mu.Unlock()
	if !f.alive[hwnd] {
		return false
	}
	f.focused = append(f.focused, hwnd)
	return true
}

func (f *fakeWindowOps) findExistingWindow(kind WindowKind) uintptr {
	f.mu.Lock()
	defer f.mu.Unlock()
	h := f.discovered[kind]
	if h != 0 && f.alive[h] {
		return h
	}
	return 0
}

func (f *fakeWindowOps) snapshotBrowserWindows() map[uintptr]struct{} {
	f.mu.Lock()
	defer f.mu.Unlock()
	out := make(map[uintptr]struct{}, len(f.snapshot))
	for k := range f.snapshot {
		out[k] = struct{}{}
	}
	return out
}

func (f *fakeWindowOps) findNewStandaloneWindow(kind WindowKind, before map[uintptr]struct{}) uintptr {
	f.mu.Lock()
	defer f.mu.Unlock()
	if h := f.discovered[kind]; h != 0 && f.alive[h] {
		return h
	}
	for h := range f.snapshot {
		if _, existed := before[h]; !existed && f.alive[h] {
			return h
		}
	}
	return 0
}

func (f *fakeWindowOps) launchBrowserApp(targetURL string) error {
	f.mu.Lock()
	defer f.mu.Unlock()
	f.launchedURLs = append(f.launchedURLs, targetURL)
	if f.autoAppear && f.nextNewHwnd != 0 {
		f.alive[f.nextNewHwnd] = true
		f.snapshot[f.nextNewHwnd] = struct{}{}
	}
	return nil
}

func TestSingleWindowManagerReuseAndDebounce(t *testing.T) {
	ops := newFakeWindowOps()
	now := time.Date(2026, 12, 4, 20, 0, 0, 0, time.UTC)
	var nowMu sync.Mutex
	clock := func() time.Time {
		nowMu.Lock()
		defer nowMu.Unlock()
		return now
	}
	advance := func(d time.Duration) {
		nowMu.Lock()
		now = now.Add(d)
		nowMu.Unlock()
	}

	mgr := newSingleWindowManagerWithOptions(ops, clock, 1500*time.Millisecond, 10*time.Millisecond, 200*time.Millisecond)

	// 1. First launch while Edge is still booting (window hasn't appeared yet)
	act1 := mgr.OpenOrFocus(WindowKindChat, "https://chat.aibbm.cn/app")
	if act1 != windowActionLaunched {
		t.Fatalf("first open = %v, want launched", act1)
	}
	if len(ops.launchedURLs) != 1 {
		t.Fatalf("expected 1 launch, got %d", len(ops.launchedURLs))
	}

	// 2. Rapid duplicate clicks within 1.5s cooldown must be debounced (zero extra launches!)
	advance(400 * time.Millisecond)
	act2 := mgr.OpenOrFocus(WindowKindChat, "https://chat.aibbm.cn/r/abc")
	if act2 != windowActionDebounced {
		t.Fatalf("rapid second open = %v, want debounced", act2)
	}
	if len(ops.launchedURLs) != 1 {
		t.Fatalf("debounce failed: launched %d times", len(ops.launchedURLs))
	}

	// 3. Setup window kind is tracked independently from Chat window kind
	ops.mu.Lock()
	ops.nextNewHwnd = 0x2001
	ops.autoAppear = true
	ops.mu.Unlock()
	actSetup := mgr.OpenOrFocus(WindowKindSetup, "http://127.0.0.1:12345")
	if actSetup != windowActionLaunched {
		t.Fatalf("setup open = %v, want launched", actSetup)
	}

	// Wait briefly for async HWND capture of Setup window
	deadline := time.Now().Add(300 * time.Millisecond)
	for time.Now().Before(deadline) {
		if mgr.TrackedHWND(WindowKindSetup) == 0x2001 {
			break
		}
		time.Sleep(10 * time.Millisecond)
	}
	if got := mgr.TrackedHWND(WindowKindSetup); got != 0x2001 {
		t.Fatalf("expected async captured setup hwnd 0x2001, got 0x%x", got)
	}

	// 4. Subsequent Setup trigger focuses tracked HWND without launching a new window
	advance(2 * time.Second)
	actSetup2 := mgr.OpenOrFocus(WindowKindSetup, "http://127.0.0.1:12345")
	if actSetup2 != windowActionFocusedTracked {
		t.Fatalf("second setup open = %v, want focusedTracked", actSetup2)
	}
	if len(ops.launchedURLs) != 2 {
		t.Fatalf("expected total launches still 2, got %d", len(ops.launchedURLs))
	}

	// 5. Fresh manager (simulating tray restart) discovers untracked existing Chat window via EnumWindows fallback
	ops2 := newFakeWindowOps()
	ops2.alive[0x1001] = true
	ops2.discovered[WindowKindChat] = 0x1001
	mgr2 := newSingleWindowManagerWithOptions(ops2, clock, 1500*time.Millisecond, 10*time.Millisecond, 200*time.Millisecond)
	actChatReuse := mgr2.OpenOrFocus(WindowKindChat, "https://chat.aibbm.cn/admin")
	if actChatReuse != windowActionFocusedDiscovered {
		t.Fatalf("chat fallback reuse = %v, want focusedDiscovered", actChatReuse)
	}
	if mgr2.TrackedHWND(WindowKindChat) != 0x1001 {
		t.Fatalf("expected discovered chat hwnd cached, got 0x%x", mgr2.TrackedHWND(WindowKindChat))
	}
	if len(ops2.launchedURLs) != 0 {
		t.Fatalf("fallback discovery must not spawn a new window, launched=%d", len(ops2.launchedURLs))
	}

	// 6. After user closes Chat window (HWND dead & no discovered window), next click spawns cleanly
	ops2.mu.Lock()
	ops2.alive[0x1001] = false
	ops2.discovered[WindowKindChat] = 0
	ops2.nextNewHwnd = 0x1002
	ops2.mu.Unlock()
	advance(2 * time.Second)
	actChatReopen := mgr2.OpenOrFocus(WindowKindChat, "https://chat.aibbm.cn/app")
	if actChatReopen != windowActionLaunched {
		t.Fatalf("reopen after close = %v, want launched", actChatReopen)
	}
	if len(ops2.launchedURLs) != 1 {
		t.Fatalf("expected 1 launch after close+reopen, got %d", len(ops2.launchedURLs))
	}
}
