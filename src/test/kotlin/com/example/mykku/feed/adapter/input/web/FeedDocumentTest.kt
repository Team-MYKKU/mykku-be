package com.example.mykku.feed.adapter.input.web

import com.example.mykku.BaseDocumentTest
import com.example.mykku.board.exception.BoardErrorCode
import com.example.mykku.board.exception.BoardException
import com.example.mykku.comment.CommentDocumentFields
import com.example.mykku.comment.CommentFixtures
import com.example.mykku.comment.application.dto.CommentAuthorResult
import com.example.mykku.docs.ApiRequestConfig
import com.example.mykku.docs.RestDocumentationResponse
import com.example.mykku.feed.application.dto.AuthorResult
import com.example.mykku.feed.application.dto.CreateFeedResult
import com.example.mykku.feed.application.dto.FeedDetailResult
import com.example.mykku.feed.application.dto.FeedImageResult
import com.example.mykku.feed.application.dto.TagResult
import com.example.mykku.feed.exception.FeedErrorCode
import com.example.mykku.feed.exception.FeedException
import com.example.mykku.image.exception.ImageErrorCode
import com.example.mykku.image.exception.ImageException
import com.example.mykku.member.exception.MemberErrorCode
import com.example.mykku.member.exception.MemberException
import com.example.mykku.role.application.dto.RoleResult
import java.time.LocalDateTime
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.mockito.Mockito.`when`
import org.mockito.kotlin.any
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.mock.web.MockMultipartFile
import org.springframework.restdocs.mockmvc.RestDocumentationRequestBuilders.delete
import org.springframework.restdocs.mockmvc.RestDocumentationRequestBuilders.get
import org.springframework.restdocs.mockmvc.RestDocumentationRequestBuilders.multipart
import org.springframework.restdocs.payload.JsonFieldType
import org.springframework.restdocs.payload.PayloadDocumentation.fieldWithPath
import org.springframework.restdocs.request.RequestDocumentation
import org.springframework.restdocs.request.RequestDocumentation.parameterWithName
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status

class FeedDocumentTest : BaseDocumentTest() {

