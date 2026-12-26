package com.pixitv.tv.network

import com.pixitv.tv.data.AppSettings
import com.pixitv.tv.data.ProxyEndpoint
import com.pixitv.tv.data.ProxyKind
import com.pixitv.tv.data.ProxyMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkRouterTest {
    @Test
    fun `parses local socks and http proxy forms`() {
        val local = NetworkRouter.parseProxySpec("socks5://127.0.0.1:10808")
        assertEquals(RouteType.SOCKS, local?.type)
        assertEquals("127.0.0.1", local?.host)
        assertEquals(10808, local?.port)

        val bare = NetworkRouter.parseProxySpec("192.168.1.10:10809")
        assertEquals(RouteType.SOCKS, bare?.type)
        assertEquals(10809, bare?.port)

        val http = NetworkRouter.parseProxySpec("http://192.168.1.10:7890")
        assertEquals(RouteType.HTTP, http?.type)
        assertEquals(7890, http?.port)

        val https = NetworkRouter.parseProxySpec("https://fan.example.test:443")
        assertEquals(RouteType.HTTPS_PROXY, https?.type)
        assertEquals(443, https?.port)
        assertEquals(443, NetworkRouter.parseProxySpec("https://fan.example.test")?.port)

        assertEquals(10808, NetworkRouter.parseProxySpec("socks5h://tv-box")?.port)
        assertEquals(7890, NetworkRouter.parseProxySpec("http://tv-box")?.port)
    }

    @Test
    fun `rejects malformed or credential bearing proxies`() {
        assertNull(NetworkRouter.parseProxySpec(""))
        assertNull(NetworkRouter.parseProxySpec("ftp://127.0.0.1:21"))
        assertNull(NetworkRouter.parseProxySpec("socks5://user:pass@127.0.0.1:10808"))
        assertNull(NetworkRouter.parseProxySpec("http://127.0.0.1:99999"))
        assertNull(NetworkRouter.parseProxySpec("http://127.0.0.1:7890/path"))
        assertNull(NetworkRouter.parseProxySpec("http://127.0.0.1:7890?x=1"))
        assertNull(NetworkRouter.parseProxySpec("not a host"))
    }

    @Test
    fun `imported proxies map kinds and preserve file order`() {
        val settings = AppSettings(
            proxyMode = ProxyMode.IMPORTED,
            importedProxies = listOf(
                ProxyEndpoint(ProxyKind.SOCKS5, "10.0.0.1", 10808, "HK"),
                ProxyEndpoint(ProxyKind.HTTP, "10.0.0.2", 7890, "Office"),
                ProxyEndpoint(ProxyKind.HTTPS, "fan.example.test", 443, "FanVPN US"),
            ),
        )
        val routes = NetworkRouter { settings }.routesFor(settings)
        assertEquals(3, routes.size)
        assertEquals(RouteType.SOCKS, routes[0].type)
        assertEquals("10.0.0.1", routes[0].host)
        assertEquals(10808, routes[0].port)
        assertTrue(routes[0].label.contains("HK"))
        assertEquals(RouteType.HTTP, routes[1].type)
        assertEquals(7890, routes[1].port)
        assertTrue(routes[1].label.contains("Office"))
        assertEquals(RouteType.HTTPS_PROXY, routes[2].type)
        assertEquals(443, routes[2].port)
        assertTrue(routes[2].label.contains("HTTPS"))
    }

    @Test
    fun `imported mode without data reports configuration error`() {
        val settings = AppSettings(proxyMode = ProxyMode.IMPORTED, importedProxies = emptyList())
        var kind: PixivErrorKind? = null
        try {
            NetworkRouter { settings }.routesFor(settings)
        } catch (error: PixivException) {
            kind = error.kind
            assertTrue(error.userMessage.contains("尚未导入"))
        }
        assertEquals(PixivErrorKind.CONFIG, kind)
    }
}
