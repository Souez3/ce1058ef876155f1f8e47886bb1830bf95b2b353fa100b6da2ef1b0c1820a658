package com.example.darkstore.presentation.dto.mappers

import com.example.darkstore.application.services.ProductPatch
import com.example.darkstore.dataAccess.models.Product
import com.example.darkstore.presentation.dto.objects.product.ProductCreateRequest
import com.example.darkstore.presentation.dto.objects.product.ProductResponse
import com.example.darkstore.presentation.dto.objects.product.ProductUpdateRequest

fun ProductCreateRequest.toEntity(): Product =
    Product(
        name = name,
        price = price,
        category = category,
        description = description,
        pictureUrl = pictureUrl,
        subCategory = subCategory,
    )

fun ProductUpdateRequest.toPatch(): ProductPatch =
    ProductPatch(
        name = name,
        description = description,
        pictureUrl = pictureUrl,
        price = price,
        category = category,
        subCategory = subCategory,
    )

fun Product.toResponse(): ProductResponse =
    ProductResponse(
        id = requireNotNull(id) { "Product is not persisted" },
        name = name,
        description = description,
        pictureUrl = pictureUrl,
        price = price,
        category = category,
        subCategory = subCategory,
        createdAt = createdAt,
        updatedAt = updatedAt,
    )
