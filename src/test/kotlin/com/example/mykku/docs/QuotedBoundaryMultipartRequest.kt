package com.example.mykku.docs

import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.restdocs.operation.OperationRequest
import org.springframework.restdocs.operation.OperationRequestFactory
import org.springframework.restdocs.operation.preprocess.OperationPreprocessorAdapter

object QuotedBoundaryMultipartRequest : OperationPreprocessorAdapter() {

    private const val BOUNDARY = "mykkuRestDocsMultipartBoundary"
    private const val MULTIPART_CONTENT_TYPE = "multipart/form-data; boundary=\"$BOUNDARY\""

    override fun preprocess(request: OperationRequest): OperationRequest {
        if (request.parts.isEmpty()) {
            return request
        }
        check(isMockMvcMultipart(request)) {
            "MockMvc multipart 요청(Content-Type multipart/form-data, 본문 없음)만 따옴표 boundary 모양으로 적는다: " +
                "${request.headers.getFirst(HttpHeaders.CONTENT_TYPE)}, 본문 ${request.content.size}바이트"
        }
        val headers = contentTypeLast(request.headers)
        return OperationRequestFactory()
            .create(request.uri, request.method, request.content, headers, request.parts, request.cookies)
    }

    private fun isMockMvcMultipart(request: OperationRequest): Boolean =
        request.headers.getFirst(HttpHeaders.CONTENT_TYPE) == MediaType.MULTIPART_FORM_DATA_VALUE &&
            request.content.isEmpty()

    private fun contentTypeLast(original: HttpHeaders): HttpHeaders {
        val headers = HttpHeaders()
        original.forEach { name, values ->
            if (!name.equals(HttpHeaders.CONTENT_TYPE, ignoreCase = true)) headers.addAll(name, values)
        }
        headers.set(HttpHeaders.CONTENT_TYPE, MULTIPART_CONTENT_TYPE)
        return headers
    }
}
