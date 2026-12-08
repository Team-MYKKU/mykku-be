package com.example.mykku.admin.adapter.input.web

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("어드민 화면 25개의 CSP meta·nonce와 프레임 차단")
class AdminScreenCspTest : BaseAdminScreenTest() {

    private lateinit var sessionId: String

    @BeforeEach
    fun setUp() {
        sessionId = getAdminSessionId()
    }

    @Test
    @DisplayName("템플릿 디렉터리의 어드민 화면은 layout 프래그먼트를 빼고 25개이고, 화면마다 서로 다른 요청 경로가 정해져 있다")
    fun `화면 목록 - 템플릿 25개와 요청 경로`() {
        assertThat(screenSources().keys).hasSize(SCREEN_COUNT).containsExactlyInAnyOrderElementsOf(SCREEN_PATHS.keys)
        assertThat(SCREEN_PATHS.values.toSet()).hasSize(SCREEN_COUNT)
    }

    @Test
    @DisplayName(
        "25화면 모두 CSP meta가 정확히 1건(정책 전문 같음, 모든 script·style·link보다 앞)이고, " +
            "템플릿의 인라인 script가 모두 그려져 그 meta nonce를 단다 (SEC-16)"
    )
    fun `CSP - 25화면 meta nonce 1건과 인라인 script nonce 일치`() {
        val sources = screenSources()
        renderedScreens().forEach { (name, html) ->
            val nonces = AdminCspNonces.metaNonces(html)
            assertThat(nonces).`as`(name).hasSize(1)
            assertThat(CSP_META.findAll(html).map { it.value }.toList()).`as`(name).containsExactly(cspMeta(nonces[0]))
            assertThat(html.indexOf(CSP_META_START)).`as`(name).isLessThan(firstResourceIndex(html))
            val scripts = AdminCspNonces.inlineScriptNonces(html)
            assertThat(scripts).`as`("$name 인라인 script nonce").containsOnly(nonces[0])
            assertThat(scripts).`as`("$name 그려진 인라인 script 수(템플릿 소스의 조건부 포함 + head·공용 스크립트)")
                .hasSize(expectedInlineScripts(sources.getValue(name)))
        }
    }

    @Test
    @DisplayName("25화면 모두 같은 화면을 두 번 열면 CSP meta nonce가 서로 다르다 (SEC-16)")
    fun `CSP - 요청마다 nonce가 다르다`() {
        seedScreenPaths().forEach { (name, path) ->
            val first = AdminCspNonces.metaNonce(renderScreen(sessionId, path))
            val second = AdminCspNonces.metaNonce(renderScreen(sessionId, path))
            assertThat(first).`as`(name).isNotEqualTo(second)
        }
    }

    @Test
    @DisplayName("25화면 모두 렌더링한 HTML 태그에 인라인 이벤트 핸들러(on*=) 속성이 없다 (SEC-16)")
    fun `CSP - 인라인 이벤트 핸들러 속성 0건`() {
        renderedScreens().forEach { (name, html) ->
            val markup = SCRIPT_OR_STYLE_BLOCK.replace(html, "$1")
            assertThat(TAG.findAll(markup).map { it.value }.filter { HANDLER.containsMatchIn(it) }.toList())
                .`as`(name).isEmpty()
        }
    }

    @Test
    @DisplayName(
        "25화면 모두 head에 admin-frame-guard style과 바로 뒤 프레임 차단 스크립트가 있고, 그 스크립트(공백을 접은 전문)는 " +
            "pagehide(persisted) 때 화면을 숨기고 back_forward로 연 화면은 guard를 지우지 않은 채 다시 불러온다 (SEC-25(2))"
    )
    fun `프레임 차단 - guard style과 head 스크립트`() {
        renderedScreens().forEach { (name, html) ->
            val head = html.substringBefore("</head>")
            assertThat(head).`as`(name).containsOnlyOnce(FRAME_GUARD_STYLE)
            val script = GUARD_SCRIPT.find(head.substringAfter(FRAME_GUARD_STYLE))?.groupValues?.get(1)
            assertThat(script?.replace(BLANKS, " ")?.trim()).`as`(name).isEqualTo(FRAME_GUARD_SCRIPT)
        }
    }

