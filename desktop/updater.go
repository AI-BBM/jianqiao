package main

import (
	"context"
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"net/url"
	"os"
	"path/filepath"
	"strconv"
	"strings"
	"time"
)

// Version is injected at build time via -ldflags "-X main.Version=x.y.z".
var Version = "2.1.0"

const (
	maxDesktopDownloadBytes = 128 << 20 // 128 MB safety ceiling
	updateCheckInterval     = 30 * time.Minute
)

type DesktopVersionInfo struct {
	Version             string `json:"version"`
	DownloadURL         string `json:"download_url"`
	SHA256              string `json:"sha256"`
	ReleaseNotes        string `json:"release_notes"`
	MinSupportedVersion string `json:"min_supported_version"`
}

func parseSemverParts(v string) ([3]int, string) {
	s := strings.TrimSpace(v)
	s = strings.TrimPrefix(s, "v")
	s = strings.TrimPrefix(s, "V")
	if idx := strings.IndexByte(s, '+'); idx >= 0 {
		s = s[:idx]
	}
	pre := ""
	if idx := strings.IndexByte(s, '-'); idx >= 0 {
		pre = s[idx+1:]
		s = s[:idx]
	}
	var out [3]int
	parts := strings.Split(s, ".")
	for i := 0; i < len(parts) && i < 3; i++ {
		n, err := strconv.Atoi(strings.TrimSpace(parts[i]))
		if err == nil && n >= 0 {
			out[i] = n
		}
	}
	return out, pre
}

// CompareSemver compares two semantic versions (e.g. "1.2.0" vs "v1.1.9").
// Returns 1 if a > b, -1 if a < b, 0 if equal.
func CompareSemver(a, b string) int {
	pa, preA := parseSemverParts(a)
	pb, preB := parseSemverParts(b)
	for i := 0; i < 3; i++ {
		if pa[i] > pb[i] {
			return 1
		}
		if pa[i] < pb[i] {
			return -1
		}
	}
	if preA == "" && preB != "" {
		return 1
	}
	if preA != "" && preB == "" {
		return -1
	}
	if preA > preB {
		return 1
	}
	if preA < preB {
		return -1
	}
	return 0
}

func IsNewerVersion(remote, current string) bool {
	if strings.TrimSpace(remote) == "" {
		return false
	}
	return CompareSemver(remote, current) > 0
}

func ValidateSHA256Hex(raw string) (string, error) {
	s := strings.ToLower(strings.TrimSpace(raw))
	if len(s) != 64 {
		return "", fmt.Errorf("invalid sha256 length: %d", len(s))
	}
	if _, err := hex.DecodeString(s); err != nil {
		return "", fmt.Errorf("invalid sha256 hex: %w", err)
	}
	return s, nil
}

func isAllowedUpdateURL(raw string) bool {
	u, err := url.Parse(strings.TrimSpace(raw))
	if err != nil || u.Host == "" {
		return false
	}
	if strings.EqualFold(u.Scheme, "https") {
		return true
	}
	// Permit loopback HTTP only for local testing
	host := u.Hostname()
	return strings.EqualFold(u.Scheme, "http") && (host == "127.0.0.1" || host == "localhost")
}

// CheckDesktopUpdate queries /api/client/version?platform=desktop and reports whether a newer
// verifiable release is available.
func CheckDesktopUpdate(ctx context.Context, client *http.Client, serverURL, currentVersion string) (*DesktopVersionInfo, bool, error) {
	base := strings.TrimRight(strings.TrimSpace(serverURL), "/")
	if base == "" {
		base = DefaultServerURL
	}
	if client == nil {
		client = &http.Client{Timeout: 15 * time.Second}
	}
	endpoint := base + "/api/client/version?platform=desktop"
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, endpoint, nil)
	if err != nil {
		return nil, false, err
	}
	req.Header.Set("Cache-Control", "no-cache")
	resp, err := client.Do(req)
	if err != nil {
		return nil, false, err
	}
	defer resp.Body.Close()
	if resp.StatusCode != http.StatusOK {
		return nil, false, fmt.Errorf("version check HTTP %d", resp.StatusCode)
	}
	var info DesktopVersionInfo
	if err := json.NewDecoder(io.LimitReader(resp.Body, 64<<10)).Decode(&info); err != nil {
		return nil, false, fmt.Errorf("decode version response: %w", err)
	}
	if !IsNewerVersion(info.Version, currentVersion) {
		return &info, false, nil
	}
	if !isAllowedUpdateURL(info.DownloadURL) {
		return &info, false, fmt.Errorf("unsafe download_url %q", info.DownloadURL)
	}
	sha, err := ValidateSHA256Hex(info.SHA256)
	if err != nil {
		return &info, false, fmt.Errorf("missing or invalid release sha256: %w", err)
	}
	info.SHA256 = sha
	return &info, true, nil
}

