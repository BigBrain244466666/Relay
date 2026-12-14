package main

import (
	"fmt"
	"math"
	"os"
	"runtime"
	"sync"
	"syscall"
	"time"
	"unsafe"
)

var splashMu sync.Mutex
var splashText = "Preparing Relay Music…"
var splashStage = 0
var splashStarted time.Time
var splashHWND uintptr
var u32 = syscall.NewLazyDLL("user32.dll")
var gdi = syscall.NewLazyDLL("gdi32.dll")
var k32 = syscall.NewLazyDLL("kernel32.dll")

func uc(n string, a ...uintptr) uintptr { r, _, _ := u32.NewProc(n).Call(a...); return r }
func gc(n string, a ...uintptr) uintptr { r, _, _ := gdi.NewProc(n).Call(a...); return r }
func wide(s string) *uint16             { p, _ := syscall.UTF16PtrFromString(s); return p }
func ptr(p *uint16) uintptr             { return uintptr(unsafe.Pointer(p)) }

type rect struct{ L, T, R, B int32 }
type point struct{ X, Y int32 }
type msg struct {
	H       uintptr
	M       uint32
	W, L    uintptr
	Time    uint32
	P       point
	Private uint32
}
type paintstruct struct {
	DC              uintptr
	Erase           int32
	R               rect
	Restore, Update int32
	Reserved        [32]byte
}
type wndclass struct {
	Size, Style                        uint32
	Proc                               uintptr
	ClsExtra, WndExtra                 int32
	Instance, Icon, Cursor, Background uintptr
	Menu, Class                        *uint16
	IconSm                             uintptr
}