    private fun renderedScreens(): Map<String, String> {
        return seedScreenPaths().mapValues { (_, path) -> renderScreen(sessionId, path) }
    }

    private fun cspMeta(nonce: String): String = CSP_META_START + CSP_POLICY.replace(AdminCspNonces.MASK, nonce) + "\">"

    private fun firstResourceIndex(html: String): Int {
        return RESOURCE_TAGS.map { html.indexOf(it) }.filter { it >= 0 }.min()
    }

    private fun expectedInlineScripts(source: String): Int {
        val ownScripts = SOURCE_INLINE_SCRIPT.findAll(source).count()
        val sharedScripts = if (source.contains(ADMIN_SCRIPTS_FRAGMENT)) 1 else 0
        return HEAD_SCRIPTS + sharedScripts + ownScripts
    }

    companion object {
        private const val HEAD_SCRIPTS = 1
        private const val ADMIN_SCRIPTS_FRAGMENT = "~{admin/layout/scripts :: adminScripts}"
        private const val CSP_META_START = "<meta http-equiv=\"Content-Security-Policy\" content=\""
        private const val CSP_POLICY = "default-src &#39;self&#39;; script-src &#39;nonce-<NONCE>&#39; " +
            "https://cdn.jsdelivr.net/npm/bootstrap@5.3.0/dist/js/bootstrap.bundle.min.js; " +
            "style-src &#39;unsafe-inline&#39; " +
            "https://cdn.jsdelivr.net/npm/bootstrap@5.3.0/dist/css/bootstrap.min.css " +
            "https://cdn.jsdelivr.net/npm/bootstrap-icons@1.10.0/font/bootstrap-icons.css; " +
            "font-src https://cdn.jsdelivr.net/npm/bootstrap-icons@1.10.0/font/fonts/; " +
            "img-src &#39;self&#39; data: https://*.cloudfront.net https://*.amazonaws.com; " +
            "connect-src &#39;self&#39;; object-src &#39;none&#39;; base-uri &#39;self&#39;"
        private const val FRAME_GUARD_STYLE =
            "<style id=\"admin-frame-guard\">html { display: none !important; }</style>"
        private const val FRAME_GUARD_SCRIPT = "(function () { " +
            "const navigation = performance.getEntriesByType('navigation')[0]; " +
            "const fromHistory = Boolean(navigation && navigation.type === 'back_forward'); " +
            "window.addEventListener('pagehide', function (event) { if (event.persisted) { " +
            "document.documentElement.style.setProperty('display', 'none', 'important'); } }); " +
            "window.addEventListener('pageshow', function (event) { " +
            "if (event.persisted || fromHistory) { location.reload(); } }); " +
            "const guard = document.getElementById('admin-frame-guard'); " +
            "if (window.self === window.top && guard && !fromHistory) { guard.remove(); } })();"
        private val RESOURCE_TAGS = listOf("<script", "<style", "<link")
        private val CSP_META = Regex("<meta http-equiv=\"Content-Security-Policy\"[^>]*>")
        private val GUARD_SCRIPT = Regex("^\\s*<script nonce=\"[^\"]+\">(.*?)</script>", RegexOption.DOT_MATCHES_ALL)
        private val SOURCE_INLINE_SCRIPT =
            Regex("<script\\b(?![^>]*\\s(?:th:)?src=)[^>]*>", RegexOption.IGNORE_CASE)
        private val SCRIPT_OR_STYLE_BLOCK = Regex(
            "(<(script|style)\\b[^>]*>).*?</\\2>",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
        )
        private val TAG = Regex("<[a-zA-Z][^>]*>")
        private val HANDLER = Regex("\\son[a-z]+\\s*=", RegexOption.IGNORE_CASE)
        private val BLANKS = Regex("\\s+")
    }
}
