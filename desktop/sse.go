package main

import (
	"bufio"
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"math"
	"net/http"
	"strconv"
	"strings"
	"sync"
	"time"
)

var (
	errUserAuthExpired  = errors.New("HTTP 401 user session expired")
	errAdminAuthExpired = errors.New("HTTP 401 admin session expired")
)

type Notification struct {
	MsgID      int64
	RoomToken  string
	RoomName   string
	Workspace  string
	SenderName string
	SenderRole string
	Body       string
	TargetURL  string
}

type Listener struct {
	mu            sync.RWMutex
	cfg           Config
	onNotify      func(Notification)
	onStatus      func(connected bool, detail string)
	onAuthExpired func()
	client        *http.Client
	cancel        context.CancelFunc
}

func NewListener(cfg Config, onNotify func(Notification), onStatus func(bool, string)) *Listener {
	return &Listener{
		cfg:      cfg,
		onNotify: onNotify,
		onStatus: onStatus,
		client:   &http.Client{},
	}
}

func (l *Listener) SetOnAuthExpired(fn func()) {
	l.mu.Lock()
	l.onAuthExpired = fn
	l.mu.Unlock()
}

func (l *Listener) Restart(parent context.Context, cfg Config) {
	l.mu.Lock()
	if l.cancel != nil {
		l.cancel()
	}
	l.cfg = cfg
	ctx, cancel := context.WithCancel(parent)
	l.cancel = cancel
	l.mu.Unlock()

	if !cfg.IsReady() {
		if l.onStatus != nil {
			if cfg.Mode == ModeUser {
				l.onStatus(false, "未登录，请打开设置验证手机号")
			} else {
				l.onStatus(false, "未配置聊天室")
			}
		}
		return
	}
	go l.runLoop(ctx, cfg)
}

func (l *Listener) Stop() {
	l.mu.Lock()
	if l.cancel != nil {
		l.cancel()
		l.cancel = nil
	}
	l.mu.Unlock()
}

func (l *Listener) runLoop(ctx context.Context, cfg Config) {
	var lastID int64
	for {
		select {
		case <-ctx.Done():
			return
		default:
		}
		var err error
		switch cfg.Mode {
		case ModeAdmin:
			err = l.consumeAdminSSE(ctx, cfg)
		case ModeUser:
			err = l.consumeUserSSE(ctx, cfg)
		default:
			lastID, err = l.consumeRoomSSE(ctx, cfg, lastID)
		}
		if ctx.Err() != nil {
			return
		}
		if errors.Is(err, errUserAuthExpired) || errors.Is(err, errAdminAuthExpired) {
			if l.onStatus != nil {
				if errors.Is(err, errAdminAuthExpired) {
					l.onStatus(false, "管理员会话已过期，请重新扫码或密码登录")
				} else {
					l.onStatus(false, "登录已过期，请重新扫码或验证码登录")
				}
			}
			l.mu.RLock()
			cb := l.onAuthExpired
			l.mu.RUnlock()
			if cb != nil {
				cb()
			}
			return
		}
		if l.onStatus != nil {
			msg := "连接断开，3秒后重连"
			if err != nil && strings.Contains(err.Error(), "401") {
				msg = "管理密码无效，请重新配置"
			}
			l.onStatus(false, msg)
		}
		select {
		case <-ctx.Done():
			return
		case <-time.After(3 * time.Second):
		}
	}
}

func (l *Listener) fetchRoomMeta(ctx context.Context, serverURL, token string) (string, int64) {
	metaCtx, cancel := context.WithTimeout(ctx, 8*time.Second)
	defer cancel()
	roomName := "舰桥"
	if req, err := http.NewRequestWithContext(metaCtx, http.MethodGet, serverURL+"/api/rooms/"+token, nil); err == nil {
		if resp, rerr := l.client.Do(req); rerr == nil {
			var out struct {
				Room struct {
					Name string `json:"name"`
				} `json:"room"`
			}
			_ = json.NewDecoder(resp.Body).Decode(&out)
			_ = resp.Body.Close()
			if strings.TrimSpace(out.Room.Name) != "" {
				roomName = strings.TrimSpace(out.Room.Name)
			}
		}
	}
	var latestID int64
	if req, err := http.NewRequestWithContext(metaCtx, http.MethodGet, serverURL+"/api/rooms/"+token+"/messages?limit=1", nil); err == nil {
		if resp, rerr := l.client.Do(req); rerr == nil {
			var out struct {
				Messages []struct {
					ID int64 `json:"id"`
				} `json:"messages"`
			}
			_ = json.NewDecoder(resp.Body).Decode(&out)
			_ = resp.Body.Close()
			if len(out.Messages) > 0 {
				latestID = out.Messages[len(out.Messages)-1].ID
			}
		}
	}
	return roomName, latestID
}