func rgb(r, g, b uintptr) uintptr { return r | g<<8 | b<<16 }
func fill(dc uintptr, r rect, c uintptr) {
	b := gc("CreateSolidBrush", c)
	uc("FillRect", dc, uintptr(unsafe.Pointer(&r)), b)
	gc("DeleteObject", b)
}
func label(dc uintptr, s string, r rect, size, weight int, c uintptr) {
	font := gc("CreateFontW", uintptr(int32(-size)), 0, 0, 0, uintptr(weight), 0, 0, 0, 1, 0, 0, 5, 0, ptr(wide("Segoe UI")))
	old := gc("SelectObject", dc, font)
	gc("SetBkMode", dc, 1)
	gc("SetTextColor", dc, c)
	uc("DrawTextW", dc, ptr(wide(s)), ^uintptr(0), uintptr(unsafe.Pointer(&r)), 0x800|0x20|0x4)
	gc("SelectObject", dc, old)
	gc("DeleteObject", font)
}
func splashProc(h, m, w, l uintptr) uintptr {
	switch m {
	case 0x14:
		return 1 // all painting in WM_PAINT
	case 0x113:
		uc("InvalidateRect", h, 0, 0)
		return 0
	case 0x0f:
		var ps paintstruct
		dc := uc("BeginPaint", h, uintptr(unsafe.Pointer(&ps)))
		var r rect
		uc("GetClientRect", h, uintptr(unsafe.Pointer(&r)))
		// Double buffer to avoid flicker during the animated indicator.
		mem := gc("CreateCompatibleDC", dc)
		bmp := gc("CreateCompatibleBitmap", dc, uintptr(r.R), uintptr(r.B))
		old := gc("SelectObject", mem, bmp)
		// Scale the entire composition to the actual client area, including fonts.
		sx := float64(r.R) / 960.0
		sy := float64(r.B) / 540.0
		scale := sx
		if sy < scale {
			scale = sy
		}
		xx := func(x int) int32 { return int32(float64(x)*sx + .5) }
		yy := func(y int) int32 { return int32(float64(y)*sy + .5) }
		rr := func(x1, y1, x2, y2 int) rect { return rect{xx(x1), yy(y1), xx(x2), yy(y2)} }
		textAt := func(s string, x1, y1, x2, y2, size, weight int, c uintptr) {
			label(mem, s, rr(x1, y1, x2, y2), int(float64(size)*scale+.5), weight, c)
		}
		// Native layered glass illustration: subtle gradient, bright rim and vector geometry.
		for i := 0; i < 100; i++ {
			t := float64(i) / 99
			glow := math.Exp(-math.Pow((t-.72)*2.7, 2))
			fill(mem, rect{int32(i) * r.R / 100, 0, int32(i+1) * r.R / 100, r.B}, rgb(uintptr(15+glow*10), uintptr(19+glow*25), uintptr(33+glow*29)))
		}
		rounded := func(x1, y1, x2, y2, radius int, c uintptr) {
			b := gc("CreateSolidBrush", c)
			ob := gc("SelectObject", mem, b)
			op := gc("SelectObject", mem, gc("GetStockObject", 8))
			gc("RoundRect", mem, uintptr(xx(x1)), uintptr(yy(y1)), uintptr(xx(x2)), uintptr(yy(y2)), uintptr(float64(radius)*scale), uintptr(float64(radius)*scale))
			gc("SelectObject", mem, ob)
			gc("SelectObject", mem, op)
			gc("DeleteObject", b)
		}
		dot := func(x, y, rad int, c uintptr) { rounded(x-rad, y-rad, x+rad, y+rad, rad*2, c) }
		mint := rgb(156, 239, 206)
		muted := rgb(160, 183, 193)
		white := rgb(242, 248, 250)
		// Draw the Relay mark as vector geometry at the actual client resolution.
		rounded(42, 35, 103, 96, 18, rgb(49, 76, 81))
		rounded(44, 37, 101, 94, 16, rgb(20, 33, 43))
		dot(73, 65, 23, mint)
		dot(73, 65, 19, rgb(20, 33, 43))
		for i, h := range []int{16, 27, 20} {
			x := 63 + i*10
			rounded(x-2, 65-h/2, x+2, 65+h/2, 4, mint)
		}
		textAt("Relay Music", 120, 36, 620, 77, 29, 700, white)
		textAt("Your library, in motion.", 121, 76, 620, 101, 17, 400, muted)
		splashMu.Lock()
		text, stage, elapsed := splashText, splashStage, time.Since(splashStarted)
		splashMu.Unlock()
		if stage < 1 {
			stage = 1
		}
		if stage > 8 {
			stage = 8
		}
		// A glass-like pane with layered gradients and a narrow highlight; no low-res icon scaling.
		rounded(47, 136, 913, 448, 40, rgb(46, 66, 79))
		rounded(49, 138, 911, 446, 38, rgb(29, 43, 56))
		rounded(65, 147, 895, 150, 3, rgb(80, 111, 117))
		// Circular stage progress: completed stages are solid, current stage breathes.
		cx, cy, rad := 233, 292, 103
		for i := 0; i < 144; i++ {
			angle := -math.Pi/2 + float64(i)*2*math.Pi/144
			x := cx + int(math.Cos(angle)*float64(rad))
			y := cy + int(math.Sin(angle)*float64(rad))
			c := rgb(53, 73, 87)
			if stage == 8 || i < (stage-1)*144/7 {
				c = mint
			} else if i < stage*144/7 {
				v := .5 + .5*math.Sin(float64(elapsed.Milliseconds())/180-float64(i)*.2)
				c = rgb(uintptr(66+v*70), uintptr(119+v*95), uintptr(118+v*68))
			}
			dot(x, y, 6, c)
		}
		if stage == 8 {
			textAt("Ready", 173, 263, 305, 305, 29, 700, white)
		} else {
			textAt(fmt.Sprintf("%d / 7", stage), 181, 257, 307, 305, 33, 700, white)
		}
		textAt("STARTUP", 193, 305, 318, 330, 14, 600, muted)
		if stage == 8 {
			textAt("STARTING RELAY MUSIC", 382, 198, 865, 228, 17, 700, mint)
		} else {
			textAt(fmt.Sprintf("STEP %02d OF 07", stage), 382, 198, 865, 228, 17, 700, mint)
		}
		textAt(text, 380, 240, 875, 304, 28, 700, white)
		textAt("Preparing your library and playback tools", 382, 318, 875, 352, 17, 400, muted)
		textAt(fmt.Sprintf("Elapsed  %02d:%02d", int(elapsed.Minutes()), int(elapsed.Seconds())%60), 48, 474, 340, 508, 17, 500, muted)
		textAt("First launch may install missing tools", 565, 474, 920, 508, 15, 400, muted)
		gc("BitBlt", dc, 0, 0, uintptr(r.R), uintptr(r.B), mem, 0, 0, 0x00CC0020)
		gc("SelectObject", mem, old)
		gc("DeleteObject", bmp)
		gc("DeleteDC", mem)
		uc("EndPaint", h, uintptr(unsafe.Pointer(&ps)))
		return 0
	case 0x10:
		return 0 // avoid killing dependency installs from splash
	case 0x8001:
		uc("DestroyWindow", h)
		return 0
	case 2:
		uc("PostQuitMessage", 0)
		return 0
	}
	return uc("DefWindowProcW", h, m, w, l)
}
func instance() uintptr { r, _, _ := k32.NewProc("GetModuleHandleW").Call(0); return r }
func openSplash() {
	splashMu.Lock()
	splashStarted = time.Now()
	splashMu.Unlock()
	ready := make(chan struct{})
	go func() {
		runtime.LockOSThread()
		defer runtime.UnlockOSThread()
		uc("SetProcessDPIAware")
		cls := wide("RelayMusicStartup492")
		ico := uc("LoadIconW", instance(), 101)
		wc := wndclass{Size: uint32(unsafe.Sizeof(wndclass{})), Proc: syscall.NewCallback(splashProc), Instance: instance(), Icon: ico, Cursor: uc("LoadCursorW", 0, 32512), Class: cls, IconSm: ico}
		if uc("RegisterClassExW", uintptr(unsafe.Pointer(&wc))) == 0 {
			close(ready)
			return
		}
		// Size in DPI-scaled logical units, constrained to the usable desktop.
		work := rect{0, 0, int32(uc("GetSystemMetrics", 0)), int32(uc("GetSystemMetrics", 1))}
		uc("SystemParametersInfoW", 0x30, 0, uintptr(unsafe.Pointer(&work)), 0) // SPI_GETWORKAREA
		screenDC := uc("GetDC", 0)
		dpi := gc("GetDeviceCaps", screenDC, 88) // LOGPIXELSX
		uc("ReleaseDC", 0, screenDC)
		if dpi < 96 {
			dpi = 96
		}
		w, h := int32(760*dpi/96), int32(428*dpi/96)
		maxW, maxH := work.R-work.L-48, work.B-work.T-48
		if maxW > 0 && w > maxW {
			h = int32(int64(h) * int64(maxW) / int64(w))
			w = maxW
		}
		if maxH > 0 && h > maxH {
			w = int32(int64(w) * int64(maxH) / int64(h))
			h = maxH
		}
		x, y := work.L+(work.R-work.L-w)/2, work.T+(work.B-work.T-h)/2
		// WS_POPUP only: no caption, system border, resize handles or titlebar buttons.
		hwnd := uc("CreateWindowExW", 0xC0000, ptr(cls), ptr(wide("Relay Music")), 0x80000000, uintptr(x), uintptr(y), uintptr(w), uintptr(h), 0, 0, instance(), 0)
		if hwnd != 0 {
			radius := uintptr(int64(w) * 28 / 960)
			region := gc("CreateRoundRectRgn", 0, 0, uintptr(w+1), uintptr(h+1), radius, radius)
			if region != 0 && uc("SetWindowRgn", hwnd, region, 1) == 0 {
				gc("DeleteObject", region)
			}
		}
		splashMu.Lock()
		splashHWND = hwnd
		splashMu.Unlock()
		if hwnd == 0 {
			close(ready)
			return
		}
		uc("SetLayeredWindowAttributes", hwnd, 0, 255, 2)
		uc("ShowWindow", hwnd, 5)
		uc("UpdateWindow", hwnd)
		uc("SetTimer", hwnd, 1, 80, 0)
		close(ready)
		var m msg
		for {
			v := int32(uc("GetMessageW", uintptr(unsafe.Pointer(&m)), 0, 0, 0))
			if v <= 0 {
				break
			}
			uc("TranslateMessage", uintptr(unsafe.Pointer(&m)))
			uc("DispatchMessageW", uintptr(unsafe.Pointer(&m)))
		}
		splashMu.Lock()
		splashHWND = 0
		splashMu.Unlock()
	}()
	<-ready
}
func startupStage(n int, s string) {
	splashMu.Lock()
	splashStage = n
	splashText = s
	splashMu.Unlock()
	fmt.Println("Startup:", s)
}
func closeSplash() {
	splashMu.Lock()
	h := splashHWND
	splashMu.Unlock()
	if h != 0 {
		uc("PostMessageW", h, 0x8001, 0, 0)
	}
}