// DownloadAndVerify downloads downloadURL into a temporary file inside destDir (same volume as the
// target exe for atomic rename) and verifies its SHA-256 digest before returning the temp path.
func DownloadAndVerify(ctx context.Context, client *http.Client, downloadURL, expectedSHA256, destDir string) (string, error) {
	wantSHA, err := ValidateSHA256Hex(expectedSHA256)
	if err != nil {
		return "", err
	}
	if !isAllowedUpdateURL(downloadURL) {
		return "", fmt.Errorf("unsupported update URL: %q", downloadURL)
	}
	if client == nil {
		client = &http.Client{Timeout: 3 * time.Minute}
	}

	req, err := http.NewRequestWithContext(ctx, http.MethodGet, downloadURL, nil)
	if err != nil {
		return "", err
	}
	resp, err := client.Do(req)
	if err != nil {
		return "", err
	}
	defer resp.Body.Close()
	if resp.StatusCode != http.StatusOK {
		return "", fmt.Errorf("download HTTP %d", resp.StatusCode)
	}

	tmpName := fmt.Sprintf("jianqiao-desktop.exe.new.%d.%d.tmp", os.Getpid(), time.Now().UnixNano())
	tmpPath := filepath.Join(destDir, tmpName)
	f, err := os.OpenFile(tmpPath, os.O_CREATE|os.O_EXCL|os.O_WRONLY, 0o755)
	if err != nil {
		return "", err
	}

	cleanup := true
	defer func() {
		if cleanup {
			_ = os.Remove(tmpPath)
		}
	}()

	hasher := sha256.New()
	limited := io.LimitReader(resp.Body, maxDesktopDownloadBytes+1)
	n, copyErr := io.Copy(io.MultiWriter(f, hasher), limited)
	closeErr := f.Close()
	if copyErr != nil {
		return "", copyErr
	}
	if closeErr != nil {
		return "", closeErr
	}
	if n == 0 {
		return "", errors.New("downloaded binary is empty")
	}
	if n > maxDesktopDownloadBytes {
		return "", errors.New("downloaded binary exceeds max size")
	}

	gotSHA := hex.EncodeToString(hasher.Sum(nil))
	if !strings.EqualFold(gotSHA, wantSHA) {
		return "", fmt.Errorf("sha256 mismatch: got %s want %s", gotSHA, wantSHA)
	}
	cleanup = false
	return tmpPath, nil
}

// AtomicReplaceExecutable moves the running executable aside to "<current>.old" and moves the
// verified replacement into "<current>". On failure, it rolls back cleanly so the existing binary
// is never left broken.
func AtomicReplaceExecutable(currentExePath, verifiedNewPath string) (string, error) {
	st, err := os.Stat(verifiedNewPath)
	if err != nil || st.IsDir() || st.Size() == 0 {
		return "", fmt.Errorf("invalid replacement binary %q: %v", verifiedNewPath, err)
	}
	backupPath := currentExePath + ".old"
	_ = os.Remove(backupPath)

	if err := os.Rename(currentExePath, backupPath); err != nil {
		return "", fmt.Errorf("rename current exe to backup: %w", err)
	}
	if err := os.Rename(verifiedNewPath, currentExePath); err != nil {
		// Roll back so currentExePath stays intact
		_ = os.Rename(backupPath, currentExePath)
		_ = os.Remove(verifiedNewPath)
		return "", fmt.Errorf("move new exe into place (rolled back): %w", err)
	}
	return backupPath, nil
}

// CleanupOldExecutable removes leftover ".old" backup and stale ".new.*.tmp" download files.
func CleanupOldExecutable(currentExePath string) {
	if strings.TrimSpace(currentExePath) == "" {
		return
	}
	_ = os.Remove(currentExePath + ".old")
	dir := filepath.Dir(currentExePath)
	base := filepath.Base(currentExePath)
	patterns := []string{
		filepath.Join(dir, base+".new.*.tmp"),
		filepath.Join(dir, "jianqiao-desktop.exe.new.*.tmp"),
		filepath.Join(dir, "webchat-desktop.exe.new.*.tmp"),
	}
	for _, pat := range patterns {
		matches, err := filepath.Glob(pat)
		if err == nil {
			for _, m := range matches {
				_ = os.Remove(m)
			}
		}
	}
}

func CleanupOldExecutableWithRetry(ctx context.Context, currentExePath string) {
	for i := 0; i < 10; i++ {
		CleanupOldExecutable(currentExePath)
		if _, err := os.Stat(currentExePath + ".old"); os.IsNotExist(err) {
			return
		}
		select {
		case <-ctx.Done():
			return
		case <-time.After(500 * time.Millisecond):
		}
	}
}