func (l *Listener) consumeRoomSSE(ctx context.Context, cfg Config, lastID int64) (int64, error) {
	serverURL, token := ParseRoomURL(cfg.RoomURL)
	if serverURL == "" || token == "" {
		return lastID, fmt.Errorf("invalid room url")
	}
	roomName, initialLatest := l.fetchRoomMeta(ctx, serverURL, token)
	if lastID == 0 && initialLatest > 0 {
		lastID = initialLatest
	}

	sseURL := serverURL + "/api/rooms/" + token + "/events"
	if lastID > 0 {
		sseURL += "?after_id=" + strconv.FormatInt(lastID, 10)
	}
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, sseURL, nil)
	if err != nil {
		return lastID, err
	}
	if lastID > 0 {
		req.Header.Set("Last-Event-ID", strconv.FormatInt(lastID, 10))
	}
	resp, err := l.client.Do(req)
	if err != nil {
		return lastID, err
	}
	defer resp.Body.Close()
	if resp.StatusCode >= 400 {
		return lastID, fmt.Errorf("HTTP %d", resp.StatusCode)
	}
	if l.onStatus != nil {
		l.onStatus(true, "已连接 · "+roomName)
	}

	sc := bufio.NewScanner(resp.Body)
	sc.Buffer(make([]byte, 0, 64*1024), 1024*1024)
	for sc.Scan() {
		line := sc.Text()
		if !strings.HasPrefix(line, "data:") {
			continue
		}
		raw := strings.TrimSpace(line[5:])
		var m struct {
			ID             int64  `json:"id"`
			SenderRole     string `json:"sender_role"`
			SenderName     string `json:"sender_name"`
			Content        string `json:"content"`
			AttachmentName string `json:"attachment_name"`
		}
		if json.Unmarshal([]byte(raw), &m) != nil || m.ID <= 0 {
			continue
		}
		if m.ID <= lastID {
			continue
		}
		lastID = m.ID
		body := strings.TrimSpace(m.Content)
		if body == "" && m.AttachmentName != "" {
			body = "[附件] " + m.AttachmentName
		}
		if l.onNotify != nil {
			l.onNotify(Notification{
				MsgID:      m.ID,
				RoomToken:  token,
				RoomName:   roomName,
				SenderName: m.SenderName,
				SenderRole: m.SenderRole,
				Body:       truncateRunes(body, 110),
				TargetURL:  serverURL + "/r/" + token,
			})
		}
	}
	return lastID, sc.Err()
}

