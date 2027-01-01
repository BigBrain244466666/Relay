package main

import (
	"archive/zip"
	"bufio"
	"bytes"
	"crypto/sha256"
	"embed"
	"encoding/hex"
	"encoding/json"
	"fmt"
	"io"
	"net"
	"net/http"
	"os"
	"os/exec"
	"os/signal"
	"path/filepath"
	"regexp"
	"strings"
	"time"
)

//go:embed assets/README.md assets/app.js assets/icon-192.png assets/icon-512.png assets/icon.svg assets/index.html assets/manifest.webmanifest assets/provider-config.example.json assets/providers.py assets/devices.py assets/internet_connect.py assets/shares.py assets/server.py assets/caption_cache.py assets/local_captions.py assets/speech_setup.py assets/stems.py assets/streaming.py assets/media_proxy.py assets/transfers.py assets/nearby.py assets/offline_sync.py assets/desktop.py assets/auto_benchmark.py assets/native_output.py assets/heap_probe.py assets/halo_live.py assets/windows_identity.py assets/audio_route.py assets/audio_activity.py assets/core_audio_abi.py assets/release_update.py assets/release-ui.js assets/release.json assets/local_music.py assets/disk_library.py assets/track_level.py assets/effect_export.py assets/pc_transfer.py assets/relay.ico assets/qr-lib.zip assets/style.css assets/sw.js
var assets embed.FS

const appVersion = "5.21.2"
const relayURL = "http://localhost:8765"

var input = bufio.NewReader(os.Stdin)
var client = &http.Client{Timeout: 3 * time.Minute}

func exists(p string) bool { _, e := os.Stat(p); return e == nil }
func pause(s string)       { fmt.Print(s); _, _ = input.ReadString('\n') }
func command(dir, name string, args ...string) *exec.Cmd {
	c := hide(exec.Command(name, args...))
	c.Dir = dir
	c.Stdout = os.Stdout
	c.Stderr = os.Stderr
	c.Stdin = nil
	return c
}
func run(dir, name string, args ...string) error { return command(dir, name, args...).Run() }
func check(name string, args ...string) bool     { return hide(exec.Command(name, args...)).Run() == nil }
func lookup(name string, alternatives ...string) string {
	if p, e := exec.LookPath(name); e == nil {
		return p
	}
	for _, p := range alternatives {
		if exists(p) {
			return p
		}
	}
	return ""
}
func write(p string, b []byte) error {
	if e := os.MkdirAll(filepath.Dir(p), 0700); e != nil {
		return e
	}
	return os.WriteFile(p, b, 0600)
}
func extractAssets(dir string) error {
	es, e := assets.ReadDir("assets")
	if e != nil {
		return e
	}
	for _, x := range es {
		if x.IsDir() || x.Name() == "cobalt-source.zip" || x.Name() == "cobalt-ffmpeg.js" || x.Name() == "cobalt-internal.js" {
			continue
		}
		b, e := assets.ReadFile("assets/" + x.Name())
		if e != nil {
			return e
		}
		target := filepath.Join(dir, x.Name())
		if old, err := os.ReadFile(target); err == nil && bytes.Equal(old, b) {
			continue
		}
		if e = write(target, b); e != nil {
			return e
		}
	}
	return nil
}
func unzip(z *zip.Reader, dest string) error {
	for _, f := range z.File {
		p := filepath.Join(dest, filepath.FromSlash(f.Name))
		rel, e := filepath.Rel(dest, p)
		if e != nil || rel == ".." || strings.HasPrefix(rel, ".."+string(os.PathSeparator)) || filepath.IsAbs(rel) {
			return fmt.Errorf("unsafe archive path")
		}
		if f.FileInfo().IsDir() {
			if e = os.MkdirAll(p, 0700); e != nil {
				return e
			}
			continue
		}
		if f.Mode()&os.ModeSymlink != 0 {
			return fmt.Errorf("unexpected archive symlink")
		}
		if e = os.MkdirAll(filepath.Dir(p), 0700); e != nil {
			return e
		}
		r, e := f.Open()
		if e != nil {
			return e
		}
		w, e := os.OpenFile(p, os.O_CREATE|os.O_TRUNC|os.O_WRONLY, 0600)
		if e != nil {
			r.Close()
			return e
		}
		_, e = io.Copy(w, r)
		r.Close()
		ce := w.Close()
		if e != nil {
			return e
		}
		if ce != nil {
			return ce
		}
	}
	return nil
}
func jsonHealth(url string) map[string]any {
	c := http.Client{Timeout: time.Second * 2, Transport: &http.Transport{Proxy: nil}}
	r, e := c.Get(url)
	if e != nil {
		return nil
	}
	defer r.Body.Close()
	if r.StatusCode != 200 {
		return nil
	}
	var v map[string]any
	if json.NewDecoder(io.LimitReader(r.Body, 65536)).Decode(&v) != nil {
		return nil
	}
	return v
}
func relayReady() bool {
	v := jsonHealth(relayURL + "/api/health")
	return v != nil && v["version"] == appVersion
}

