package main

import (
	"bytes"
	"encoding/json"
	"fmt"
	"io"
	"net"
	"net/http"
	"net/url"
	"os"
	"strings"
	"sync"
	"time"
)

type pendingQrSession struct {
	qrID       string
	pollSecret string
	serverURL  string
}

// SetupServer exposes a tiny loopback-only HTML settings page so users can configure
// QR login / unified phone SMS login (auto admin/user role) / room URL with zero CLI and no browser CORS issues.
type SetupServer struct {
	mu         sync.RWMutex
	cfg        Config
	url        string
	onApply    func(Config) error
	httpClient *http.Client
	qrSessions map[string]pendingQrSession
}

func StartSetupServer(initial Config, onApply func(Config) error) (*SetupServer, error) {
	ln, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		return nil, err
	}
	s := &SetupServer{
		cfg:        initial,
		url:        "http://" + ln.Addr().String(),
		onApply:    onApply,
		httpClient: &http.Client{Timeout: 15 * time.Second},
		qrSessions: make(map[string]pendingQrSession),
	}
	mux := http.NewServeMux()
	mux.HandleFunc("GET /", s.handlePage)
	mux.HandleFunc("GET /api/config", s.handleGet)
	mux.HandleFunc("POST /api/config", s.handlePost)
	mux.HandleFunc("POST /api/sms/send", s.handleSmsSend)
	mux.HandleFunc("POST /api/sms/login", s.handleSmsLogin)
	mux.HandleFunc("POST /api/user/logout", s.handleUserLogout)
	mux.HandleFunc("POST /api/qr/create", s.handleQrCreate)
	mux.HandleFunc("GET /api/qr/image", s.handleQrImage)
	mux.HandleFunc("GET /api/qr/status", s.handleQrStatus)
	go func() { _ = http.Serve(ln, mux) }()
	return s, nil
}

func (s *SetupServer) URL() string { return s.url }

func (s *SetupServer) UpdateConfig(cfg Config) {
	s.mu.Lock()
	s.cfg = cfg
	s.mu.Unlock()
}

func normalizeServerURL(raw string, fallback string) string {
	u := strings.TrimRight(strings.TrimSpace(raw), "/")
	if u == "" {
		u = strings.TrimRight(strings.TrimSpace(fallback), "/")
	}
	if u == "" {
		u = DefaultServerURL
	}
	if !strings.HasPrefix(u, "http://") && !strings.HasPrefix(u, "https://") {
		u = "https://" + u
	}
	return u
}

func writeJSON(w http.ResponseWriter, status int, payload any) {
	w.Header().Set("Content-Type", "application/json; charset=utf-8")
	w.WriteHeader(status)
	_ = json.NewEncoder(w).Encode(payload)
}

func (s *SetupServer) handleGet(w http.ResponseWriter, _ *http.Request) {
	s.mu.RLock()
	c := s.cfg
	s.mu.RUnlock()
	writeJSON(w, http.StatusOK, map[string]any{
		"mode":               c.Mode,
		"server_url":         c.ServerURL,
		"room_url":           c.RoomURL,
		"has_password":       c.AdminPassword != "" || c.AdminSessionToken != "",
		"has_admin_session":  c.AdminSessionToken != "",
		"admin_staff_name":   c.AdminStaffName,
		"admin_phone_masked": c.AdminPhoneMasked,
		"ignore_staff_name":  c.IgnoreStaffName,
		"has_user_session":   c.UserSessionToken != "",
		"user_phone_masked":  c.UserPhoneMasked,
		"user_nickname":      c.UserNickname,
		"sound_enabled":      c.SoundEnabled,
		"auto_start":         c.AutoStart,
		"is_ready":           c.IsReady(),
	})
}

func (s *SetupServer) handlePost(w http.ResponseWriter, r *http.Request) {
	var in struct {
		Mode            string `json:"mode"`
		ServerURL       string `json:"server_url"`
		RoomURL         string `json:"room_url"`
		AdminPassword   string `json:"admin_password"`
		IgnoreStaffName string `json:"ignore_staff_name"`
		SoundEnabled    bool   `json:"sound_enabled"`
		AutoStart       bool   `json:"auto_start"`
	}
	if err := json.NewDecoder(r.Body).Decode(&in); err != nil {
		writeJSON(w, http.StatusBadRequest, map[string]any{"ok": false, "error": "invalid json"})
		return
	}
	s.mu.RLock()
	prev := s.cfg
	s.mu.RUnlock()

	next := prev
	next.Mode = strings.TrimSpace(in.Mode)
	next.ServerURL = normalizeServerURL(in.ServerURL, prev.ServerURL)
	next.RoomURL = strings.TrimSpace(in.RoomURL)
	if in.AdminPassword != "" {
		next.AdminPassword = in.AdminPassword
	}
	if strings.TrimSpace(in.IgnoreStaffName) != "" {
		next.IgnoreStaffName = strings.TrimSpace(in.IgnoreStaffName)
	}
	next.SoundEnabled = in.SoundEnabled
	next.AutoStart = in.AutoStart

	if next.Mode != ModeAdmin && next.Mode != ModeUser {
		next.Mode = ModeRoom
	}
	if !next.IsReady() {
		msg := "请填写完整的聊天室永久链接或先完成扫码/验证码登录"
		if next.Mode == ModeUser || next.Mode == ModeAdmin {
			msg = "请先通过手机号验证码或手机扫码完成登录"
		}
		writeJSON(w, http.StatusBadRequest, map[string]any{"ok": false, "error": msg})
		return
	}
	if err := s.onApply(next); err != nil {
		writeJSON(w, http.StatusInternalServerError, map[string]any{"ok": false, "error": err.Error()})
		return
	}
	s.UpdateConfig(next)
	writeJSON(w, http.StatusOK, map[string]any{"ok": true})
}

