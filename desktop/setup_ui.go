package main

import (
	"bytes"
	"encoding/json"
	"fmt"
	"io"
	"net"
	"net/http"
	"strings"
	"sync"
	"time"
)

// SetupServer exposes a tiny loopback-only HTML settings page so users can configure
// customer SMS login / room URL / admin mode with zero CLI and no browser CORS issues.
type SetupServer struct {
	mu         sync.RWMutex
	cfg        Config
	url        string
	onApply    func(Config) error
	httpClient *http.Client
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
	}
	mux := http.NewServeMux()
	mux.HandleFunc("GET /", s.handlePage)
	mux.HandleFunc("GET /api/config", s.handleGet)
	mux.HandleFunc("POST /api/config", s.handlePost)
	mux.HandleFunc("POST /api/sms/send", s.handleSmsSend)
	mux.HandleFunc("POST /api/sms/login", s.handleSmsLogin)
	mux.HandleFunc("POST /api/user/logout", s.handleUserLogout)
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
		"mode":              c.Mode,
		"server_url":        c.ServerURL,
		"room_url":          c.RoomURL,
		"has_password":      c.AdminPassword != "" || c.AdminSessionToken != "",
		"ignore_staff_name": c.IgnoreStaffName,
		"has_user_session":  c.UserSessionToken != "",
		"user_phone_masked": c.UserPhoneMasked,
		"user_nickname":     c.UserNickname,
		"sound_enabled":     c.SoundEnabled,
		"auto_start":        c.AutoStart,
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
	next.IgnoreStaffName = strings.TrimSpace(in.IgnoreStaffName)
	next.SoundEnabled = in.SoundEnabled
	next.AutoStart = in.AutoStart

	if next.Mode != ModeAdmin && next.Mode != ModeUser {
		next.Mode = ModeRoom
	}
	if !next.IsReady() {
		msg := "请填写完整的聊天室永久链接或管理密码"
		if next.Mode == ModeUser {
			msg = "请先通过手机号获取短信验证码完成登录"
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
		SessionToken string `json:"session_token"`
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

	tok := strings.TrimSpace(parsed.SessionToken)
	if tok == "" {
		for _, c := range resp.Cookies() {
			if c.Name == "webchat_user_session" && strings.TrimSpace(c.Value) != "" {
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
	next.Mode = ModeUser
	next.ServerURL = serverURL
	next.UserSessionToken = tok
	next.UserID = strings.TrimSpace(parsed.User.UserID)
	next.UserPhoneMasked = strings.TrimSpace(parsed.User.PhoneMasked)
	next.UserNickname = strings.TrimSpace(parsed.User.Nickname)
	next.SoundEnabled = in.SoundEnabled
	next.AutoStart = in.AutoStart

	if err := s.onApply(next); err != nil {
		writeJSON(w, http.StatusInternalServerError, map[string]any{"ok": false, "error": err.Error()})
		return
	}
	s.UpdateConfig(next)

	writeJSON(w, http.StatusOK, map[string]any{
		"ok": true,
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

	if prev.UserSessionToken != "" {
		serverURL := normalizeServerURL(prev.ServerURL, DefaultServerURL)
		if req, err := http.NewRequestWithContext(r.Context(), http.MethodPost, serverURL+"/api/users/logout", strings.NewReader("{}")); err == nil {
			req.Header.Set("Content-Type", "application/json")
			req.Header.Set("X-User-Session", prev.UserSessionToken)
			req.Header.Set("Cookie", "webchat_user_session="+prev.UserSessionToken)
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
  .card { max-width:500px; margin:0 auto; background:#fff; border:1px solid #e5e9f0; border-radius:16px; padding:24px; box-shadow:0 8px 24px rgba(15,23,42,.06); }
  h1 { font-size:18px; margin:0 0 6px; }
  .sub { font-size:13px; color:#64748b; margin:0 0 18px; line-height:1.5; }
  .tabs { display:flex; gap:6px; margin-bottom:16px; }
  .tab { flex:1; padding:9px 6px; border-radius:10px; border:1px solid #e2e8f0; background:#f8fafc; cursor:pointer; font-weight:600; font-size:12px; color:#475569; }
  .tab.active { background:#f0fdfa; border-color:#0f766e; color:#0f766e; }
  .field { margin-bottom:12px; }
  label { display:block; font-size:12px; font-weight:600; color:#475569; margin-bottom:5px; }
  input[type=text], input[type=password], input[type=tel] { width:100%; box-sizing:border-box; padding:9px 12px; border:1px solid #cbd5e1; border-radius:10px; font-size:14px; outline:none; }
  input:focus { border-color:#0f766e; }
  .row { display:flex; gap:8px; align-items:center; }
  .row input { flex:1; }
  .btn-sms { white-space:nowrap; padding:9px 14px; border:none; border-radius:10px; background:#0f766e; color:#fff; font-size:13px; font-weight:600; cursor:pointer; }
  .btn-sms:disabled { opacity:.55; cursor:not-allowed; }
  .session-box { background:#f0fdfa; border:1px solid #99f6e4; border-radius:10px; padding:12px; margin-bottom:12px; font-size:13px; color:#115e59; }
  .session-actions { display:flex; gap:8px; margin-top:8px; }
  .btn-ghost { padding:6px 10px; border:1px solid #cbd5e1; border-radius:8px; background:#fff; color:#334155; font-size:12px; font-weight:600; cursor:pointer; }
  .btn-danger { padding:6px 10px; border:1px solid #fecaca; border-radius:8px; background:#fef2f2; color:#dc2626; font-size:12px; font-weight:600; cursor:pointer; }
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
    <button class="tab active" id="tabUser" type="button">客户手机验证码登录</button>
    <button class="tab" id="tabRoom" type="button">客户单群模式</button>
    <button class="tab" id="tabAdmin" type="button">团队全部项目模式</button>
  </div>

  <div id="userBox">
    <div id="userSessionBox" class="session-box hidden">
      <div id="userSessionText">已登录客户账号</div>
      <div class="session-actions">
        <button class="btn-ghost" id="reauthBtn" type="button">重新验证登录</button>
        <button class="btn-danger" id="logoutBtn" type="button">退出清除会话</button>
      </div>
    </div>
    <div id="userFormBox">
      <div class="field">
        <label>服务端地址</label>
        <input id="userServerURL" type="text" value="https://chat.aibbm.cn">
      </div>
      <div class="field">
        <label>手机号（接收本人全部项目消息提醒）</label>
        <input id="userPhone" type="tel" maxlength="11" placeholder="请输入 11 位中国大陆手机号">
      </div>
      <div class="field">
        <label>短信验证码</label>
        <div class="row">
          <input id="userSmsCode" type="text" maxlength="6" placeholder="请输入 6 位验证码">
          <button class="btn-sms" id="sendSmsBtn" type="button">获取验证码</button>
        </div>
      </div>
      <div class="field">
        <label>昵称（选填）</label>
        <input id="userNickname" type="text" placeholder="例如：张经理（可选）">
      </div>
    </div>
  </div>

  <div id="roomBox" class="hidden">
    <div class="field">
      <label>项目聊天室永久 URL</label>
      <input id="roomURL" type="text" placeholder="例如：https://chat.aibbm.cn/r/0123456789abcdef01234567">
    </div>
  </div>

  <div id="adminBox" class="hidden">
    <div class="field">
      <label>服务端地址</label>
      <input id="serverURL" type="text" value="https://chat.aibbm.cn">
    </div>
    <div class="field">
      <label>管理后台密码</label>
      <input id="adminPwd" type="password" placeholder="输入管理后台密码（留空保持不变）">
    </div>
    <div class="field">
      <label>忽略本人官方发言昵称（避免自己发消息给自己响铃）</label>
      <input id="ignoreStaff" type="text" placeholder="例如：客服昵称（可选）">
    </div>
  </div>

  <label class="chk"><input id="soundChk" type="checkbox" checked> 开启新消息提示音</label>
  <label class="chk"><input id="autoChk" type="checkbox" checked> 开机自动启动（托盘静默常驻）</label>
  <button class="btn" id="saveBtn" type="button">登录并立即生效</button>
  <div class="msg hidden" id="statusMsg"></div>
</div>
<script>
let mode = 'user';
let hasUserSession = false;
let reauthOpen = false;
let cooldownSec = 0;
let cooldownTimer = null;
const $ = id => document.getElementById(id);

function showMsg(text, isErr) {
  const el = $('statusMsg');
  el.classList.remove('hidden', 'err');
  if (isErr) el.classList.add('err');
  el.textContent = text;
}

function updateUserPanel() {
  const showLoggedIn = hasUserSession && !reauthOpen;
  $('userSessionBox').classList.toggle('hidden', !hasUserSession);
  $('userFormBox').classList.toggle('hidden', showLoggedIn);
  if (mode === 'user') {
    $('saveBtn').textContent = showLoggedIn ? '保存提醒设置' : '验证码登录并生效';
  } else {
    $('saveBtn').textContent = '保存并立即生效';
  }
}

function setMode(m) {
  mode = (m === 'admin' || m === 'user') ? m : 'room';
  $('tabUser').classList.toggle('active', mode === 'user');
  $('tabRoom').classList.toggle('active', mode === 'room');
  $('tabAdmin').classList.toggle('active', mode === 'admin');
  $('userBox').classList.toggle('hidden', mode !== 'user');
  $('roomBox').classList.toggle('hidden', mode !== 'room');
  $('adminBox').classList.toggle('hidden', mode !== 'admin');
  updateUserPanel();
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

$('tabUser').onclick = () => setMode('user');
$('tabRoom').onclick = () => setMode('room');
$('tabAdmin').onclick = () => setMode('admin');
$('reauthBtn').onclick = () => { reauthOpen = true; updateUserPanel(); };

$('logoutBtn').onclick = async () => {
  const res = await fetch('/api/user/logout', { method: 'POST', headers: {'Content-Type': 'application/json'}, body: '{}' });
  const d = await res.json();
  if (!res.ok || !d.ok) {
    showMsg(d.error || '退出失败', true);
    return;
  }
  hasUserSession = false;
  reauthOpen = true;
  updateUserPanel();
  showMsg('已退出并清除本地客户会话，可重新输入手机号验证登录。', false);
};

$('sendSmsBtn').onclick = async () => {
  if (cooldownSec > 0) return;
  const phone = $('userPhone').value.trim();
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
        server_url: $('userServerURL').value.trim(),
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
  hasUserSession = !!c.has_user_session;
  reauthOpen = !hasUserSession;
  const label = [c.user_nickname, c.user_phone_masked].filter(Boolean).join(' · ') || '已登录客户账号';
  $('userSessionText').textContent = '当前已登录：' + label;
  $('userServerURL').value = c.server_url || 'https://chat.aibbm.cn';
  $('userNickname').value = c.user_nickname || '';
  $('roomURL').value = c.room_url || '';
  $('serverURL').value = c.server_url || 'https://chat.aibbm.cn';
  $('ignoreStaff').value = c.ignore_staff_name || '';
  $('soundChk').checked = !!c.sound_enabled;
  $('autoChk').checked = !!c.auto_start;
  setMode(c.mode || 'room');
}

fetch('/api/config').then(r => r.json()).then(applyLoadedConfig);

$('saveBtn').onclick = async () => {
  if (mode === 'user' && (!hasUserSession || reauthOpen)) {
    const phone = $('userPhone').value.trim();
    const code = $('userSmsCode').value.trim();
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
          server_url: $('userServerURL').value.trim(),
          phone,
          code,
          nickname: $('userNickname').value.trim(),
          sound_enabled: $('soundChk').checked,
          auto_start: $('autoChk').checked,
        })
      });
      const d = await res.json();
      if (!res.ok || !d.ok) {
        showMsg(d.error || '登录失败', true);
        return;
      }
      hasUserSession = true;
      reauthOpen = false;
      $('userSmsCode').value = '';
      const u = d.user || {};
      const label = [u.nickname, u.phone_masked].filter(Boolean).join(' · ') || '已登录客户账号';
      $('userSessionText').textContent = '当前已登录：' + label;
      updateUserPanel();
      showMsg('✅ 验证码登录成功并已连接生效！现在可以直接关闭此设置窗口，程序会在右下角托盘持续监听您的全部项目新消息。', false);
    } finally {
      $('saveBtn').disabled = false;
    }
    return;
  }

  const res = await fetch('/api/config', {
    method: 'POST',
    headers: {'Content-Type': 'application/json'},
    body: JSON.stringify({
      mode,
      room_url: $('roomURL').value.trim(),
      server_url: (mode === 'user' ? $('userServerURL').value : $('serverURL').value).trim(),
      admin_password: $('adminPwd').value,
      ignore_staff_name: $('ignoreStaff').value.trim(),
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