    @Nested
    @DisplayName("피드 작성")
    inner class CreateFeed {

        private val apiConfig = ApiRequestConfig(
            requestParts = listOf(
                RequestDocumentation.partWithName("request")
                    .description("피드 생성 요청 정보 (JSON, Content-Type: application/json)"),
                RequestDocumentation.partWithName("images")
                    .description("업로드할 이미지 파일들 (선택, 같은 파트 이름으로 여러 개 전송, 최대 10개)").optional()
            ),
            requestPartFields = mapOf(
                "request" to listOf(
                    fieldWithPath("title").type(JsonFieldType.STRING)
                        .description(
                            "피드 제목 (필수, 공백만으로는 불가, 최대 255자). 길이 제한은 DB 컬럼이 적용하며 " +
                                "DB 설정(utf8mb4·엄격 SQL 모드) 전제로 코드 포인트 기준. 넘으면 현재 409 C302이고, " +
                                "넘는 부분이 끝 공백(U+0020)뿐이면 255자로 잘려 저장됨(작성 응답 title은 보낸 값 그대로, " +
                                "이후 조회부터 잘린 값)"
                        ),
                    fieldWithPath("content").type(JsonFieldType.STRING)
                        .description("피드 내용 (필수, 공백만으로는 불가, 최대 1000자)"),
                    fieldWithPath("boardId").type(JsonFieldType.NUMBER)
                        .description(
                            "게시판 ID (필수). 존재하지 않는 ID이거나, 생략하거나 null이면 BOARD_NOT_FOUND"
                        ),
                    fieldWithPath("tags").type(JsonFieldType.ARRAY)
                        .description(
                            "태그 목록 (최대 7개, 생략하면 태그 없이 작성, null이거나 원소에 null이 있으면 C101). " +
                                "각 태그는 1자 이상 20자 이하이며 한글(완성형), 영문, 숫자만 사용 가능. " +
                                "공백, '#', 특수문자, 이모지, 자음/모음 단독(예: 'ㅋㅋ')은 사용할 수 없음 " +
                                "(20자 초과 시 TAG_TITLE_TOO_LONG, 형식 위반 시 TAG_INVALID_FORMAT). " +
                                "서버에서 앞뒤 공백 제거, 빈 문자열 제외, 중복 제거 후 저장"
                        ).optional()
                )
            ),
            headerDescriptors = AUTH_HEADER_DESCRIPTOR
        )

        @Test
        fun `성공`() {
            val result = CreateFeedResult(
                id = 1L,
                title = "새로운 피드 제목",
                content = "피드 내용입니다. 오늘은 날씨가 좋네요.",
                boardId = 1L,
                boardTitle = "자유게시판",
                authorId = "member1",
                authorNickname = "테스트유저",
                authorProfileUrl = "https://example.com/profile.jpg",
                images = listOf(
                    FeedImageResult(
                        id = 1L,
                        url = "https://example.com/image1.jpg",
                        width = 1920,
                        height = 1080
                    )
                ),
                tags = listOf("일상", "날씨", "행복"),
                likeCount = 0,
                commentCount = 0,
                createdAt = LocalDateTime.of(2024, 1, 1, 12, 0)
            )

            `when`(createFeedUseCase.execute(any(), any())).thenReturn(result)

            val requestJson = """{
                "title": "새로운 피드 제목",
                "content": "피드 내용입니다. 오늘은 날씨가 좋네요.",
                "boardId": 1,
                "tags": ["일상", "날씨", "행복"]
            }"""

            val documentFilter = document("feed/create", 200)
                .request(request().applyConfig(apiConfig))
                .response(
                    response()
                        .responseBodyField(
                            fieldWithPath("message").type(JsonFieldType.STRING).description("응답 메시지"),
                            fieldWithPath("data.id").type(JsonFieldType.NUMBER)
                                .description("피드 ID (피드 상세 조회의 feedId로 사용)"),
                            fieldWithPath("data.title").type(JsonFieldType.STRING).description("피드 제목"),
                            fieldWithPath("data.content").type(JsonFieldType.STRING).description("피드 내용"),
                            fieldWithPath("data.boardId").type(JsonFieldType.NUMBER).description("게시판 ID"),
                            fieldWithPath("data.boardTitle").type(JsonFieldType.STRING).description("게시판 이름"),
                            fieldWithPath("data.authorId").type(JsonFieldType.STRING)
                                .description("작성자 아이디 (사용자가 설정한 문자열 memberId, 영문·숫자 최대 16자. 내부 PK 아님)"),
                            fieldWithPath("data.authorNickname").type(JsonFieldType.STRING).description("작성자 닉네임"),
                            fieldWithPath("data.authorProfileUrl").type(JsonFieldType.STRING)
                                .description("작성자 프로필 이미지 URL (null 아님. 프로필 이미지가 없으면 빈 문자열이므로 클라이언트 기본 이미지 사용)"),
                            fieldWithPath("data.images").type(JsonFieldType.ARRAY)
                                .description("업로드된 이미지 목록 (이미지가 없으면 빈 배열)"),
                            fieldWithPath("data.images[].id").type(JsonFieldType.NUMBER).description("이미지 ID"),
                            fieldWithPath("data.images[].url").type(JsonFieldType.STRING).description("이미지 URL"),
                            fieldWithPath("data.images[].width").type(JsonFieldType.NUMBER)
                                .description("이미지 가로 크기 (px)"),
                            fieldWithPath("data.images[].height").type(JsonFieldType.NUMBER)
                                .description("이미지 세로 크기 (px)"),
                            fieldWithPath("data.tags").type(JsonFieldType.ARRAY)
                                .description(
                                    "저장된 태그 문자열 배열 (앞뒤 공백 제거, 빈 값 제외, 중복 제거 후의 값). " +
                                        "피드 상세 조회와 달리 isContest 정보가 없음"
                                ),
                            fieldWithPath("data.likeCount").type(JsonFieldType.NUMBER)
                                .description("좋아요 수 (작성 직후이므로 0)"),
                            fieldWithPath("data.commentCount").type(JsonFieldType.NUMBER)
                                .description("댓글 수 (작성 직후이므로 0)"),
                            fieldWithPath("data.createdAt").type(JsonFieldType.STRING)
                                .description("작성 일시 (KST, ISO-8601)")
                        )
                )
                .build()

            mockMvc.perform(
                multipart("/api/v1/feeds")
                    .file(MockMultipartFile("request", "file", "application/json", requestJson.toByteArray()))
                    .file(MockMultipartFile("images", "test-image.jpg", "image/jpeg", "image data".toByteArray()))
                    .header(HttpHeaders.AUTHORIZATION, AUTHORIZATION_VALUE)
            )
                .andDo(documentFilter)
                .andExpect(status().`is`(200))
        }

        @Test
        fun `프로필 설정을 완료하지 않은 회원`() {
            `when`(createFeedUseCase.execute(any(), any()))
                .thenThrow(MemberException(MemberErrorCode.PROFILE_NOT_COMPLETED))

            val requestJson = """{
                "title": "피드 제목",
                "content": "피드 내용",
                "boardId": 1,
                "tags": []
            }"""

            val documentFilter = document("feed/create", "PROFILE_NOT_COMPLETED")
                .request(request().applyConfig(apiConfig))
                .response(RestDocumentationResponse.ERROR_RESPONSE)
                .build()

            mockMvc.perform(
                multipart("/api/v1/feeds")
                    .file(MockMultipartFile("request", "file", "application/json", requestJson.toByteArray()))
                    .header(HttpHeaders.AUTHORIZATION, AUTHORIZATION_VALUE)
            )
                .andDo(documentFilter)
                .andExpect(status().`is`(403))
        }

        @Test
        fun `게시판을 찾을 수 없음`() {
            `when`(createFeedUseCase.execute(any(), any()))
                .thenThrow(BoardException(BoardErrorCode.BOARD_NOT_FOUND))

            val requestJson = """{
                "title": "피드 제목",
                "content": "피드 내용",
                "boardId": 999,
                "tags": []
            }"""

            val documentFilter = document("feed/create", "BOARD_NOT_FOUND")
                .request(request().applyConfig(apiConfig))
                .response(RestDocumentationResponse.ERROR_RESPONSE)
                .build()

            mockMvc.perform(
                multipart("/api/v1/feeds")
                    .file(MockMultipartFile("request", "file", "application/json", requestJson.toByteArray()))
                    .header(HttpHeaders.AUTHORIZATION, AUTHORIZATION_VALUE)
            )
                .andDo(documentFilter)
                .andExpect(status().`is`(404))
        }

        @Test
        fun `내용 1000자 초과로 요청 검증 실패`() {
            val requestJson = """{
                "title": "피드 제목",
                "content": "${"a".repeat(1001)}",
                "boardId": 1,
                "tags": ["태그"]
            }"""

            val documentFilter = document("feed/create", "INVALID_INPUT_CONTENT_TOO_LONG")
                .request(request().applyConfig(apiConfig))
                .response(RestDocumentationResponse.ERROR_RESPONSE)
                .build()

            mockMvc.perform(
                multipart("/api/v1/feeds")
                    .file(MockMultipartFile("request", "file", "application/json", requestJson.toByteArray()))
                    .header(HttpHeaders.AUTHORIZATION, AUTHORIZATION_VALUE)
            )
                .andDo(documentFilter)
                .andExpect(status().`is`(400))
        }

        @Test
        fun `이미지 개수 초과`() {
            `when`(createFeedUseCase.execute(any(), any()))
                .thenThrow(FeedException(FeedErrorCode.FEED_IMAGE_LIMIT_EXCEEDED))

            val requestJson = """{
                "title": "피드 제목",
                "content": "피드 내용",
                "boardId": 1,
                "tags": []
            }"""

            val documentFilter = document("feed/create", "FEED_IMAGE_LIMIT_EXCEEDED")
                .request(request().applyConfig(apiConfig))
                .response(RestDocumentationResponse.ERROR_RESPONSE)
                .build()

            mockMvc.perform(
                multipart("/api/v1/feeds")
                    .file(MockMultipartFile("request", "file", "application/json", requestJson.toByteArray()))
                    .header(HttpHeaders.AUTHORIZATION, AUTHORIZATION_VALUE)
            )
                .andDo(documentFilter)
                .andExpect(status().`is`(400))
        }

        @Test
        fun `태그 7개 초과로 요청 검증 실패`() {
            val requestJson = """{
                "title": "피드 제목",
                "content": "피드 내용",
                "boardId": 1,
                "tags": ["태그1", "태그2", "태그3", "태그4", "태그5", "태그6", "태그7", "태그8"]
            }"""

            val documentFilter = document("feed/create", "INVALID_INPUT_TAG_LIMIT_EXCEEDED")
                .request(request().applyConfig(apiConfig))
                .response(RestDocumentationResponse.ERROR_RESPONSE)
                .build()

            mockMvc.perform(
                multipart("/api/v1/feeds")
                    .file(MockMultipartFile("request", "file", "application/json", requestJson.toByteArray()))
                    .header(HttpHeaders.AUTHORIZATION, AUTHORIZATION_VALUE)
            )
                .andDo(documentFilter)
                .andExpect(status().`is`(400))
        }

        @Test
        fun `태그 길이 초과`() {
            `when`(createFeedUseCase.execute(any(), any()))
                .thenThrow(FeedException(FeedErrorCode.TAG_TITLE_TOO_LONG))

            val requestJson = """{
                "title": "피드 제목",
                "content": "피드 내용",
                "boardId": 1,
                "tags": ["${"가".repeat(21)}"]
            }"""

            val documentFilter = document("feed/create", "TAG_TITLE_TOO_LONG")
                .request(request().applyConfig(apiConfig))
                .response(RestDocumentationResponse.ERROR_RESPONSE)
                .build()

            mockMvc.perform(
                multipart("/api/v1/feeds")
                    .file(MockMultipartFile("request", "file", "application/json", requestJson.toByteArray()))
                    .header(HttpHeaders.AUTHORIZATION, AUTHORIZATION_VALUE)
            )
                .andDo(documentFilter)
                .andExpect(status().`is`(400))
        }

        @Test
        fun `태그 형식 오류`() {
            `when`(createFeedUseCase.execute(any(), any()))
                .thenThrow(FeedException(FeedErrorCode.TAG_INVALID_FORMAT))

            val requestJson = """{
                "title": "피드 제목",
                "content": "피드 내용",
                "boardId": 1,
                "tags": ["태그@#$"]
            }"""

            val documentFilter = document("feed/create", "TAG_INVALID_FORMAT")
                .request(request().applyConfig(apiConfig))
                .response(RestDocumentationResponse.ERROR_RESPONSE)
                .build()

            mockMvc.perform(
                multipart("/api/v1/feeds")
                    .file(MockMultipartFile("request", "file", "application/json", requestJson.toByteArray()))
                    .header(HttpHeaders.AUTHORIZATION, AUTHORIZATION_VALUE)
            )
                .andDo(documentFilter)
                .andExpect(status().`is`(400))
        }

        @Test
        fun `빈 이미지 파일`() {
            `when`(createFeedUseCase.execute(any(), any()))
                .thenThrow(ImageException(ImageErrorCode.IMAGE_FILE_EMPTY))

            val requestJson = """{
                "title": "피드 제목",
                "content": "피드 내용",
                "boardId": 1,
                "tags": []
            }"""

            val documentFilter = document("feed/create", "IMAGE_FILE_EMPTY")
                .request(request().applyConfig(apiConfig))
                .response(RestDocumentationResponse.ERROR_RESPONSE)
                .build()

            mockMvc.perform(
                multipart("/api/v1/feeds")
                    .file(MockMultipartFile("request", "file", "application/json", requestJson.toByteArray()))
                    .file(MockMultipartFile("images", "empty.jpg", "image/jpeg", ByteArray(0)))
                    .header(HttpHeaders.AUTHORIZATION, AUTHORIZATION_VALUE)
            )
                .andDo(documentFilter)
                .andExpect(status().`is`(400))
        }

        @Test
        fun `허용되지 않은 이미지 확장자`() {
            `when`(createFeedUseCase.execute(any(), any()))
                .thenThrow(ImageException(ImageErrorCode.IMAGE_INVALID_FORMAT))

            val requestJson = """{
                "title": "피드 제목",
                "content": "피드 내용",
                "boardId": 1,
                "tags": []
            }"""

            val documentFilter = document("feed/create", "IMAGE_INVALID_FORMAT")
                .request(request().applyConfig(apiConfig))
                .response(RestDocumentationResponse.ERROR_RESPONSE)
                .build()

            mockMvc.perform(
                multipart("/api/v1/feeds")
                    .file(MockMultipartFile("request", "file", "application/json", requestJson.toByteArray()))
                    .file(MockMultipartFile("images", "image.bmp", "image/bmp", "image data".toByteArray()))
                    .header(HttpHeaders.AUTHORIZATION, AUTHORIZATION_VALUE)
            )
                .andDo(documentFilter)
                .andExpect(status().`is`(400))
        }

        @Test
        fun `읽을 수 없는 이미지`() {
            `when`(createFeedUseCase.execute(any(), any()))
                .thenThrow(ImageException(ImageErrorCode.IMAGE_UNREADABLE))

            val requestJson = """{
                "title": "피드 제목",
                "content": "피드 내용",
                "boardId": 1,
                "tags": []
            }"""

            val documentFilter = document("feed/create", "IMAGE_UNREADABLE")
                .request(request().applyConfig(apiConfig))
                .response(RestDocumentationResponse.ERROR_RESPONSE)
                .build()

            mockMvc.perform(
                multipart("/api/v1/feeds")
                    .file(MockMultipartFile("request", "file", "application/json", requestJson.toByteArray()))
                    .file(MockMultipartFile("images", "image.webp", "image/webp", "image data".toByteArray()))
                    .header(HttpHeaders.AUTHORIZATION, AUTHORIZATION_VALUE)
            )
                .andDo(documentFilter)
                .andExpect(status().`is`(400))
        }
    }