func (s *SetupServer) handleQrCreate(w http.ResponseWriter, r *http.Request) {
	var in struct {
		ServerURL  string `json:"server_url"`
		DeviceName string `json:"device_name"`
	}
	_ = json.NewDecoder(r.Body).Decode(&in)

	s.mu.RLock()
	fallbackSrv := s.cfg.ServerURL
	s.mu.RUnlock()
	serverURL := normalizeServerURL(in.ServerURL, fallbackSrv)

	devName := strings.TrimSpace(in.DeviceName)
	if devName == "" {
		host, _ := os.Hostname()
		if strings.TrimSpace(host) != "" {
			devName = "舰桥 Windows 桌面端 (" + strings.TrimSpace(host) + ")"
		} else {
			devName = "舰桥 Windows 桌面端"
		}
	}

	reqBody, _ := json.Marshal(map[string]any{
		"client_type": "desktop",
		"device_name": devName,
	})
	req, err := http.NewRequestWithContext(r.Context(), http.MethodPost, serverURL+"/api/auth/qr/create", bytes.NewReader(reqBody))
	if err != nil {
		writeJSON(w, http.StatusBadGateway, map[string]any{"ok": false, "error": "构建扫码请求失败：" + err.Error()})
		return
	}
	req.Header.Set("Content-Type", "application/json; charset=utf-8")
	req.Header.Set("Accept", "application/json")

	resp, err := s.httpClient.Do(req)
	if err != nil {
		writeJSON(w, http.StatusBadGateway, map[string]any{"ok": false, "error": "连接服务端失败：" + err.Error()})
		return
	}
	defer resp.Body.Close()

	raw, _ := io.ReadAll(io.LimitReader(resp.Body, 1<<20))
	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		w.Header().Set("Content-Type", "application/json; charset=utf-8")
		w.WriteHeader(resp.StatusCode)
		if len(raw) > 0 {
			_, _ = w.Write(raw)
		} else {
			_ = json.NewEncoder(w).Encode(map[string]any{"ok": false, "error": fmt.Sprintf("创建二维码失败 (HTTP %d)", resp.StatusCode)})
		}
		return
	}

	var parsed struct {
		OK         bool   `json:"ok"`
		QrID       string `json:"qr_id"`
		PollSecret string `json:"poll_secret"`
		ExpiresIn  int    `json:"expires_in"`
		Error      string `json:"error"`
	}
	if err := json.Unmarshal(raw, &parsed); err != nil || !parsed.OK || strings.TrimSpace(parsed.QrID) == "" || strings.TrimSpace(parsed.PollSecret) == "" {
		errMsg := parsed.Error
		if errMsg == "" {
			errMsg = "服务端二维码响应格式异常"
		}
		writeJSON(w, http.StatusBadGateway, map[string]any{"ok": false, "error": errMsg})
		return
	}

	qrID := strings.TrimSpace(parsed.QrID)
	s.mu.Lock()
	if len(s.qrSessions) > 16 {
		s.qrSessions = make(map[string]pendingQrSession)
	}
	s.qrSessions[qrID] = pendingQrSession{
		qrID:       qrID,
		pollSecret: strings.TrimSpace(parsed.PollSecret),
		serverURL:  serverURL,
	}
	s.mu.Unlock()

	writeJSON(w, http.StatusOK, map[string]any{
		"ok":           true,
		"qr_id":        qrID,
		"expires_in":   parsed.ExpiresIn,
		"qr_image_url": "/api/qr/image?qr_id=" + url.QueryEscape(qrID),
	})
}

func (s *SetupServer) handleQrImage(w http.ResponseWriter, r *http.Request) {
	qrID := strings.TrimSpace(r.URL.Query().Get("qr_id"))
	s.mu.RLock()
	sess, ok := s.qrSessions[qrID]
	s.mu.RUnlock()
	if !ok || qrID == "" {
		http.Error(w, "qr session not found", http.StatusNotFound)
		return
	}

	target := sess.serverURL + "/api/auth/qr/image?qr_id=" + url.QueryEscape(sess.qrID) + "&poll_secret=" + url.QueryEscape(sess.pollSecret)
	req, err := http.NewRequestWithContext(r.Context(), http.MethodGet, target, nil)
	if err != nil {
		http.Error(w, "request build failed", http.StatusBadGateway)
		return
	}
	resp, err := s.httpClient.Do(req)
	if err != nil {
		http.Error(w, "upstream image failed", http.StatusBadGateway)
		return
	}
	defer resp.Body.Close()

	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		http.Error(w, fmt.Sprintf("upstream HTTP %d", resp.StatusCode), resp.StatusCode)
		return
	}
	ct := resp.Header.Get("Content-Type")
	if ct == "" {
		ct = "image/png"
	}
	w.Header().Set("Content-Type", ct)
	w.Header().Set("Cache-Control", "no-store")
	_, _ = io.Copy(w, io.LimitReader(resp.Body, 2<<20))
}

