# Network Metrics Test

Android app to measure OkHttp network timing under different conditions using `EventListener` - the API most Android developers don't know exists.

## What It Measures

- **DNS Resolution Time** - How long to resolve the hostname
- **TCP Connect Time** - Time to establish TCP connection
- **TLS Handshake Time** - Time for SSL/TLS negotiation
- **TTFB (Time to First Byte)** - Time until first response byte
- **Transfer Time** - Time to download the response body
- **Network Type** - WiFi, 4G LTE, 5G, carrier name

## Test Scenarios

| Test | What It Measures |
|------|------------------|
| **Baseline** | Normal conditions (3 requests) |
| **Single** | One-off request timing |
| **Post-Doze** | Network behavior after Android doze mode |
| **During Call** | Network during incoming/outgoing calls |

## Real Device Findings

### Doze Mode Recovery - Opposite Behaviors!

| Metric | Pixel 9 Pro Fold (JIO 4G) | Moto Razr 40 Ultra (Airtel) |
|--------|---------------------------|------------------------------|
| Post-Doze Immediate | **FAILED** (TCP timeout 15s) | Works (2930ms) |
| Post-Doze 5s | Works (1431ms) | **FAILED** (No network) |
| Post-Doze 30s | Works (1777ms) | **FAILED** (No network) |

### Baseline Performance

| Device | Network | Cold DNS | TCP | TLS | TTFB |
|--------|---------|----------|-----|-----|------|
| Pixel 9 Pro Fold | JIO 4G | 229ms | 972ms | 665ms | 1989ms |
| Moto Razr 40 Ultra | Airtel | 5081ms | 1313ms | 964ms | 7359ms |

## How to Test Doze Mode

```bash
# Force device into doze
adb shell dumpsys deviceidle force-idle

# Wait 10-30 seconds, then exit doze
adb shell dumpsys deviceidle unforce

# Immediately tap "Post-Doze" button in app
```

## Building

```bash
./gradlew assembleDebug
./gradlew installDebug
```

## Blog Post

This app accompanies the blog post: **"The OkHttp API You're Not Using"**

Read it at: [aditlal.dev](https://aditlal.dev)

## License

MIT License - Use freely for your own testing and observability work.
