package com.example.darkstore.presentation.grpc

import com.example.darkstore.contracts.security.InternalGrpcAuth
import io.grpc.Server
import io.grpc.netty.shaded.io.grpc.netty.NettyServerBuilder
import jakarta.annotation.PostConstruct
import jakarta.annotation.PreDestroy
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import java.net.InetSocketAddress
import java.util.concurrent.TimeUnit

@Component
class GrpcServer(
    private val endpoint: InventoryGrpcEndpoint,
    @param:Value("\${app.grpc.port}") private val configuredPort: Int,
    @param:Value("\${app.grpc.bind-address:127.0.0.1}") private val bindAddress: String,
    @param:Value("\${app.internal-grpc-token}") private val internalToken: String,
) {
    private lateinit var server: Server

    val port: Int
        get() = server.port

    @PostConstruct
    fun start() {
        server =
            NettyServerBuilder
                .forAddress(InetSocketAddress(bindAddress, configuredPort))
                .addService(endpoint)
                .intercept(InternalGrpcAuth.serverInterceptor(internalToken))
                .build()
                .start()
    }

    @PreDestroy
    fun stop() {
        if (!::server.isInitialized) return

        server.shutdown()

        try {
            if (!server.awaitTermination(20, TimeUnit.SECONDS)) {
                server.shutdownNow()
                server.awaitTermination(5, TimeUnit.SECONDS)
            }
        } catch (_: InterruptedException) {
            server.shutdownNow()
            Thread.currentThread().interrupt()
        }
    }
}