func (s *SetupServer) handleQrStatus(w http.ResponseWriter, r *http.Request) {
	qrID := strings.TrimSpace(r.URL.Query().Get("qr_id"))
	s.mu.RLock()
	sess, ok := s.qrSessions[qrID]
	prev := s.cfg
	s.mu.RUnlock()
	if !ok || qrID == "" {
		writeJSON(w, http.StatusOK, map[string]any{"ok": true, "status": "expired"})
		return
	}

	target := sess.serverURL + "/api/auth/qr/status?qr_id=" + url.QueryEscape(sess.qrID) + "&poll_secret=" + url.QueryEscape(sess.pollSecret)
	req, err := http.NewRequestWithContext(r.Context(), http.MethodGet, target, nil)
	if err != nil {
		writeJSON(w, http.StatusBadGateway, map[string]any{"ok": false, "error": "构建轮询请求失败"})
		return
	}
	req.Header.Set("Accept", "application/json")
	resp, err := s.httpClient.Do(req)
	if err != nil {
		writeJSON(w, http.StatusBadGateway, map[string]any{"ok": false, "error": "轮询服务端失败：" + err.Error()})
		return
	}
	defer resp.Body.Close()

	raw, _ := io.ReadAll(io.LimitReader(resp.Body, 2<<20))
	if resp.StatusCode == http.StatusGone || resp.StatusCode == http.StatusNotFound {
		s.mu.Lock()
		delete(s.qrSessions, qrID)
		s.mu.Unlock()
		writeJSON(w, http.StatusOK, map[string]any{"ok": true, "status": "expired"})
		return
	}
	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		writeJSON(w, resp.StatusCode, map[string]any{"ok": false, "error": fmt.Sprintf("查询扫码状态失败 (HTTP %d)", resp.StatusCode)})
		return
	}

	var parsed struct {
		OK           bool   `json:"ok"`
		Status       string `json:"status"`
		ExpiresIn    int    `json:"expires_in"`
		Role         string `json:"role"`
		DisplayName  string `json:"display_name"`
		SessionToken string `json:"session_token"`
		StaffName    string `json:"staff_name"`
		PhoneMasked  string `json:"phone_masked"`
		Error        string `json:"error"`
		User         struct {
			UserID      string `json:"user_id"`
			PhoneMasked string `json:"phone_masked"`
			Nickname    string `json:"nickname"`
		} `json:"user"`
	}
	if err := json.Unmarshal(raw, &parsed); err != nil {
		writeJSON(w, http.StatusBadGateway, map[string]any{"ok": false, "error": "扫码状态响应解析失败"})
		return
	}

	status := strings.ToLower(strings.TrimSpace(parsed.Status))
	switch status {
	case "pending":
		writeJSON(w, http.StatusOK, map[string]any{
			"ok":         true,
			"status":     "pending",
			"expires_in": parsed.ExpiresIn,
		})
	case "scanned":
		writeJSON(w, http.StatusOK, map[string]any{
			"ok":           true,
			"status":       "scanned",
			"expires_in":   parsed.ExpiresIn,
			"role":         parsed.Role,
			"display_name": parsed.DisplayName,
		})
	case "cancelled", "expired":
		s.mu.Lock()
		delete(s.qrSessions, qrID)
		s.mu.Unlock()
		writeJSON(w, http.StatusOK, map[string]any{
			"ok":     true,
			"status": status,
		})
	case "confirmed":
		s.mu.Lock()
		delete(s.qrSessions, qrID)
		s.mu.Unlock()

		tok := strings.TrimSpace(parsed.SessionToken)
		if tok == "" {
			writeJSON(w, http.StatusBadGateway, map[string]any{"ok": false, "error": "服务端未返回有效扫码会话凭证"})
			return
		}

		next := prev
		next.ServerURL = sess.serverURL
		if qSound := strings.TrimSpace(r.URL.Query().Get("sound_enabled")); qSound != "" {
			next.SoundEnabled = qSound == "true" || qSound == "1"
		}
		if qAuto := strings.TrimSpace(r.URL.Query().Get("auto_start")); qAuto != "" {
			next.AutoStart = qAuto == "true" || qAuto == "1"
		}

		role := strings.ToLower(strings.TrimSpace(parsed.Role))
		displayName := strings.TrimSpace(parsed.DisplayName)
		if role == "admin" {
			next.Mode = ModeAdmin
			next.AdminSessionToken = tok
			staff := strings.TrimSpace(parsed.StaffName)
			if staff == "" {
				staff = displayName
			}
			next.AdminStaffName = staff
			next.AdminPhoneMasked = strings.TrimSpace(parsed.PhoneMasked)
			if staff != "" {
				next.IgnoreStaffName = staff
			}
			next.UserSessionToken = ""
			next.UserID = ""
			next.UserPhoneMasked = ""
			next.UserNickname = ""
			if displayName == "" {
				displayName = next.DisplayAdminIdentity()
			}
		} else {
			role = "user"
			next.Mode = ModeUser
			next.UserSessionToken = tok
			next.UserID = strings.TrimSpace(parsed.User.UserID)
			next.UserPhoneMasked = strings.TrimSpace(parsed.User.PhoneMasked)
			if next.UserPhoneMasked == "" {
				next.UserPhoneMasked = strings.TrimSpace(parsed.PhoneMasked)
			}
			next.UserNickname = strings.TrimSpace(parsed.User.Nickname)
			next.AdminSessionToken = ""
			next.AdminStaffName = ""
			next.AdminPhoneMasked = ""
			if displayName == "" {
				displayName = next.DisplayUserIdentity()
			}
		}

		if err := s.onApply(next); err != nil {
			writeJSON(w, http.StatusInternalServerError, map[string]any{"ok": false, "error": err.Error()})
			return
		}
		s.UpdateConfig(next)

		// Security: NEVER expose session_token in browser response!
		writeJSON(w, http.StatusOK, map[string]any{
			"ok":           true,
			"status":       "confirmed",
			"role":         role,
			"display_name": displayName,
		})
	default:
		writeJSON(w, http.StatusOK, map[string]any{
			"ok":     true,
			"status": status,
		})
	}
}

