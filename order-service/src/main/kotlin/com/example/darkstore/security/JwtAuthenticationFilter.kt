package com.example.darkstore.security

import com.example.darkstore.dataAccess.models.RoleEnum
import io.jsonwebtoken.JwtException
import io.jsonwebtoken.Jwts
import io.jsonwebtoken.io.Decoders
import io.jsonwebtoken.security.Keys
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.beans.factory.annotation.Value
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.stereotype.Component
import org.springframework.web.filter.OncePerRequestFilter
import java.util.UUID

@Component
class JwtAuthenticationFilter(
    @Value("\${app.security.jwt.secret}") base64Secret: String,
) : OncePerRequestFilter() {
    private val parser =
        Jwts
            .parser()
            .verifyWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(base64Secret)))
            .build()

    override fun shouldNotFilterAsyncDispatch(): Boolean = false

    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        filterChain: FilterChain,
    ) {
        val header = request.getHeader("Authorization")
        if (header != null && header.startsWith("Bearer ") && SecurityContextHolder.getContext().authentication == null) {
            val authentication =
                try {
                    val claims = parser.parseSignedClaims(header.removePrefix("Bearer ")).payload
                    val id = UUID.fromString(claims.subject)
                    requireNotNull(claims.expiration)
                    val role = RoleEnum.valueOf(requireNotNull(claims["role"] as? String))
                    UsernamePasswordAuthenticationToken(id, null, listOf(SimpleGrantedAuthority("ROLE_${role.name}")))
                } catch (_: JwtException) {
                    null
                } catch (_: IllegalArgumentException) {
                    null
                } catch (_: NullPointerException) {
                    null
                }
            if (authentication != null) {
                SecurityContextHolder.getContext().authentication = authentication
            }
        }
        filterChain.doFilter(request, response)
    }
}
