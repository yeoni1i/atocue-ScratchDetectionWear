package com.example.scratchdetecter.network

import com.example.scratchdetecter.network.ScratchIngestRequest
import com.example.scratchdetecter.network.ScratchIngestResponse
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST

interface ScratchApi {

    @POST("v1/ingest/scratch-events")
    suspend fun uploadScratchEvents(
        @Header("X-User-Id") userId: Long,
        @Header("Idempotency-Key") idempotencyKey: String,
        @Header("X-Backfill") backfill: Boolean,
        @Body request: ScratchIngestRequest
    ): Response<ScratchIngestResponse>
}