func (s *SetupServer) handleSmsSend(w http.ResponseWriter, r *http.Request) {
	var in struct {
		ServerURL string `json:"server_url"`
		Phone     string `json:"phone"`
	}
	if err := json.NewDecoder(r.Body).Decode(&in); err != nil {
		writeJSON(w, http.StatusBadRequest, map[string]any{"ok": false, "code": "INVALID_REQUEST", "error": "请求格式无效"})
		return
	}
	phone := strings.TrimSpace(in.Phone)
	if !IsValidChinaMobile(phone) {
		writeJSON(w, http.StatusBadRequest, map[string]any{
			"ok":    false,
			"code":  "INVALID_PHONE",
			"error": "手机号格式不正确，请输入 11 位中国大陆手机号",
		})
		return
	}

	s.mu.RLock()
	fallbackSrv := s.cfg.ServerURL
	s.mu.RUnlock()
	serverURL := normalizeServerURL(in.ServerURL, fallbackSrv)

	reqBody, _ := json.Marshal(map[string]any{"phone": phone})
	req, err := http.NewRequestWithContext(r.Context(), http.MethodPost, serverURL+"/api/users/sms/send", bytes.NewReader(reqBody))
	if err != nil {
		writeJSON(w, http.StatusBadGateway, map[string]any{"ok": false, "error": "构建请求失败：" + err.Error()})
		return
	}
	req.Header.Set("Content-Type", "application/json; charset=utf-8")
	req.Header.Set("Accept", "application/json")

	resp, err := s.httpClient.Do(req)
	if err != nil {
		writeJSON(w, http.StatusBadGateway, map[string]any{"ok": false, "error": "连接服务端失败：" + err.Error()})
		return
	}
	defer resp.Body.Close()

	raw, _ := io.ReadAll(io.LimitReader(resp.Body, 1<<20))
	w.Header().Set("Content-Type", "application/json; charset=utf-8")
	w.WriteHeader(resp.StatusCode)
	if len(raw) == 0 {
		_ = json.NewEncoder(w).Encode(map[string]any{"ok": resp.StatusCode >= 200 && resp.StatusCode < 300})
		return
	}
	_, _ = w.Write(raw)
}

func (s *SetupServer) handleSmsLogin(w http.ResponseWriter, r *http.Request) {
	var in struct {
		ServerURL    string `json:"server_url"`
		Phone        string `json:"phone"`
		Code         string `json:"code"`
		Nickname     string `json:"nickname"`
		SoundEnabled bool   `json:"sound_enabled"`
		AutoStart    bool   `json:"auto_start"`
	}
	if err := json.NewDecoder(r.Body).Decode(&in); err != nil {
		writeJSON(w, http.StatusBadRequest, map[string]any{"ok": false, "code": "INVALID_REQUEST", "error": "请求格式无效"})
		return
	}
	phone := strings.TrimSpace(in.Phone)
	code := strings.TrimSpace(in.Code)
	if !IsValidChinaMobile(phone) {
		writeJSON(w, http.StatusBadRequest, map[string]any{
			"ok":    false,
			"code":  "INVALID_PHONE",
			"error": "手机号格式不正确，请输入 11 位中国大陆手机号",
		})
		return
	}
	if code == "" {
		writeJSON(w, http.StatusBadRequest, map[string]any{
			"ok":    false,
			"code":  "SMS_CODE_REQUIRED",
			"error": "请输入短信验证码",
		})
		return
	}

	s.mu.RLock()
	prev := s.cfg
	s.mu.RUnlock()
	serverURL := normalizeServerURL(in.ServerURL, prev.ServerURL)

	reqBody, _ := json.Marshal(map[string]any{
		"phone":              phone,
		"code":               code,
		"nickname":           strings.TrimSpace(in.Nickname),
		"current_room_token": "",
		"local_tokens":       []string{},
	})
	req, err := http.NewRequestWithContext(r.Context(), http.MethodPost, serverURL+"/api/users/sms/login", bytes.NewReader(reqBody))
	if err != nil {
		writeJSON(w, http.StatusBadGateway, map[string]any{"ok": false, "error": "构建请求失败：" + err.Error()})
		return
	}
	req.Header.Set("Content-Type", "application/json; charset=utf-8")
	req.Header.Set("Accept", "application/json")

	resp, err := s.httpClient.Do(req)
	if err != nil {
		writeJSON(w, http.StatusBadGateway, map[string]any{"ok": false, "error": "连接服务端失败：" + err.Error()})
		return
	}
	defer resp.Body.Close()

	raw, _ := io.ReadAll(io.LimitReader(resp.Body, 2<<20))
	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		w.Header().Set("Content-Type", "application/json; charset=utf-8")
		w.WriteHeader(resp.StatusCode)
		if len(raw) > 0 {
			_, _ = w.Write(raw)
		} else {
			_ = json.NewEncoder(w).Encode(map[string]any{"ok": false, "error": fmt.Sprintf("登录失败 (HTTP %d)", resp.StatusCode)})
		}
		return
	}

	var parsed struct {
		OK           bool   `json:"ok"`
		Role         string `json:"role"`
		SessionToken string `json:"session_token"`
		StaffName    string `json:"staff_name"`
		PhoneMasked  string `json:"phone_masked"`
		Error        string `json:"error"`
		Code         string `json:"code"`
		User         struct {
			UserID      string `json:"user_id"`
			PhoneMasked string `json:"phone_masked"`
			Nickname    string `json:"nickname"`
		} `json:"user"`
	}
	if err := json.Unmarshal(raw, &parsed); err != nil || !parsed.OK {
		errMsg := parsed.Error
		if errMsg == "" {
			errMsg = "登录响应解析失败"
		}
		writeJSON(w, http.StatusBadGateway, map[string]any{"ok": false, "code": parsed.Code, "error": errMsg})
		return
	}

	role := strings.ToLower(strings.TrimSpace(parsed.Role))
	if role != "admin" {
		role = "user"
	}

	tok := strings.TrimSpace(parsed.SessionToken)
	if tok == "" {
		wantedCookie := "webchat_user_session"
		if role == "admin" {
			wantedCookie = "webchat_admin_session"
		}
		for _, c := range resp.Cookies() {
			if c.Name == wantedCookie && strings.TrimSpace(c.Value) != "" {
				tok = strings.TrimSpace(c.Value)
				break
			}
		}
	}
	if tok == "" {
		writeJSON(w, http.StatusBadGateway, map[string]any{"ok": false, "error": "服务端未返回有效会话凭证"})
		return
	}

	next := prev
	next.ServerURL = serverURL
	next.SoundEnabled = in.SoundEnabled
	next.AutoStart = in.AutoStart

	if role == "admin" {
		next.Mode = ModeAdmin
		next.AdminSessionToken = tok
		staff := strings.TrimSpace(parsed.StaffName)
		next.AdminStaffName = staff
		next.AdminPhoneMasked = strings.TrimSpace(parsed.PhoneMasked)
		if staff != "" {
			next.IgnoreStaffName = staff
		}
		next.UserSessionToken = ""
		next.UserID = ""
		next.UserPhoneMasked = ""
		next.UserNickname = ""
	} else {
		next.Mode = ModeUser
		next.UserSessionToken = tok
		next.UserID = strings.TrimSpace(parsed.User.UserID)
		next.UserPhoneMasked = strings.TrimSpace(parsed.User.PhoneMasked)
		if next.UserPhoneMasked == "" {
			next.UserPhoneMasked = strings.TrimSpace(parsed.PhoneMasked)
		}
		next.UserNickname = strings.TrimSpace(parsed.User.Nickname)
		next.AdminSessionToken = ""
		next.AdminStaffName = ""
		next.AdminPhoneMasked = ""
	}

	if err := s.onApply(next); err != nil {
		writeJSON(w, http.StatusInternalServerError, map[string]any{"ok": false, "error": err.Error()})
		return
	}
	s.UpdateConfig(next)

	// Security: NEVER expose session_token in browser response!
	if role == "admin" {
		writeJSON(w, http.StatusOK, map[string]any{
			"ok":           true,
			"role":         "admin",
			"staff_name":   next.AdminStaffName,
			"phone_masked": next.AdminPhoneMasked,
			"display_name": next.DisplayAdminIdentity(),
		})
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{
		"ok":           true,
		"role":         "user",
		"display_name": next.DisplayUserIdentity(),
		"user": map[string]any{
			"user_id":      next.UserID,
			"phone_masked": next.UserPhoneMasked,
			"nickname":     next.UserNickname,
		},
	})
}

