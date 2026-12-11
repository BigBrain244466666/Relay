package main

import (
	"os"
	"path/filepath"
	"testing"
)

func TestExtractAssets(t *testing.T) {
	dir := t.TempDir()
	for i := 0; i < 2; i++ {
		if err := extractAssets(dir); err != nil {
			t.Fatal(err)
		}
		for _, file := range []string{"server.py", "providers.py", "index.html", "app.js", "style.css", "sw.js"} {
			info, err := os.Stat(filepath.Join(dir, file))
			if err != nil || !info.Mode().IsRegular() {
				t.Fatalf("missing runtime file: %s (%v)", file, err)
			}
		}
	}
	for _, name := range []string{"__pycache__", "cobalt-source.zip", "test_providers.py"} {
		if _, err := os.Stat(filepath.Join(dir, name)); !os.IsNotExist(err) {
			t.Fatalf("unexpected extracted asset %s", name)
		}
	}
	if _, err := assets.ReadFile("assets/cobalt-source.zip"); err != nil {
		t.Fatal(err)
	}
	if _, err := assets.ReadDir("assets/__pycache__"); !os.IsNotExist(err) {
		t.Fatalf("unexpected embedded cache directory: %v", err)
	}
}
