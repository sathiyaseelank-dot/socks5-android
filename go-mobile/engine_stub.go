//go:build android && !got2socks

package gotun2socks

type tun2socksEngine interface {
	Start(tunFd int, host string, port int, enableUDP bool, dnsCsv string, cb Callback) int
	Stop()
	IsRunning() bool
}

type wireGuardEngine interface {
	Start(privateKey string, listenPort int, peers []WGPeer, tunFd int) bool
	Stop()
	IsRunning() bool
}

// Default stub implementations (no-op) so the module binds cleanly.

type stubTun2Socks struct {
	running bool
}

func newTun2SocksEngine() tun2socksEngine { return &stubTun2Socks{} }

func (s *stubTun2Socks) Start(tunFd int, host string, port int, enableUDP bool, dnsCsv string, cb Callback) int {
	s.running = true
	if cb != nil {
		cb.OnTun2SocksStarted()
	}
	return 0
}
func (s *stubTun2Socks) Stop() {
	if s.running && cb != nil {
		cb.OnTun2SocksStopped()
	}
	s.running = false
}
func (s *stubTun2Socks) IsRunning() bool { return s.running }

type stubWG struct {
	running bool
}

func newWireGuardEngine() wireGuardEngine { return &stubWG{} }

func (w *stubWG) Start(privateKey string, listenPort int, peers []WGPeer, tunFd int) bool {
	w.running = true
	return true
}
func (w *stubWG) Stop()           { w.running = false }
func (w *stubWG) IsRunning() bool { return w.running }
