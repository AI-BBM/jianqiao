package main

import (
	"context"
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"testing"
)

func TestCompareSemverAndIsNewerVersion(t *testing.T) {
	cases := []struct {
		a, b string
		want int
	}{
		{"1.0.0", "1.0.0", 0},
		{"v1.1.0", "1.0.0", 1},
		{"1.10.0", "1.2.0", 1},
		{"1.0.9", "1.1.0", -1},
		{"2.0", "1.9.9", 1},
		{"1.1.0", "1.1.0-rc1", 1},
	}
	for _, tc := range cases {
		if got := CompareSemver(tc.a, tc.b); got != tc.want {
			t.Fatalf("CompareSemver(%q, %q) = %d, want %d", tc.a, tc.b, got, tc.want)
		}
	}
	if !IsNewerVersion("1.1.0", "1.0.0") {
		t.Fatalf("expected 1.1.0 > 1.0.0")
	}
	if IsNewerVersion("1.1.0", "1.1.0") {
		t.Fatalf("expected 1.1.0 not newer than 1.1.0")
	}
	if IsNewerVersion("1.0.0", "1.1.0") {
		t.Fatalf("expected 1.0.0 not newer than 1.1.0")
	}
}

func TestCheckDesktopUpdateAndDownloadSHA256(t *testing.T) {
	payload := []byte("MZ-fake-new-webchat-desktop-binary-v1.2.0")
	sum := sha256.Sum256(payload)
	goodSHA := hex.EncodeToString(sum[:])

	var ts *httptest.Server
	ts = httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		switch r.URL.Path {
		case "/api/client/version":
			_ = json.NewEncoder(w).Encode(DesktopVersionInfo{
				Version:             "1.2.0",
				DownloadURL:         ts.URL + "/dist/webchat-desktop.exe",
				SHA256:              goodSHA,
				ReleaseNotes:        "新增自动升级",
				MinSupportedVersion: "1.0.0",
			})
		case "/dist/webchat-desktop.exe":
			_, _ = w.Write(payload)
		default:
			http.NotFound(w, r)
		}
	}))
	defer ts.Close()

	ctx := context.Background()
	info, hasUpdate, err := CheckDesktopUpdate(ctx, ts.Client(), ts.URL, "1.1.0")
	if err != nil {
		t.Fatalf("CheckDesktopUpdate: %v", err)
	}
	if !hasUpdate || info == nil || info.Version != "1.2.0" {
		t.Fatalf("expected update to 1.2.0, got hasUpdate=%v info=%+v", hasUpdate, info)
	}

	// Already at latest version
	_, hasUpdateSame, err := CheckDesktopUpdate(ctx, ts.Client(), ts.URL, "1.2.0")
	if err != nil || hasUpdateSame {
		t.Fatalf("expected no update when already on 1.2.0: has=%v err=%v", hasUpdateSame, err)
	}

	tmpDir := t.TempDir()
	// Good SHA-256 download succeeds
	dlPath, err := DownloadAndVerify(ctx, ts.Client(), info.DownloadURL, goodSHA, tmpDir)
	if err != nil {
		t.Fatalf("DownloadAndVerify good sha failed: %v", err)
	}
	gotBytes, err := os.ReadFile(dlPath)
	if err != nil || string(gotBytes) != string(payload) {
		t.Fatalf("downloaded payload mismatch: err=%v", err)
	}
	_ = os.Remove(dlPath)

	// Mismatched SHA-256 MUST fail and leave NO temp file behind
	badSHA := strings.Repeat("f", 64)
	if _, err := DownloadAndVerify(ctx, ts.Client(), info.DownloadURL, badSHA, tmpDir); err == nil {
		t.Fatalf("expected SHA-256 mismatch error")
	}
	entries, _ := os.ReadDir(tmpDir)
	if len(entries) != 0 {
		t.Fatalf("expected temp dir clean after failed SHA-256 verify, found %d files", len(entries))
	}
}

func TestAtomicReplaceExecutableAndCleanup(t *testing.T) {
	tmpDir := t.TempDir()
	curExe := filepath.Join(tmpDir, "webchat-desktop.exe")
	newExe := filepath.Join(tmpDir, "webchat-desktop.exe.new.tmp")

	if err := os.WriteFile(curExe, []byte("old-binary-v1.0.0"), 0o755); err != nil {
		t.Fatalf("write old exe: %v", err)
	}
	if err := os.WriteFile(newExe, []byte("new-binary-v1.1.0"), 0o755); err != nil {
		t.Fatalf("write new exe: %v", err)
	}

	backupPath, err := AtomicReplaceExecutable(curExe, newExe)
	if err != nil {
		t.Fatalf("AtomicReplaceExecutable: %v", err)
	}
	if backupPath != curExe+".old" {
		t.Fatalf("unexpected backup path: %q", backupPath)
	}

	curBytes, err := os.ReadFile(curExe)
	if err != nil || string(curBytes) != "new-binary-v1.1.0" {
		t.Fatalf("expected new binary at curExe, got %q err=%v", string(curBytes), err)
	}
	oldBytes, err := os.ReadFile(backupPath)
	if err != nil || string(oldBytes) != "old-binary-v1.0.0" {
		t.Fatalf("expected old binary at backupPath, got %q err=%v", string(oldBytes), err)
	}

	// CleanupOldExecutable removes .old and stale .new.*.tmp files
	staleTmp := filepath.Join(tmpDir, "webchat-desktop.exe.new.999.tmp")
	_ = os.WriteFile(staleTmp, []byte("stale"), 0o644)
	CleanupOldExecutable(curExe)

	if _, err := os.Stat(backupPath); !os.IsNotExist(err) {
		t.Fatalf("expected .old removed, stat err=%v", err)
	}
	if _, err := os.Stat(staleTmp); !os.IsNotExist(err) {
		t.Fatalf("expected stale tmp removed, stat err=%v", err)
	}

	// Rollback test: if newExe does not exist, curExe MUST remain intact!
	if _, err := AtomicReplaceExecutable(curExe, filepath.Join(tmpDir, "missing.tmp")); err == nil {
		t.Fatalf("expected error when newExe missing")
	}
	stillNew, err := os.ReadFile(curExe)
	if err != nil || string(stillNew) != "new-binary-v1.1.0" {
		t.Fatalf("expected curExe intact after rollback, got %q err=%v", string(stillNew), err)
	}
}
