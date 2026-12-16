package ir.aasoft.patternforge

import io.ktor.client.engine.ProxyConfig

/** Bypass system proxies when the user explicitly selects a direct connection. */
internal expect fun directProxyConfig(): ProxyConfig
