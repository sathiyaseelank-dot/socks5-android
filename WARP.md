# WARP.md

This file provides guidance to WARP (warp.dev) when working with code in this repository.

Project overview
- Stack: Android app (Kotlin, Gradle), single module :app, minSdk 24, target/compileSdk 36. Foreground VpnService with a native JNI bridge to tun2socks and an optional WireGuard integration.
- Key components:
  - UI: MainActivity (XML layout) toggles the VPN, observes/broadcasts status.
  - Service: MyVpnService (android.net.VpnService) establishes a TUN interface, promotes to foreground, detaches the interface FD, and delegates tunneling to native code (tun2socks). Broadcasts connection status.
  - Native bridge: Tun2SocksController (JNI) + app/src/main/cpp/tun2socks_jni.cpp integrates with an external tun2socks library, exposing start/stop/isRunning and async callbacks.
  - WireGuardHelper: scaffolding for programmatic WireGuard configuration using com.wireguard.android:tunnel. It can bring up a WireGuard tunnel or create a VpnService-backed TUN interface as an alternative.
- Data/Control flow (big picture):
  1) MainActivity requests VPN permission via VpnService.prepare().
  2) Activity starts MyVpnService with an action (start/stop).
  3) MyVpnService builds a TUN (VpnService.Builder), establishes interface, detaches its FD, starts native tun2socks with FD + SOCKS endpoint.
  4) Service enters foreground with a persistent notification and broadcasts connection status back to the app.

Userspace VPN-server bridge architecture (WireGuard-go + TUN + tun2socks + SOCKS5)
- Client App -> WireGuard Client: Send TCP/UDP request (e.g., HTTPS)
- WireGuard Client -> WireGuard-go (Android app): Encrypted UDP packet arrives
- WireGuard-go -> TUN: Decrypt to raw IP packet and write into TUN
- TUN -> Packet parser / tun2socks: Read raw packet and handle L3/L4 parsing
- Parser -> SOCKS5 Server (remote or embedded): Issue CONNECT dstIP:dstPort
- SOCKS5 -> Internet: Open socket to destination and relay data
- Internet -> SOCKS5: Response data
- SOCKS5 -> Parser: Relay data back
- Parser -> TUN: Wrap back into IP packet and write to TUN
- TUN -> WireGuard-go: Provide packet to WG for transmission
- WireGuard-go -> WireGuard Client: Encrypt and send over UDP
- WireGuard Client -> Client App: Decrypt; app receives response

Notes for this architecture:
- No kernel NAT (no root). All forwarding happens in userspace via SOCKS5.
- This repo contains scaffolding for VpnService, tun2socks (JNI), and a WireGuard helper (GoBackend). To realize this flow, wire the userspace WireGuard implementation to feed/consume the VpnService TUN and bridge it through tun2socks to a SOCKS5 endpoint.
Repository structure (high-level)
- app/: Android application module (Gradle: app/build.gradle.kts)
  - src/main/java/com/example/wireguardsocksvpn/: MainActivity, MyVpnService, Tun2SocksController, WireGuardHelper
  - src/main/cpp/: JNI implementation for tun2socks
  - src/test and src/androidTest: unit and instrumented test scaffolding
- Top-level Gradle: settings.gradle.kts, build.gradle.kts, gradle.properties, gradle wrapper

Commands (use the Gradle wrapper)
- Bootstrap/verify
  - List tasks: ./gradlew --no-daemon --no-parallel tasks
  - Clean: ./gradlew --no-daemon clean
- Build
  - Debug APK: ./gradlew --no-daemon :app:assembleDebug
  - Release APK: ./gradlew --no-daemon :app:assembleRelease
- Install/debug on a device/emulator
  - Install debug: ./gradlew --no-daemon :app:installDebug
  - Start the app manually from the launcher; the service runs in foreground when started from the UI.
- Lint/static checks (Android Lint)
  - Lint all variants: ./gradlew --no-daemon :app:lint
  - Lint debug only: ./gradlew --no-daemon :app:lintDebug
- Tests
  - JVM unit tests (host): ./gradlew --no-daemon :app:testDebugUnitTest
  - Instrumented tests (device/emulator required):
    - All: ./gradlew --no-daemon :app:connectedAndroidTest
    - Debug variant only: ./gradlew --no-daemon :app:connectedDebugAndroidTest
- Run a single unit test
  - ./gradlew --no-daemon :app:testDebugUnitTest --tests "com.example.wireguardsocksvpn.ExampleUnitTest.addition_isCorrect"
- Run a single instrumented test (device/emulator required)
  - ./gradlew --no-daemon :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.example.wireguardsocksvpn.ExampleInstrumentedTest#useAppContext

