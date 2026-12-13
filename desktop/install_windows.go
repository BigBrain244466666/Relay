package main

import (
	"crypto/sha256"
	"fmt"
	"io"
	"os"
	"os/exec"
	"path/filepath"
	"strings"
	"syscall"
	"unsafe"
)

// One stable application path, independent of the downloaded release filename.
func installDesktop() (bool, error) {
	base := os.Getenv("LOCALAPPDATA")
	if base == "" {
		return false, fmt.Errorf("LOCALAPPDATA not found")
	}
	source, e := os.Executable()
	if e != nil {
		return false, e
	}
	target := filepath.Join(base, "RelayMusic", "Relay Music.exe")
	if strings.EqualFold(filepath.Clean(source), filepath.Clean(target)) {
		return false, nil
	}
	if relayReady() {
		return true, write(filepath.Join(base, "RelayMusic", "native", "show-window"), []byte("show"))
	}
	if jsonHealth(relayURL+"/api/health") != nil {
		return false, fmt.Errorf("Quit the running Relay from its tray before installing this update.")
	}
	if e = os.MkdirAll(filepath.Dir(target), 0700); e != nil {
		return false, e
	}
	if exists(target) {
		a, e := fileDigest(source)
		if e != nil {
			return false, e
		}
		b, e := fileDigest(target)
		if e != nil {
			return false, e
		}
		if a != b {
			text, _ := syscall.UTF16PtrFromString("Replace your installed Relay Music with this downloaded version? Your library is not changed. Use the built-in updater for versioned rollback backups.")
			title, _ := syscall.UTF16PtrFromString("Relay Music setup")
			r, _, _ := syscall.NewLazyDLL("user32.dll").NewProc("MessageBoxW").Call(0, uintptr(unsafe.Pointer(text)), uintptr(unsafe.Pointer(title)), 0x124)
			if r != 6 {
				return true, nil
			}
			// Keep a separate copy of the previous executable before replacing it.
			if e = copyExecutable(target, target+".previous"); e != nil {
				return false, e
			}
			if e = copyExecutable(source, target); e != nil {
				return false, e
			}
		}
	} else if e = copyExecutable(source, target); e != nil {
		return false, e
	}
	cmd := hide(exec.Command(target, os.Args[1:]...))
	cmd.Env = envWith(map[string]string{"RELAY_MIGRATED_FROM": source})
	if e = cmd.Start(); e != nil {
		return false, e
	}
	_ = cmd.Process.Release()
	return true, nil
}
func fileDigest(path string) ([32]byte, error) {
	var sum [32]byte
	f, e := os.Open(path)
	if e != nil {
		return sum, e
	}
	defer f.Close()
	h := sha256.New()
	if _, e = io.Copy(h, f); e != nil {
		return sum, e
	}
	copy(sum[:], h.Sum(nil))
	return sum, nil
}
func copyExecutable(source, target string) error {
	f, e := os.Open(source)
	if e != nil {
		return e
	}
	defer f.Close()
	t, e := os.CreateTemp(filepath.Dir(target), ".relay-install-*.tmp")
	if e != nil {
		return e
	}
	name := t.Name()
	defer os.Remove(name)
	_, e = io.Copy(t, f)
	if e == nil {
		e = t.Sync()
	}
	ce := t.Close()
	if e != nil {
		return e
	}
	if ce != nil {
		return ce
	}
	return os.Rename(name, target)
}
