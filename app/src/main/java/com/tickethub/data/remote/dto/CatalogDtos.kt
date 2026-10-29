package com.tickethub.data.remote.dto

import com.tickethub.domain.model.EventCategory
import com.tickethub.domain.model.EventStatus
import kotlinx.serialization.Serializable

// catalog.yaml

@Serializable
data class VenueDto(val id: Long, val name: String, val address: String, val city: String)

@Serializable
data class EventDto(
    val id: Long,
    val organizerId: Long,
    val title: String,
    val description: String,
    val category: EventCategory,
    val startsAt: String,
    val status: EventStatus,
    val posterUrl: String? = null,
    val venue: VenueDto,
    val createdAt: String,
    val updatedAt: String,
)