    @Nested
    @DisplayName("피드 상세 조회")
    inner class GetFeedDetail {

        private val apiConfig = ApiRequestConfig(
            pathParameters = listOf(
                parameterWithName("feedId").description("조회할 피드의 ID")
            ),
            headerDescriptors = OPTIONAL_AUTH_HEADER_DESCRIPTOR
        )

        @Test
        fun `성공`() {
            val feedId = 1L
            val feedDetailResult = FeedDetailResult(
                id = feedId,
                author = AuthorResult(
                    memberId = "member1",
                    nickname = "작성자닉네임",
                    profileImage = "https://example.com/profile.jpg",
                    role = RoleResult(id = 1L, name = "일반 덕후", description = "일반 덕후 칭호")
                ),
                boardId = 1L,
                boardTitle = "자유게시판",
                title = "피드 제목입니다",
                content = "피드의 상세 내용입니다. 자세한 설명이 포함되어 있습니다.",
                createdAt = LocalDateTime.of(2024, 1, 1, 12, 0),
                updatedAt = LocalDateTime.of(2024, 1, 2, 14, 30),
                images = listOf(
                    FeedImageResult(
                        id = 1L,
                        url = "https://example.com/image1.jpg",
                        width = 1920,
                        height = 1080
                    )
                ),
                tags = listOf(
                    TagResult(title = "일상", isContest = false),
                    TagResult(title = "이벤트", isContest = true)
                ),
                likeCount = 25,
                isLiked = true,
                commentCount = 10
            )

            `when`(getFeedDetailUseCase.execute(any())).thenReturn(feedDetailResult)

            val documentFilter = document("feed/detail", 200)
                .request(request().applyConfig(apiConfig))
                .response(
                    response()
                        .responseBodyField(
                            fieldWithPath("message").type(JsonFieldType.STRING).description("응답 메시지"),
                            fieldWithPath("data.id").type(JsonFieldType.NUMBER).description("피드 ID"),
                            fieldWithPath("data.author").type(JsonFieldType.OBJECT)
                                .description("작성자 정보 (작성자가 탈퇴한 피드면 null)").optional(),
                            fieldWithPath("data.author.memberId").type(JsonFieldType.STRING)
                                .description(
                                    "작성자 아이디 (사용자가 설정한 문자열 memberId, 영문·숫자 최대 16자. 내부 PK 아님). " +
                                        "author가 null이 아니면 항상 존재"
                                ),
                            fieldWithPath("data.author.nickname").type(JsonFieldType.STRING)
                                .description("작성자 닉네임 (author가 null이 아니면 항상 존재)"),
                            fieldWithPath("data.author.profileImage").type(JsonFieldType.STRING)
                                .description("작성자 프로필 이미지 URL (null 아님. 프로필 이미지가 없으면 빈 문자열이므로 클라이언트 기본 이미지 사용)"),
                            fieldWithPath("data.author.role").type(JsonFieldType.OBJECT)
                                .description("작성자의 대표 칭호 (대표 칭호를 설정하지 않았으면 null)").optional(),
                            fieldWithPath("data.author.role.id").type(JsonFieldType.NUMBER).description("칭호 ID"),
                            fieldWithPath("data.author.role.name").type(JsonFieldType.STRING).description("칭호 이름"),
                            fieldWithPath("data.author.role.description").type(JsonFieldType.STRING)
                                .description("칭호 설명 (설명이 없는 칭호면 null)").optional(),
                            fieldWithPath("data.boardId").type(JsonFieldType.NUMBER).description("게시판 ID"),
                            fieldWithPath("data.boardTitle").type(JsonFieldType.STRING).description("게시판 이름"),
                            fieldWithPath("data.title").type(JsonFieldType.STRING).description("피드 제목"),
                            fieldWithPath("data.content").type(JsonFieldType.STRING).description("피드 내용"),
                            fieldWithPath("data.images").type(JsonFieldType.ARRAY)
                                .description("피드 이미지 목록 (이미지가 없으면 빈 배열)"),
                            fieldWithPath("data.images[].id").type(JsonFieldType.NUMBER).description("이미지 ID"),
                            fieldWithPath("data.images[].url").type(JsonFieldType.STRING).description("이미지 URL"),
                            fieldWithPath("data.images[].width").type(JsonFieldType.NUMBER)
                                .description("이미지 가로 크기 (px)"),
                            fieldWithPath("data.images[].height").type(JsonFieldType.NUMBER)
                                .description("이미지 세로 크기 (px)"),
                            fieldWithPath("data.tags").type(JsonFieldType.ARRAY)
                                .description("피드 태그 목록 (태그가 없으면 빈 배열)"),
                            fieldWithPath("data.tags[].title").type(JsonFieldType.STRING).description("태그 제목"),
                            fieldWithPath("data.tags[].isContest").type(JsonFieldType.BOOLEAN)
                                .description(
                                    "콘테스트 태그 여부 (true: 태그 제목이 관리자가 공개한 어떤 콘테스트의 태그와 정확히 일치함. " +
                                        "진행 중·마감·수상자 선정 완료 등 콘테스트 상태와 관계없이 판단하며 " +
                                        "이 피드가 해당 콘테스트에 참여했는지를 뜻하지 않음. " +
                                        "비공개·테스터만 콘테스트는 테스터에게도 false, false: 일반 태그)"
                                ),
                            fieldWithPath("data.likeCount").type(JsonFieldType.NUMBER).description("좋아요 수"),
                            fieldWithPath("data.commentCount").type(JsonFieldType.NUMBER)
                                .description(
                                    "댓글 수 (대댓글과 탈퇴한 회원의 댓글도 포함. 로그인 요청이면 내가 차단했거나 " +
                                        "나를 차단한 회원의 댓글·답글과 그 댓글에 달린 답글은 빼고 셈)"
                                ),
                            fieldWithPath("data.isLiked").type(JsonFieldType.BOOLEAN)
                                .description("로그인 회원의 좋아요 여부 (비로그인이거나 토큰이 유효하지 않으면 false)"),
                            fieldWithPath("data.createdAt").type(JsonFieldType.STRING)
                                .description("작성 일시 (KST, ISO-8601)"),
                            fieldWithPath("data.updatedAt").type(JsonFieldType.STRING)
                                .description("수정 일시 (KST, ISO-8601)")
                        )
                )
                .build()

            mockMvc.perform(
                get("/api/v1/feeds/{feedId}", feedId)
                    .header(HttpHeaders.AUTHORIZATION, AUTHORIZATION_VALUE)
                    .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
            )
                .andDo(documentFilter)
                .andExpect(status().`is`(200))
        }

        @Test
        fun `피드를 찾을 수 없음`() {
            val feedId = 999L

            `when`(getFeedDetailUseCase.execute(any()))
                .thenThrow(FeedException(FeedErrorCode.FEED_NOT_FOUND))

            val documentFilter = document("feed/detail", "FEED_NOT_FOUND")
                .request(request().applyConfig(apiConfig))
                .response(RestDocumentationResponse.ERROR_RESPONSE)
                .build()

            mockMvc.perform(
                get("/api/v1/feeds/{feedId}", feedId)
                    .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
            )
                .andDo(documentFilter)
                .andExpect(status().`is`(404))
        }
    }

