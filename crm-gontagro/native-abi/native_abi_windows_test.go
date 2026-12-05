//go:build windows && amd64

package main

import (
	"runtime"
	"syscall"
	"testing"
	"unsafe"
)

func TestNativeABIQueryAndReferenceCounting(t *testing.T) {
	c := completion{refs: 1, iid: guid{A: 7}}
	q := syscall.NewCallback(cbQuery)
	var out *completion
	status, _, _ := syscall.SyscallN(q, uintptr(unsafe.Pointer(&c)), uintptr(unsafe.Pointer(&iidUnknown)), uintptr(unsafe.Pointer(&out)))
	if status != 0 || out != &c || c.refs != 2 {
		t.Fatal(status, out, c.refs)
	}
	bad := guid{A: 8}
	status, _, _ = syscall.SyscallN(q, uintptr(unsafe.Pointer(&c)), uintptr(unsafe.Pointer(&bad)), uintptr(unsafe.Pointer(&out)))
	if uint32(status) != 0x80004002 || out != nil || c.refs != 2 {
		t.Fatal(status, out, c.refs)
	}
	r, _, _ := syscall.SyscallN(syscall.NewCallback(cbRelease), uintptr(unsafe.Pointer(&c)))
	if r != 1 || c.refs != 1 {
		t.Fatal(r, c.refs)
	}
}
func TestNativeABIPointerAndScalarCalls(t *testing.T) {
	f := syscall.NewCallback(func(_ *comObject, value uintptr) uintptr { return value + 1 })
	p := syscall.NewCallback(func(_ *comObject, value *uint32) uintptr { *value = 42; return 0 })
	h := syscall.NewCallback(func(_ *comObject, handle uintptr, value *uint32) uintptr { *value = uint32(handle); return 0 })
	vt := [3]uintptr{f, p, h}
	o := comObject{VT: &vt[0]}
	var v uint32
	if got := callCOM(&o, 0, 9); got != 10 {
		t.Fatal(got)
	}
	if got := callCOMPointer(&o, 1, unsafe.Pointer(&v)); got != 0 || v != 42 {
		t.Fatal(got, v)
	}
	if got := callCOMHandlePointer(&o, 2, 81, unsafe.Pointer(&v)); got != 0 || v != 81 {
		t.Fatal(got, v)
	}
	if got := callCOM(nil, 0); got != 0x80004003 {
		t.Fatal(got)
	}
}
func TestNativeABIDrawItemCopy(t *testing.T) {
	original := drawItem{CtlID: 7, Hwnd: 42, DC: 43, Area: rect{1, 2, 3, 4}}
	// Keep this address pinned while it is passed as a native LPARAM.
	var pin runtime.Pinner
	pin.Pin(&original)
	defer pin.Unpin()
	copied, ok := readDrawItem(uintptr(unsafe.Pointer(&original)))
	if !ok || copied != original {
		t.Fatal(ok, copied)
	}
	if _, ok = readDrawItem(0); ok {
		t.Fatal("null pointer accepted")
	}
	if _, ok = readDrawItem(1); ok {
		t.Fatal("invalid pointer accepted")
	}
}
