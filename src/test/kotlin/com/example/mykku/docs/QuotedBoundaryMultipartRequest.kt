package com.example.mykku.docs

import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.restdocs.operation.OperationRequest
import org.springframework.restdocs.operation.OperationRequestFactory
import org.springframework.restdocs.operation.preprocess.OperationPreprocessorAdapter

object QuotedBoundaryMultipartRequest : OperationPreprocessorAdapter() {

    private const val BOUNDARY = "mykkuRestDocsMultipartBoundary"
    private const val CONTENT_TYPE = "multipart/form-data; boundary=\"$BOUNDARY\""

    override fun preprocess(request: OperationRequest): OperationRequest {
        if (request.parts.isEmpty()) {
            return request
        }
        check(MediaType.MULTIPART_FORM_DATA.isCompatibleWith(request.headers.contentType)) {
            "multipart/form-data 요청만 따옴표 boundary 모양으로 적는다: ${request.headers.contentType}"
        }
        val headers = contentTypeLast(request.headers)
        return OperationRequestFactory()
            .create(request.uri, request.method, ByteArray(0), headers, request.parts, request.cookies)
    }

    private fun contentTypeLast(original: HttpHeaders): HttpHeaders {
        val headers = HttpHeaders()
        original.forEach { name, values ->
            if (!name.equals(HttpHeaders.CONTENT_TYPE, ignoreCase = true)) headers.addAll(name, values)
        }
        headers.set(HttpHeaders.CONTENT_TYPE, CONTENT_TYPE)
        return headers
    }
}
