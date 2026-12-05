package com.wanderwildwood.ibasho.family

import java.net.URLDecoder
import java.net.URLEncoder
import java.security.SecureRandom

/**
 * The invite: one link that carries what a new phone needs to join a family server, so the
 * person joining types only their name (decided 2026-12-05: easiest possible setup).
 *
 * The link is `<server>/whereabouts/join#v=1&s=<server>&t=<token>&f=<inviter>`. Everything is
 * in the part after `#`, which a browser never sends, so a link opened in a browser does not put
 * the registration token in the server's request log. The same fragment also travels on
 * `ibasho://join#…`, for messaging apps or pages that hand the link on as a custom scheme.
 *
 * Pure Kotlin, so it is tested on the JVM.
 */
object InviteLink {

    const val PATH = "/whereabouts/join"
    const val SCHEME = "ibasho"
    const val HOST = "join"

    data class Invite(val server: String, val token: String, val from: String)

    /** The https link on the server's own address. */
    fun build(invite: Invite): String = invite.server.trimEnd('/') + PATH + "#" + fragment(invite)

    /** The same invite on the app's own scheme. */
    fun buildCustom(invite: Invite): String = "$SCHEME://$HOST#" + fragment(invite)

    private fun fragment(invite: Invite): String =
        "v=1&s=${enc(invite.server.trimEnd('/'))}&t=${enc(invite.token)}&f=${enc(invite.from)}"

    // Any https link to …/whereabouts/join#…, or ibasho://join#… (or with ?… instead of #…).
    // Stops at white space and at the quotes or brackets a message might put around a link.
    private val FIND = Regex(
        """(?:https://[^\s"'<>()]+?${Regex.escape(PATH)}|$SCHEME://$HOST/?)[#?][^\s"'<>()]+"""
    )

    /**
     * Finds an invite in [text]: the link alone, or a whole pasted message with the link in it.
     * Null when there is none, or when it lacks a usable https server address or token.
     */
    fun parse(text: String): Invite? {
        val link = FIND.find(text)?.value ?: return null
        val cut = link.indexOfFirst { it == '#' || it == '?' }
        if (cut < 0) return null
        val params = link.substring(cut + 1).split('&').mapNotNull { pair ->
            val eq = pair.indexOf('=')
            if (eq <= 0) null else pair.substring(0, eq) to dec(pair.substring(eq + 1))
        }.toMap()
        val server = params["s"]?.trim()?.trimEnd('/') ?: return null
        val token = params["t"]?.trim().orEmpty()
        if (!isHttpsAddress(server) || token.isEmpty()) return null
        return Invite(server, token, params["f"]?.trim().orEmpty())
    }

    /** An https address with a host, and nothing a message could hide in it. */
    fun isHttpsAddress(s: String): Boolean {
        if (!s.startsWith("https://")) return false
        val rest = s.removePrefix("https://")
        val host = rest.substringBefore('/').substringBefore(':')
        return host.isNotEmpty() && rest.none { it.isWhitespace() || it == '#' || it == '?' || it == '@' }
    }

    /** The host part of a server address, for plain text ("ibasho.example.org"). */
    fun hostOf(server: String): String = server.removePrefix("https://").substringBefore('/')

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
    private fun dec(s: String) = runCatching { URLDecoder.decode(s, "UTF-8") }.getOrDefault(s)

    // ----- the person's name and password -----

    /** The server's own limit for an account name (`^[-_a-zA-Z0-9]{1,64}$`). */
    const val NAME_MAX = 64

    /**
     * The account name for what the person typed, which the others see: spaces become "-",
     * accents are dropped ("Tomás" is "Tomas"), and anything else the server refuses is left
     * out. Null when nothing usable is left.
     */
    fun cleanName(raw: String): String? {
        val plain = java.text.Normalizer.normalize(raw.trim(), java.text.Normalizer.Form.NFD)
        val name = buildString {
            for (c in plain) {
                when {
                    c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '-' || c == '_' -> append(c)
                    c.isWhitespace() -> if (isNotEmpty() && last() != '-') append('-')
                }
            }
        }.trim('-')
        if (name.isEmpty() || name.length > NAME_MAX) return null
        return name
    }

    // No 0/O, 1/l/I, 5/S or 2/Z: the password may be read off an e-ink screen and typed elsewhere.
    private const val ALPHABET = "abcdefghjkmnpqrtuvwxy346789"

    /**
     * A strong password the phone makes and keeps itself: five groups of four, about 95 bits,
     * so it can be read off the screen and typed on a computer for the web map.
     */
    fun makePassword(random: SecureRandom = SecureRandom()): String =
        (1..5).joinToString("-") { (1..4).map { ALPHABET[random.nextInt(ALPHABET.length)] }.joinToString("") }
}
