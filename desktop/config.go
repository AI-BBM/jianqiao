package main

import (
	"encoding/json"
	"net/url"
	"os"
	"path/filepath"
	"regexp"
	"strings"
)

const (
	DefaultServerURL = "https://chat.aibbm.cn"
	ModeRoom         = "room"
	ModeAdmin        = "admin"
)

type Config struct {
	Mode            string `json:"mode"`              // "room" | "admin"
	ServerURL       string `json:"server_url"`        // e.g. https://chat.aibbm.cn
	RoomURL         string `json:"room_url"`          // e.g. https://chat.aibbm.cn/r/<token>
	AdminPassword   string `json:"admin_password"`    // used in ModeAdmin
	IgnoreStaffName string `json:"ignore_staff_name"` // optional: skip notifying on own staff messages
	SoundEnabled    bool   `json:"sound_enabled"`
	AutoStart       bool   `json:"auto_start"`
}

func DefaultConfig() Config {
	return Config{
		Mode:            ModeRoom,
		ServerURL:       DefaultServerURL,
		IgnoreStaffName: "",
		SoundEnabled:    true,
		AutoStart:       true,
	}
}

func ConfigPath() string {
	base, err := os.UserConfigDir()
	if err != nil || strings.TrimSpace(base) == "" {
		base = "."
	}
	return filepath.Join(base, "WebChatDesktop", "config.json")
}

func LoadConfig(path string) (Config, bool) {
	cfg := DefaultConfig()
	raw, err := os.ReadFile(path)
	if err != nil {
		return cfg, false
	}
	if json.Unmarshal(raw, &cfg) != nil {
		return DefaultConfig(), false
	}
	if strings.TrimSpace(cfg.ServerURL) == "" {
		cfg.ServerURL = DefaultServerURL
	}
	cfg.ServerURL = strings.TrimRight(strings.TrimSpace(cfg.ServerURL), "/")
	if cfg.Mode != ModeAdmin && cfg.Mode != ModeRoom {
		cfg.Mode = ModeRoom
	}
	return cfg, true
}

func SaveConfig(path string, cfg Config) error {
	if err := os.MkdirAll(filepath.Dir(path), 0o755); err != nil {
		return err
	}
	cfg.ServerURL = strings.TrimRight(strings.TrimSpace(cfg.ServerURL), "/")
	if cfg.ServerURL == "" {
		cfg.ServerURL = DefaultServerURL
	}
	raw, err := json.MarshalIndent(cfg, "", "  ")
	if err != nil {
		return err
	}
	return os.WriteFile(path, raw, 0o600)
}

func (c Config) IsReady() bool {
	if c.Mode == ModeAdmin {
		return strings.TrimSpace(c.ServerURL) != "" && strings.TrimSpace(c.AdminPassword) != ""
	}
	_, tok := ParseRoomURL(c.RoomURL)
	return tok != ""
}

// ParseRoomURL extracts base server URL and room token from a full room URL or raw token.
func ParseRoomURL(raw string) (serverURL string, token string) {
	s := strings.TrimSpace(raw)
	if s == "" {
		return "", ""
	}
	if !strings.Contains(s, "://") {
		if strings.HasPrefix(s, "/r/") {
			return DefaultServerURL, strings.Trim(strings.TrimPrefix(s, "/r/"), "/")
		}
		if matched, _ := regexp.MatchString(`^[a-fA-F0-9]{16,64}$`, s); matched {
			return DefaultServerURL, strings.ToLower(s)
		}
		s = "https://" + s
	}
	u, err := url.Parse(s)
	if err != nil || u.Host == "" {
		return "", ""
	}
	base := u.Scheme + "://" + u.Host
	p := strings.Trim(u.Path, "/")
	if strings.HasPrefix(p, "r/") {
		tok := strings.Trim(strings.TrimPrefix(p, "r/"), "/")
		if idx := strings.IndexByte(tok, '/'); idx >= 0 {
			tok = tok[:idx]
		}
		if tok != "" {
			return base, tok
		}
	}
	return base, ""
}

var exeTokenRe = regexp.MustCompile(`[_-]([a-fA-F0-9]{24})(?:\.exe)?$`)

// ExtractTokenFromExeName detects an optional embedded 24-hex room token in the executable filename,
// allowing zero-config single-room distribution (e.g. jianqiao-0123456789abcdef01234567.exe).
func ExtractTokenFromExeName(exePath string) string {
	base := filepath.Base(exePath)
	m := exeTokenRe.FindStringSubmatch(base)
	if len(m) == 2 {
		return strings.ToLower(m[1])
	}
	return ""
}