// Finish only after the real window reports ready. Expand toward its bounds and fade.
func finishSplash(marker string) {
	splashMu.Lock()
	h := splashHWND
	splashMu.Unlock()
	if h == 0 {
		return
	}
	startupStage(8, "Starting Relay Music")
	var origin rect
	uc("GetWindowRect", h, uintptr(unsafe.Pointer(&origin)))
	x, y, w, ht := origin.L, origin.T, origin.R-origin.L, origin.B-origin.T
	tx, ty, tw, th := x, y, w, ht
	if raw, err := os.ReadFile(marker); err == nil {
		var a, b, c, d int32
		if n, _ := fmt.Sscanf(string(raw), "%d %d %d %d", &a, &b, &c, &d); n == 4 && c > 0 && d > 0 {
			tx, ty, tw, th = a, b, c, d
		}
	}
	// Keep the splash above the main window briefly; then let the actual app show through.
	uc("SetWindowPos", h, ^uintptr(0), 0, 0, 0, 0, 0x13)
	uc("InvalidateRect", h, 0, 0)
	time.Sleep(150 * time.Millisecond)
	uc("SetWindowRgn", h, 0, 1)
	for i := 0; i <= 22; i++ {
		t := float64(i) / 22
		e := 1 - math.Pow(1-t, 3)
		lerp := func(a, b int32) uintptr { return uintptr(int32(float64(a) + float64(b-a)*e)) }
		alpha := 255
		if t > .35 {
			alpha = int(255 * (1 - (t-.35)/.65))
		}
		if alpha < 0 {
			alpha = 0
		}
		uc("SetWindowPos", h, ^uintptr(0), lerp(x, tx), lerp(y, ty), lerp(w, tw), lerp(ht, th), 0x10)
		uc("SetLayeredWindowAttributes", h, 0, uintptr(alpha), 2)
		time.Sleep(15 * time.Millisecond)
	}
	closeSplash()
}
