//go:build !windows

package main

import "fmt"

func runDesktop(_ string, _ Config, _ bool, _ string) error {
	return fmt.Errorf("舰桥桌面端（webchat-desktop）仅支持 Windows 系统")
}

func SetAutoStart(_ bool) error { return nil }
func IsAutoStartEnabled() bool  { return false }
