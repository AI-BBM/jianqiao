//go:build windows

package main

import (
	"context"
	"fmt"
	"net/http"
	"os"
	"os/exec"
	"path/filepath"
	"runtime"
	"strings"
	"sync"
	"sync/atomic"
	"syscall"
	"time"
	"unsafe"

	"golang.org/x/sys/windows"
	"golang.org/x/sys/windows/registry"
)

const (
	wmUser              = 0x0400
	wmTrayCallback      = wmUser + 1
	wmAppNotify         = wmUser + 2
	wmAppStatus         = wmUser + 3
	wmAppBalloon        = wmUser + 4
	wmAppUpgradeRestart = wmUser + 5
	wmAppActivate       = wmUser + 6
	wmCommand           = 0x0111
	wmDestroy           = 0x0002
	wmLButtonDblClk     = 0x0203
	wmRButtonUp         = 0x0205
	ninBalloonClick     = 0x0405

	swShow    = 5
	swRestore = 9

	trayWindowClassName = "WebChatDesktopTrayClass"

	nimAdd           = 0x00000000
	nimModify        = 0x00000001
	nimDelete        = 0x00000002
	nifMessage       = 0x00000001
	nifIcon          = 0x00000002
	nifTip           = 0x00000004
	nifInfo          = 0x00000010
	niifInfo         = 0x00000001
	niifUser         = 0x00000004
	niifNoSound      = 0x00000010
	niifLargeIcon    = 0x00000020

	mfString         = 0x00000000
	mfSeparator      = 0x00000800
	mfChecked        = 0x00000008
	tpmRightButton   = 0x0002
	tpmBottomAlign   = 0x0020

	sndAsync         = 0x0001
	sndNoDefault     = 0x0002
	sndMemory        = 0x0004

	cmdOpenLatest    = 1001
	cmdOpenAdmin     = 1002
	cmdOpenSetup     = 1003
	cmdToggleSound   = 1004
	cmdToggleAuto    = 1005
	cmdTestNotify    = 1006
	cmdCheckUpdate   = 1007
	cmdExit          = 1009

	autoStartRegKey  = `Software\Microsoft\Windows\CurrentVersion\Run`
	autoStartValName = "WebChatDesktop"
)

var (
	modUser32               = windows.NewLazySystemDLL("user32.dll")
	modShell32              = windows.NewLazySystemDLL("shell32.dll")
	modGdi32                = windows.NewLazySystemDLL("gdi32.dll")
	modKernel32             = windows.NewLazySystemDLL("kernel32.dll")
	modWinmm                = windows.NewLazySystemDLL("winmm.dll")

	procRegisterClassExW    = modUser32.NewProc("RegisterClassExW")
	procCreateWindowExW     = modUser32.NewProc("CreateWindowExW")
	procDefWindowProcW      = modUser32.NewProc("DefWindowProcW")
	procGetMessageW         = modUser32.NewProc("GetMessageW")
	procTranslateMessage    = modUser32.NewProc("TranslateMessage")
	procDispatchMessageW    = modUser32.NewProc("DispatchMessageW")
	procPostMessageW        = modUser32.NewProc("PostMessageW")
	procPostQuitMessage     = modUser32.NewProc("PostQuitMessage")
	procDestroyWindow       = modUser32.NewProc("DestroyWindow")
	procCreatePopupMenu     = modUser32.NewProc("CreatePopupMenu")
	procAppendMenuW         = modUser32.NewProc("AppendMenuW")
	procTrackPopupMenu      = modUser32.NewProc("TrackPopupMenu")
	procDestroyMenu         = modUser32.NewProc("DestroyMenu")
	procGetCursorPos             = modUser32.NewProc("GetCursorPos")
	procSetForegroundWindow      = modUser32.NewProc("SetForegroundWindow")
	procFindWindowW              = modUser32.NewProc("FindWindowW")
	procGetWindowThreadProcessId = modUser32.NewProc("GetWindowThreadProcessId")
	procAllowSetForegroundWindow = modUser32.NewProc("AllowSetForegroundWindow")
	procIsWindow                 = modUser32.NewProc("IsWindow")
	procIsWindowVisible          = modUser32.NewProc("IsWindowVisible")
	procIsIconic                 = modUser32.NewProc("IsIconic")
	procShowWindow               = modUser32.NewProc("ShowWindow")
	procBringWindowToTop         = modUser32.NewProc("BringWindowToTop")
	procGetForegroundWindow      = modUser32.NewProc("GetForegroundWindow")
	procAttachThreadInput        = modUser32.NewProc("AttachThreadInput")
	procEnumWindows              = modUser32.NewProc("EnumWindows")
	procGetClassNameW            = modUser32.NewProc("GetClassNameW")
	procGetWindowTextW           = modUser32.NewProc("GetWindowTextW")
	procGetWindowTextLengthW     = modUser32.NewProc("GetWindowTextLengthW")
	procCreateIconIndirect       = modUser32.NewProc("CreateIconIndirect")
	procDestroyIcon              = modUser32.NewProc("DestroyIcon")

	procShellNotifyIconW = modShell32.NewProc("Shell_NotifyIconW")
	procShellExecuteW    = modShell32.NewProc("ShellExecuteW")

	procCreateDIBSection = modGdi32.NewProc("CreateDIBSection")
	procCreateBitmap     = modGdi32.NewProc("CreateBitmap")
	procDeleteObject     = modGdi32.NewProc("DeleteObject")

	procGetModuleHandleW   = modKernel32.NewProc("GetModuleHandleW")
	procGetCurrentThreadId = modKernel32.NewProc("GetCurrentThreadId")
	procPlaySoundW         = modWinmm.NewProc("PlaySoundW")
)

