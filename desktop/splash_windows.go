package main

import (
	"fmt"
	"math"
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

// Build the frosted panel once, then stretch that small opaque DIB at any DPI.
// The window stays independent of DWM acrylic support and WebView startup.
var startupImage []uint32

func startupGlass(dc uintptr, r rect) {
	const w, h = 960, 540
	if len(startupImage) == 0 {
		startupImage = make([]uint32, w*h)
		dist := func(x, y, a, b, rad float64) float64 {
			dx, dy := math.Abs(x)-a+rad, math.Abs(y)-b+rad
			if dx <= 0 || dy <= 0 {
				return math.Max(dx, dy) - rad
			}
			return math.Sqrt(dx*dx+dy*dy) - rad
		}
		glow := func(x, y float64) float64 { return 1 / (1 + x*x + y*y) }
		for j := 0; j < h; j++ {
			for i := 0; i < w; i++ {
				x, y := float64(i), float64(j)
				teal := glow((x-872)/180, (y-125)/155)
				violet := glow((x-105)/205, (y-470)/175)
				highlight := glow((x+1.4*y-330)/105, (y-20)/170)
				red, green, blue := 8+49*violet, 13+72*teal+19*violet, 25+55*teal+80*violet
				for k, panel := range [2]float64{dist(x-480, y-269, 459, 248, 32), dist(x-480, y-322, 432, 124, 23)} {
					if panel > 0 {
						continue
					}
					haze := 10 + highlight*14
					if k == 1 {
						haze = 6 + 11*(440-y)/246 + glow((x-780)/130, (y-192)/95)*11
					}
					if panel > -1.3 {
						haze += 37 + highlight*61
					}
					red = red*.82 + haze
					green = green*.87 + haze*1.18
					blue = blue*.85 + haze*1.44
				}
				startupImage[j*w+i] = uint32(red)<<16 | uint32(green)<<8 | uint32(blue)
			}
		}
	}
	header := [10]int32{40, w, -h, 32<<16 | 1}
	gc("StretchDIBits", dc, 0, 0, uintptr(r.R), uintptr(r.B), 0, 0, w, h, uintptr(unsafe.Pointer(&startupImage[0])), uintptr(unsafe.Pointer(&header)), 0, 0x00CC0020)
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
		startupGlass(mem, r)
		rounded := func(x1, y1, x2, y2, radius int, c uintptr) {
			b := gc("CreateSolidBrush", c)
			ob := gc("SelectObject", mem, b)
			op := gc("SelectObject", mem, gc("GetStockObject", 8)) // NULL_PEN
			gc("RoundRect", mem, uintptr(xx(x1)), uintptr(yy(y1)), uintptr(xx(x2)), uintptr(yy(y2)), uintptr(float64(radius)*scale), uintptr(float64(radius)*scale))
			gc("SelectObject", mem, ob)
			gc("SelectObject", mem, op)
			gc("DeleteObject", b)
		}
		// Accent artwork: a compact equalizer motif, not a fake playback meter.
		rounded(61, 21, 426, 23, 2, rgb(139, 185, 201))
		if month := time.Now().Month(); month == time.December || month == time.January {
			textAt("❄", 644, 81, 706, 154, 39, 400, rgb(127, 178, 198))
			textAt("❄", 595, 47, 630, 96, 19, 400, rgb(103, 134, 160))
		}
		for i, h := range []int{28, 52, 83, 60, 102, 68, 37} {
			x := 738 + i*20
			rounded(x, 129-h/2, x+10, 129+h/2, 10, rgb(uintptr(107+i*7), uintptr(177+i*10), uintptr(175+i*7)))
		}
		rounded(46, 44, 160, 158, 30, rgb(67, 92, 100))
		rounded(48, 46, 158, 156, 27, rgb(34, 52, 64))
		ico := uc("LoadIconW", instance(), 101)
		if ico != 0 {
			uc("DrawIconEx", mem, uintptr(xx(60)), uintptr(yy(58)), ico, uintptr(xx(86)), uintptr(yy(86)), 0, 0, 3)
		}
		textAt("Relay Music", 181, 46, 704, 119, 54, 700, rgb(242, 248, 250))
		textAt("Your library, in motion.", 184, 120, 704, 154, 23, 400, rgb(156, 178, 184))
		textAt("DESKTOP  /  "+appVersion, 709, 44, 914, 75, 17, 600, rgb(139, 171, 169))
		splashMu.Lock()
		text, stage, elapsed := splashText, splashStage, time.Since(splashStarted)
		splashMu.Unlock()
		if stage < 1 {
			stage = 1
		}
		if stage > 7 {
			stage = 7
		}
		// Startup panel: current operation is the most prominent element.
		rounded(78, 198, 394, 200, 2, rgb(115, 162, 174))
		textAt(fmt.Sprintf("GETTING READY    %02d / 07", stage), 80, 228, 880, 257, 18, 700, rgb(156, 239, 206))
		textAt(text, 80, 273, 880, 328, 33, 650, rgb(241, 246, 250))
		// Completed stages stay filled. The active stage is animated, not a fabricated ETA.
		for i := 0; i < 7; i++ {
			x := 80 + i*116
			rounded(x, 358, x+104, 370, 12, rgb(43, 58, 69))
			if i < stage-1 {
				rounded(x, 358, x+104, 370, 12, rgb(101, 180, 153))
			}
			if i == stage-1 {
				width := 24 + int((elapsed.Milliseconds()/15)%160)
				if width > 104 {
					width = 208 - width
				}
				if width < 12 {
					width = 12
				}
				rounded(x, 358, x+width, 370, 12, rgb(156, 239, 206))
			}
		}
		textAt("Preparing your library and playback tools", 80, 390, 880, 420, 19, 400, rgb(143, 167, 176))
		textAt(fmt.Sprintf("Elapsed  %02d:%02d", int(elapsed.Minutes()), int(elapsed.Seconds())%60), 48, 468, 326, 502, 20, 600, rgb(189, 207, 211))
		textAt("First launch may install missing tools", 380, 468, 912, 502, 18, 400, rgb(143, 167, 176))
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
		startupImage = nil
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
		w, h := int32(960*dpi/96), int32(540*dpi/96)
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
		hwnd := uc("CreateWindowExW", 0x40000, ptr(cls), ptr(wide("Relay Music")), 0x80000000, uintptr(x), uintptr(y), uintptr(w), uintptr(h), 0, 0, instance(), 0)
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
