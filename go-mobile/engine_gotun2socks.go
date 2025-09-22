//go:build android && got2socks

package gotun2socks

import (
	"net"
	"os"
	"strings"
	"sync/atomic"
	"time"

	"github.com/eycorsican/go-tun2socks/core"
	"github.com/eycorsican/go-tun2socks/lwip"
	"github.com/eycorsican/go-tun2socks/proxy/socks"
)

type tunFdRWC struct {
	f *os.File
}

func (t *tunFdRWC) Read(p []byte) (int, error)  { return t.f.Read(p) }
func (t *tunFdRWC) Write(p []byte) (int, error) { return t.f.Write(p) }
func (t *tunFdRWC) Close() error                { return t.f.Close() }

type realTun2Socks struct {
	running int32
	tun     *tunFdRWC
	stopCh  chan struct{}
}

func newTun2SocksEngine() tun2socksEngine { return &realTun2Socks{} }

func (r *realTun2Socks) Start(tunFd int, host string, port int, enableUDP bool, dnsCsv string, callback Callback) int {
	if !atomic.CompareAndSwapInt32(&r.running, 0, 1) {
		return 0 // already running
	}
	f := os.NewFile(uintptr(tunFd), "tun")
	if f == nil {
		if callback != nil { callback.OnTun2SocksError("invalid tun fd") }
		return 1
	}
	r.tun = &tunFdRWC{f: f}
	r.stopCh = make(chan struct{}, 1)

	// SOCKS handlers
	core.RegisterTCPConnHandler(socks.NewTCPHandler(host, uint16(port)))
	if enableUDP {
		core.RegisterUDPConnHandler(socks.NewUDPHandler(host, uint16(port)))
	}

	// DNS servers (optional)
	var dns []net.IP
	for _, s := range strings.Split(dnsCsv, ",") {
		if ip := net.ParseIP(strings.TrimSpace(s)); ip != nil {
			dns = append(dns, ip)
		}
	}

	// Wire lwIP stack with output function into the same TUN
	core.RegisterOutputFn(func(data []byte) (int, error) {
		return r.tun.Write(data)
	})

	// Create lwIP stack and run pumps
	lwipStack := lwip.NewLWIPStack()

	// Notify started
	go func() { if callback != nil { callback.OnTun2SocksStarted() } }()

	// Reader pump: read from TUN -> feed lwip
	go func() {
		buf := make([]byte, 64*1024)
		for atomic.LoadInt32(&r.running) == 1 {
			n, err := r.tun.Read(buf)
			if err != nil { break }
			if n > 0 { lwipStack.Write(buf[:n]) }
		}
		r.stop()
	}()

	// Soft watchdog (optional)
	go func() {
		t := time.NewTicker(5 * time.Second)
		defer t.Stop()
		for atomic.LoadInt32(&r.running) == 1 { <-t.C }
	}()

	return 0
}

func (r *realTun2Socks) stop() {
	if atomic.CompareAndSwapInt32(&r.running, 1, 0) {
		_ = r.tun.Close()
		close(r.stopCh)
	}
}

func (r *realTun2Socks) Stop()                  { r.stop() }
func (r *realTun2Socks) IsRunning() bool        { return atomic.LoadInt32(&r.running) == 1 }