type wndClassExW struct {
	cbSize        uint32
	style         uint32
	lpfnWndProc   uintptr
	cbClsExtra    int32
	cbWndExtra    int32
	hInstance     uintptr
	hIcon         uintptr
	hCursor       uintptr
	hbrBackground uintptr
	lpszMenuName  *uint16
	lpszClassName *uint16
	hIconSm       uintptr
}

type point struct {
	x int32
	y int32
}

type msgWin struct {
	hwnd    uintptr
	message uint32
	wParam  uintptr
	lParam  uintptr
	time    uint32
	pt      point
}

type notifyIconDataW struct {
	cbSize           uint32
	hWnd             uintptr
	uID              uint32
	uFlags           uint32
	uCallbackMessage uint32
	hIcon            uintptr
	szTip            [128]uint16
	dwState          uint32
	dwStateMask      uint32
	szInfo           [256]uint16
	uTimeoutOrVer    uint32
	szInfoTitle      [64]uint16
	dwInfoFlags      uint32
	guidItem         windows.GUID
	hBalloonIcon     uintptr
}

type bitmapInfoHeader struct {
	biSize          uint32
	biWidth         int32
	biHeight        int32
	biPlanes        uint16
	biBitCount      uint16
	biCompression   uint32
	biSizeImage     uint32
	biXPelsPerMeter int32
	biYPelsPerMeter int32
	biClrUsed       uint32
	biClrImportant  uint32
}

type iconInfo struct {
	fIcon    int32
	xHotspot uint32
	yHotspot uint32
	hbmMask  uintptr
	hbmColor uintptr
}

func acquireSingleInstance() (windows.Handle, bool) {
	name, _ := windows.UTF16PtrFromString(`Local\WebChatDesktopSingleInstance`)
	h, err := windows.CreateMutex(nil, false, name)
	if err == windows.ERROR_ALREADY_EXISTS {
		if h != 0 {
			_ = windows.CloseHandle(h)
		}
		return 0, false
	}
	if err != nil {
		return 0, true
	}
	return h, true
}

func acquireSingleInstanceWithRetry(wait bool) (windows.Handle, bool) {
	attempts := 1
	if wait {
		attempts = 50
	}
	for i := 0; i < attempts; i++ {
		if h, ok := acquireSingleInstance(); ok {
			return h, true
		}
		if i+1 < attempts {
			time.Sleep(100 * time.Millisecond)
		}
	}
	return 0, false
}

func IsAutoStartEnabled() bool {
	k, err := registry.OpenKey(registry.CURRENT_USER, autoStartRegKey, registry.QUERY_VALUE)
	if err != nil {
		return false
	}
	defer k.Close()
	val, _, err := k.GetStringValue(autoStartValName)
	return err == nil && strings.TrimSpace(val) != ""
}

func SetAutoStart(enabled bool) error {
	k, _, err := registry.CreateKey(registry.CURRENT_USER, autoStartRegKey, registry.SET_VALUE)
	if err != nil {
		return err
	}
	defer k.Close()
	if !enabled {
		err := k.DeleteValue(autoStartValName)
		if err == registry.ErrNotExist {
			return nil
		}
		return err
	}
	exe, err := os.Executable()
	if err != nil {
		return err
	}
	absExe, err := filepath.Abs(exe)
	if err == nil {
		exe = absExe
	}
	return k.SetStringValue(autoStartValName, fmt.Sprintf(`"%s"`, exe))
}

func signalExistingInstance() bool {
	return signalTrayWindowByClass(trayWindowClassName, 6, 100*time.Millisecond)
}

func signalTrayWindowByClass(className string, attempts int, retryDelay time.Duration) bool {
	if attempts <= 0 {
		attempts = 1
	}
	clsName, _ := windows.UTF16PtrFromString(className)
	for i := 0; i < attempts; i++ {
		hwnd, _, _ := procFindWindowW.Call(uintptr(unsafe.Pointer(clsName)), 0)
		if hwnd != 0 {
			var pid uint32
			_, _, _ = procGetWindowThreadProcessId.Call(hwnd, uintptr(unsafe.Pointer(&pid)))
			if pid != 0 {
				_, _, _ = procAllowSetForegroundWindow.Call(uintptr(pid))
			}
			_, _, _ = procPostMessageW.Call(hwnd, wmAppActivate, 0, 0)
			return true
		}
		if i+1 < attempts && retryDelay > 0 {
			time.Sleep(retryDelay)
		}
	}
	return false
}