    @Nested
    @DisplayName("피드 댓글 목록 조회")
    inner class GetFeedComments {

        private val apiConfig = ApiRequestConfig(
            pathParameters = listOf(
                parameterWithName("feedId").description("피드 ID")
            ),
            queryParameters = listOf(
                parameterWithName("page").description("페이지 번호 (0부터 시작, 0 이상, 기본값: 0)").optional(),
                parameterWithName("size")
                    .description("페이지 크기 (1 이상 1000 이하, 기본값: 20). 최상위 댓글 기준").optional()
            ),
            headerDescriptors = OPTIONAL_AUTH_HEADER_DESCRIPTOR
        )

        @Test
        fun `성공`() {
            val feedId = 1L
            val feedCommentsResult = CommentFixtures.page(
                listOf(
                    CommentFixtures.comment(
                        id = 1L,
                        content = "좋은 글이네요!",
                        author = CommentFixtures.author(memberId = "member1", nickname = "댓글작성자1"),
                        likeCount = 5,
                        replies = listOf(
                            CommentFixtures.reply(
                                id = 2L,
                                content = "저도 동의합니다!",
                                author = CommentFixtures.author(memberId = "member2", nickname = "대댓글작성자", role = null)
                            )
                        )
                    ),
                    CommentFixtures.comment(
                        id = 3L,
                        content = "탈퇴한 회원이 남긴 댓글",
                        author = CommentAuthorResult.withdrawn()
                    )
                )
            )

            `when`(getFeedCommentsUseCase.execute(any())).thenReturn(feedCommentsResult)

            val documentFilter = document("feed/comments", 200)
                .request(request().applyConfig(apiConfig))
                .response(response().responseBodyField(*CommentDocumentFields.pageFields()))
                .build()

            mockMvc.perform(
                get("/api/v1/feeds/{feedId}/comments", feedId)
                    .header(HttpHeaders.AUTHORIZATION, AUTHORIZATION_VALUE)
                    .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
            )
                .andDo(documentFilter)
                .andExpect(status().`is`(200))
        }

        @Test
        fun `피드를 찾을 수 없음`() {
            val feedId = 999L

            `when`(getFeedCommentsUseCase.execute(any()))
                .thenThrow(FeedException(FeedErrorCode.FEED_NOT_FOUND))

            val documentFilter = document("feed/comments", "FEED_NOT_FOUND")
                .request(request().applyConfig(apiConfig))
                .response(RestDocumentationResponse.ERROR_RESPONSE)
                .build()

            mockMvc.perform(
                get("/api/v1/feeds/{feedId}/comments", feedId)
                    .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
            )
                .andDo(documentFilter)
                .andExpect(status().`is`(404))
        }
    }

