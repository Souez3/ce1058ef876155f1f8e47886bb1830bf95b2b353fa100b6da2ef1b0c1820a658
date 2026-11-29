package com.example.darkstore.application.exceptions

import org.springframework.http.HttpStatus

class RemoteServiceException(
    val status: HttpStatus,
    message: String,
    cause: Throwable,
) : RuntimeException(message, cause)
