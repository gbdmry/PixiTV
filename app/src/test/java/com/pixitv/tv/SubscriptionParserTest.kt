package com.pixitv.tv

import com.pixitv.tv.data.ProxyKind
import com.pixitv.tv.data.SubscriptionParseException
import com.pixitv.tv.data.SubscriptionParser
import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SubscriptionParserTest {
    private fun encode(text: String): String = Base64.getEncoder().encodeToString(text.toByteArray(Charsets.UTF_8))

    @Test
    fun `parses base64 share link list and only exposes http based proxies`() {
        val vmess = encode(
            """{"v":"2","ps":"日本 VMess","add":"vm.example.test","port":"443","id":"11111111-1111-1111-1111-111111111111","aid":"0","net":"ws","tls":"tls"}""",
        )
        val lines = listOf(
            "vmess://$vmess",
            "vless://11111111-1111-1111-1111-111111111111@vl.example.test:443?encryption=none&security=tls&type=ws#VLESS%20JP",
            "trojan://secret@tr.example.test:8443?sni=tr.example.test#Trojan%20US",
            "ss://YWVzLTI1Ni1nY206cGFzcw==@ss.example.test:8388#SS%20SG",
            "hysteria2://pass@hy.example.test:443?sni=hy.example.test#HY2%20HK",
            "https://fan.example.test:8443#FanHTTPS",
        )
        val parsed = SubscriptionParser.parse(encode(lines.joinToString("\n")))

        assertTrue(parsed.format.contains("Base64"))
        assertEquals(6, parsed.nodes.size)
        assertEquals(
            listOf("vmess", "vless", "trojan", "ss", "hysteria2", "https"),
            parsed.nodes.map { it.protocol },
        )
        assertEquals("日本 VMess", parsed.nodes[0].name)
        assertEquals("vm.example.test", parsed.nodes[0].server)
        assertEquals("VLESS JP", parsed.nodes[1].name)
        assertEquals(8443, parsed.nodes[2].port)
        assertEquals("SS SG", parsed.nodes[3].name)
        assertEquals("HY2 HK", parsed.nodes[4].name)
        assertEquals(1, parsed.proxies.size)
        val proxy = parsed.proxies.single()
        assertEquals(ProxyKind.HTTPS, proxy.kind)
        assertEquals("fan.example.test", proxy.host)
        assertEquals(8443, proxy.port)
        assertTrue(parsed.hasTunnelProtocols)
        assertTrue(parsed.protocolSummary().contains("VMess 1"))
    }

    @Test
    fun `parses Clash YAML vmess trojan and supported proxies`() {
        val yaml = """
            mixed-port: 7890
            proxies:
              - {name: "US VMess", type: vmess, server: vm.example.test, port: 443, uuid: abc}
              - name: "JP Trojan"
                type: trojan
                server: tr.example.test
                port: 443
                password: p
              - {name: "Local Socks", type: socks5, server: 127.0.0.1, port: 10808}
              - {name: "Home HTTP", type: http, server: 192.168.1.2, port: 7890}
              - {name: "Fan TLS", type: http, server: fan.example.test, port: 443, tls: true}
            proxy-groups:
              - name: Auto
                type: url-test
        """.trimIndent()
        val parsed = SubscriptionParser.parse(yaml)

        assertEquals("Clash YAML 订阅", parsed.format)
        assertEquals(5, parsed.nodes.size)
        assertEquals(
            listOf("vmess", "trojan", "socks5", "http", "https"),
            parsed.nodes.map { it.protocol },
        )
        assertEquals("US VMess", parsed.nodes[0].name)
        assertEquals("JP Trojan", parsed.nodes[1].name)
        assertEquals(443, parsed.nodes[4].port)
        assertEquals(3, parsed.proxies.size)
        assertTrue(parsed.proxies.any { it.kind == ProxyKind.SOCKS5 && it.port == 10808 })
        assertTrue(parsed.proxies.any { it.kind == ProxyKind.HTTPS && it.host == "fan.example.test" })
    }

    @Test
    fun `parses JSON nodes including FanVPN style https entries`() {
        val json = """
            {
              "version": 71,
              "nodes": [
                {"name": "US HTTPS", "flag": "US", "server": "fan.example.test", "port": 443},
                {"name": "VMess JP", "type": "vmess", "add": "vm.example.test", "port": 443},
                {"name": "SS SG", "type": "ss", "server": "ss.example.test", "port": 8388}
              ]
            }
        """.trimIndent()
        val parsed = SubscriptionParser.parse(json)

        assertEquals("JSON 节点订阅", parsed.format)
        assertEquals(3, parsed.nodes.size)
        assertEquals(listOf("https", "vmess", "ss"), parsed.nodes.map { it.protocol })
        assertEquals("US HTTPS", parsed.nodes[0].name)
        assertEquals("vm.example.test", parsed.nodes[1].server)
        assertEquals(1, parsed.proxies.size)
        assertEquals(ProxyKind.HTTPS, parsed.proxies.single().kind)
    }

    @Test
    fun `parses URL safe unpadded base64 and legacy shadowsocks`() {
        val raw = "ss://${encode("aes-256-gcm:pass@hk.example.test:8388")}#SS%20HK"
        val encoded = encode(raw).trimEnd('=').replace('+', '-').replace('/', '_')
        val parsed = SubscriptionParser.parse(encoded)

        assertEquals(1, parsed.nodes.size)
        assertEquals("ss", parsed.nodes[0].protocol)
        assertEquals("hk.example.test", parsed.nodes[0].server)
        assertEquals(8388, parsed.nodes[0].port)
        assertEquals("SS HK", parsed.nodes[0].name)
        assertTrue(parsed.proxies.isEmpty())
        assertTrue(parsed.warnings.any { it.contains("不能直接拨号") })
    }

    @Test
    fun `rejects unrecognized subscription content`() {
        var message = ""
        try {
            SubscriptionParser.parse("这不是订阅，也不是 Base64")
        } catch (error: SubscriptionParseException) {
            message = error.message.orEmpty()
        }
        assertTrue(message.contains("无法识别") || message.contains("没有解析到"))
        assertFalse(message.isBlank())
    }
}