func getWindowClassName(hwnd uintptr) string {
	var buf [128]uint16
	n, _, _ := procGetClassNameW.Call(hwnd, uintptr(unsafe.Pointer(&buf[0])), uintptr(len(buf)))
	if n == 0 {
		return ""
	}
	return windows.UTF16ToString(buf[:n])
}

func getWindowTitle(hwnd uintptr) string {
	n, _, _ := procGetWindowTextLengthW.Call(hwnd)
	if n == 0 {
		return ""
	}
	buf := make([]uint16, n+1)
	copied, _, _ := procGetWindowTextW.Call(hwnd, uintptr(unsafe.Pointer(&buf[0])), uintptr(len(buf)))
	if copied == 0 {
		return ""
	}
	return windows.UTF16ToString(buf[:copied])
}

type win32WindowInfo struct {
	hwnd  uintptr
	title string
}

var (
	enumWinMu              sync.Mutex
	enumWinCollector       []win32WindowInfo
	enumBrowserWinCallback = syscall.NewCallback(enumBrowserWindowsProc)
)

func enumBrowserWindowsProc(hwnd uintptr, _ uintptr) uintptr {
	vis, _, _ := procIsWindowVisible.Call(hwnd)
	if vis == 0 {
		return 1
	}
	if getWindowClassName(hwnd) == "Chrome_WidgetWin_1" {
		enumWinCollector = append(enumWinCollector, win32WindowInfo{
			hwnd:  hwnd,
			title: getWindowTitle(hwnd),
		})
	}
	return 1
}

func listVisibleBrowserWindows() []win32WindowInfo {
	enumWinMu.Lock()
	defer enumWinMu.Unlock()
	enumWinCollector = enumWinCollector[:0]
	_, _, _ = procEnumWindows.Call(enumBrowserWinCallback, 0)
	out := make([]win32WindowInfo, len(enumWinCollector))
	copy(out, enumWinCollector)
	return out
}

type win32WindowOps struct{}

func (win32WindowOps) isWindowAlive(hwnd uintptr) bool {
	if hwnd == 0 {
		return false
	}
	ok, _, _ := procIsWindow.Call(hwnd)
	if ok == 0 {
		return false
	}
	vis, _, _ := procIsWindowVisible.Call(hwnd)
	return vis != 0
}

func (win32WindowOps) focusWindow(hwnd uintptr) bool {
	if hwnd == 0 {
		return false
	}
	iconic, _, _ := procIsIconic.Call(hwnd)
	if iconic != 0 {
		_, _, _ = procShowWindow.Call(hwnd, swRestore)
	} else {
		_, _, _ = procShowWindow.Call(hwnd, swShow)
	}
	_, _, _ = procBringWindowToTop.Call(hwnd)
	fgOk, _, _ := procSetForegroundWindow.Call(hwnd)
	if fgOk != 0 {
		return true
	}

	// Fallback: temporarily attach input queue to current foreground thread to grant focus
	fgHwnd, _, _ := procGetForegroundWindow.Call()
	if fgHwnd != 0 && fgHwnd != hwnd {
		curTid, _, _ := procGetCurrentThreadId.Call()
		fgTid, _, _ := procGetWindowThreadProcessId.Call(fgHwnd, 0)
		targetTid, _, _ := procGetWindowThreadProcessId.Call(hwnd, 0)
		if fgTid != 0 && fgTid != curTid {
			_, _, _ = procAttachThreadInput.Call(curTid, fgTid, 1)
			defer procAttachThreadInput.Call(curTid, fgTid, 0)
		}
		if targetTid != 0 && targetTid != curTid && targetTid != fgTid {
			_, _, _ = procAttachThreadInput.Call(curTid, targetTid, 1)
			defer procAttachThreadInput.Call(curTid, targetTid, 0)
		}
		_, _, _ = procBringWindowToTop.Call(hwnd)
		_, _, _ = procSetForegroundWindow.Call(hwnd)
	}
	return true
}

func (win32WindowOps) findExistingWindow(kind WindowKind) uintptr {
	for _, w := range listVisibleBrowserWindows() {
		if matchesWindowKindTitle(kind, w.title) {
			return w.hwnd
		}
	}
	return 0
}

func (win32WindowOps) snapshotBrowserWindows() map[uintptr]struct{} {
	wins := listVisibleBrowserWindows()
	out := make(map[uintptr]struct{}, len(wins))
	for _, w := range wins {
		out[w.hwnd] = struct{}{}
	}
	return out
}

func (w win32WindowOps) findNewStandaloneWindow(kind WindowKind, before map[uintptr]struct{}) uintptr {
	wins := listVisibleBrowserWindows()
	// First prefer an exact title match for kind
	for _, item := range wins {
		if matchesWindowKindTitle(kind, item.title) {
			return item.hwnd
		}
	}
	// Next accept any brand new standalone Chrome_WidgetWin_1 window that wasn't present before launch
	otherKind := WindowKindSetup
	if kind == WindowKindSetup {
		otherKind = WindowKindChat
	}
	for _, item := range wins {
		if _, existed := before[item.hwnd]; existed {
			continue
		}
		if isStandaloneBrowserAppTitle(item.title) && !matchesWindowKindTitle(otherKind, item.title) {
			return item.hwnd
		}
	}
	return 0
}