    @Nested
    @DisplayName("피드 수정")
    inner class UpdateFeed {

        private val apiConfig = ApiRequestConfig(
            pathParameters = listOf(
                parameterWithName("feedId").description("수정할 피드의 ID")
            ),
            requestParts = listOf(
                RequestDocumentation.partWithName("request")
                    .description("피드 수정 요청 정보 (JSON, Content-Type: application/json)"),
                RequestDocumentation.partWithName("images")
                    .description("새로 추가할 이미지 파일들 (선택, 같은 파트 이름으로 여러 개 전송, 수정 후 전체 최대 10개)")
                    .optional()
            ),
            requestPartFields = mapOf(
                "request" to listOf(
                    fieldWithPath("title").type(JsonFieldType.STRING)
                        .description(
                            "피드 제목 (null 또는 생략 시 기존 값 유지. 빈 문자열·공백도 검사 없이 그대로 저장됨). " +
                                "최대 255자. 길이 제한은 DB 컬럼이 적용하며 DB 설정(utf8mb4·엄격 SQL 모드) 전제로 " +
                                "코드 포인트 기준. 넘으면 현재 409 C302이고, 넘는 부분이 끝 공백(U+0020)뿐이면 " +
                                "255자로 잘려 저장됨(수정 응답 title은 보낸 값 그대로, 이후 조회부터 잘린 값)"
                        )
                        .optional(),
                    fieldWithPath("content").type(JsonFieldType.STRING)
                        .description("피드 내용 (최대 1000자, null 또는 생략 시 기존 값 유지. 빈 문자열·공백도 그대로 저장됨)")
                        .optional(),
                    fieldWithPath("boardId").type(JsonFieldType.NUMBER)
                        .description("게시판 ID. 현재 수정 요청에서는 게시판 변경이 저장되지 않으며 값과 관계없이 기존 게시판이 유지됨")
                        .optional(),
                    fieldWithPath("tags").type(JsonFieldType.ARRAY)
                        .description(
                            "태그 목록 (최대 7개). 보내면 기존 태그 전체를 이 목록으로 교체하고 빈 배열이면 모든 태그 삭제, " +
                                "null 또는 생략 시 기존 태그 유지, 원소에 null이 있으면 C101. 각 태그는 1자 이상 20자 이하이며 " +
                                "한글(완성형), 영문, 숫자만 사용 가능 " +
                                "(공백, '#', 특수문자, 이모지, 자음/모음 단독 불가. 위반 시 TAG_TITLE_TOO_LONG / TAG_INVALID_FORMAT). " +
                                "서버에서 앞뒤 공백 제거, 빈 문자열 제외, 중복 제거 후 저장"
                        ).optional(),
                    fieldWithPath("deleteImageIds").type(JsonFieldType.ARRAY)
                        .description(
                            "삭제할 기존 이미지 ID 목록 (이 피드의 이미지 ID만 가능하며 중복 불가, 위반 시 FEED_IMAGE_NOT_FOUND. " +
                                "null 또는 생략 시 삭제 없음)"
                        ).optional()
                )
            ),
            headerDescriptors = AUTH_HEADER_DESCRIPTOR
        )

        @Test
        fun `성공`() {
            val feedId = 1L
            val feedDetailResult = FeedDetailResult(
                id = feedId,
                author = AuthorResult(
                    memberId = "member1",
                    nickname = "작성자닉네임",
                    profileImage = "https://example.com/profile.jpg",
                    role = RoleResult(id = 1L, name = "일반 덕후", description = "일반 덕후 칭호")
                ),
                boardId = 1L,
                boardTitle = "자유게시판",
                title = "수정된 피드 제목",
                content = "수정된 피드 내용입니다.",
                createdAt = LocalDateTime.of(2024, 1, 1, 12, 0),
                updatedAt = LocalDateTime.of(2024, 1, 2, 14, 30),
                images = listOf(
                    FeedImageResult(
                        id = 2L,
                        url = "https://example.com/new-image.jpg",
                        width = 1920,
                        height = 1080
                    )
                ),
                tags = listOf(
                    TagResult(title = "수정된태그", isContest = false)
                ),
                likeCount = 25,
                isLiked = true,
                commentCount = 10
            )

            `when`(updateFeedUseCase.execute(any(), any())).thenReturn(feedDetailResult)

            val requestJson = """{
                "title": "수정된 피드 제목",
                "content": "수정된 피드 내용입니다.",
                "boardId": null,
                "tags": ["수정된태그"],
                "deleteImageIds": [1]
            }"""

            val documentFilter = document("feed/update", 200)
                .request(request().applyConfig(apiConfig))
                .response(
                    response()
                        .responseBodyField(
                            fieldWithPath("message").type(JsonFieldType.STRING).description("응답 메시지"),
                            fieldWithPath("data.id").type(JsonFieldType.NUMBER).description("피드 ID"),
                            fieldWithPath("data.author").type(JsonFieldType.OBJECT)
                                .description("작성자 정보 (요청한 회원 본인)"),
                            fieldWithPath("data.author.memberId").type(JsonFieldType.STRING)
                                .description("작성자 아이디 (사용자가 설정한 문자열 memberId, 영문·숫자 최대 16자. 내부 PK 아님)"),
                            fieldWithPath("data.author.nickname").type(JsonFieldType.STRING).description("작성자 닉네임"),
                            fieldWithPath("data.author.profileImage").type(JsonFieldType.STRING)
                                .description("작성자 프로필 이미지 URL (null 아님. 프로필 이미지가 없으면 빈 문자열이므로 클라이언트 기본 이미지 사용)"),
                            fieldWithPath("data.author.role").type(JsonFieldType.OBJECT)
                                .description("작성자의 대표 칭호 (대표 칭호를 설정하지 않았으면 null)").optional(),
                            fieldWithPath("data.author.role.id").type(JsonFieldType.NUMBER).description("칭호 ID"),
                            fieldWithPath("data.author.role.name").type(JsonFieldType.STRING).description("칭호 이름"),
                            fieldWithPath("data.author.role.description").type(JsonFieldType.STRING)
                                .description("칭호 설명 (설명이 없는 칭호면 null)").optional(),
                            fieldWithPath("data.boardId").type(JsonFieldType.NUMBER).description("게시판 ID"),
                            fieldWithPath("data.boardTitle").type(JsonFieldType.STRING).description("게시판 이름"),
                            fieldWithPath("data.title").type(JsonFieldType.STRING).description("피드 제목"),
                            fieldWithPath("data.content").type(JsonFieldType.STRING).description("피드 내용"),
                            fieldWithPath("data.images").type(JsonFieldType.ARRAY)
                                .description("수정 후 남은 이미지와 새로 추가된 이미지 목록 (이미지가 없으면 빈 배열)"),
                            fieldWithPath("data.images[].id").type(JsonFieldType.NUMBER).description("이미지 ID"),
                            fieldWithPath("data.images[].url").type(JsonFieldType.STRING).description("이미지 URL"),
                            fieldWithPath("data.images[].width").type(JsonFieldType.NUMBER)
                                .description("이미지 가로 크기 (px)"),
                            fieldWithPath("data.images[].height").type(JsonFieldType.NUMBER)
                                .description("이미지 세로 크기 (px)"),
                            fieldWithPath("data.tags").type(JsonFieldType.ARRAY)
                                .description("수정 후 피드 태그 목록 (태그가 없으면 빈 배열)"),
                            fieldWithPath("data.tags[].title").type(JsonFieldType.STRING).description("태그 제목"),
                            fieldWithPath("data.tags[].isContest").type(JsonFieldType.BOOLEAN)
                                .description(
                                    "콘테스트 태그 여부 (true: 태그 제목이 관리자가 공개한 어떤 콘테스트의 태그와 정확히 일치함. " +
                                        "진행 중·마감·수상자 선정 완료 등 콘테스트 상태와 관계없이 판단하며 " +
                                        "이 피드가 해당 콘테스트에 참여했는지를 뜻하지 않음. " +
                                        "비공개·테스터만 콘테스트는 테스터에게도 false, false: 일반 태그)"
                                ),
                            fieldWithPath("data.likeCount").type(JsonFieldType.NUMBER).description("좋아요 수"),
                            fieldWithPath("data.commentCount").type(JsonFieldType.NUMBER)
                                .description(
                                    "댓글 수 (대댓글과 탈퇴한 회원의 댓글도 포함. 요청한 회원이 차단했거나 " +
                                        "요청한 회원을 차단한 회원의 댓글·답글과 그 댓글에 달린 답글은 빼고 셈)"
                                ),
                            fieldWithPath("data.isLiked").type(JsonFieldType.BOOLEAN)
                                .description("요청한 회원의 좋아요 여부"),
                            fieldWithPath("data.createdAt").type(JsonFieldType.STRING)
                                .description("작성 일시 (KST, ISO-8601)"),
                            fieldWithPath("data.updatedAt").type(JsonFieldType.STRING)
                                .description(
                                    "수정 일시 (KST, ISO-8601). 제목·내용이 바뀐 경우 이번 수정이 반영되기 전 값이며 " +
                                        "(첫 수정이면 createdAt과 같음), 저장된 수정 시각은 피드 상세 조회로 확인"
                                )
                        )
                )
                .build()

            mockMvc.perform(
                MockMvcRequestBuilders.multipart(HttpMethod.PATCH, "/api/v1/feeds/{feedId}", feedId)
                    .file(MockMultipartFile("request", "file", "application/json", requestJson.toByteArray()))
                    .file(MockMultipartFile("images", "new-image.jpg", "image/jpeg", "image data".toByteArray()))
                    .header(HttpHeaders.AUTHORIZATION, AUTHORIZATION_VALUE)
            )
                .andDo(documentFilter)
                .andExpect(status().`is`(200))
        }

        @Test
        fun `피드를 찾을 수 없음`() {
            val feedId = 999L

            `when`(updateFeedUseCase.execute(any(), any()))
                .thenThrow(FeedException(FeedErrorCode.FEED_NOT_FOUND))

            val requestJson = """{
                "title": "수정된 제목",
                "content": null,
                "boardId": null,
                "tags": null,
                "deleteImageIds": []
            }"""

            val documentFilter = document("feed/update", "FEED_NOT_FOUND")
                .request(request().applyConfig(apiConfig))
                .response(RestDocumentationResponse.ERROR_RESPONSE)
                .build()

            mockMvc.perform(
                MockMvcRequestBuilders.multipart(HttpMethod.PATCH, "/api/v1/feeds/{feedId}", feedId)
                    .file(MockMultipartFile("request", "file", "application/json", requestJson.toByteArray()))
                    .header(HttpHeaders.AUTHORIZATION, AUTHORIZATION_VALUE)
            )
                .andDo(documentFilter)
                .andExpect(status().`is`(404))
        }

        @Test
        fun `권한 없음`() {
            val feedId = 1L

            `when`(updateFeedUseCase.execute(any(), any()))
                .thenThrow(FeedException(FeedErrorCode.FEED_FORBIDDEN_ACCESS))

            val requestJson = """{
                "title": "수정된 제목",
                "content": null,
                "boardId": null,
                "tags": null,
                "deleteImageIds": []
            }"""

            val documentFilter = document("feed/update", "FEED_FORBIDDEN_ACCESS")
                .request(request().applyConfig(apiConfig))
                .response(RestDocumentationResponse.ERROR_RESPONSE)
                .build()

            mockMvc.perform(
                MockMvcRequestBuilders.multipart(HttpMethod.PATCH, "/api/v1/feeds/{feedId}", feedId)
                    .file(MockMultipartFile("request", "file", "application/json", requestJson.toByteArray()))
                    .header(HttpHeaders.AUTHORIZATION, AUTHORIZATION_VALUE)
            )
                .andDo(documentFilter)
                .andExpect(status().`is`(403))
        }

        @Test
        fun `이미지 개수 초과`() {
            val feedId = 1L

            `when`(updateFeedUseCase.execute(any(), any()))
                .thenThrow(FeedException(FeedErrorCode.FEED_IMAGE_LIMIT_EXCEEDED))

            val requestJson = """{
                "title": null,
                "content": null,
                "boardId": null,
                "tags": null,
                "deleteImageIds": []
            }"""

            val documentFilter = document("feed/update", "FEED_IMAGE_LIMIT_EXCEEDED")
                .request(request().applyConfig(apiConfig))
                .response(RestDocumentationResponse.ERROR_RESPONSE)
                .build()

            mockMvc.perform(
                MockMvcRequestBuilders.multipart(HttpMethod.PATCH, "/api/v1/feeds/{feedId}", feedId)
                    .file(MockMultipartFile("request", "file", "application/json", requestJson.toByteArray()))
                    .header(HttpHeaders.AUTHORIZATION, AUTHORIZATION_VALUE)
            )
                .andDo(documentFilter)
                .andExpect(status().`is`(400))
        }

        @Test
        fun `삭제할 이미지를 찾을 수 없음`() {
            val feedId = 1L

            `when`(updateFeedUseCase.execute(any(), any()))
                .thenThrow(FeedException(FeedErrorCode.FEED_IMAGE_NOT_FOUND))

            val requestJson = """{
                "title": null,
                "content": null,
                "boardId": null,
                "tags": null,
                "deleteImageIds": [999]
            }"""

            val documentFilter = document("feed/update", "FEED_IMAGE_NOT_FOUND")
                .request(request().applyConfig(apiConfig))
                .response(RestDocumentationResponse.ERROR_RESPONSE)
                .build()

            mockMvc.perform(
                MockMvcRequestBuilders.multipart(HttpMethod.PATCH, "/api/v1/feeds/{feedId}", feedId)
                    .file(MockMultipartFile("request", "file", "application/json", requestJson.toByteArray()))
                    .header(HttpHeaders.AUTHORIZATION, AUTHORIZATION_VALUE)
            )
                .andDo(documentFilter)
                .andExpect(status().`is`(400))
        }

        @Test
        fun `태그 길이 초과`() {
            val feedId = 1L

            `when`(updateFeedUseCase.execute(any(), any()))
                .thenThrow(FeedException(FeedErrorCode.TAG_TITLE_TOO_LONG))

            val requestJson = """{
                "title": null,
                "content": null,
                "boardId": null,
                "tags": ["${"가".repeat(21)}"],
                "deleteImageIds": []
            }"""

            val documentFilter = document("feed/update", "TAG_TITLE_TOO_LONG")
                .request(request().applyConfig(apiConfig))
                .response(RestDocumentationResponse.ERROR_RESPONSE)
                .build()

            mockMvc.perform(
                MockMvcRequestBuilders.multipart(HttpMethod.PATCH, "/api/v1/feeds/{feedId}", feedId)
                    .file(MockMultipartFile("request", "file", "application/json", requestJson.toByteArray()))
                    .header(HttpHeaders.AUTHORIZATION, AUTHORIZATION_VALUE)
            )
                .andDo(documentFilter)
                .andExpect(status().`is`(400))
        }

        @Test
        fun `태그 형식 오류`() {
            val feedId = 1L

            `when`(updateFeedUseCase.execute(any(), any()))
                .thenThrow(FeedException(FeedErrorCode.TAG_INVALID_FORMAT))

            val requestJson = """{
                "title": null,
                "content": null,
                "boardId": null,
                "tags": ["태그@#$"],
                "deleteImageIds": []
            }"""

            val documentFilter = document("feed/update", "TAG_INVALID_FORMAT")
                .request(request().applyConfig(apiConfig))
                .response(RestDocumentationResponse.ERROR_RESPONSE)
                .build()

            mockMvc.perform(
                MockMvcRequestBuilders.multipart(HttpMethod.PATCH, "/api/v1/feeds/{feedId}", feedId)
                    .file(MockMultipartFile("request", "file", "application/json", requestJson.toByteArray()))
                    .header(HttpHeaders.AUTHORIZATION, AUTHORIZATION_VALUE)
            )
                .andDo(documentFilter)
                .andExpect(status().`is`(400))
        }

        @Test
        fun `빈 이미지 파일`() {
            val feedId = 1L

            `when`(updateFeedUseCase.execute(any(), any()))
                .thenThrow(ImageException(ImageErrorCode.IMAGE_FILE_EMPTY))

            val requestJson = """{
                "title": null,
                "content": null,
                "boardId": null,
                "tags": null,
                "deleteImageIds": []
            }"""

            val documentFilter = document("feed/update", "IMAGE_FILE_EMPTY")
                .request(request().applyConfig(apiConfig))
                .response(RestDocumentationResponse.ERROR_RESPONSE)
                .build()

            mockMvc.perform(
                MockMvcRequestBuilders.multipart(HttpMethod.PATCH, "/api/v1/feeds/{feedId}", feedId)
                    .file(MockMultipartFile("request", "file", "application/json", requestJson.toByteArray()))
                    .file(MockMultipartFile("images", "empty.jpg", "image/jpeg", ByteArray(0)))
                    .header(HttpHeaders.AUTHORIZATION, AUTHORIZATION_VALUE)
            )
                .andDo(documentFilter)
                .andExpect(status().`is`(400))
        }

        @Test
        fun `허용되지 않은 이미지 확장자`() {
            val feedId = 1L

            `when`(updateFeedUseCase.execute(any(), any()))
                .thenThrow(ImageException(ImageErrorCode.IMAGE_INVALID_FORMAT))

            val requestJson = """{
                "title": null,
                "content": null,
                "boardId": null,
                "tags": null,
                "deleteImageIds": []
            }"""

            val documentFilter = document("feed/update", "IMAGE_INVALID_FORMAT")
                .request(request().applyConfig(apiConfig))
                .response(RestDocumentationResponse.ERROR_RESPONSE)
                .build()

            mockMvc.perform(
                MockMvcRequestBuilders.multipart(HttpMethod.PATCH, "/api/v1/feeds/{feedId}", feedId)
                    .file(MockMultipartFile("request", "file", "application/json", requestJson.toByteArray()))
                    .file(MockMultipartFile("images", "image.bmp", "image/bmp", "image data".toByteArray()))
                    .header(HttpHeaders.AUTHORIZATION, AUTHORIZATION_VALUE)
            )
                .andDo(documentFilter)
                .andExpect(status().`is`(400))
        }

        @Test
        fun `읽을 수 없는 이미지`() {
            val feedId = 1L

            `when`(updateFeedUseCase.execute(any(), any()))
                .thenThrow(ImageException(ImageErrorCode.IMAGE_UNREADABLE))

            val requestJson = """{
                "title": null,
                "content": null,
                "boardId": null,
                "tags": null,
                "deleteImageIds": []
            }"""

            val documentFilter = document("feed/update", "IMAGE_UNREADABLE")
                .request(request().applyConfig(apiConfig))
                .response(RestDocumentationResponse.ERROR_RESPONSE)
                .build()

            mockMvc.perform(
                MockMvcRequestBuilders.multipart(HttpMethod.PATCH, "/api/v1/feeds/{feedId}", feedId)
                    .file(MockMultipartFile("request", "file", "application/json", requestJson.toByteArray()))
                    .file(MockMultipartFile("images", "image.webp", "image/webp", "image data".toByteArray()))
                    .header(HttpHeaders.AUTHORIZATION, AUTHORIZATION_VALUE)
            )
                .andDo(documentFilter)
                .andExpect(status().`is`(400))
        }
    }

