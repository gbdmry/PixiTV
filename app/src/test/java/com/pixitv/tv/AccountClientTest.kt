package com.pixitv.tv

import android.content.Context
import android.net.Uri
import com.pixitv.tv.data.AccountParser
import com.pixitv.tv.data.AccountStore
import com.pixitv.tv.data.AppSettings
import com.pixitv.tv.data.HibiParser
import com.pixitv.tv.data.PixivAccountClient
import com.pixitv.tv.data.PixivAccountException
import com.pixitv.tv.data.PixivAuthTokens
import com.pixitv.tv.data.PixivUser
import com.pixitv.tv.data.ProxyMode
import com.pixitv.tv.network.NetworkRouter
import java.security.MessageDigest
import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AccountClientTest {
    private lateinit var store: AccountStore
    private lateinit var client: PixivAccountClient

    @Before
    fun setUp() {
        val context: Context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("pixitv_account", Context.MODE_PRIVATE).edit().clear().commit()
        store = AccountStore(context)
        client = PixivAccountClient(NetworkRouter { AppSettings(proxyMode = ProxyMode.DIRECT) }, store)
    }

    @Test
    fun `parses OAuth token envelope and user profile`() {
        val raw = """
            {"response":{
              "access_token":"access-demo",
              "refresh_token":"refresh-demo",
              "expires_in":3600,
              "user":{"id":"12345","name":"测试画师","is_premium":false,
                "profile_image_urls":{"medium":"https://i.pximg.net/user-profile/img/2026/01/01/12/00/00/12345_170.jpg"}}
            }}
        """.trimIndent()
        val tokens = AccountParser.parseTokens(raw)
        assertEquals("access-demo", tokens.accessToken)
        assertEquals("refresh-demo", tokens.refreshToken)
        assertEquals(3600L, tokens.expiresInSeconds)
        assertEquals(12345L, tokens.user?.id)
        assertEquals("测试画师", tokens.user?.name)
        assertTrue(tokens.user?.avatarUrl?.contains("_170.") == true)
    }

    @Test
    fun `parses top level token payload and rejects malformed payload`() {
        val raw = """{"access_token":"a","refresh_token":"r","expires_in":"7200","user":{"id":7,"name":"N"}}"""
        val tokens = AccountParser.parseTokens(raw)
        assertEquals(7200L, tokens.expiresInSeconds)
        assertEquals(7L, tokens.user?.id)
        var failed = false
        try {
            AccountParser.parseTokens("not json")
        } catch (error: PixivAccountException) {
            failed = true
        }
        assertTrue(failed)
    }

    @Test
    fun `login url uses S256 PKCE and persists its verifier`() {
        val url = client.createLoginUrl()
        assertTrue(url.startsWith("https://app-api.pixiv.net/web/v1/login?"))
        val uri = Uri.parse(url)
        val challenge = uri.getQueryParameter("code_challenge").orEmpty()
        val verifier = store.pendingVerifier
        assertTrue(verifier.length in 43..128)
        assertEquals("S256", uri.getQueryParameter("code_challenge_method"))
        assertEquals("pixiv-android", uri.getQueryParameter("client"))
        val expected = Base64.getUrlEncoder().withoutPadding()
            .encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))
        assertEquals(expected, challenge)
        assertTrue(store.pendingCreatedAt > 0L)
    }

    @Test
    fun `extracts code from pixiv callbacks and plain pasted code`() {
        assertEquals("abc_123-XYZ", client.extractCodeFromCallback("pixiv://account/login?code=abc_123-XYZ&state=ignored"))
        assertEquals("abc+123", client.extractCodeFromCallback("pixiv-inner://account/login?code=abc%2B123"))
        assertEquals("plain-code-123", client.extractCodeFromCallback("plain-code-123"))
        assertNull(client.extractCodeFromCallback("https://example.com/no-code"))
    }

    @Test
    fun `logout clears tokens but saved login reports logged in`() {
        store.saveLogin(
            PixivAuthTokens("access-demo", "refresh-demo", 3600L),
            PixivUser(12345L, "测试画师", "https://i.pximg.net/a_170.jpg", false),
        )
        assertTrue(store.isLoggedIn)
        assertEquals("refresh-demo", store.refreshToken)
        assertEquals(12345L, store.userId)
        client.logout()
        assertFalse(store.isLoggedIn)
        assertEquals("", store.accessToken)
        assertEquals("", store.refreshToken)
        assertEquals(0L, store.userId)
    }

    @Test
    fun `parses App API illustration collection with next url`() {
        val raw = """
            {"illusts":[{
              "id":98765,"title":"收藏的作品","page_count":2,"type":"illust","x_restrict":0,
              "user":{"id":100,"name":"作者","profile_image_urls":{"medium":"https://i.pximg.net/u_170.jpg"}},
              "image_urls":{"medium":"https://i.pximg.net/c/540x540_70/img-master/a_master1200.jpg"},
              "total_bookmarks":12,"total_view":34,"tags":[{"name":"风景"}]
            }],"next_url":"https://app-api.pixiv.net/v1/user/bookmarks/illust?max_bookmark_id=42"}
        """.trimIndent()
        val (works, next) = HibiParser.parseAppIllustPage(raw)
        assertEquals(1, works.size)
        assertEquals(98765L, works[0].id)
        assertEquals("收藏的作品", works[0].title)
        assertEquals(2, works[0].pageCount)
        assertTrue(works[0].coverUrl.startsWith("https://i.pximg.net/c/540x540_70/"))
        assertEquals("https://app-api.pixiv.net/v1/user/bookmarks/illust?max_bookmark_id=42", next)
    }
}