func (l *Listener) consumeAdminSSE(ctx context.Context, cfg Config) error {
	serverURL := strings.TrimRight(cfg.ServerURL, "/")
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, serverURL+"/api/admin/events", nil)
	if err != nil {
		return err
	}
	hasAdminSession := strings.TrimSpace(cfg.AdminSessionToken) != ""
	hasAdminPwd := strings.TrimSpace(cfg.AdminPassword) != ""
	if hasAdminSession {
		tok := strings.TrimSpace(cfg.AdminSessionToken)
		req.Header.Set("X-Admin-Session", tok)
		req.Header.Set("Cookie", "webchat_admin_session="+tok)
	}
	if hasAdminPwd {
		req.Header.Set("X-Admin-Password", cfg.AdminPassword)
	}
	resp, err := l.client.Do(req)
	if err != nil {
		return err
	}
	defer resp.Body.Close()
	if resp.StatusCode == http.StatusUnauthorized && hasAdminSession && !hasAdminPwd {
		return errAdminAuthExpired
	}
	if resp.StatusCode >= 400 {
		return fmt.Errorf("HTTP %d", resp.StatusCode)
	}
	if l.onStatus != nil {
		l.onStatus(true, "已连接 · 监控全部项目群")
	}

	sc := bufio.NewScanner(resp.Body)
	sc.Buffer(make([]byte, 0, 64*1024), 1024*1024)
	eventType := "message"
	for sc.Scan() {
		line := sc.Text()
		if line == "" {
			eventType = "message"
			continue
		}
		if strings.HasPrefix(line, "event:") {
			eventType = strings.TrimSpace(line[6:])
			continue
		}
		if !strings.HasPrefix(line, "data:") {
			continue
		}
		if strings.EqualFold(eventType, "read") {
			continue
		}
		raw := strings.TrimSpace(line[5:])
		var ev struct {
			RoomToken string `json:"room_token"`
			RoomName  string `json:"room_name"`
			Workspace string `json:"workspace"`
			RoomURL   string `json:"room_url"`
			Message   struct {
				ID             int64  `json:"id"`
				SenderRole     string `json:"sender_role"`
				SenderName     string `json:"sender_name"`
				Content        string `json:"content"`
				AttachmentName string `json:"attachment_name"`
			} `json:"message"`
		}
		if json.Unmarshal([]byte(raw), &ev) != nil || ev.Message.ID <= 0 {
			continue
		}
		// Optionally suppress self-sent staff notifications
		ignoreName := strings.TrimSpace(cfg.IgnoreStaffName)
		if ignoreName == "" {
			ignoreName = strings.TrimSpace(cfg.AdminStaffName)
		}
		if ev.Message.SenderRole == "staff" && ignoreName != "" &&
			strings.EqualFold(strings.TrimSpace(ev.Message.SenderName), ignoreName) {
			continue
		}
		target := strings.TrimSpace(ev.RoomURL)
		if target == "" || !strings.HasPrefix(target, "http") {
			target = serverURL + "/r/" + ev.RoomToken
		}
		body := strings.TrimSpace(ev.Message.Content)
		if body == "" && ev.Message.AttachmentName != "" {
			body = "[附件] " + ev.Message.AttachmentName
		}
		rname := strings.TrimSpace(ev.RoomName)
		if rname == "" {
			rname = ev.Workspace
		}
		if l.onNotify != nil {
			l.onNotify(Notification{
				MsgID:      ev.Message.ID,
				RoomToken:  ev.RoomToken,
				RoomName:   rname,
				Workspace:  ev.Workspace,
				SenderName: ev.Message.SenderName,
				SenderRole: ev.Message.SenderRole,
				Body:       truncateRunes(body, 110),
				TargetURL:  target,
			})
		}
	}
	return sc.Err()
}