func (win32WindowOps) launchBrowserApp(targetURL string) error {
	return launchAppWindowRaw(targetURL)
}

func launchAppWindowRaw(targetURL string) error {
	u := strings.TrimSpace(targetURL)
	if u == "" {
		return nil
	}
	candidates := []string{
		filepath.Join(os.Getenv("ProgramFiles(x86)"), "Microsoft", "Edge", "Application", "msedge.exe"),
		filepath.Join(os.Getenv("ProgramFiles"), "Microsoft", "Edge", "Application", "msedge.exe"),
		filepath.Join(os.Getenv("ProgramFiles"), "Google", "Chrome", "Application", "chrome.exe"),
		filepath.Join(os.Getenv("ProgramFiles(x86)"), "Google", "Chrome", "Application", "chrome.exe"),
	}
	for _, bin := range candidates {
		if bin != "" {
			if _, err := os.Stat(bin); err == nil {
				cmd := exec.Command(bin, "--app="+u)
				if err := cmd.Start(); err == nil {
					return nil
				}
			}
		}
	}
	verb, _ := windows.UTF16PtrFromString("open")
	urlPtr, _ := windows.UTF16PtrFromString(u)
	_, _, _ = procShellExecuteW.Call(0, uintptr(unsafe.Pointer(verb)), uintptr(unsafe.Pointer(urlPtr)), 0, 0, 1)
	return nil
}

func OpenAppWindow(targetURL string) {
	if globalApp != nil && globalApp.winMgr != nil {
		kind := WindowKindChat
		if globalApp.setupSrv != nil && strings.TrimSpace(targetURL) == strings.TrimSpace(globalApp.setupSrv.URL()) {
			kind = WindowKindSetup
		}
		globalApp.winMgr.OpenOrFocus(kind, targetURL)
		return
	}
	_ = launchAppWindowRaw(targetURL)
}

func createTrayIcon(unread bool) uintptr {
	const sz = 32
	hdr := bitmapInfoHeader{
		biSize:        uint32(unsafe.Sizeof(bitmapInfoHeader{})),
		biWidth:       sz,
		biHeight:      -sz, // top-down
		biPlanes:      1,
		biBitCount:    32,
		biCompression: 0,
	}
	var bits unsafe.Pointer
	hbmColor, _, _ := procCreateDIBSection.Call(0, uintptr(unsafe.Pointer(&hdr)), 0, uintptr(unsafe.Pointer(&bits)), 0, 0)
	if hbmColor == 0 || bits == nil {
		return 0
	}
	defer procDeleteObject.Call(hbmColor)

	pixels := unsafe.Slice((*byte)(bits), sz*sz*4)
	setPx := func(x, y int, r, g, b, a byte) {
		if x < 0 || x >= sz || y < 0 || y >= sz {
			return
		}
		i := (y*sz + x) * 4
		pixels[i+0] = b
		pixels[i+1] = g
		pixels[i+2] = r
		pixels[i+3] = a
	}

	// Draw teal rounded badge
	for y := 1; y < sz-1; y++ {
		for x := 1; x < sz-1; x++ {
			dx, dy := x-16, y-16
			if dx*dx+dy*dy <= 15*15 {
				setPx(x, y, 15, 118, 110, 255)
			}
		}
	}
	// White chat bubble inside
	for y := 9; y <= 21; y++ {
		for x := 7; x <= 24; x++ {
			if (x == 7 || x == 24) && (y == 9 || y == 21) {
				continue
			}
			setPx(x, y, 255, 255, 255, 255)
		}
	}
	// Tail
	for dy := 0; dy < 4; dy++ {
		for dx := 0; dx < 4-dy; dx++ {
			setPx(10+dx, 22+dy, 255, 255, 255, 255)
		}
	}
	// 3 teal dots
	for _, cx := range []int{12, 16, 20} {
		for dy := -1; dy <= 1; dy++ {
			for dx := -1; dx <= 1; dx++ {
				setPx(cx+dx, 15+dy, 15, 118, 110, 255)
			}
		}
	}
	// Red unread badge dot at top-right
	if unread {
		for y := 0; y <= 11; y++ {
			for x := 20; x <= 31; x++ {
				dx, dy := x-25, y-6
				if dx*dx+dy*dy <= 5*5 {
					setPx(x, y, 239, 68, 68, 255)
				}
			}
		}
	}

	hbmMask, _, _ := procCreateBitmap.Call(sz, sz, 1, 1, 0)
	if hbmMask == 0 {
		return 0
	}
	defer procDeleteObject.Call(hbmMask)

	ii := iconInfo{fIcon: 1, hbmMask: hbmMask, hbmColor: hbmColor}
	hIcon, _, _ := procCreateIconIndirect.Call(uintptr(unsafe.Pointer(&ii)))
	return hIcon
}

func copyUTF16(dst []uint16, s string) {
	u := syscall.StringToUTF16(s)
	n := len(u)
	if n > len(dst) {
		n = len(dst)
		dst[n-1] = 0
		copy(dst[:n-1], u[:n-1])
		return
	}
	copy(dst, u)
}