func (s *SetupServer) handleUserLogout(w http.ResponseWriter, r *http.Request) {
	s.mu.RLock()
	prev := s.cfg
	s.mu.RUnlock()

	serverURL := normalizeServerURL(prev.ServerURL, DefaultServerURL)
	if prev.UserSessionToken != "" {
		if req, err := http.NewRequestWithContext(r.Context(), http.MethodPost, serverURL+"/api/users/logout", strings.NewReader("{}")); err == nil {
			req.Header.Set("Content-Type", "application/json")
			req.Header.Set("X-User-Session", prev.UserSessionToken)
			req.Header.Set("Cookie", "webchat_user_session="+prev.UserSessionToken)
			if resp, rerr := s.httpClient.Do(req); rerr == nil {
				_ = resp.Body.Close()
			}
		}
	}
	if prev.AdminSessionToken != "" {
		if req, err := http.NewRequestWithContext(r.Context(), http.MethodPost, serverURL+"/api/admin/logout", strings.NewReader("{}")); err == nil {
			req.Header.Set("Content-Type", "application/json")
			req.Header.Set("X-Admin-Session", prev.AdminSessionToken)
			req.Header.Set("Cookie", "webchat_admin_session="+prev.AdminSessionToken)
			if resp, rerr := s.httpClient.Do(req); rerr == nil {
				_ = resp.Body.Close()
			}
		}
	}

	next := prev
	next.UserSessionToken = ""
	next.UserID = ""
	next.UserPhoneMasked = ""
	next.UserNickname = ""
	next.AdminSessionToken = ""
	next.AdminStaffName = ""
	next.AdminPhoneMasked = ""
	if err := s.onApply(next); err != nil {
		writeJSON(w, http.StatusInternalServerError, map[string]any{"ok": false, "error": err.Error()})
		return
	}
	s.UpdateConfig(next)
	writeJSON(w, http.StatusOK, map[string]any{"ok": true})
}

func (s *SetupServer) handlePage(w http.ResponseWriter, _ *http.Request) {
	w.Header().Set("Content-Type", "text/html; charset=utf-8")
	_, _ = fmt.Fprint(w, setupHTML)
}

