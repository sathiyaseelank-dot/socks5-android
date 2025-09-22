//go:build android

package gotun2socks

import (
	"sync"
)

type Callback interface {
	OnTun2SocksStarted()
	OnTun2SocksStopped()
	OnTun2SocksError(message string)
}

// WGPeer is a descriptor of a WireGuard peer for server configs.
type WGPeer struct {
	PublicKey  string
	AllowedIPs []string
}

/***********************
 * Tun2Socks API
 ***********************/

type Tun2Socks struct {
	mu   sync.Mutex
	impl tun2socksEngine
}

var (
	defaultTun2Socks     *Tun2Socks
	defaultTun2SocksOnce sync.Once
	cb                   Callback
)

func ensureDefault() *Tun2Socks {
	defaultTun2SocksOnce.Do(func() { defaultTun2Socks = &Tun2Socks{impl: newTun2SocksEngine()} })
	return defaultTun2Socks
}

// SetCallback sets the optional callback for lifecycle and error events.
func SetCallback(callback Callback) {
	cb = callback
}

// Start starts tun2socks using the passed TUN file descriptor (tunFd) and a SOCKS5 endpoint.
// dnsCsv is a comma-separated list of DNS servers (e.g., "8.8.8.8,8.8.4.4").
// Return 0 on success, non-zero on failure.
func Start(tunFd int, socksHost string, socksPort int, enableUDP bool, dnsCsv string) int {
	return ensureDefault().Start(tunFd, socksHost, socksPort, enableUDP, dnsCsv)
}

func Stop() {
	ensureDefault().Stop()
}

func IsRunning() bool {
	return ensureDefault().IsRunning()
}

func (t *Tun2Socks) SetCallback(callback Callback) {
	cb = callback
}

func (t *Tun2Socks) Start(tunFd int, socksHost string, socksPort int, enableUDP bool, dnsCsv string) int {
	t.mu.Lock()
	defer t.mu.Unlock()
	if t.impl == nil {
		t.impl = newTun2SocksEngine()
	}
	return t.impl.Start(tunFd, socksHost, socksPort, enableUDP, dnsCsv, cb)
}

func (t *Tun2Socks) Stop() {
	t.mu.Lock()
	defer t.mu.Unlock()
	if t.impl != nil {
		t.impl.Stop()
	}
}

func (t *Tun2Socks) IsRunning() bool {
	t.mu.Lock()
	defer t.mu.Unlock()
	if t.impl == nil {
		return false
	}
	return t.impl.IsRunning()
}

/***********************
 * WireGuard Server API (stubbed; replace with real wireguard-go)
 ***********************/

type WireGuardServer struct {
	mu   sync.Mutex
	impl wireGuardEngine
}

var (
	defaultWG     *WireGuardServer
	defaultWGOnce sync.Once
)

func ensureWG() *WireGuardServer {
	defaultWGOnce.Do(func() { defaultWG = &WireGuardServer{impl: newWireGuardEngine()} })
	return defaultWG
}

func WGStart(privateKey string, listenPort int, peers []WGPeer, tunFd int) bool {
	return ensureWG().Start(privateKey, listenPort, peers, tunFd)
}

func WGStop() {
	ensureWG().Stop()
}

func WGIsRunning() bool {
	return ensureWG().IsRunning()
}

func (w *WireGuardServer) Start(privateKey string, listenPort int, peers []WGPeer, tunFd int) bool {
	w.mu.Lock()
	defer w.mu.Unlock()
	if w.impl == nil {
		w.impl = newWireGuardEngine()
	}
	return w.impl.Start(privateKey, listenPort, peers, tunFd)
}

func (w *WireGuardServer) Stop() {
	w.mu.Lock()
	defer w.mu.Unlock()
	if w.impl != nil {
		w.impl.Stop()
	}
}

func (w *WireGuardServer) IsRunning() bool {
	w.mu.Lock()
	defer w.mu.Unlock()
	if w.impl == nil {
		return false
	}
	return w.impl.IsRunning()
}
