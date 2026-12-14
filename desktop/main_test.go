package main

import (
	"encoding/json"
	"os"
	"path/filepath"
	"strings"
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
	if _, err := assets.ReadFile("assets/cobalt-source.zip"); !os.IsNotExist(err) {
		t.Fatalf("retired Cobalt runtime must not be embedded: %v", err)
	}
	if _, err := assets.ReadDir("assets/__pycache__"); !os.IsNotExist(err) {
		t.Fatalf("unexpected embedded cache directory: %v", err)
	}
}

func TestEmbeddedVersion(t *testing.T) {
	b, err := assets.ReadFile("assets/release.json")
	if err != nil {
		t.Fatal(err)
	}
	var release map[string]string
	if err := json.Unmarshal(b, &release); err != nil || release["version"] != appVersion {
		t.Fatalf("release manifest mismatch: %s (%v)", b, err)
	}
	for file, token := range map[string]string{"index.html": "name=\"relay-version\" content=\"" + appVersion + "\"", "app.js": "Relay " + appVersion, "release-ui.js": "CURRENT='" + appVersion + "'", "server.py": "'version':'" + appVersion + "'", "sw.js": "relay-shell-v" + appVersion} {
		data, err := assets.ReadFile("assets/" + file)
		if err != nil || !strings.Contains(string(data), token) {
			t.Fatalf("%s version mismatch (%v)", file, err)
		}
	}
}
