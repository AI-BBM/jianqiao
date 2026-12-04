package main

import (
	"encoding/json"
	"fmt"
	"net"
	"net/http"
	"strings"
	"sync"
)

// SetupServer exposes a tiny loopback-only HTML settings page so users can configure room URL / admin mode with zero CLI.
type SetupServer struct {
	mu      sync.RWMutex
	cfg     Config
	url     string
	onApply func(Config) error
}

func StartSetupServer(initial Config, onApply func(Config) error) (*SetupServer, error) {
	ln, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		return nil, err
	}
	s := &SetupServer{
		cfg:     initial,
		url:     "http://" + ln.Addr().String(),
		onApply: onApply,
	}
	mux := http.NewServeMux()
	mux.HandleFunc("GET /", s.handlePage)
	mux.HandleFunc("GET /api/config", s.handleGet)
	mux.HandleFunc("POST /api/config", s.handlePost)
	go func() { _ = http.Serve(ln, mux) }()
	return s, nil
}

func (s *SetupServer) URL() string { return s.url }

func (s *SetupServer) UpdateConfig(cfg Config) {
	s.mu.Lock()
	s.cfg = cfg
	s.mu.Unlock()
}

func (s *SetupServer) handleGet(w http.ResponseWriter, _ *http.Request) {
	s.mu.RLock()
	c := s.cfg
	s.mu.RUnlock()
	w.Header().Set("Content-Type", "application/json; charset=utf-8")
	_ = json.NewEncoder(w).Encode(map[string]any{
		"mode":              c.Mode,
		"server_url":        c.ServerURL,
		"room_url":          c.RoomURL,
		"has_password":      c.AdminPassword != "",
		"ignore_staff_name": c.IgnoreStaffName,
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
		http.Error(w, "invalid json", http.StatusBadRequest)
		return
	}
	s.mu.RLock()
	prev := s.cfg
	s.mu.RUnlock()

	next := Config{
		Mode:            strings.TrimSpace(in.Mode),
		ServerURL:       strings.TrimRight(strings.TrimSpace(in.ServerURL), "/"),
		RoomURL:         strings.TrimSpace(in.RoomURL),
		AdminPassword:   in.AdminPassword,
		IgnoreStaffName: strings.TrimSpace(in.IgnoreStaffName),
		SoundEnabled:    in.SoundEnabled,
		AutoStart:       in.AutoStart,
	}
	if next.ServerURL == "" {
		next.ServerURL = DefaultServerURL
	}
	if next.Mode != ModeAdmin {
		next.Mode = ModeRoom
	}
	if next.Mode == ModeAdmin && next.AdminPassword == "" {
		next.AdminPassword = prev.AdminPassword
	}
	if !next.IsReady() {
		w.Header().Set("Content-Type", "application/json; charset=utf-8")
		w.WriteHeader(http.StatusBadRequest)
		_ = json.NewEncoder(w).Encode(map[string]any{"ok": false, "error": "请填写完整的聊天室永久链接或管理密码"})
		return
	}
	if err := s.onApply(next); err != nil {
		w.Header().Set("Content-Type", "application/json; charset=utf-8")
		w.WriteHeader(http.StatusInternalServerError)
		_ = json.NewEncoder(w).Encode(map[string]any{"ok": false, "error": err.Error()})
		return
	}
	s.UpdateConfig(next)
	w.Header().Set("Content-Type", "application/json; charset=utf-8")
	_ = json.NewEncoder(w).Encode(map[string]any{"ok": true})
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
  .card { max-width:460px; margin:0 auto; background:#fff; border:1px solid #e5e9f0; border-radius:16px; padding:24px; box-shadow:0 8px 24px rgba(15,23,42,.06); }
  h1 { font-size:18px; margin:0 0 6px; }
  .sub { font-size:13px; color:#64748b; margin:0 0 18px; line-height:1.5; }
  .tabs { display:flex; gap:8px; margin-bottom:16px; }
  .tab { flex:1; padding:9px; border-radius:10px; border:1px solid #e2e8f0; background:#f8fafc; cursor:pointer; font-weight:600; color:#475569; }
  .tab.active { background:#f0fdfa; border-color:#0f766e; color:#0f766e; }
  .field { margin-bottom:12px; }
  label { display:block; font-size:12px; font-weight:600; color:#475569; margin-bottom:5px; }
  input[type=text], input[type=password] { width:100%; box-sizing:border-box; padding:9px 12px; border:1px solid #cbd5e1; border-radius:10px; font-size:14px; outline:none; }
  input:focus { border-color:#0f766e; }
  .chk { display:flex; align-items:center; gap:8px; margin:10px 0; font-size:13px; }
  .btn { width:100%; margin-top:12px; padding:10px; border:none; border-radius:10px; background:#0f766e; color:#fff; font-size:14px; font-weight:600; cursor:pointer; }
  .btn:hover { background:#0d625b; }
  .msg { margin-top:10px; font-size:13px; color:#0f766e; }
  .err { color:#dc2626; }
  .hidden { display:none; }
</style>
</head>
<body>
<div class="card">
  <h1>舰桥 · PC 托盘提醒设置</h1>
  <p class="sub">保存后程序将在右下角托盘安静运行，收到新消息自动弹 Windows 系统通知并响铃，点击通知直达聊天室。</p>
  <div class="tabs">
    <button class="tab active" id="tabRoom" type="button">客户单群模式</button>
    <button class="tab" id="tabAdmin" type="button">团队全部项目模式</button>
  </div>
  <div id="roomBox">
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
  <button class="btn" id="saveBtn" type="button">保存并立即生效</button>
  <div class="msg hidden" id="statusMsg"></div>
</div>
<script>
let mode = 'room';
const $ = id => document.getElementById(id);
function setMode(m) {
  mode = m === 'admin' ? 'admin' : 'room';
  $('tabRoom').classList.toggle('active', mode === 'room');
  $('tabAdmin').classList.toggle('active', mode === 'admin');
  $('roomBox').classList.toggle('hidden', mode !== 'room');
  $('adminBox').classList.toggle('hidden', mode !== 'admin');
}
$('tabRoom').onclick = () => setMode('room');
$('tabAdmin').onclick = () => setMode('admin');
fetch('/api/config').then(r => r.json()).then(c => {
  setMode(c.mode || 'room');
  $('roomURL').value = c.room_url || '';
  $('serverURL').value = c.server_url || 'https://chat.aibbm.cn';
  $('ignoreStaff').value = c.ignore_staff_name || '';
  $('soundChk').checked = !!c.sound_enabled;
  $('autoChk').checked = !!c.auto_start;
});
$('saveBtn').onclick = async () => {
  const res = await fetch('/api/config', {
    method: 'POST',
    headers: {'Content-Type': 'application/json'},
    body: JSON.stringify({
      mode,
      room_url: $('roomURL').value.trim(),
      server_url: $('serverURL').value.trim(),
      admin_password: $('adminPwd').value,
      ignore_staff_name: $('ignoreStaff').value.trim(),
      sound_enabled: $('soundChk').checked,
      auto_start: $('autoChk').checked,
    })
  });
  const d = await res.json();
  const el = $('statusMsg');
  el.classList.remove('hidden', 'err');
  if (!res.ok || !d.ok) {
    el.classList.add('err');
    el.textContent = d.error || '保存失败';
    return;
  }
  el.textContent = '✅ 已保存并连接生效！现在可以直接关闭此设置窗口，程序会在右下角托盘继续监听新消息。';
};
</script>
</body>
</html>`
