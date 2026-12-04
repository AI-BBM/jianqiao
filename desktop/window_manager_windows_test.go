//go:build windows

package main

import (
	"fmt"
	"runtime"
	"syscall"
	"testing"
	"time"
	"unsafe"

	"golang.org/x/sys/windows"
)

func TestWin32EnumWindowsNoCallbackLeak(t *testing.T) {
	// Repeatedly calling listVisibleBrowserWindows must reuse a single callback and never panic.
	for i := 0; i < 120; i++ {
		_ = listVisibleBrowserWindows()
	}
}

func TestWin32SingleInstanceIPCWakeup(t *testing.T) {
	cls := fmt.Sprintf("WebChatDesktopTrayTest_%d", time.Now().UnixNano())
	readyCh := make(chan uintptr, 1)
	activatedCh := make(chan struct{}, 1)
	doneCh := make(chan error, 1)

	go func() {
		runtime.LockOSThread()
		defer runtime.UnlockOSThread()

		hInst, _, _ := procGetModuleHandleW.Call(0)
		clsPtr, _ := windows.UTF16PtrFromString(cls)
		var hwnd uintptr

		cb := syscall.NewCallback(func(h uintptr, msg uint32, wParam, lParam uintptr) uintptr {
			switch msg {
			case wmAppActivate:
				select {
				case activatedCh <- struct{}{}:
				default:
				}
				_, _, _ = procDestroyWindow.Call(h)
				return 0
			case wmDestroy:
				_, _, _ = procPostQuitMessage.Call(0)
				return 0
			}
			ret, _, _ := procDefWindowProcW.Call(h, uintptr(msg), wParam, lParam)
			return ret
		})

		wc := wndClassExW{
			cbSize:        uint32(unsafe.Sizeof(wndClassExW{})),
			lpfnWndProc:   cb,
			hInstance:     hInst,
			lpszClassName: clsPtr,
		}
		_, _, _ = procRegisterClassExW.Call(uintptr(unsafe.Pointer(&wc)))

		titlePtr, _ := windows.UTF16PtrFromString("舰桥测试")
		hwnd, _, _ = procCreateWindowExW.Call(0, uintptr(unsafe.Pointer(clsPtr)), uintptr(unsafe.Pointer(titlePtr)),
			0, 0, 0, 0, 0, 0, 0, hInst, 0)
		if hwnd == 0 {
			doneCh <- fmt.Errorf("CreateWindowExW failed")
			return
		}
		readyCh <- hwnd

		var m msgWin
		for {
			r, _, _ := procGetMessageW.Call(uintptr(unsafe.Pointer(&m)), 0, 0, 0)
			if int32(r) <= 0 {
				break
			}
			_, _, _ = procTranslateMessage.Call(uintptr(unsafe.Pointer(&m)))
			_, _, _ = procDispatchMessageW.Call(uintptr(unsafe.Pointer(&m)))
		}
		doneCh <- nil
	}()

	var createdHwnd uintptr
	select {
	case createdHwnd = <-readyCh:
	case err := <-doneCh:
		t.Fatalf("message loop exited early: %v", err)
	case <-time.After(3 * time.Second):
		t.Fatalf("timed out waiting for test tray window")
	}

	if !signalTrayWindowByClass(cls, 3, 20*time.Millisecond) {
		_, _, _ = procPostMessageW.Call(createdHwnd, wmDestroy, 0, 0)
		t.Fatalf("signalTrayWindowByClass(%q) returned false, expected true", cls)
	}

	select {
	case <-activatedCh:
	case <-time.After(3 * time.Second):
		_, _, _ = procPostMessageW.Call(createdHwnd, wmDestroy, 0, 0)
		t.Fatalf("timed out waiting for wmAppActivate IPC message")
	}

	select {
	case err := <-doneCh:
		if err != nil {
			t.Fatalf("message loop error: %v", err)
		}
	case <-time.After(3 * time.Second):
		t.Fatalf("timed out waiting for message loop shutdown")
	}
}
