package com.pixitv.tv

import com.pixitv.tv.data.ImageSourceMode
import com.pixitv.tv.data.ProxyConfigParser
import com.pixitv.tv.data.ProxyImportException
import com.pixitv.tv.data.ProxyKind
import com.pixitv.tv.image.ImageSourceResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProxyConfigParserTest {
    @Test
    fun `parses plain text URI lines with names and unsupported warning`() {
        val result = ProxyConfigParser.parse(
            """
            # home proxies
            HK | socks5://127.0.0.1:10808
            http://192.168.1.2:7890 # Office
            https://proxy.example.test:443
            vmess://not-supported
            """.trimIndent(),
        )

        assertEquals("文本代理列表", result.format)
        assertEquals(3, result.proxies.size)
        assertEquals(ProxyKind.SOCKS5, result.proxies[0].kind)
        assertEquals("HK", result.proxies[0].name)
        assertEquals("127.0.0.1", result.proxies[0].host)
        assertEquals(10808, result.proxies[0].port)
        assertEquals(ProxyKind.HTTP, result.proxies[1].kind)
        assertEquals("Office", result.proxies[1].name)
        assertEquals(ProxyKind.HTTPS, result.proxies[2].kind)
        assertEquals(443, result.proxies[2].port)
        assertTrue(result.warnings.any { it.contains("vmess") })
    }

    @Test
    fun `parses JSON proxies and V2Ray styled outbounds`() {
        val json = """
            {
              "proxies": [
                {"name": "Local SOCKS", "type": "socks5", "server": "127.0.0.1", "port": 10808},
                {"name": "Auth HTTP", "type": "http", "host": "1.2.3.4", "port": 8080, "username": "u", "password": "p"}
              ]
            }
        """.trimIndent()
        val parsed = ProxyConfigParser.parse(json)
        assertEquals("JSON", parsed.format)
        assertEquals(1, parsed.proxies.size)
        assertEquals("Local SOCKS", parsed.proxies[0].name)
        assertTrue(parsed.warnings.any { it.contains("用户名") })

        val v2ray = """
            {"outbounds":[
              {"tag":"proxy","protocol":"socks","settings":{"servers":[{"address":"10.0.0.2","port":1080}]}},
              {"tag":"node","protocol":"vmess","settings":{"vnext":[{"address":"example.com","port":443}]}}
            ]}
        """.trimIndent()
        val outbounds = ProxyConfigParser.parse(v2ray)
        assertEquals(1, outbounds.proxies.size)
        assertEquals("proxy", outbounds.proxies[0].name)
        assertEquals("10.0.0.2", outbounds.proxies[0].host)
        assertEquals(1080, outbounds.proxies[0].port)
        assertTrue(outbounds.warnings.any { it.contains("vmess") })
    }

    @Test
    fun `parses Clash YAML block and inline items skips unsupported types`() {
        val yaml = """
            mixed-port: 7890
            proxies:
              - name: "Local SOCKS"
                type: socks5
                server: 127.0.0.1
                port: 10808
              - {name: Home HTTP, type: http, server: 192.168.1.20, port: 7890}
              - name: Bad TLS
                type: http
                tls: true
                server: 10.0.0.9
                port: 443
              - name: NodeA
                type: vmess
                server: example.com
                port: 443
            proxy-groups:
              - name: Proxy
                type: select
        """.trimIndent()
        val parsed = ProxyConfigParser.parse(yaml)

        assertEquals("Clash YAML", parsed.format)
        assertEquals(3, parsed.proxies.size)
        assertEquals("Local SOCKS", parsed.proxies[0].name)
        assertEquals(ProxyKind.SOCKS5, parsed.proxies[0].kind)
        assertEquals("Home HTTP", parsed.proxies[1].name)
        assertEquals(7890, parsed.proxies[1].port)
        assertEquals(ProxyKind.HTTPS, parsed.proxies[2].kind)
        assertEquals("Bad TLS", parsed.proxies[2].name)
        assertTrue(parsed.warnings.any { it.contains("vmess") })
    }

    @Test
    fun `parses FanVPN decrypted nodes JSON as HTTPS proxies`() {
        val text = """
            {
              "version": 71,
              "updated": "2026-11-04T23:13:11.447Z",
              "nodes": [
                {"name": "美国·01", "flag": "US", "server": "fan.example.test", "port": 443},
                {"name": "日本", "flag": "JP", "server": "jp.example.test", "port": 8443}
              ]
            }
        """.trimIndent()
        val parsed = ProxyConfigParser.parse(text)
        assertEquals("JSON", parsed.format)
        assertEquals(2, parsed.proxies.size)
        assertTrue(parsed.proxies.all { it.kind == ProxyKind.HTTPS })
        assertEquals("美国·01", parsed.proxies[0].name)
        assertEquals("fan.example.test", parsed.proxies[0].host)
        assertEquals(443, parsed.proxies[0].port)
        assertEquals(8443, parsed.proxies[1].port)
    }

    @Test
    fun `unsupported-only file gives v2ray guidance and malformed file fails`() {
        var message = ""
        try {
            ProxyConfigParser.parse("vmess://abc\nvless://def")
        } catch (error: ProxyImportException) {
            message = error.message.orEmpty()
        }
        assertTrue(message.contains("v2rayNG"))
        assertTrue(message.contains("vmess"))

        var clashMessage = ""
        try {
            ProxyConfigParser.parse("proxies:\n  - {name: A, type: trojan, server: a.com, port: 443}\n")
        } catch (error: ProxyImportException) {
            clashMessage = error.message.orEmpty()
        }
        assertTrue(clashMessage.contains("trojan"))

        var jsonFailed = false
        try {
            ProxyConfigParser.parse("{ invalid")
        } catch (error: ProxyImportException) {
            jsonFailed = true
        }
        assertTrue(jsonFailed)
    }

    @Test
    fun `deduplicates and caps imports at eight proxies`() {
        val lines = (0 until 12).joinToString("\n") { "socks5://127.0.0.1:${10800 + it}" } +
            "\nsocks5://127.0.0.1:10800"
        val parsed = ProxyConfigParser.parse(lines)
        assertEquals(8, parsed.proxies.size)
        assertEquals(10800, parsed.proxies.first().port)
        assertEquals(10807, parsed.proxies.last().port)
        assertTrue(parsed.warnings.any { it.contains("仅保留") })
    }

    @Test
    fun `image mirror resolver keeps path and follows mode order`() {
        val official = "https://i.pximg.net/c/540x540_70/img-master/a_p0_master1200.jpg"
        val auto = ImageSourceResolver.urlsFor(official, ImageSourceMode.AUTO)
        assertEquals(
            listOf(
                official,
                "https://i.pixiv.re/c/540x540_70/img-master/a_p0_master1200.jpg",
                "https://i.pixiv.nl/c/540x540_70/img-master/a_p0_master1200.jpg",
                "https://i.pixiv.cat/c/540x540_70/img-master/a_p0_master1200.jpg",
            ),
            auto,
        )
        assertEquals(
            "https://i.pixiv.re/c/540x540_70/img-master/a_p0_master1200.jpg",
            ImageSourceResolver.urlsFor(official, ImageSourceMode.PIXIV_RE).first(),
        )
        assertEquals(1, ImageSourceResolver.urlsFor(official, ImageSourceMode.OFFICIAL).size)
        assertEquals(
            "https://i.pixiv.cat/c/540x540_70/img-master/a_p0_master1200.jpg",
            ImageSourceResolver.urlsFor(official, ImageSourceMode.PIXIV_CAT).first(),
        )
        assertEquals(listOf("https://example.com/a.jpg"), ImageSourceResolver.urlsFor("https://example.com/a.jpg", ImageSourceMode.AUTO))
        assertTrue(ImageSourceResolver.urlsFor("", ImageSourceMode.AUTO).isEmpty())
        assertFalse(auto.first().contains("i.pixiv.re"))
    }
}
