package com.klein.studentplanner.data.network

import com.google.gson.JsonElement
import com.google.gson.annotations.SerializedName
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path

internal const val REVISION_HEADER = "X-Last-Known-Revision"

internal data class StorageObjectDto(
    val id: String,
    val payload: JsonElement?,
    @SerializedName("created_at") val createdAt: Long?,
    @SerializedName("changed_at") val changedAt: Long?,
    @SerializedName("last_updated_by") val lastUpdatedBy: String?,
)

internal data class ObjectListResponse(
    val status: String?,
    val objects: List<StorageObjectDto?>?,
    val revision: Long?,
)

internal data class ObjectResponse(
    val status: String?,
    @SerializedName("object") val item: StorageObjectDto?,
    val revision: Long?,
)

internal data class ApiError(val errors: List<String>?)

internal interface TodoApi {
    @GET("objects")
    suspend fun list(): ObjectListResponse

    @GET("objects/{id}")
    suspend fun get(@Path("id") id: String): ObjectResponse

    @POST("objects")
    suspend fun create(@Header(REVISION_HEADER) revision: Long, @Body item: StorageObjectDto): ObjectResponse

    @PUT("objects/{id}")
    suspend fun update(
        @Path("id") id: String,
        @Header(REVISION_HEADER) revision: Long,
        @Body item: StorageObjectDto,
    ): ObjectResponse

    @DELETE("objects/{id}")
    suspend fun delete(@Path("id") id: String, @Header(REVISION_HEADER) revision: Long): ObjectResponse
}
