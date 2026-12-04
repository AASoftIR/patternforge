package ir.aasoft.patternforge

import io.ktor.client.engine.ProxyConfig

internal actual fun directProxyConfig(): ProxyConfig = java.net.Proxy.NO_PROXY
