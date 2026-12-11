package main

import (
	"context"
	"encoding/json"
	"fmt"
	"os"
	"os/exec"
	"path/filepath"
	"time"
)

// Keep the existing venv untouched. Alternate between two independent engine
// environments so an interrupted or failed installation never replaces the active one.
type engineState struct {
	Active   string `json:"active"`
	Previous string `json:"previous"`
}
type engineOps struct {
	valid   func(string) bool
	call    func(time.Duration, string, ...string) error
	version func(string) string
}

func enginePath(base, slot string) string {
	if slot == "a" || slot == "b" {
		return filepath.Join(base, "engine-"+slot, "Scripts", "python.exe")
	}
	return filepath.Join(base, "venv", "Scripts", "python.exe")
}
func engineSlot(s string) bool { return s == "a" || s == "b" || s == "original" }
func readEngineState(base string) engineState {
	s := engineState{"original", "original"}
	b, e := os.ReadFile(filepath.Join(base, "engine-state.json"))
	if e != nil || json.Unmarshal(b, &s) != nil || !engineSlot(s.Active) || !engineSlot(s.Previous) {
		return engineState{"original", "original"}
	}
	return s
}
func saveEngineState(base string, s engineState) error {
	b, e := json.Marshal(s)
	if e != nil {
		return e
	}
	f, e := os.CreateTemp(base, "engine-state-*.tmp")
	if e != nil {
		return e
	}
	defer os.Remove(f.Name())
	if _, e = f.Write(b); e != nil {
		f.Close()
		return e
	}
	if e = f.Sync(); e != nil {
		f.Close()
		return e
	}
	if e = f.Close(); e != nil {
		return e
	}
	return os.Rename(f.Name(), filepath.Join(base, "engine-state.json"))
}
func engineCall(timeout time.Duration, py string, args ...string) error {
	ctx, cancel := context.WithTimeout(context.Background(), timeout)
	defer cancel()
	c := hide(exec.CommandContext(ctx, py, args...))
	c.Stdout = os.Stdout
	c.Stderr = os.Stderr
	e := c.Run()
	if ctx.Err() != nil {
		return ctx.Err()
	}
	return e
}
func engineVersion(py string) string {
	ctx, cancel := context.WithTimeout(context.Background(), 15*time.Second)
	defer cancel()
	b, e := hide(exec.CommandContext(ctx, py, "-m", "yt_dlp", "--ignore-config", "--version")).Output()
	if e != nil {
		return "unknown"
	}
	return string(b)
}
func validEngine(py string) bool {
	if !exists(py) {
		return false
	}
	return engineCall(20*time.Second, py, "-c", "import yt_dlp; from importlib.metadata import version; version('yt-dlp-ejs'); from yt_dlp import YoutubeDL; assert YoutubeDL") == nil && engineCall(20*time.Second, py, "-m", "yt_dlp", "--ignore-config", "--version") == nil
}
func chooseEngine(base, original, mode string, ops engineOps) string {
	s := readEngineState(base)
	current := enginePath(base, s.Active)
	if !ops.valid(current) {
		s = engineState{"original", "original"}
		current = original
	}
	if mode == "rollback" {
		previous := enginePath(base, s.Previous)
		if s.Previous != s.Active && ops.valid(previous) {
			if e := saveEngineState(base, engineState{s.Previous, s.Active}); e == nil {
				fmt.Println("Rolled back to:", ops.version(previous))
				return previous
			} else {
				fmt.Println("Rollback state could not be saved:", e)
			}
		} else {
			fmt.Println("No distinct previous engine available.")
		}
		return current
	}
	if mode == "skip" {
		fmt.Println("Engine update skipped; using", ops.version(current))
		return current
	}
	fmt.Println("Checking official yt-dlp Nightly updates...")
	// Resolve first; no redundant installs if the existing engine is up to date.
	report, e := os.CreateTemp(base, "engine-plan-*.json")
	if e != nil {
		fmt.Println("Update check unavailable:", e)
		return current
	}
	path := report.Name()
	report.Close()
	defer os.Remove(path)
	pip := []string{"-m", "pip", "--isolated", "--disable-pip-version-check", "--no-input", "--timeout", "8", "--retries", "1", "install", "--index-url", "https://pypi.org/simple", "--only-binary=:all:", "--upgrade", "--pre"}
	args := append(append([]string{}, pip...), "--dry-run", "--report", path, "yt-dlp[default]")
	if e = ops.call(60*time.Second, current, args...); e != nil {
		fmt.Println("Update check failed; keeping existing engine:", e)
		return current
	}
	var plan struct {
		Install []json.RawMessage `json:"install"`
	}
	b, e := os.ReadFile(path)
	if e != nil || json.Unmarshal(b, &plan) != nil || plan.Install == nil {
		fmt.Println("Invalid update report; keeping existing engine")
		return current
	}
	if len(plan.Install) == 0 {
		fmt.Println("Nightly engine up to date:", ops.version(current))
		return current
	}
	next := "a"
	if s.Active == "a" {
		next = "b"
	}
	target := enginePath(base, next)
	fmt.Println("Preparing new engine in a separate environment...")
	if e = ops.call(90*time.Second, original, "-m", "venv", "--clear", filepath.Join(base, "engine-"+next)); e != nil {
		fmt.Println("Update setup failed; keeping existing engine:", e)
		return current
	}
	if e = ops.call(180*time.Second, target, append(append([]string{}, pip...), "yt-dlp[default]")...); e != nil {
		fmt.Println("Update installation failed; keeping existing engine:", e)
		return current
	}
	if !ops.valid(target) {
		fmt.Println("Updated engine failed startup validation; keeping existing engine")
		return current
	}
	if e = saveEngineState(base, engineState{next, s.Active}); e != nil {
		fmt.Println("Could not activate update; keeping existing engine:", e)
		return current
	}
	fmt.Println("Nightly engine updated:", ops.version(target))
	return target
}
