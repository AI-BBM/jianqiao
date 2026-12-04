package main

import (
	"strings"
	"sync"
	"time"
)

// WindowKind distinguishes the primary Jianqiao Chat/Admin app window from the local Setup window.
type WindowKind int

const (
	WindowKindChat WindowKind = iota
	WindowKindSetup
)

type windowActionResult int

const (
	windowActionNone windowActionResult = iota
	windowActionFocusedTracked
	windowActionFocusedDiscovered
	windowActionDebounced
	windowActionLaunched
)

const (
	defaultWindowLaunchCooldown = 1500 * time.Millisecond
	defaultWindowPollInterval   = 100 * time.Millisecond
	defaultWindowPollTimeout    = 5 * time.Second
)

const setupWindowTitleMarker = "PC 托盘提醒设置"

var normalBrowserSuffixes = []string{
	" - microsoft edge",
	" - google chrome",
	" - chromium",
	" — mozilla firefox",
	" - mozilla firefox",
	" - brave",
	" - opera",
}

// isStandaloneBrowserAppTitle returns true when title looks like a Chromium/Edge --app window
// rather than a regular multi-tab browser window.
func isStandaloneBrowserAppTitle(title string) bool {
	trimmed := strings.TrimSpace(title)
	if trimmed == "" {
		return false
	}
	lower := strings.ToLower(trimmed)
	for _, suffix := range normalBrowserSuffixes {
		if strings.HasSuffix(lower, suffix) {
			return false
		}
	}
	return true
}

func isJianqiaoSetupWindowTitle(title string) bool {
	if !isStandaloneBrowserAppTitle(title) {
		return false
	}
	return strings.Contains(title, setupWindowTitleMarker)
}

func isJianqiaoChatWindowTitle(title string) bool {
	if !isStandaloneBrowserAppTitle(title) {
		return false
	}
	return strings.Contains(title, "舰桥") && !strings.Contains(title, setupWindowTitleMarker)
}

func matchesWindowKindTitle(kind WindowKind, title string) bool {
	switch kind {
	case WindowKindSetup:
		return isJianqiaoSetupWindowTitle(title)
	case WindowKindChat:
		return isJianqiaoChatWindowTitle(title)
	default:
		return false
	}
}

type windowOps interface {
	isWindowAlive(hwnd uintptr) bool
	focusWindow(hwnd uintptr) bool
	findExistingWindow(kind WindowKind) uintptr
	snapshotBrowserWindows() map[uintptr]struct{}
	findNewStandaloneWindow(kind WindowKind, before map[uintptr]struct{}) uintptr
	launchBrowserApp(targetURL string) error
}

// SingleWindowManager tracks at most one Chat/App window and one Setup window,
// restoring/focusing existing windows and debouncing rapid duplicate launches.
type SingleWindowManager struct {
	mu           sync.Mutex
	ops          windowOps
	now          func() time.Time
	cooldown     time.Duration
	pollInterval time.Duration
	pollTimeout  time.Duration
	tracked      map[WindowKind]uintptr
	lastLaunch   map[WindowKind]time.Time
}

func NewSingleWindowManager(ops windowOps) *SingleWindowManager {
	return newSingleWindowManagerWithOptions(
		ops,
		time.Now,
		defaultWindowLaunchCooldown,
		defaultWindowPollInterval,
		defaultWindowPollTimeout,
	)
}

func newSingleWindowManagerWithOptions(
	ops windowOps,
	nowFn func() time.Time,
	cooldown time.Duration,
	pollInterval time.Duration,
	pollTimeout time.Duration,
) *SingleWindowManager {
	if nowFn == nil {
		nowFn = time.Now
	}
	return &SingleWindowManager{
		ops:          ops,
		now:          nowFn,
		cooldown:     cooldown,
		pollInterval: pollInterval,
		pollTimeout:  pollTimeout,
		tracked:      make(map[WindowKind]uintptr),
		lastLaunch:   make(map[WindowKind]time.Time),
	}
}

func (m *SingleWindowManager) TrackedHWND(kind WindowKind) uintptr {
	m.mu.Lock()
	defer m.mu.Unlock()
	return m.tracked[kind]
}

// OpenOrFocus focuses an existing tracked or discovered standalone window for kind.
// If none exists (and the launch cooldown has elapsed), it launches targetURL once
// and asynchronously captures the newly created HWND.
func (m *SingleWindowManager) OpenOrFocus(kind WindowKind, targetURL string) windowActionResult {
	u := strings.TrimSpace(targetURL)
	if u == "" || m == nil || m.ops == nil {
		return windowActionNone
	}

	m.mu.Lock()
	trackedHwnd := m.tracked[kind]
	m.mu.Unlock()

	if trackedHwnd != 0 && m.ops.isWindowAlive(trackedHwnd) {
		m.ops.focusWindow(trackedHwnd)
		return windowActionFocusedTracked
	}

	// Clear stale HWND if it was closed
	if trackedHwnd != 0 {
		m.mu.Lock()
		if m.tracked[kind] == trackedHwnd {
			delete(m.tracked, kind)
		}
		m.mu.Unlock()
	}

	// Fallback EnumWindows discovery (e.g. after tray restart or untracked existing window)
	if found := m.ops.findExistingWindow(kind); found != 0 {
		m.mu.Lock()
		m.tracked[kind] = found
		m.mu.Unlock()
		m.ops.focusWindow(found)
		return windowActionFocusedDiscovered
	}

	// Launch debounce: prevent duplicate window spawns while Edge/Chrome is still initializing
	now := m.now()
	m.mu.Lock()
	if prev, ok := m.lastLaunch[kind]; ok && now.Sub(prev) < m.cooldown {
		m.mu.Unlock()
		return windowActionDebounced
	}
	m.lastLaunch[kind] = now
	m.mu.Unlock()

	before := m.ops.snapshotBrowserWindows()
	if err := m.ops.launchBrowserApp(u); err != nil {
		return windowActionNone
	}

	go m.captureSpawnedWindow(kind, before)
	return windowActionLaunched
}

func (m *SingleWindowManager) captureSpawnedWindow(kind WindowKind, before map[uintptr]struct{}) {
	if m.pollInterval <= 0 || m.pollTimeout <= 0 {
		return
	}
	deadline := time.Now().Add(m.pollTimeout)
	for time.Now().Before(deadline) {
		time.Sleep(m.pollInterval)
		if h := m.ops.findNewStandaloneWindow(kind, before); h != 0 {
			m.mu.Lock()
			m.tracked[kind] = h
			m.mu.Unlock()
			return
		}
	}
}