// Refresh PATH from registry after installers run, without changing the user's global PATH.
func addPath(dirs ...string) {
	seen := map[string]bool{}
	out := []string{}
	for _, d := range append(dirs, filepath.SplitList(os.Getenv("PATH"))...) {
		d = strings.TrimSpace(strings.Trim(d, `"`))
		if d == "" {
			continue
		}
		k := strings.ToLower(filepath.Clean(d))
		if !seen[k] {
			seen[k] = true
			out = append(out, d)
		}
	}
	_ = os.Setenv("PATH", strings.Join(out, string(os.PathListSeparator)))
}
func refreshPath() {
	// Use the system PowerShell, not a downloaded script or a shell command containing user data.
	ps := filepath.Join(os.Getenv("SystemRoot"), "System32", "WindowsPowerShell", "v1.0", "powershell.exe")
	if exists(ps) {
		b, e := hide(exec.Command(ps, "-NoProfile", "-NonInteractive", "-Command", `[Console]::OutputEncoding=[Text.Encoding]::UTF8; [Environment]::GetEnvironmentVariable('Path','Machine'); [Environment]::GetEnvironmentVariable('Path','User')`)).Output()
		if e == nil {
			for _, line := range strings.Split(strings.TrimPrefix(string(b), "\ufeff"), "\n") {
				addPath(filepath.SplitList(strings.TrimSpace(line))...)
			}
		}
	}
	local := os.Getenv("LOCALAPPDATA")
	addPath(filepath.Join(local, "Microsoft", "WinGet", "Links"), filepath.Join(local, "Microsoft", "WindowsApps"), filepath.Join(os.Getenv("USERPROFILE"), ".deno", "bin"))
}
func installPackage(id string) error {
	refreshPath()
	w := lookup("winget.exe", filepath.Join(os.Getenv("LOCALAPPDATA"), "Microsoft", "WindowsApps", "winget.exe"))
	if w == "" {
		return fmt.Errorf("Windows App Installer (WinGet) is missing. Install/update App Installer from Microsoft Store, then reopen Relay")
	}
	fmt.Println("Installing missing dependency with Windows Package Manager:", id)
	// User requested automatic dependency installation; Windows may still prompt for administrator approval.
	e := run("", w, "install", "--id", id, "--exact", "--source", "winget", "--accept-package-agreements", "--accept-source-agreements")
	refreshPath()
	return e
}