type desktopApp struct {
	mu                sync.Mutex
	cfgPath           string
	cfg               Config
	exePath           string
	mutexHandle       windows.Handle
	hwnd              uintptr
	iconNormal        uintptr
	iconUnread        uintptr
	chimeWAV          []byte
	listener          *Listener
	setupSrv          *SetupServer
	winMgr            *SingleWindowManager
	ctx               context.Context
	cancel            context.CancelFunc
	lastURL           string
	unreadCount       int
	statusText        string
	pendingNotes      []Notification
	pendingBalloons   [][2]string
	pendingUpgradeExe string
	pendingUpgradeVer string
	updating          atomic.Bool
}

var globalApp *desktopApp

func (a *desktopApp) postBalloon(title, body string) {
	a.mu.Lock()
	a.pendingBalloons = append(a.pendingBalloons, [2]string{title, body})
	hwnd := a.hwnd
	a.mu.Unlock()
	if hwnd != 0 {
		_, _, _ = procPostMessageW.Call(hwnd, wmAppBalloon, 0, 0)
	}
}

func (a *desktopApp) triggerUpdateCheck(manual bool) {
	if !a.updating.CompareAndSwap(false, true) {
		if manual {
			a.postBalloon("舰桥 · 检查更新", "正在检查或下载更新，请稍候...")
		}
		return
	}
	go func() {
		defer a.updating.Store(false)
		a.mu.Lock()
		serverURL := a.cfg.ServerURL
		exePath := a.exePath
		a.mu.Unlock()
		if serverURL == "" {
			serverURL = DefaultServerURL
		}

		checkCtx, cancelCheck := context.WithTimeout(a.ctx, 15*time.Second)
		info, hasUpdate, err := CheckDesktopUpdate(checkCtx, &http.Client{Timeout: 15 * time.Second}, serverURL, Version)
		cancelCheck()
		if err != nil {
			if manual {
				a.postBalloon("舰桥 · 检查更新失败", "网络异常或校验配置未就绪，稍后会自动重试。")
			}
			return
		}
		if !hasUpdate || info == nil {
			if manual {
				a.postBalloon("舰桥 v"+Version, "当前已是最新版本，无需更新。")
			}
			return
		}

		if manual {
			a.postBalloon("舰桥发现新版本 v"+info.Version, "正在后台下载并校验安装包，完成后将自动重启升级。")
		}
		dlCtx, cancelDl := context.WithTimeout(a.ctx, 3*time.Minute)
		tmpPath, err := DownloadAndVerify(dlCtx, &http.Client{Timeout: 3 * time.Minute}, info.DownloadURL, info.SHA256, filepath.Dir(exePath))
		cancelDl()
		if err != nil {
			if manual {
				a.postBalloon("舰桥 · 升级失败", "新版本下载或 SHA-256 校验未通过，现有程序不受影响。")
			}
			return
		}

		if _, err := AtomicReplaceExecutable(exePath, tmpPath); err != nil {
			if manual {
				a.postBalloon("舰桥 · 升级失败", "替换程序文件失败（已回滚），请检查目录写入权限。")
			}
			return
		}

		a.mu.Lock()
		a.pendingUpgradeExe = exePath
		a.pendingUpgradeVer = info.Version
		hwnd := a.hwnd
		a.mu.Unlock()
		if hwnd != 0 {
			_, _, _ = procPostMessageW.Call(hwnd, wmAppUpgradeRestart, 0, 0)
		}
	}()
}

