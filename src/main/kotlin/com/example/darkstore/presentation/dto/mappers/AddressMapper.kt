package com.example.darkstore.presentation.dto.mappers

import com.example.darkstore.dataAccess.models.DeliveryAddress
import com.example.darkstore.presentation.dto.objects.order.DeliveryAddressDto

// user = null: for guest account; skip intercom
fun DeliveryAddressDto.toEntity(): DeliveryAddress =
    DeliveryAddress(
        city = city,
        street = street,
        house = house,
        entrance = entrance,
        floor = floor,
        apartment = apartment,
    )

fun DeliveryAddress.toDto(): DeliveryAddressDto =
    DeliveryAddressDto(
        city = city,
        street = street,
        house = house,
        entrance = entrance,
        floor = floor,
        apartment = apartment,
        intercom = null,
    )
