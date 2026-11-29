package com.example.darkstore.application.services

import com.example.darkstore.application.ports.OrderLookups
import com.example.darkstore.presentation.dto.objects.order.OrderItemsUpdateRequest
import com.example.darkstore.presentation.dto.objects.order.OrderResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.springframework.stereotype.Service
import java.util.UUID

@Service
class EditOrderUseCase(
    private val lookups: OrderLookups,
    private val edits: OrderEditService,
) {
    suspend fun edit(
        id: UUID,
        request: OrderItemsUpdateRequest,
    ): OrderResponse {
        val changes = request.items.orEmpty()
        require(changes.size in 1..500) { "Edit must contain 1 to 500 changes" }
        val ids =
            changes
                .filterNot { it.remove }
                .map {
                    require(it.quantity > 0) { "Quantity must be positive" }
                    requireNotNull(it.productId) { "productId is required" }
                }.distinct()
        val catalog = if (ids.isEmpty()) emptyMap() else lookups.getProducts(ids)
        return withContext(Dispatchers.IO) { edits.stage(id, changes, catalog) }
    }
}