func runDesktop(cfgPath string, initialCfg Config, firstRun bool, upgradedFrom string) error {
	runtime.LockOSThread()
	defer runtime.UnlockOSThread()

	mutexHandle, ok := acquireSingleInstanceWithRetry(upgradedFrom != "")
	if !ok {
		// Already running: notify the primary instance via Win32 IPC to restore/focus its single window, then exit cleanly.
		if !signalExistingInstance() {
			ops := win32WindowOps{}
			if h := ops.findExistingWindow(WindowKindChat); h != 0 {
				ops.focusWindow(h)
			} else if h := ops.findExistingWindow(WindowKindSetup); h != 0 {
				ops.focusWindow(h)
			}
		}
		return nil
	}

	exePath, _ := os.Executable()
	if abs, err := filepath.Abs(exePath); err == nil {
		exePath = abs
	}

	ctx, cancel := context.WithCancel(context.Background())
	defer cancel()

	go CleanupOldExecutableWithRetry(ctx, exePath)

	app := &desktopApp{
		cfgPath:     cfgPath,
		cfg:         initialCfg,
		exePath:     exePath,
		mutexHandle: mutexHandle,
		chimeWAV:    BuildChimeWAV(),
		winMgr:      NewSingleWindowManager(win32WindowOps{}),
		ctx:         ctx,
		cancel:      cancel,
		statusText:  "正在连接...",
	}
	defer func() {
		app.mu.Lock()
		h := app.mutexHandle
		app.mutexHandle = 0
		app.mu.Unlock()
		if h != 0 {
			_ = windows.CloseHandle(h)
		}
	}()
	app.lastURL = initialCfg.DefaultTargetURL()
	globalApp = app

	setupSrv, err := StartSetupServer(initialCfg, func(next Config) error {
		if err := SaveConfig(cfgPath, next); err != nil {
			return err
		}
		_ = SetAutoStart(next.AutoStart)
		app.mu.Lock()
		app.cfg = next
		app.lastURL = next.DefaultTargetURL()
		app.mu.Unlock()
		app.listener.Restart(ctx, next)
		return nil
	})
	if err != nil {
		return err
	}
	app.setupSrv = setupSrv

	app.listener = NewListener(initialCfg, func(n Notification) {
		app.mu.Lock()
		app.pendingNotes = append(app.pendingNotes, n)
		app.lastURL = n.TargetURL
		app.unreadCount++
		hwnd := app.hwnd
		app.mu.Unlock()
		if hwnd != 0 {
			_, _, _ = procPostMessageW.Call(hwnd, wmAppNotify, 0, 0)
		}
	}, func(_ bool, detail string) {
		app.mu.Lock()
		app.statusText = detail
		hwnd := app.hwnd
		app.mu.Unlock()
		if hwnd != 0 {
			_, _, _ = procPostMessageW.Call(hwnd, wmAppStatus, 0, 0)
		}
	})
	app.listener.SetOnAuthExpired(func() {
		app.mu.Lock()
		if app.setupSrv != nil {
			app.lastURL = app.setupSrv.URL()
		}
		app.mu.Unlock()
		app.postBalloon("舰桥 · 登录会话已过期", "客户登录凭证已失效，点击本通知或右键「配置聊天室 / 账号...」重新验证码登录。")
	})

	hInst, _, _ := procGetModuleHandleW.Call(0)
	clsName, _ := windows.UTF16PtrFromString(trayWindowClassName)
	wc := wndClassExW{
		cbSize:        uint32(unsafe.Sizeof(wndClassExW{})),
		lpfnWndProc:   syscall.NewCallback(wndProc),
		hInstance:     hInst,
		lpszClassName: clsName,
	}
	_, _, _ = procRegisterClassExW.Call(uintptr(unsafe.Pointer(&wc)))

	winTitle, _ := windows.UTF16PtrFromString("舰桥")
	hwnd, _, _ := procCreateWindowExW.Call(0, uintptr(unsafe.Pointer(clsName)), uintptr(unsafe.Pointer(winTitle)),
		0, 0, 0, 0, 0, 0, 0, hInst, 0)
	if hwnd == 0 {
		return fmt.Errorf("create hidden tray window failed")
	}
	app.hwnd = hwnd
	app.iconNormal = createTrayIcon(false)
	app.iconUnread = createTrayIcon(true)
	defer func() {
		app.removeTray()
		if app.iconNormal != 0 {
			_, _, _ = procDestroyIcon.Call(app.iconNormal)
		}
		if app.iconUnread != 0 {
			_, _, _ = procDestroyIcon.Call(app.iconUnread)
		}
	}()

	app.addTray()
	if initialCfg.AutoStart {
		_ = SetAutoStart(true)
	}
	app.listener.Restart(ctx, initialCfg)

	// Background auto-update checker: initial check after 10s, then every 30 minutes
	go func() {
		select {
		case <-ctx.Done():
			return
		case <-time.After(10 * time.Second):
		}
		app.triggerUpdateCheck(false)
		ticker := time.NewTicker(updateCheckInterval)
		defer ticker.Stop()
		for {
			select {
			case <-ctx.Done():
				return
			case <-ticker.C:
				app.triggerUpdateCheck(false)
			}
		}
	}()

	if upgradedFrom != "" {
		app.showBalloon("舰桥已升级至 v"+Version, "已完成自动升级并重启，后台持续监听新消息。")
	} else if firstRun || !initialCfg.IsReady() {
		app.openSetup()
	} else {
		app.showBalloon("舰桥 v"+Version+" 已就绪", "后台托盘运行中，收到新消息将实时弹出系统提醒并响铃。")
	}

	var m msgWin
	for {
		r, _, _ := procGetMessageW.Call(uintptr(unsafe.Pointer(&m)), 0, 0, 0)
		if int32(r) <= 0 {
			break
		}
		_, _, _ = procTranslateMessage.Call(uintptr(unsafe.Pointer(&m)))
		_, _, _ = procDispatchMessageW.Call(uintptr(unsafe.Pointer(&m)))
	}
	app.listener.Stop()
	return nil
}

func (a *desktopApp) currentIcon() uintptr {
	a.mu.Lock()
	unread := a.unreadCount > 0
	a.mu.Unlock()
	if unread && a.iconUnread != 0 {
		return a.iconUnread
	}
	return a.iconNormal
}

func (a *desktopApp) tooltipText() string {
	a.mu.Lock()
	unread := a.unreadCount
	st := a.statusText
	a.mu.Unlock()
	if unread > 0 {
		return fmt.Sprintf("舰桥 v%s（%d 条未读）· %s", Version, unread, st)
	}
	return fmt.Sprintf("舰桥 v%s · %s", Version, st)
}