// Search only well-known installation locations and package directories, never the whole disk.
func packagePaths(patterns ...string) []string {
	out := []string{}
	for _, pattern := range patterns {
		if matches, e := filepath.Glob(pattern); e == nil {
			out = append(out, matches...)
		}
	}
	return out
}
func findTool(name string, args []string, candidates ...string) string {
	// Try explicit candidates as well as every PATH directory, so a stale/broken first entry does not mask a good installation.
	paths := append([]string{}, candidates...)
	if p, e := exec.LookPath(name); e == nil {
		paths = append(paths, p)
	}
	for _, d := range filepath.SplitList(os.Getenv("PATH")) {
		if d != "" {
			paths = append(paths, filepath.Join(d, name))
		}
	}
	for _, p := range paths {
		if filepath.IsAbs(p) && exists(p) && check(p, args...) {
			return p
		}
	}
	return ""
}
func python() (string, []string) {
	local := os.Getenv("LOCALAPPDATA")
	candidates := packagePaths(filepath.Join(local, "Programs", "Python", "Python3*", "python.exe"), filepath.Join(os.Getenv("ProgramFiles"), "Python3*", "python.exe"), `C:\Python3*\python.exe`)
	args := []string{"-c", "import sys; assert sys.version_info >= (3,10); import venv"}
	if p := findTool("python.exe", args, candidates...); p != "" {
		return p, nil
	}
	if p := lookup("py.exe", filepath.Join(os.Getenv("SystemRoot"), "py.exe"), filepath.Join(local, "Programs", "Python", "Launcher", "py.exe")); p != "" && check(p, append([]string{"-3"}, args...)...) {
		return p, []string{"-3"}
	}
	return "", nil
}
func setupPython(base string) (string, error) {
	v := filepath.Join(base, "venv", "Scripts", "python.exe")
	if exists(v) && check(v, "-c", "import yt_dlp; import sys; from importlib.metadata import version; assert sys.version_info >= (3,10); version('yt-dlp-ejs')") {
		return v, nil
	}
	if !exists(v) || !check(v, "-c", "import sys; assert sys.version_info >= (3,10); import pip") {
		p, pre := python()
		if p == "" {
			e := installPackage("Python.Python.3.13")
			p, pre = python()
			if p == "" {
				return "", fmt.Errorf("Python installation not detected: %v", e)
			}
		}
		fmt.Println("Preparing private Python environment...")
		if e := run("", p, append(pre, "-m", "venv", "--clear", filepath.Join(base, "venv"))...); e != nil {
			return "", e
		}
	}
	fmt.Println("Installing Relay's media dependencies...")
	if e := run("", v, "-m", "pip", "install", "--upgrade", "--pre", "yt-dlp[default]"); e != nil {
		return "", e
	}
	if !check(v, "-c", "import yt_dlp; from importlib.metadata import version; version('yt-dlp-ejs')") {
		return "", fmt.Errorf("Python media dependency verification failed")
	}
	return v, nil
}
func ffmpegPair() (string, string) {
	local := os.Getenv("LOCALAPPDATA")
	pf := os.Getenv("ProgramFiles")
	roots := packagePaths(filepath.Join(local, "Microsoft", "WinGet", "Packages", "Gyan.FFmpeg*", "ffmpeg*", "bin"), filepath.Join(local, "Microsoft", "WinGet", "Packages", "Gyan.FFmpeg*", "bin"), filepath.Join(pf, "WinGet", "Packages", "Gyan.FFmpeg*", "ffmpeg*", "bin"), filepath.Join(pf, "WinGet", "Packages", "Gyan.FFmpeg*", "bin"), filepath.Join(pf, "ffmpeg*", "bin"), filepath.Join(local, "ffmpeg*", "bin"), `C:\ffmpeg*\bin`, filepath.Join(os.Getenv("USERPROFILE"), "scoop", "apps", "ffmpeg", "current", "bin"))
	for _, d := range filepath.SplitList(os.Getenv("PATH")) {
		if d != "" {
			roots = append(roots, d)
		}
	}
	for _, d := range roots {
		f, p := filepath.Join(d, "ffmpeg.exe"), filepath.Join(d, "ffprobe.exe")
		if filepath.IsAbs(d) && exists(f) && exists(p) && check(f, "-version") && check(p, "-version") {
			return f, p
		}
	}
	// Some installations provide separate executable links. Validate both rather than assume FFprobe is present.
	f, p := findTool("ffmpeg.exe", []string{"-version"}), findTool("ffprobe.exe", []string{"-version"})
	if f != "" && p != "" {
		return f, p
	}
	return "", ""
}
func setupMedia() (map[string]string, error) {
	refreshPath()
	f, p := ffmpegPair()
	if f == "" || p == "" {
		e := installPackage("Gyan.FFmpeg")
		f, p = ffmpegPair()
		if f == "" || p == "" {
			return nil, fmt.Errorf("FFmpeg and FFprobe could not both be located after installation: %v", e)
		}
	}
	local := os.Getenv("LOCALAPPDATA")
	denoCandidates := func() []string {
		return packagePaths(filepath.Join(local, "Microsoft", "WinGet", "Packages", "DenoLand.Deno*", "deno.exe"), filepath.Join(local, "Microsoft", "WinGet", "Packages", "DenoLand.Deno*", "*", "deno.exe"), filepath.Join(os.Getenv("ProgramFiles"), "WinGet", "Packages", "DenoLand.Deno*", "deno.exe"), filepath.Join(os.Getenv("USERPROFILE"), ".deno", "bin", "deno.exe"), filepath.Join(os.Getenv("USERPROFILE"), "scoop", "apps", "deno", "current", "deno.exe"))
	}
	d := findTool("deno.exe", []string{"--version"}, denoCandidates()...)
	if d == "" {
		e := installPackage("DenoLand.Deno")
		d = findTool("deno.exe", []string{"--version"}, denoCandidates()...)
		if d == "" {
			return nil, fmt.Errorf("Deno could not be located after installation: %v", e)
		}
	}
	addPath(filepath.Dir(f), filepath.Dir(p), filepath.Dir(d))
	fmt.Println("Verified FFmpeg:", f, "\nVerified FFprobe:", p, "\nVerified Deno:", d)
	return map[string]string{"RELAY_FFMPEG": f, "RELAY_FFPROBE": p, "RELAY_DENO": d, "FFMPEG_PATH": f}, nil
}
func fetch(url string, max int64) ([]byte, error) {
	r, e := client.Get(url)
	if e != nil {
		return nil, e
	}
	defer r.Body.Close()
	if r.StatusCode != 200 {
		return nil, fmt.Errorf("HTTP %d retrieving %s", r.StatusCode, url)
	}
	b, e := io.ReadAll(io.LimitReader(r.Body, max+1))
	if int64(len(b)) > max {
		return nil, fmt.Errorf("download too large")
	}
	return b, e
}
func node24(base string) (string, error) {
	p := lookup("node.exe", filepath.Join(os.Getenv("ProgramFiles"), "nodejs", "node.exe"))
	if p != "" && check(p, "-e", "if(process.versions.node.split('.')[0]!=='24')process.exit(1)") && exists(filepath.Join(filepath.Dir(p), "node_modules", "npm", "bin", "npm-cli.js")) {
		return p, nil
	}
	root := filepath.Join(base, "node24")
	if es, e := os.ReadDir(root); e == nil {
		for _, x := range es {
			p = filepath.Join(root, x.Name(), "node.exe")
			if exists(p) && check(p, "-e", "if(process.versions.node.split('.')[0]!=='24')process.exit(1)") && exists(filepath.Join(filepath.Dir(p), "node_modules", "npm", "bin", "npm-cli.js")) {
				return p, nil
			}
		}
	}
	fmt.Println("Downloading private Node.js 24 runtime from nodejs.org (first run only)...")
	b, e := fetch("https://nodejs.org/dist/index.json", 8<<20)
	if e != nil {
		return "", e
	}
	var releases []struct {
		Version string   `json:"version"`
		Files   []string `json:"files"`
	}
	if e = json.Unmarshal(b, &releases); e != nil {
		return "", e
	}
	version := ""
	for _, r := range releases {
		if strings.HasPrefix(r.Version, "v24.") {
			for _, f := range r.Files {
				if f == "win-x64-zip" {
					version = r.Version
					break
				}
			}
		}
		if version != "" {
			break
		}
	}
	if !regexp.MustCompile(`^v24\.[0-9]+\.[0-9]+$`).MatchString(version) {
		return "", fmt.Errorf("no Node.js 24 Windows x64 distribution found")
	}
	name := "node-" + version + "-win-x64.zip"
	url := "https://nodejs.org/dist/" + version + "/"
	sums, e := fetch(url+"SHASUMS256.txt", 1<<20)
	if e != nil {
		return "", e
	}
	want := ""
	for _, line := range strings.Split(string(sums), "\n") {
		f := strings.Fields(line)
		if len(f) == 2 && f[1] == name {
			want = f[0]
		}
	}
	if len(want) != 64 {
		return "", fmt.Errorf("Node checksum not found")
	}
	b, e = fetch(url+name, 100<<20)
	if e != nil {
		return "", e
	}
	sum := sha256.Sum256(b)
	if !strings.EqualFold(hex.EncodeToString(sum[:]), want) {
		return "", fmt.Errorf("Node download checksum mismatch")
	}
	z, e := zip.NewReader(bytes.NewReader(b), int64(len(b)))
	if e != nil {
		return "", e
	}
	if e = unzip(z, root); e != nil {
		return "", e
	}
	p = filepath.Join(root, strings.TrimSuffix(name, ".zip"), "node.exe")
	if !check(p, "--version") {
		return "", fmt.Errorf("Node runtime cannot start")
	}
	return p, nil
}
func setupCobalt(base string) (string, string, error) {
	node, e := node24(base)
	if e != nil {
		return "", "", e
	}
	addPath(filepath.Dir(node))
	fmt.Println("Verified Node.js:", node)
	root := filepath.Join(base, "native-cobalt-11.7.1")
	src := filepath.Join(root, "cobalt-main")
	if !exists(filepath.Join(src, "api", "src", "cobalt.js")) {
		b, e := assets.ReadFile("assets/cobalt-source.zip")
		if e != nil {
			return "", "", e
		}
		z, e := zip.NewReader(bytes.NewReader(b), int64(len(b)))
		if e != nil {
			return "", "", e
		}
		if e = unzip(z, root); e != nil {
			return "", "", e
		}
	}
	// Install the native conversion patch even on previously extracted Cobalt installations.
	patched, e := assets.ReadFile("assets/cobalt-ffmpeg.js")
	if e != nil {
		return "", "", e
	}
	if e = write(filepath.Join(src, "api", "src", "stream", "ffmpeg.js"), patched); e != nil {
		return "", "", e
	}
	internal, e := assets.ReadFile("assets/cobalt-internal.js")
	if e != nil {
		return "", "", e
	}
	if e = write(filepath.Join(src, "api", "src", "stream", "internal.js"), internal); e != nil {
		return "", "", e
	}
	// Upstream version-info expects a git checkout; this is a source ZIP. Use explicit archive provenance instead of inventing a commit.
	metadata := filepath.Join(src, "packages", "version-info", "index.js")
	b, e := os.ReadFile(metadata)
	if e != nil {
		return "", "", e
	}
	s := string(b)
	if !strings.Contains(s, "Relay source archive metadata") {
		s = strings.Replace(s, "export const getCommit = async () => {", "// Relay source archive metadata\nexport const getCommit = async () => {\n    if (!root) return 'unknown (source archive)';", 1)
		s = strings.Replace(s, "export const getBranch = async () => {", "export const getBranch = async () => {\n    if (!root) return 'source archive';", 1)
		s = strings.Replace(s, "export const getRemote = async () => {", "export const getRemote = async () => {\n    if (!root) return 'imputnet/cobalt';", 1)
		if e = write(metadata, []byte(s)); e != nil {
			return "", "", e
		}
	}
	// A pinned pnpm version and upstream lockfile, with only the backend selected.
	pnpmDir := filepath.Join(base, "tools-pnpm")
	pnpm := filepath.Join(pnpmDir, "node_modules", "pnpm", "bin", "pnpm.cjs")
	npm := filepath.Join(filepath.Dir(node), "node_modules", "npm", "bin", "npm-cli.js")
	if !exists(pnpm) {
		fmt.Println("Installing private pnpm 9.6.0...")
		if e = os.MkdirAll(pnpmDir, 0700); e != nil {
			return "", "", e
		}
		if e = run(pnpmDir, node, npm, "install", "--prefix", pnpmDir, "--no-audit", "--no-fund", "pnpm@9.6.0"); e != nil {
			return "", "", e
		}
	}
	api := filepath.Join(src, "api")
	if !exists(filepath.Join(root, "installed.ok")) || !check(node, "--version") {
		fmt.Println("Installing Cobalt's pinned backend dependencies. Native Windows support may depend on isolated-vm binaries...")
		if e = run(src, node, pnpm, "--filter", "@imput/cobalt-api...", "install", "--prod", "--frozen-lockfile"); e != nil {
			return "", "", fmt.Errorf("Cobalt dependency installation failed: %w", e)
		}
		if e = write(filepath.Join(root, "installed.ok"), []byte("11.7.1\n")); e != nil {
			return "", "", e
		}
	}
	return node, api, nil
}
func freePort() (string, error) {
	l, e := net.Listen("tcp4", "127.0.0.1:0")
	if e != nil {
		return "", e
	}
	p := fmt.Sprint(l.Addr().(*net.TCPAddr).Port)
	l.Close()
	return p, nil
}