Notes and caveats
- Native build integration: The JNI source (app/src/main/cpp/tun2socks_jni.cpp) references headers from an external tun2socks library (include path: "tun2socks/tun2socks.h"). This repo does not contain a CMakeLists.txt or Gradle externalNativeBuild configuration. To actually compile and link the native library (libtun2socks_jni.so) you’ll need to add the NDK toolchain configuration (CMake or ndk-build), provide tun2socks sources or prebuilt binaries/headers, and wire them into app/build.gradle.kts.
- Action/status intent consistency: MainActivity and MyVpnService use different action and extra names in places (e.g., ACTION_START vs ACTION_START_VPN, broadcast extra "connected" vs Activity reading "status"). When extending or wiring the UI-to-service contract, align these constants to ensure the Activity receives accurate status updates and service commands.
- WireGuard integration: WireGuardHelper initializes a GoBackend and builds a Config programmatically. It does not currently extract the TUN file descriptor from the WireGuard tunnel (a reflection-based approach is stubbed). If you plan to combine WireGuard with tun2socks, decide which component owns the TUN and how packet forwarding flows (WG <-> TUN <-> tun2socks).
- Compose dependencies are present, but the current UI uses XML layout (activity_main.xml). Refactors to Compose are optional and not required for builds/tests.

What agents should know
- The primary development loop is Android/Gradle-based. Use the Gradle wrapper in this repo (./gradlew) for all tasks. Avoid invoking IDE-only tasks.
- Foreground service/notification is mandatory for Android VPN services; builds may succeed on headless CI, but exercising the VPN path requires a device/emulator with VPN permission granted.
- Unit vs instrumented tests: JVM unit tests do not exercise Android framework code; anything touching VpnService, ParcelFileDescriptor, or native bridges must run as instrumented tests or be isolated behind interfaces.
- Security/permissions: The app declares INTERNET, ACCESS_NETWORK_STATE, FOREGROUND_SERVICE and the service requires android.permission.BIND_VPN_SERVICE. No secrets are stored in this repo; SOCKS target is a placeholder.

Go mobile AAR (go-tun2socks + WireGuard server stub)
- Location: go-mobile/
  - go.mod: Go module for gomobile bind.
  - api.go: Public API exposed to Android (Tun2Socks and WireGuardServer, with both static and instance-style methods).
  - engine_stub.go: Default build tag path with stub implementations so the AAR builds without external deps.
  - engine_gotun2socks.go: Real go-tun2socks integration behind the build tag got2socks.

Build AAR (stub only, no external deps)
- Prereqs: Go >= 1.22, gomobile installed and initialized (gomobile init), Android SDK/NDK available in env
- Command:
  - gomobile bind -target=android -androidapi 24 -javapkg org.gotun2socks -o gotun2socks.aar ./go-mobile

Build AAR with go-tun2socks integration
- Add dependency in go-mobile/go.mod (require github.com/eycorsican/go-tun2socks vX.Y.Z)
- Build with tag:
  - gomobile bind -target=android -androidapi 24 -tags got2socks -javapkg org.gotun2socks -o gotun2socks.aar ./go-mobile

Expected AAR APIs (used via reflection in app)
- Class org.gotun2socks.Tun2Socks
  - static: int Start(int tunFd, String socksHost, int socksPort, boolean enableUdp, String dnsCsv)
  - static: void Stop()
  - static: boolean IsRunning()
  - static (optional): void SetCallback(Object cb) with methods onTun2SocksStarted(), onTun2SocksStopped(), onTun2SocksError(String)
  - Instance methods with the same signatures also supported by gomobile
- Optional WireGuard server class (same AAR or separate later):
  - boolean Start(String privateKeyBase64, int listenPort, List<Peer>, int tunFd)
  - void Stop()
  - boolean IsRunning()

Android app wiring status
- Embedded SOCKS5 server implemented (TCP CONNECT + UDP ASSOCIATE), default binds 127.0.0.1 on ephemeral or configured port.
- VpnService starts embedded SOCKS, then starts tun2socks. It prefers the Go AAR backend via reflection; falls back to JNI stub.
- SettingsActivity lets you configure:
  - SOCKS port (blank = ephemeral)
  - WireGuard server private key and listen port (for future WG-go integration)
  - Peers (publicKey, allowedIPs...)

What remains to implement
- Provide the go-tun2socks AAR (as above). Place it where your build or runtime can access it (reflection requires only that the class is on classpath if you add it as a dependency).
- WireGuard-go server integration: provide an AAR exposing Start(privateKey, listenPort, peers, tunFd), Stop(), IsRunning(). We’ll replace the stub with calls to your AAR and route decrypted packets into the existing TUN FD.
- Optional: add Protect(fd) plumbing to ensure sockets opened by go-tun2socks or WireGuard-go don’t loop through the VPN.

Commands summary additions
- Build Android app: ./gradlew --no-daemon :app:assembleDebug
- Build gomobile AAR (stub): gomobile bind -target=android -androidapi 24 -javapkg org.gotun2socks -o gotun2socks.aar ./go-mobile
- Build gomobile AAR (with go-tun2socks): gomobile bind -target=android -androidapi 24 -tags got2socks -javapkg org.gotun2socks -o gotun2socks.aar ./go-mobile

No existing rules files found
- There is no existing CLAUDE.md, Cursor rules (.cursor/ or .cursorrules), or Copilot instructions (.github/copilot-instructions.md) in this repository at the time of writing.