    @Nested
    @DisplayName("피드 삭제")
    inner class DeleteFeed {

        private val apiConfig = ApiRequestConfig(
            pathParameters = listOf(
                parameterWithName("feedId").description("삭제할 피드의 ID")
            ),
            headerDescriptors = AUTH_HEADER_DESCRIPTOR
        )

        @Test
        fun `성공`() {
            val feedId = 1L

            val documentFilter = document("feed/delete", 200)
                .request(request().applyConfig(apiConfig))
                .response(
                    response()
                        .responseBodyField(
                            fieldWithPath("message").type(JsonFieldType.STRING).description("응답 메시지"),
                            fieldWithPath("data").type(JsonFieldType.OBJECT).description("응답 데이터 (빈 객체)")
                        )
                )
                .build()

            mockMvc.perform(
                delete("/api/v1/feeds/{feedId}", feedId)
                    .header(HttpHeaders.AUTHORIZATION, AUTHORIZATION_VALUE)
                    .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
            )
                .andDo(documentFilter)
                .andExpect(status().`is`(200))
        }

        @Test
        fun `피드를 찾을 수 없음`() {
            val feedId = 999L

            `when`(deleteFeedUseCase.execute(any(), any()))
                .thenThrow(FeedException(FeedErrorCode.FEED_NOT_FOUND))

            val documentFilter = document("feed/delete", "FEED_NOT_FOUND")
                .request(request().applyConfig(apiConfig))
                .response(RestDocumentationResponse.ERROR_RESPONSE)
                .build()

            mockMvc.perform(
                delete("/api/v1/feeds/{feedId}", feedId)
                    .header(HttpHeaders.AUTHORIZATION, AUTHORIZATION_VALUE)
                    .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
            )
                .andDo(documentFilter)
                .andExpect(status().`is`(404))
        }

        @Test
        fun `권한 없음`() {
            val feedId = 1L

            `when`(deleteFeedUseCase.execute(any(), any()))
                .thenThrow(FeedException(FeedErrorCode.FEED_FORBIDDEN_ACCESS))

            val documentFilter = document("feed/delete", "FEED_FORBIDDEN_ACCESS")
                .request(request().applyConfig(apiConfig))
                .response(RestDocumentationResponse.ERROR_RESPONSE)
                .build()

            mockMvc.perform(
                delete("/api/v1/feeds/{feedId}", feedId)
                    .header(HttpHeaders.AUTHORIZATION, AUTHORIZATION_VALUE)
                    .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
            )
                .andDo(documentFilter)
                .andExpect(status().`is`(403))
        }
    }
}
