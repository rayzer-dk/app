//go:build windows && amd64

package main

import (
	"sync/atomic"
	"syscall"
	"unsafe"
)

// COM interface addresses are pointers, not Go integers. Only the system-call
// boundary converts them to uintptr. Pointer arguments stay typed until then.
type comObject struct{ VT *uintptr }
type guid struct {
	A    uint32
	B, C uint16
	D    [8]byte
}
type completion struct {
	VT   *[4]uintptr
	refs int32
	iid  guid
}

var iidUnknown = guid{0, 0, 0, [8]byte{0xc0, 0, 0, 0, 0, 0, 0, 0x46}}

func cbQuery(self *completion, id *guid, result **completion) uintptr {
	if result == nil {
		return 0x80004003
	}
	*result = nil
	if self == nil || id == nil {
		return 0x80004003
	}
	if *id != iidUnknown && *id != self.iid {
		return 0x80004002
	}
	*result = self
	cbAdd(self)
	return 0
}
func cbAdd(self *completion) uintptr {
	if self == nil {
		return 0
	}
	return uintptr(atomic.AddInt32(&self.refs, 1))
}
func cbRelease(self *completion) uintptr {
	if self == nil {
		return 0
	}
	return uintptr(atomic.AddInt32(&self.refs, -1))
}
func comMethod(obj *comObject, index int) uintptr {
	if obj == nil || obj.VT == nil || index < 0 || index > 25 {
		return 0
	}
	return *(*uintptr)(unsafe.Add(unsafe.Pointer(obj.VT), uintptr(index)*unsafe.Sizeof(uintptr(0))))
}
func callCOM(obj *comObject, index int, args ...uintptr) uintptr {
	fn := comMethod(obj, index)
	if fn == 0 {
		return 0x80004003
	}
	switch len(args) {
	case 0:
		r, _, _ := syscall.SyscallN(fn, uintptr(unsafe.Pointer(obj)))
		return r
	case 1:
		r, _, _ := syscall.SyscallN(fn, uintptr(unsafe.Pointer(obj)), args[0])
		return r
	default:
		return 0x80070057
	}
}
func callCOMPointer(obj *comObject, index int, p unsafe.Pointer) uintptr {
	fn := comMethod(obj, index)
	if fn == 0 {
		return 0x80004003
	}
	r, _, _ := syscall.SyscallN(fn, uintptr(unsafe.Pointer(obj)), uintptr(p))
	return r
}
func callCOMHandlePointer(obj *comObject, index int, h uintptr, p unsafe.Pointer) uintptr {
	fn := comMethod(obj, index)
	if fn == 0 {
		return 0x80004003
	}
	r, _, _ := syscall.SyscallN(fn, uintptr(unsafe.Pointer(obj)), h, uintptr(p))
	return r
}

type rect struct{ Left, Top, Right, Bottom int32 }
type drawItem struct {
	CtlType, CtlID, ItemID, ItemAction, ItemState uint32
	Hwnd, DC                                      uintptr
	Area                                          rect
	ItemData                                      uintptr
}

var readOwnProcessMemory = syscall.NewLazyDLL("kernel32.dll").NewProc("ReadProcessMemory")

// LPARAM is an integer for many Windows messages. For WM_DRAWITEM only, copy
// the structure from the current process through the checked Win32 API. Never
// reinterpret an arbitrary integer as a Go pointer or retain message memory.
func readDrawItem(address uintptr) (drawItem, bool) {
	var d drawItem
	if address == 0 {
		return d, false
	}
	var n uintptr
	size := unsafe.Sizeof(d)
	r, _, _ := readOwnProcessMemory.Call(^uintptr(0), address, uintptr(unsafe.Pointer(&d)), size, uintptr(unsafe.Pointer(&n)))
	return d, r != 0 && n == size
}
