package com.tickethub.data.remote.dto

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/** common.yaml `Error`. */
@Serializable
data class ErrorDto(
    val code: String,
    val message: String,
    val details: JsonObject? = null,
)

/** common.yaml `PageMeta` + `items` (EventPage, TicketPage, ...). */
@Serializable
data class PageDto<T>(
    val items: List<T>,
    val page: Int,
    val pageSize: Int,
    val totalItems: Int,
    val totalPages: Int,
)