const setupHTML = `<!doctype html>
<html lang="zh-CN">
<head>
<meta charset="utf-8">
<title>舰桥 · PC 托盘提醒设置</title>
<style>
  body { margin:0; font-family:-apple-system,"PingFang SC","Microsoft YaHei",sans-serif; background:#f3f5f8; color:#0f172a; padding:24px; }
  .card { max-width:520px; margin:0 auto; background:#fff; border:1px solid #e5e9f0; border-radius:16px; padding:24px; box-shadow:0 8px 24px rgba(15,23,42,.06); }
  h1 { font-size:18px; margin:0 0 6px; }
  .sub { font-size:13px; color:#64748b; margin:0 0 18px; line-height:1.5; }
  .tabs { display:grid; grid-template-columns:repeat(3,1fr); gap:6px; margin-bottom:16px; }
  .tab { padding:9px 6px; border-radius:10px; border:1px solid #e2e8f0; background:#f8fafc; cursor:pointer; font-weight:600; font-size:12px; color:#475569; text-align:center; }
  .tab.active { background:#f0fdfa; border-color:#0f766e; color:#0f766e; }
  .field { margin-bottom:12px; }
  label { display:block; font-size:12px; font-weight:600; color:#475569; margin-bottom:5px; }
  input[type=text], input[type=tel] { width:100%; box-sizing:border-box; padding:9px 12px; border:1px solid #cbd5e1; border-radius:10px; font-size:14px; outline:none; }
  input:focus { border-color:#0f766e; }
  .hint { font-size:12px; color:#64748b; margin:0 0 12px; line-height:1.5; }
  .row { display:flex; gap:8px; align-items:center; }
  .row input { flex:1; }
  .btn-sms { white-space:nowrap; padding:9px 14px; border:none; border-radius:10px; background:#0f766e; color:#fff; font-size:13px; font-weight:600; cursor:pointer; }
  .btn-sms:disabled { opacity:.55; cursor:not-allowed; }
  .qr-wrap { text-align:center; padding:12px 0 6px; }
  .qr-frame { width:220px; height:220px; margin:0 auto 12px; border:1px solid #e2e8f0; border-radius:12px; background:#fff; display:flex; align-items:center; justify-content:center; overflow:hidden; position:relative; }
  .qr-frame img { width:212px; height:212px; display:block; }
  .qr-state { font-size:13px; color:#334155; margin-bottom:10px; line-height:1.5; }
  .qr-state.ok { color:#0f766e; font-weight:600; }
  .qr-state.err { color:#dc2626; }
  .session-box { background:#f0fdfa; border:1px solid #99f6e4; border-radius:10px; padding:12px; margin-bottom:12px; font-size:13px; color:#115e59; }
  .session-actions { display:flex; gap:8px; margin-top:8px; }
  .btn-ghost { padding:6px 12px; border:1px solid #cbd5e1; border-radius:8px; background:#fff; color:#334155; font-size:12px; font-weight:600; cursor:pointer; }
  .btn-danger { padding:6px 12px; border:1px solid #fecaca; border-radius:8px; background:#fef2f2; color:#dc2626; font-size:12px; font-weight:600; cursor:pointer; }
  .chk { display:flex; align-items:center; gap:8px; margin:10px 0; font-size:13px; }
  .btn { width:100%; margin-top:12px; padding:10px; border:none; border-radius:10px; background:#0f766e; color:#fff; font-size:14px; font-weight:600; cursor:pointer; }
  .btn:hover { background:#0d625b; }
  .btn:disabled { opacity:.6; cursor:not-allowed; }
  .msg { margin-top:10px; font-size:13px; color:#0f766e; line-height:1.5; }
  .err { color:#dc2626; }
  .hidden { display:none; }
</style>
</head>
<body>
<div class="card">
  <h1>舰桥 · PC 托盘提醒设置</h1>
  <p class="sub">保存后程序将在右下角托盘安静运行，收到新消息自动弹 Windows 系统通知并响铃，点击通知直达聊天室。</p>
  <div class="tabs">
    <button class="tab active" id="tabQr" type="button">手机扫码登录</button>
    <button class="tab" id="tabSms" type="button">手机号验证码登录</button>
    <button class="tab" id="tabRoom" type="button">单群链接模式</button>
  </div>

  <div id="qrBox">
    <div class="field">
      <label>服务端地址</label>
      <input id="qrServerURL" type="text" value="https://chat.aibbm.cn">
    </div>
    <div class="qr-wrap">
      <div class="qr-frame">
        <img id="qrImg" class="hidden" alt="舰桥扫码登录二维码">
        <span id="qrPlaceholder" style="font-size:12px;color:#94a3b8;">正在生成二维码...</span>
      </div>
      <div id="qrStateText" class="qr-state">请打开手机「舰桥」App，点击右上角「扫一扫」扫描二维码一键登录</div>
      <button class="btn-ghost" id="qrRefreshBtn" type="button">刷新二维码</button>
    </div>
  </div>

  <div id="smsBox" class="hidden">
    <div id="accountSessionBox" class="session-box hidden">
      <div id="accountSessionText">当前已登录账号</div>
      <div class="session-actions">
        <button class="btn-ghost" id="reauthBtn" type="button">切换账号 / 重新验证</button>
        <button class="btn-danger" id="logoutBtn" type="button">退出清除会话</button>
      </div>
    </div>
    <div id="smsFormBox">
      <p class="hint">无需区分身份，输入手机号获取短信验证码登录，系统将自动识别管理员或客户身份。</p>
      <div class="field">
        <label>服务端地址</label>
        <input id="smsServerURL" type="text" value="https://chat.aibbm.cn">
      </div>
      <div class="field">
        <label>手机号</label>
        <input id="smsPhone" type="tel" maxlength="11" placeholder="请输入 11 位中国大陆手机号">
      </div>
      <div class="field">
        <label>短信验证码</label>
        <div class="row">
          <input id="smsCode" type="text" maxlength="6" placeholder="请输入 6 位验证码">
          <button class="btn-sms" id="sendSmsBtn" type="button">获取验证码</button>
        </div>
      </div>
    </div>
  </div>

  <div id="roomBox" class="hidden">
    <div class="field">
      <label>项目聊天室永久 URL</label>
      <input id="roomURL" type="text" placeholder="例如：https://chat.aibbm.cn/r/0123456789abcdef01234567">
    </div>
  </div>

  <label class="chk"><input id="soundChk" type="checkbox" checked> 开启新消息提示音</label>
  <label class="chk"><input id="autoChk" type="checkbox" checked> 开机自动启动（托盘静默常驻）</label>
  <button class="btn hidden" id="saveBtn" type="button">保存并立即生效</button>
  <div class="msg hidden" id="statusMsg"></div>
</div>
<script>
let tab = 'qr';
let currentMode = 'room';
let hasAccountSession = false;
let reauthOpen = false;
let cooldownSec = 0;
let cooldownTimer = null;
let activeQrId = '';
let qrPollTimer = null;
const $ = id => document.getElementById(id);

function showMsg(text, isErr) {
  const el = $('statusMsg');
  el.classList.remove('hidden', 'err');
  if (isErr) el.classList.add('err');
  el.textContent = text;
}

function stopQrPoll() {
  if (qrPollTimer) {
    clearInterval(qrPollTimer);
    qrPollTimer = null;
  }
}

function setQrState(text, cls) {
  const el = $('qrStateText');
  el.className = 'qr-state' + (cls ? (' ' + cls) : '');
  el.textContent = text;
}

async function createAndStartQr() {
  stopQrPoll();
  activeQrId = '';
  $('qrImg').classList.add('hidden');
  $('qrPlaceholder').classList.remove('hidden');
  $('qrPlaceholder').textContent = '正在生成二维码...';
  setQrState('正在向服务端申请登录二维码...', '');
  try {
    const res = await fetch('/api/qr/create', {
      method: 'POST',
      headers: {'Content-Type': 'application/json'},
      body: JSON.stringify({ server_url: $('qrServerURL').value.trim() })
    });
    const d = await res.json();
    if (!res.ok || !d.ok) {
      $('qrPlaceholder').textContent = '二维码生成失败';
      setQrState(d.error || '生成二维码失败，请点击刷新重试', 'err');
      return;
    }
    activeQrId = d.qr_id;
    $('qrImg').src = d.qr_image_url + '&t=' + Date.now();
    $('qrImg').classList.remove('hidden');
    $('qrPlaceholder').classList.add('hidden');
    setQrState('请使用手机「舰桥」App 扫一扫登录（有效时间 ' + (d.expires_in || 120) + ' 秒）', '');
    qrPollTimer = setInterval(pollQrStatus, 2000);
  } catch (e) {
    $('qrPlaceholder').textContent = '网络异常';
    setQrState('网络异常：' + e.message, 'err');
  }
}

async function pollQrStatus() {
  if (!activeQrId || tab !== 'qr') return;
  try {
    const qs = new URLSearchParams({
      qr_id: activeQrId,
      sound_enabled: $('soundChk').checked ? 'true' : 'false',
      auto_start: $('autoChk').checked ? 'true' : 'false',
    });
    const res = await fetch('/api/qr/status?' + qs.toString());
    const d = await res.json();
    if (!res.ok || !d.ok) return;
    if (d.status === 'pending') {
      const rem = d.expires_in ? ('（剩余 ' + d.expires_in + ' 秒）') : '';
      setQrState('等待手机「舰桥」App 扫码登录' + rem, '');
    } else if (d.status === 'scanned') {
      const who = d.display_name ? ('（' + d.display_name + '）') : '';
      setQrState('✅ 手机已扫码' + who + '，请在手机端点击「确认登录」', 'ok');
    } else if (d.status === 'confirmed') {
      stopQrPoll();
      activeQrId = '';
      currentMode = d.role === 'admin' ? 'admin' : 'user';
      hasAccountSession = true;
      reauthOpen = false;
      const roleLabel = d.role === 'admin' ? '管理员' : '客户';
      const who = d.display_name ? (roleLabel + ' · ' + d.display_name) : roleLabel;
      $('accountSessionText').textContent = '当前已登录：' + who;
      setQrState('🎉 扫码登录成功（' + who + '）！托盘提醒已生效，可以直接关闭此窗口。', 'ok');
      showMsg('✅ 已通过手机扫码登录为 ' + who + '，托盘后台监听已立即生效！', false);
    } else if (d.status === 'cancelled') {
      stopQrPoll();
      activeQrId = '';
      setQrState('手机端已取消本次登录，请点击下方「刷新二维码」重新扫码', 'err');
    } else if (d.status === 'expired') {
      stopQrPoll();
      activeQrId = '';
      setQrState('二维码已过期，请点击下方「刷新二维码」重新获取', 'err');
    }
  } catch (_) {}
}

function updatePanels() {
  const showLoggedIn = hasAccountSession && !reauthOpen;
  $('accountSessionBox').classList.toggle('hidden', !hasAccountSession);
  $('smsFormBox').classList.toggle('hidden', showLoggedIn);
  if (tab === 'qr') {
    $('saveBtn').classList.add('hidden');
  } else {
    $('saveBtn').classList.remove('hidden');
    if (tab === 'sms') {
      $('saveBtn').textContent = showLoggedIn ? '保存提醒设置' : '验证码登录并生效';
    } else {
      $('saveBtn').textContent = '保存并立即生效';
    }
  }
}

function setTab(t) {
  tab = (t === 'qr' || t === 'sms' || t === 'room') ? t : 'qr';
  $('tabQr').classList.toggle('active', tab === 'qr');
  $('tabSms').classList.toggle('active', tab === 'sms');
  $('tabRoom').classList.toggle('active', tab === 'room');
  $('qrBox').classList.toggle('hidden', tab !== 'qr');
  $('smsBox').classList.toggle('hidden', tab !== 'sms');
  $('roomBox').classList.toggle('hidden', tab !== 'room');
  updatePanels();
  if (tab === 'qr') {
    if (!activeQrId) createAndStartQr();
  } else {
    stopQrPoll();
  }
}

function startCooldown(sec) {
  if (!sec || sec <= 0) return;
  if (cooldownTimer) clearInterval(cooldownTimer);
  cooldownSec = sec;
  const renderBtn = () => {
    const btn = $('sendSmsBtn');
    if (cooldownSec > 0) {
      btn.disabled = true;
      btn.textContent = cooldownSec + 's 后重试';
    } else {
      btn.disabled = false;
      btn.textContent = '获取验证码';
      clearInterval(cooldownTimer);
      cooldownTimer = null;
    }
  };
  renderBtn();
  cooldownTimer = setInterval(() => {
    cooldownSec -= 1;
    renderBtn();
  }, 1000);
}

$('tabQr').onclick = () => setTab('qr');
$('tabSms').onclick = () => setTab('sms');
$('tabRoom').onclick = () => setTab('room');
$('qrRefreshBtn').onclick = () => createAndStartQr();
$('reauthBtn').onclick = () => { reauthOpen = true; updatePanels(); };

$('logoutBtn').onclick = async () => {
  const res = await fetch('/api/user/logout', { method: 'POST', headers: {'Content-Type': 'application/json'}, body: '{}' });
  const d = await res.json();
  if (!res.ok || !d.ok) {
    showMsg(d.error || '退出失败', true);
    return;
  }
  hasAccountSession = false;
  reauthOpen = true;
  updatePanels();
  showMsg('已退出并清除本地会话，可重新输入手机号验证登录或切换手机扫码登录。', false);
};

$('sendSmsBtn').onclick = async () => {
  if (cooldownSec > 0) return;
  const phone = $('smsPhone').value.trim();
  if (!/^1[3-9]\d{9}$/.test(phone)) {
    showMsg('请输入有效的 11 位中国大陆手机号', true);
    return;
  }
  const btn = $('sendSmsBtn');
  btn.disabled = true;
  btn.textContent = '发送中...';
  try {
    const res = await fetch('/api/sms/send', {
      method: 'POST',
      headers: {'Content-Type': 'application/json'},
      body: JSON.stringify({
        server_url: $('smsServerURL').value.trim(),
        phone,
      })
    });
    const d = await res.json();
    if (res.ok && d.ok) {
      startCooldown(d.cooldown_seconds || 60);
      showMsg('验证码已发送至 ' + (d.phone_masked || phone) + '，请查收短信。', false);
    } else {
      btn.disabled = false;
      btn.textContent = '获取验证码';
      if (d.code === 'SMS_COOLDOWN' && d.retry_after > 0) {
        startCooldown(d.retry_after);
      }
      showMsg(d.error || '发送验证码失败', true);
    }
  } catch (e) {
    btn.disabled = false;
    btn.textContent = '获取验证码';
    showMsg('网络异常：' + e.message, true);
  }
};

function applyLoadedConfig(c) {
  currentMode = c.mode || 'room';
  hasAccountSession = !!(c.has_user_session || c.has_admin_session);
  reauthOpen = !hasAccountSession;
  let label = '已登录账号';
  if (c.mode === 'admin' && c.has_admin_session) {
    label = ['管理员', c.admin_staff_name, c.admin_phone_masked].filter(Boolean).join(' · ');
  } else if (c.has_user_session) {
    label = ['客户', c.user_nickname, c.user_phone_masked].filter(Boolean).join(' · ');
  }
  $('accountSessionText').textContent = '当前已登录：' + label;
  const srv = c.server_url || 'https://chat.aibbm.cn';
  $('qrServerURL').value = srv;
  $('smsServerURL').value = srv;
  $('roomURL').value = c.room_url || '';
  $('soundChk').checked = !!c.sound_enabled;
  $('autoChk').checked = !!c.auto_start;
  if (!c.is_ready) {
    setTab('qr');
  } else if (c.mode === 'room') {
    setTab('room');
  } else {
    setTab('sms');
  }
}

fetch('/api/config').then(r => r.json()).then(applyLoadedConfig);

$('saveBtn').onclick = async () => {
  if (tab === 'sms' && (!hasAccountSession || reauthOpen)) {
    const phone = $('smsPhone').value.trim();
    const code = $('smsCode').value.trim();
    if (!/^1[3-9]\d{9}$/.test(phone)) {
      showMsg('请输入有效的 11 位中国大陆手机号', true);
      return;
    }
    if (!code) {
      showMsg('请输入短信验证码', true);
      return;
    }
    $('saveBtn').disabled = true;
    try {
      const res = await fetch('/api/sms/login', {
        method: 'POST',
        headers: {'Content-Type': 'application/json'},
        body: JSON.stringify({
          server_url: $('smsServerURL').value.trim(),
          phone,
          code,
          nickname: '',
          sound_enabled: $('soundChk').checked,
          auto_start: $('autoChk').checked,
        })
      });
      const d = await res.json();
      if (!res.ok || !d.ok) {
        showMsg(d.error || '登录失败', true);
        return;
      }
      currentMode = d.role === 'admin' ? 'admin' : 'user';
      hasAccountSession = true;
      reauthOpen = false;
      $('smsCode').value = '';
      const roleLabel = d.role === 'admin' ? '管理员' : '客户';
      const who = d.display_name ? (roleLabel + ' · ' + d.display_name) : roleLabel;
      $('accountSessionText').textContent = '当前已登录：' + who;
      updatePanels();
      showMsg('✅ 登录成功（已识别为 ' + who + '）并立即生效！现在可以直接关闭此设置窗口，程序会在右下角托盘持续监听新消息。', false);
    } finally {
      $('saveBtn').disabled = false;
    }
    return;
  }

  const targetMode = tab === 'room' ? 'room' : (currentMode === 'admin' ? 'admin' : 'user');
  const res = await fetch('/api/config', {
    method: 'POST',
    headers: {'Content-Type': 'application/json'},
    body: JSON.stringify({
      mode: targetMode,
      room_url: $('roomURL').value.trim(),
      server_url: $('smsServerURL').value.trim(),
      sound_enabled: $('soundChk').checked,
      auto_start: $('autoChk').checked,
    })
  });
  const d = await res.json();
  if (!res.ok || !d.ok) {
    showMsg(d.error || '保存失败', true);
    return;
  }
  showMsg('✅ 已保存并连接生效！现在可以直接关闭此设置窗口，程序会在右下角托盘继续监听新消息。', false);
};
</script>
</body>
</html>`