func (a *desktopApp) addTray() {
	nid := notifyIconDataW{
		cbSize:           uint32(unsafe.Sizeof(notifyIconDataW{})),
		hWnd:             a.hwnd,
		uID:              1,
		uFlags:           nifMessage | nifIcon | nifTip,
		uCallbackMessage: wmTrayCallback,
		hIcon:            a.currentIcon(),
	}
	copyUTF16(nid.szTip[:], a.tooltipText())
	_, _, _ = procShellNotifyIconW.Call(nimAdd, uintptr(unsafe.Pointer(&nid)))
}

func (a *desktopApp) updateTray() {
	nid := notifyIconDataW{
		cbSize: uint32(unsafe.Sizeof(notifyIconDataW{})),
		hWnd:   a.hwnd,
		uID:    1,
		uFlags: nifIcon | nifTip,
		hIcon:  a.currentIcon(),
	}
	copyUTF16(nid.szTip[:], a.tooltipText())
	_, _, _ = procShellNotifyIconW.Call(nimModify, uintptr(unsafe.Pointer(&nid)))
}

func (a *desktopApp) showBalloon(title, body string) {
	nid := notifyIconDataW{
		cbSize:       uint32(unsafe.Sizeof(notifyIconDataW{})),
		hWnd:         a.hwnd,
		uID:          1,
		uFlags:       nifIcon | nifTip | nifInfo,
		hIcon:        a.currentIcon(),
		dwInfoFlags:  niifUser | niifLargeIcon | niifNoSound,
		hBalloonIcon: a.iconNormal,
	}
	copyUTF16(nid.szTip[:], a.tooltipText())
	copyUTF16(nid.szInfoTitle[:], title)
	copyUTF16(nid.szInfo[:], body)
	_, _, _ = procShellNotifyIconW.Call(nimModify, uintptr(unsafe.Pointer(&nid)))
}

func (a *desktopApp) removeTray() {
	nid := notifyIconDataW{
		cbSize: uint32(unsafe.Sizeof(notifyIconDataW{})),
		hWnd:   a.hwnd,
		uID:    1,
	}
	_, _, _ = procShellNotifyIconW.Call(nimDelete, uintptr(unsafe.Pointer(&nid)))
}

func (a *desktopApp) playChime() {
	a.mu.Lock()
	enabled := a.cfg.SoundEnabled
	wav := a.chimeWAV
	a.mu.Unlock()
	if !enabled || len(wav) == 0 {
		return
	}
	_, _, _ = procPlaySoundW.Call(uintptr(unsafe.Pointer(&wav[0])), 0, sndMemory|sndAsync|sndNoDefault)
}

func (a *desktopApp) openSetup() {
	if a.setupSrv == nil {
		return
	}
	a.winMgr.OpenOrFocus(WindowKindSetup, a.setupSrv.URL())
}

func (a *desktopApp) activatePrimaryWindow() {
	a.mu.Lock()
	ready := a.cfg.IsReady()
	a.mu.Unlock()
	if ready {
		a.openLatest()
		return
	}
	a.openSetup()
}

func (a *desktopApp) openLatest() {
	a.mu.Lock()
	target := a.lastURL
	a.unreadCount = 0
	cfg := a.cfg
	a.mu.Unlock()
	a.updateTray()
	if target == "" {
		target = cfg.DefaultTargetURL()
	}
	if target == "" && a.setupSrv != nil {
		a.openSetup()
		return
	}
	if a.setupSrv != nil && strings.TrimSpace(target) == strings.TrimSpace(a.setupSrv.URL()) {
		a.openSetup()
		return
	}
	a.winMgr.OpenOrFocus(WindowKindChat, target)
}

func (a *desktopApp) showContextMenu() {
	hMenu, _, _ := procCreatePopupMenu.Call()
	if hMenu == 0 {
		return
	}
	defer procDestroyMenu.Call(hMenu)

	appendItem := func(flags uintptr, id uintptr, label string) {
		var p *uint16
		if label != "" {
			p, _ = windows.UTF16PtrFromString(label)
		}
		_, _, _ = procAppendMenuW.Call(hMenu, flags, id, uintptr(unsafe.Pointer(p)))
	}

	a.mu.Lock()
	cfg := a.cfg
	unread := a.unreadCount
	a.mu.Unlock()

	openLabel := "打开最新消息 / 聊天室"
	if unread > 0 {
		openLabel = fmt.Sprintf("打开未读消息（%d 条）", unread)
	}
	appendItem(mfString, cmdOpenLatest, openLabel)
	if cfg.Mode == ModeAdmin {
		appendItem(mfString, cmdOpenAdmin, "打开全部项目管理台")
	}
	appendItem(mfString, cmdOpenSetup, "配置聊天室 / 账号...")
	appendItem(mfSeparator, 0, "")

	soundFlags := uintptr(mfString)
	if cfg.SoundEnabled {
		soundFlags |= mfChecked
	}
	appendItem(soundFlags, cmdToggleSound, "新消息提示音")

	autoFlags := uintptr(mfString)
	if IsAutoStartEnabled() {
		autoFlags |= mfChecked
	}
	appendItem(autoFlags, cmdToggleAuto, "开机自动启动")
	appendItem(mfString, cmdTestNotify, "测试系统通知")
	appendItem(mfString, cmdCheckUpdate, fmt.Sprintf("检查更新 (v%s)", Version))
	appendItem(mfSeparator, 0, "")
	appendItem(mfString, cmdExit, "退出舰桥")

	var pt point
	_, _, _ = procGetCursorPos.Call(uintptr(unsafe.Pointer(&pt)))
	_, _, _ = procSetForegroundWindow.Call(a.hwnd)
	_, _, _ = procTrackPopupMenu.Call(hMenu, tpmRightButton|tpmBottomAlign, uintptr(pt.x), uintptr(pt.y), 0, a.hwnd, 0)
}

