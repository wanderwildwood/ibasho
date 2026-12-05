package com.wanderwildwood.ibasho.net

import com.wanderwildwood.ibasho.net.model.AckBody
import com.wanderwildwood.ibasho.net.model.AckResponse
import com.wanderwildwood.ibasho.net.model.AskBody
import com.wanderwildwood.ibasho.net.model.AskResult
import com.wanderwildwood.ibasho.net.model.AskingBody
import com.wanderwildwood.ibasho.net.model.AsksResponse
import com.wanderwildwood.ibasho.net.model.DataRequestResponse
import com.wanderwildwood.ibasho.net.model.FamilyResponse
import com.wanderwildwood.ibasho.net.model.IdentityBody
import com.wanderwildwood.ibasho.net.model.LoginRequest
import com.wanderwildwood.ibasho.net.model.LoginResponse
import com.wanderwildwood.ibasho.net.model.MessagesResponse
import com.wanderwildwood.ibasho.net.model.PasswordRequest
import com.wanderwildwood.ibasho.net.model.PasswordResponse
import com.wanderwildwood.ibasho.net.model.PushUrlRequestResponse
import com.wanderwildwood.ibasho.net.model.RegisterRequest
import com.wanderwildwood.ibasho.net.model.RegisterResponse
import com.wanderwildwood.ibasho.net.model.PauseBody
import com.wanderwildwood.ibasho.net.model.SaltResponse
import com.wanderwildwood.ibasho.net.model.SealedGetResponse
import com.wanderwildwood.ibasho.net.model.SealedPutRequest
import retrofit2.Call
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path

interface FmdServerApiV2Service {

    /* ----- Account management ----- */

    @GET("account/{name}/salt")
    fun getSalt(@Path("name") username: String): Call<SaltResponse>

    @POST("account/login")
    fun login(@Body request: LoginRequest): Call<LoginResponse>

    @POST("account/register")
    fun register(@Body request: RegisterRequest): Call<RegisterResponse>

    @POST("account/logout")
    fun logout(): Call<Unit>

    @DELETE("account")
    fun deleteAccount(): Call<Unit>

    /* ----- Account settings ----- */

    @GET("account/push_url")
    fun getPushUrl(): Call<PushUrlRequestResponse>

    @POST("account/push_url")
    fun postPushUrl(@Body request: PushUrlRequestResponse): Call<Unit>

    @POST("account/password")
    fun postPassword(@Body request: PasswordRequest): Call<PasswordResponse>

    /* ----- Data ----- */

    @GET("data/{type}")
    fun getData(@Path("type") dataType: String): Call<DataRequestResponse>

    @POST("data/{type}")
    fun postData(
        @Path("type") dataType: String,
        @Body request: DataRequestResponse,
    ): Call<Unit>

    @DELETE("data/{type}/{id}")
    fun deleteData(
        @Path("type") dataType: String,
        @Path("id") id: String,
    ): Call<Unit>

    /* ----- Family sharing (see docs/PLAN-family.md) ----- */

    @GET("account/identity")
    fun getIdentity(): Call<IdentityBody>

    @POST("account/identity")
    fun postIdentity(@Body request: IdentityBody): Call<Unit>

    @GET("family")
    fun getFamily(): Call<FamilyResponse>

    @POST("family/pause")
    fun postFamilyPause(@Body request: PauseBody): Call<PauseBody>

    @GET("family/locations")
    fun getFamilyLocations(): Call<SealedGetResponse>

    @POST("family/locations")
    fun postFamilyLocations(@Body request: SealedPutRequest): Call<Unit>

    @POST("family/ask")
    fun postFamilyAsk(@Body request: AskBody): Call<AskResult>

    @GET("family/asks")
    fun getFamilyAsks(): Call<AsksResponse>

    @POST("family/asks/ack")
    fun postFamilyAsksAck(@Body request: AckBody): Call<AckResponse>

    @POST("family/asking")
    fun postFamilyAsking(@Body request: AskingBody): Call<AskingBody>

    /* ----- Server messages ----- */

    @GET("messages")
    fun getMessages(): Call<MessagesResponse>

    @DELETE("messages/{id}")
    fun deleteSingleMessage(
        @Path("id") uuid: String,
    ): Call<Unit>
}