type process struct {
	cmd  *exec.Cmd
	done chan error
}

func launch(c *exec.Cmd) (*process, error) {
	if e := c.Start(); e != nil {
		return nil, e
	}
	p := &process{c, make(chan error, 1)}
	go func() { p.done <- c.Wait(); close(p.done) }()
	return p, nil
}
func (p *process) stop() {
	if p != nil {
		select {
		case <-p.done:
			return
		default:
		}
		terminateTree(p.cmd)
		<-p.done
	}
}
func waitReady(p *process, ready func() bool, timeout time.Duration) error {
	deadline := time.Now().Add(timeout)
	for time.Now().Before(deadline) {
		select {
		case e := <-p.done:
			return fmt.Errorf("server exited: %v", e)
		default:
		}
		if ready() {
			return nil
		}
		time.Sleep(400 * time.Millisecond)
	}
	return fmt.Errorf("server startup timed out")
}
func envWith(extra map[string]string) []string {
	out := []string{}
	for _, e := range os.Environ() {
		k, _, _ := strings.Cut(e, "=")
		skip := false
		for x := range extra {
			if strings.EqualFold(k, x) {
				skip = true
				break
			}
		}
		if !skip {
			out = append(out, e)
		}
	}
	for k, v := range extra {
		out = append(out, k+"="+v)
	}
	return out
}
func startCobalt(base string) (*process, string, error) {
	node, api, e := setupCobalt(base)
	if e != nil {
		return nil, "", e
	}
	port, e := freePort()
	if e != nil {
		return nil, "", e
	}
	url := "http://127.0.0.1:" + port
	cmd := command(api, node, "--no-node-snapshot", "src/cobalt.js")
	cmd.Env = envWith(map[string]string{"API_URL": url + "/", "API_PORT": port, "API_LISTEN_ADDRESS": "127.0.0.1", "API_INSTANCE_COUNT": "1", "CORS_WILDCARD": "0", "CORS_URL": relayURL, "COOKIE_PATH": "", "YOUTUBE_SESSION_SERVER": "", "API_EXTERNAL_PROXY": "", "API_AUTH_REQUIRED": "0", "API_KEY_URL": "", "API_REDIS_URL": "", "ENV_FILE": ""})
	p, e := launch(cmd)
	if e != nil {
		return nil, "", e
	}
	e = waitReady(p, func() bool { h := jsonHealth(url); return h != nil && h["cobalt"] != nil }, 45*time.Second)
	if e != nil {
		p.stop()
		return nil, "", e
	}
	return p, url, nil
}
func benchmarkBase() string {
 if os.Getenv("RELAY_AUTO_DIR") != "" { return filepath.Join(os.Getenv("LOCALAPPDATA"), "RelayMajorAlpha31Benchmark", "native") }; return filepath.Join(os.Getenv("LOCALAPPDATA"), "RelayMajorAlpha31", "native")
}
func start() error {
	base := benchmarkBase()
	if os.Getenv("LOCALAPPDATA") == "" {
		return fmt.Errorf("LOCALAPPDATA not found")
	}
	app := filepath.Join(base, "app")
	if relayReady() {
		return fmt.Errorf("Quit the running Relay before starting Migration Alpha; both use the same localhost port.")
	}
	if jsonHealth(relayURL+"/api/health") != nil {
		return fmt.Errorf("An older Relay server is running. Right-click the Relay tray icon and choose Quit Relay, then reopen this EXE. Your music files will not be removed.")
	}
	startupStage(1, "Preparing your secure local library")
	if e := ensureTLS(base); e != nil {
		return e
	}
	if e := extractAssets(app); e != nil {
		return e
	}
	fmt.Println("Relay Music " + appVersion + " | Native Windows edition (no Docker)\nData: " + base)
	startupStage(2, "Checking Python and desktop runtime")
	refreshPath()
	py, e := setupPython(base)
	if e != nil {
		return e
	}
	fmt.Println("Verified Python:", py)
	desktopPy := py
	if len(packagePaths(filepath.Join(os.Getenv("ProgramFiles(x86)"), "Microsoft", "EdgeWebView", "Application", "*", "msedgewebview2.exe"), filepath.Join(os.Getenv("ProgramFiles"), "Microsoft", "EdgeWebView", "Application", "*", "msedgewebview2.exe"), filepath.Join(os.Getenv("LOCALAPPDATA"), "Microsoft", "EdgeWebView", "Application", "*", "msedgewebview2.exe"))) == 0 {
		fmt.Println("WebView2 runtime not detected; checking Windows package manager")
		if e := installPackage("Microsoft.EdgeWebView2Runtime"); e != nil {
			fmt.Println("WebView2 install status:", e)
		}
	}
	if !check(desktopPy, "-c", "import webview") {
		if e := run("", desktopPy, "-m", "pip", "install", "pywebview==6.1"); e != nil {
			return fmt.Errorf("Desktop window dependency installation failed: %v", e)
		}
	}
	mode := "skip"
	separateServer := false
	for _, arg := range os.Args[1:] {
		switch arg {
		case "--separate-server":
			separateServer = true
		case "--skip-update":
			mode = "skip"
		case "--rollback-engine":
			mode = "skip"
		}
	}
	startupStage(3, "Checking for media engine updates")
	py = chooseEngine(base, py, mode, engineOps{validEngine, engineCall, engineVersion})
	fmt.Println("Active media engine Python:", py)
	startupStage(4, "Verifying audio tools")
	media, e := setupMedia()
	if e != nil {
		return e
	}
	for k, v := range media {
		_ = os.Setenv(k, v)
	}
	startupStage(5, "Preparing local audio engine")
	startupStage(6, "Starting the private Relay server")
	var relay *process
	var relayDone <-chan error
	if separateServer {
		cmd := command(app, py, filepath.Join(app, "server.py"))
		cmd.Env = envWith(map[string]string{"RELAY_COBALT_URL": "", "RELAY_COBALT_KEY": "", "RELAY_NATIVE_COBALT": "0", "RELAY_ENGINE_PYTHON": ""})
		relay, e = launch(cmd)
		if e != nil {
			return e
		}
		defer relay.stop()
		relayDone = relay.done
		if e = waitReady(relay, relayReady, 25*time.Second); e != nil {
			return e
		}
	}
	fmt.Println("Starting dedicated Relay window.")
	startupStage(7, "Opening your music library")
	marker, e := os.CreateTemp(base, "desktop-ready-*")
	if e != nil {
		return e
	}
	readyPath := marker.Name()
	marker.Close()
	os.Remove(readyPath)
	defer os.Remove(readyPath)
	windowCmd := command(app, desktopPy, filepath.Join(app, "desktop.py"))
	launcherPath, _ := os.Executable()
	hostEnv := map[string]string{"RELAY_DESKTOP_READY": readyPath, "RELAY_LAUNCHER_EXE": launcherPath, "RELAY_COBALT_URL": "", "RELAY_COBALT_KEY": "", "RELAY_NATIVE_COBALT": "0", "RELAY_ENGINE_PYTHON": py, "RELAY_EMBED_SERVER": "0"}
	if !separateServer {
		hostEnv["RELAY_EMBED_SERVER"] = "1"
	}
	windowCmd.Env = envWith(hostEnv)
	window, e := launch(windowCmd)
	if e != nil {
		return e
	}
	defer window.stop()
	if e = waitReady(window, func() bool { return exists(readyPath) && relayReady() }, 90*time.Second); e != nil {
		return fmt.Errorf("Desktop could not open: %w", e)
	}
	closeSplash()
	sig := make(chan os.Signal, 1)
	signal.Notify(sig, os.Interrupt)
	defer signal.Stop(sig)
	select {
	case <-sig:
		return nil
	case e := <-window.done:
		if e != nil {
			return fmt.Errorf("Desktop window failed: %v", e)
		}
		return nil
	case e := <-relayDone:
		return fmt.Errorf("Relay stopped: %v", e)
	}
}
func main() {
	// Portable migration build: never replace the installed 5.21.2 launcher.
    _ = os.Setenv("RELAY_MIGRATION_ALPHA", "1")
    if os.Getenv("LOCALAPPDATA") == "" { alert("LOCALAPPDATA not found"); return }
    _ = os.Setenv("RELAY_MUSIC_DIR", filepath.Join(os.Getenv("LOCALAPPDATA"), "RelayMajorAlpha31", "music"))
    if dir := os.Getenv("RELAY_AUTO_DIR"); dir != "" { _ = os.Setenv("RELAY_MUSIC_DIR", filepath.Join(dir,"music")) }
    launcher, _ := os.Executable()
    _ = os.Unsetenv("RELAY_HALO_LIVE_EXE")
    liveHalo := filepath.Join(filepath.Dir(launcher), "relay-halo-live.exe")
    if exists(liveHalo) { _ = os.Setenv("RELAY_HALO_LIVE_EXE", liveHalo) }
    helper := filepath.Join(filepath.Dir(launcher), "relay-rust-audio.exe")
    _ = os.Unsetenv("RELAY_RUST_AUDIO")
    if exists(helper) {
        _ = os.Setenv("RELAY_RUST_AUDIO", helper)
    }
    if exists(helper) && os.Getenv("RELAY_RUST_ANALYSIS") != "0" {
        _ = os.Setenv("RELAY_RUST_AUDIO", helper)
        _ = os.Setenv("RELAY_RUST_ANALYSIS", "1")
    }
    if !exists(helper) { _ = os.Setenv("RELAY_RUST_ANALYSIS", "0") }
	base := benchmarkBase()
	_ = os.MkdirAll(base, 0700)
	logPath := filepath.Join(base, "relay.log")
	if stat, e := os.Stat(logPath); e == nil && stat.Size() > 4_000_000 {
		_ = os.Rename(logPath, logPath+".old")
	}
	if f, e := os.OpenFile(logPath, os.O_CREATE|os.O_APPEND|os.O_WRONLY, 0600); e == nil {
		defer f.Close()
		os.Stdout = f
		os.Stderr = f
	}
	fmt.Printf("Native audio discovery: launcher=%q helper=%q configured=%t\n", launcher, helper, os.Getenv("RELAY_RUST_AUDIO") != "")
	openSplash()
	if e := start(); e != nil {
		closeSplash()
		fmt.Println("Error:", e)
		alert(e.Error() + "\n\nLog: " + logPath)
	}
	closeSplash()
}