func (l *Listener) consumeUserSSE(ctx context.Context, cfg Config) error {
	serverURL := strings.TrimRight(strings.TrimSpace(cfg.ServerURL), "/")
	if serverURL == "" {
		serverURL = DefaultServerURL
	}
	token := strings.TrimSpace(cfg.UserSessionToken)
	if token == "" {
		return errUserAuthExpired
	}
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, serverURL+"/api/users/events", nil)
	if err != nil {
		return err
	}
	req.Header.Set("Accept", "text/event-stream")
	req.Header.Set("Cache-Control", "no-cache")
	req.Header.Set("X-User-Session", token)
	req.Header.Set("Cookie", "webchat_user_session="+token)

	resp, err := l.client.Do(req)
	if err != nil {
		return err
	}
	defer resp.Body.Close()
	if resp.StatusCode == http.StatusUnauthorized {
		return errUserAuthExpired
	}
	if resp.StatusCode >= 400 {
		return fmt.Errorf("HTTP %d", resp.StatusCode)
	}
	if l.onStatus != nil {
		l.onStatus(true, "已连接 · "+cfg.DisplayUserIdentity())
	}

	sc := bufio.NewScanner(resp.Body)
	sc.Buffer(make([]byte, 0, 64*1024), 1024*1024)
	eventType := "message"
	for sc.Scan() {
		line := sc.Text()
		if line == "" {
			eventType = "message"
			continue
		}
		if strings.HasPrefix(line, "event:") {
			eventType = strings.TrimSpace(line[6:])
			continue
		}
		if !strings.HasPrefix(line, "data:") {
			continue
		}
		if strings.EqualFold(eventType, "read") {
			continue
		}
		raw := strings.TrimSpace(line[5:])
		var ev struct {
			RoomToken string `json:"room_token"`
			RoomName  string `json:"room_name"`
			Workspace string `json:"workspace"`
			RoomURL   string `json:"room_url"`
			Message   struct {
				ID             int64  `json:"id"`
				SenderRole     string `json:"sender_role"`
				SenderName     string `json:"sender_name"`
				SenderID       string `json:"sender_id"`
				Content        string `json:"content"`
				AttachmentName string `json:"attachment_name"`
			} `json:"message"`
		}
		if json.Unmarshal([]byte(raw), &ev) != nil || ev.Message.ID <= 0 {
			continue
		}
		// Suppress self-sent customer messages
		if strings.EqualFold(ev.Message.SenderRole, "customer") && strings.TrimSpace(cfg.UserID) != "" &&
			strings.TrimSpace(ev.Message.SenderID) == strings.TrimSpace(cfg.UserID) {
			continue
		}
		target := strings.TrimSpace(ev.RoomURL)
		if target == "" || !strings.HasPrefix(target, "http") {
			target = serverURL + "/r/" + ev.RoomToken
		}
		body := strings.TrimSpace(ev.Message.Content)
		if body == "" && ev.Message.AttachmentName != "" {
			body = "[附件] " + ev.Message.AttachmentName
		}
		rname := strings.TrimSpace(ev.RoomName)
		if rname == "" {
			rname = ev.Workspace
		}
		if rname == "" {
			rname = "舰桥"
		}
		if l.onNotify != nil {
			l.onNotify(Notification{
				MsgID:      ev.Message.ID,
				RoomToken:  ev.RoomToken,
				RoomName:   rname,
				Workspace:  ev.Workspace,
				SenderName: ev.Message.SenderName,
				SenderRole: ev.Message.SenderRole,
				Body:       truncateRunes(body, 110),
				TargetURL:  target,
			})
		}
	}
	return sc.Err()
}

func truncateRunes(s string, max int) string {
	r := []rune(s)
	if len(r) <= max {
		return s
	}
	return string(r[:max-1]) + "…"
}

// BuildChimeWAV synthesizes a crisp, pleasant 16-bit PCM WAV two-tone chime (880Hz -> 1174.66Hz) in memory.
func BuildChimeWAV() []byte {
	const (
		sampleRate = 22050
		durationMs = 340
		numSamples = sampleRate * durationMs / 1000
		dataBytes  = numSamples * 2
	)
	buf := make([]byte, 44+dataBytes)
	copy(buf[0:4], "RIFF")
	putLE32(buf[4:8], uint32(36+dataBytes))
	copy(buf[8:12], "WAVE")
	copy(buf[12:16], "fmt ")
	putLE32(buf[16:20], 16)
	putLE16(buf[20:22], 1) // PCM
	putLE16(buf[22:24], 1) // mono
	putLE32(buf[24:28], sampleRate)
	putLE32(buf[28:32], sampleRate*2)
	putLE16(buf[32:34], 2)
	putLE16(buf[34:36], 16)
	copy(buf[36:40], "data")
	putLE32(buf[40:44], uint32(dataBytes))

	for i := 0; i < numSamples; i++ {
		t := float64(i) / float64(sampleRate)
		var v float64
		// First note: 880 Hz (0.00s - 0.16s)
		if t < 0.16 {
			env := math.Min(1, t/0.012) * math.Exp(-t*18)
			v += 0.42 * env * math.Sin(2*math.Pi*880*t)
		}
		// Second note: 1174.66 Hz (0.09s - 0.34s)
		if t >= 0.09 {
			t2 := t - 0.09
			env := math.Min(1, t2/0.012) * math.Exp(-t2*13)
			v += 0.38 * env * math.Sin(2*math.Pi*1174.66*t2)
		}
		if v > 1 {
			v = 1
		} else if v < -1 {
			v = -1
		}
		s := int16(v * 28000)
		putLE16(buf[44+i*2:44+i*2+2], uint16(s))
	}
	return buf
}

func putLE16(b []byte, v uint16) {
	b[0] = byte(v)
	b[1] = byte(v >> 8)
}

func putLE32(b []byte, v uint32) {
	b[0] = byte(v)
	b[1] = byte(v >> 8)
	b[2] = byte(v >> 16)
	b[3] = byte(v >> 24)
}
