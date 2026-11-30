package com.example.darkstore.contracts.security

import io.grpc.ClientInterceptor
import io.grpc.Metadata
import io.grpc.ServerCall
import io.grpc.ServerCallHandler
import io.grpc.ServerInterceptor
import io.grpc.Status
import io.grpc.stub.MetadataUtils
import java.security.MessageDigest

object InternalGrpcAuth {
    private val tokenKey = Metadata.Key.of("x-internal-token", Metadata.ASCII_STRING_MARSHALLER)

    private fun validate(token: String) {
        require(token.matches(Regex("[0-9a-f]{64}"))) {
            "GRPC_INTERNAL_TOKEN must contain 64 lowercase hexadecimal characters"
        }
    }

    fun clientInterceptor(token: String): ClientInterceptor {
        validate(token)
        val headers = Metadata()
        headers.put(tokenKey, token)
        return MetadataUtils.newAttachHeadersInterceptor(headers)
    }

    fun serverInterceptor(token: String): ServerInterceptor {
        validate(token)
        val expected = token.toByteArray(Charsets.US_ASCII)
        return object : ServerInterceptor {
            override fun <ReqT, RespT> interceptCall(
                call: ServerCall<ReqT, RespT>,
                headers: Metadata,
                next: ServerCallHandler<ReqT, RespT>,
            ): ServerCall.Listener<ReqT> {
                val supplied = headers.getAll(tokenKey)?.toList()?.singleOrNull()
                if (supplied == null || !MessageDigest.isEqual(expected, supplied.toByteArray(Charsets.US_ASCII))) {
                    call.close(Status.UNAUTHENTICATED.withDescription("Invalid service credentials"), Metadata())
                    return object : ServerCall.Listener<ReqT>() {}
                }
                return next.startCall(call, headers)
            }
        }
    }
}
