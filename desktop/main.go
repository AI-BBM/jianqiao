package main

import (
	"flag"
	"fmt"
	"log"
	"os"
	"strings"
)

func main() {
	urlFlag := flag.String("url", "", "optional room permanent URL (e.g. https://chat.aibbm.cn/r/<token>)")
	adminServerFlag := flag.String("server", "", "optional server URL for admin mode")
	adminPwdFlag := flag.String("admin-password", "", "optional admin password for all-rooms monitor mode")
	versionFlag := flag.Bool("version", false, "print desktop client version and exit")
	upgradedFromFlag := flag.String("upgraded-from", "", "internal flag passed after self-upgrade restart")
	flag.Parse()

	if *versionFlag {
		fmt.Println(Version)
		return
	}

	cfgPath := ConfigPath()
	cfg, existed := LoadConfig(cfgPath)
	firstRun := !existed

	// Optional zero-config token embedded in exe filename (e.g. webchat-<24hex>.exe)
	if !existed {
		if exe, err := os.Executable(); err == nil {
			if tok := ExtractTokenFromExeName(exe); tok != "" {
				cfg.Mode = ModeRoom
				cfg.RoomURL = DefaultServerURL + "/r/" + tok
				_ = SaveConfig(cfgPath, cfg)
				firstRun = false
			}
		}
	}

	// Optional CLI overrides
	if u := strings.TrimSpace(*urlFlag); u != "" {
		if base, tok := ParseRoomURL(u); tok != "" {
			cfg.Mode = ModeRoom
			cfg.ServerURL = base
			cfg.RoomURL = base + "/r/" + tok
			_ = SaveConfig(cfgPath, cfg)
			firstRun = false
		}
	}
	if pwd := strings.TrimSpace(*adminPwdFlag); pwd != "" {
		cfg.Mode = ModeAdmin
		if srv := strings.TrimSpace(*adminServerFlag); srv != "" {
			cfg.ServerURL = strings.TrimRight(srv, "/")
		}
		cfg.AdminPassword = pwd
		_ = SaveConfig(cfgPath, cfg)
		firstRun = false
	}

	if err := runDesktop(cfgPath, cfg, firstRun, strings.TrimSpace(*upgradedFromFlag)); err != nil {
		log.Fatal(err)
	}
}