func wndProc(hwnd uintptr, msg uint32, wParam, lParam uintptr) uintptr {
	a := globalApp
	if a == nil {
		ret, _, _ := procDefWindowProcW.Call(hwnd, uintptr(msg), wParam, lParam)
		return ret
	}
	switch msg {
	case wmTrayCallback:
		switch uint32(lParam) {
		case wmLButtonDblClk, ninBalloonClick:
			a.openLatest()
		case wmRButtonUp:
			a.showContextMenu()
		}
		return 0

	case wmAppNotify:
		a.mu.Lock()
		notes := a.pendingNotes
		a.pendingNotes = nil
		a.mu.Unlock()
		if len(notes) > 0 {
			last := notes[len(notes)-1]
			title := fmt.Sprintf("%s · %s", last.RoomName, last.SenderName)
			a.showBalloon(title, last.Body)
			a.playChime()
		}
		return 0

	case wmAppStatus:
		a.updateTray()
		return 0

	case wmAppBalloon:
		a.mu.Lock()
		balloons := a.pendingBalloons
		a.pendingBalloons = nil
		a.mu.Unlock()
		for _, b := range balloons {
			a.showBalloon(b[0], b[1])
		}
		return 0

	case wmAppActivate:
		a.activatePrimaryWindow()
		return 0

	case wmAppUpgradeRestart:
		a.mu.Lock()
		exePath := a.pendingUpgradeExe
		newVer := a.pendingUpgradeVer
		h := a.mutexHandle
		a.mutexHandle = 0
		cfg := a.cfg
		a.mu.Unlock()

		a.showBalloon("舰桥正在升级", fmt.Sprintf("已校验新版本 v%s，正在重启切换...", newVer))
		if a.listener != nil {
			a.listener.Stop()
		}
		if h != 0 {
			_ = windows.CloseHandle(h)
		}
		a.removeTray()

		cmd := exec.Command(exePath, "--upgraded-from="+Version)
		if err := cmd.Start(); err != nil {
			// Roll back executable if relaunch failed so user is never left without a working binary
			_ = os.Rename(exePath, exePath+".failed")
			_ = os.Rename(exePath+".old", exePath)
			if newH, ok := acquireSingleInstance(); ok {
				a.mu.Lock()
				a.mutexHandle = newH
				a.mu.Unlock()
			}
			a.addTray()
			a.showBalloon("舰桥 · 重启失败", "新版本启动失败，已回滚保留旧版本继续运行。")
			if a.listener != nil {
				a.listener.Restart(a.ctx, cfg)
			}
			return 0
		}
		_, _, _ = procDestroyWindow.Call(hwnd)
		return 0

	case wmCommand:
		switch uint32(wParam & 0xffff) {
		case cmdOpenLatest:
			a.openLatest()
		case cmdOpenAdmin:
			a.mu.Lock()
			u := a.cfg.ServerURL + "/admin"
			a.unreadCount = 0
			a.mu.Unlock()
			a.updateTray()
			a.winMgr.OpenOrFocus(WindowKindChat, u)
		case cmdOpenSetup:
			a.openSetup()
		case cmdToggleSound:
			a.mu.Lock()
			a.cfg.SoundEnabled = !a.cfg.SoundEnabled
			cfg := a.cfg
			a.mu.Unlock()
			_ = SaveConfig(a.cfgPath, cfg)
			if a.setupSrv != nil {
				a.setupSrv.UpdateConfig(cfg)
			}
			if cfg.SoundEnabled {
				a.playChime()
			}
		case cmdToggleAuto:
			nextAuto := !IsAutoStartEnabled()
			_ = SetAutoStart(nextAuto)
			a.mu.Lock()
			a.cfg.AutoStart = nextAuto
			cfg := a.cfg
			a.mu.Unlock()
			_ = SaveConfig(a.cfgPath, cfg)
			if a.setupSrv != nil {
				a.setupSrv.UpdateConfig(cfg)
			}
		case cmdTestNotify:
			a.showBalloon("舰桥 · 测试提醒", "系统通知与提示音工作正常！点击此弹窗可直达聊天室。")
			a.playChime()
		case cmdCheckUpdate:
			a.triggerUpdateCheck(true)
		case cmdExit:
			_, _, _ = procDestroyWindow.Call(hwnd)
		}
		return 0

	case wmDestroy:
		_, _, _ = procPostQuitMessage.Call(0)
		return 0
	}
	ret, _, _ := procDefWindowProcW.Call(hwnd, uintptr(msg), wParam, lParam)
	return ret
}
