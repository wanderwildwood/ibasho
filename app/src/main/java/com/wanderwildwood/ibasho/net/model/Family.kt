package com.wanderwildwood.ibasho.net.model

import androidx.annotation.Keep
import com.google.gson.annotations.SerializedName

// Family sharing on the server (ibasho-server backend/family.go). See docs/PLAN-family.md.

@Keep
data class IdentityBody(
    @SerializedName("publicKey64") val publicKey64: String,
    @SerializedName("encPrivateKey64") val encPrivateKey64: String,
)

@Keep
data class FamilyMe(
    @SerializedName("username") val username: String,
    @SerializedName("paused") val paused: Boolean,
    /** The switch that lets others ask this phone for a fresh place; null from an older server. */
    @SerializedName("askingAllowed") val askingAllowed: Boolean?,
    /** Whether the server holds a push address for this account (without one nobody can ask). */
    @SerializedName("hasPush") val hasPush: Boolean?,
)

@Keep
data class FamilyPersonBody(
    @SerializedName("username") val username: String,
    @SerializedName("publicKey64") val publicKey64: String?,
    @SerializedName("paused") val paused: Boolean,
    /** True only when asking would wake that phone; null from an older server. */
    @SerializedName("canAsk") val canAsk: Boolean?,
    /** can, no_push, asking_off, paused or not_shared, as seen by this account. */
    @SerializedName("askState") val askState: String?,
)

@Keep
data class FamilyResponse(
    @SerializedName("me") val me: FamilyMe,
    @SerializedName("people") val people: List<FamilyPersonBody>?,
)

@Keep
data class PauseBody(
    @SerializedName("paused") val paused: Boolean,
)

@Keep
data class SealedPut(
    @SerializedName("viewer") val viewer: String,
    @SerializedName("unixMillis") val unixMillis: Long,
    @SerializedName("ciphertext64") val ciphertext64: String,
)

@Keep
data class SealedPutRequest(
    @SerializedName("items") val items: List<SealedPut>,
    /** Everyone this phone shares with now; the server drops copies for anyone else. */
    @SerializedName("audience") val audience: List<String>,
)

@Keep
data class SealedGet(
    @SerializedName("owner") val owner: String,
    @SerializedName("unixMillis") val unixMillis: Long,
    @SerializedName("ciphertext64") val ciphertext64: String,
)

@Keep
data class SealedGetResponse(
    @SerializedName("items") val items: List<SealedGet>?,
)

// "Where are you now?": asking someone's phone for a fresh place (ibasho-server family-ask).

@Keep
data class AskBody(
    @SerializedName("target") val target: String,
)

/** Every answer to an ask, the refusals included (they come as the error body). */
@Keep
data class AskResult(
    @SerializedName("result") val result: String?,
    @SerializedName("retryAfterSeconds") val retryAfterSeconds: Int?,
    @SerializedName("expiresInSeconds") val expiresInSeconds: Int?,
)

@Keep
data class AskItem(
    @SerializedName("id") val id: Long,
    @SerializedName("asker") val asker: String,
    @SerializedName("unixMillis") val unixMillis: Long,
)

@Keep
data class AsksResponse(
    @SerializedName("asks") val asks: List<AskItem>?,
)

@Keep
data class AckBody(
    @SerializedName("ids") val ids: List<Long>,
)

@Keep
data class AckResponse(
    @SerializedName("acked") val acked: Int,
)

@Keep
data class AskingBody(
    @SerializedName("allowed") val allowed: Boolean,
)
