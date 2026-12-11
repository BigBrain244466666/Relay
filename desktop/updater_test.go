package main

import (
	"errors"
	"os"
	"path/filepath"
	"testing"
	"time"
)

func TestEngineUpdate(t *testing.T) {
	for _, tc := range []struct {
		name, report  string
		fail, invalid bool
		want          string
	}{{"current", `{"install":[]}`, false, false, "original"}, {"upgrade", `{"install":[{}]}`, false, false, "a"}, {"offline", ``, true, false, "original"}, {"bad validation", `{"install":[{}]}`, false, true, "original"}, {"bad report", `{}`, false, false, "original"}} {
		t.Run(tc.name, func(t *testing.T) {
			b := t.TempDir()
			orig := enginePath(b, "original")
			ops := engineOps{valid: func(p string) bool { return p == orig || !tc.invalid }, version: func(p string) string { return p }, call: func(_ time.Duration, p string, args ...string) error {
				for i, a := range args {
					if a == "--report" {
						if tc.fail {
							return errors.New("offline")
						}
						return os.WriteFile(args[i+1], []byte(tc.report), 0600)
					}
				}
				return nil
			}}
			got := chooseEngine(b, orig, "auto", ops)
			if got != enginePath(b, tc.want) {
				t.Fatalf("got %s", got)
			}
			if readEngineState(b).Active != tc.want {
				t.Fatal("bad persisted state")
			}
			if tc.want == "a" {
				if got := chooseEngine(b, orig, "rollback", ops); got != orig {
					t.Fatal("rollback failed")
				}
				if _, e := os.Stat(filepath.Join(b, "engine-state.json")); e != nil {
					t.Fatal(e)
				}
			}
		})
	}
}
func TestEngineInstallFailure(t *testing.T) {
	b := t.TempDir()
	orig := enginePath(b, "original")
	ops := engineOps{valid: func(string) bool { return true }, version: func(string) string { return "test" }, call: func(_ time.Duration, p string, args ...string) error {
		for i, a := range args {
			if a == "--report" {
				return os.WriteFile(args[i+1], []byte(`{"install":[{}]}`), 0600)
			}
		}
		if p != orig {
			return errors.New("install failed")
		}
		return nil
	}}
	if got := chooseEngine(b, orig, "auto", ops); got != orig {
		t.Fatal(got)
	}
	if readEngineState(b).Active != "original" {
		t.Fatal("activated failed update")
	}
}
