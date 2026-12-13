package app.daybook.server

import app.daybook.sync.Session
import app.daybook.sync.SyncLimits
import java.security.MessageDigest
import java.security.SecureRandom
import java.sql.SQLException
import java.time.Duration
import java.util.Base64
import java.util.UUID
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.sql.DataSource

/** A request the client should change rather than retry. [status] is the HTTP status. */
class ApiException(val status: Int, message: String) : RuntimeException(message)

data class AuthenticatedUser(val userId: UUID, val tokenHash: ByteArray)

/**
 * Accounts and sessions. Passwords are stored as PBKDF2-HMAC-SHA256 hashes with a
 * per-user salt; session tokens are random 256-bit values, stored only as SHA-256
 * hashes, so a leaked database holds no usable token. Sessions slide: each use (at most
 * hourly) pushes the expiry out again, so a device in daily use stays signed in.
 */
class Accounts(
    private val db: DataSource,
    private val sessionLifetime: Duration = Duration.ofDays(90),
    private val iterations: Int = 210_000,
) {
    private val random = SecureRandom()

    fun register(email: String, password: String, deviceName: String?): Session {
        val normalized = normalizeEmail(email)
        if (password.length < SyncLimits.MinPasswordLength) throw ApiException(400, "Passwords need at least ${SyncLimits.MinPasswordLength} characters.")
        if (password.length > SyncLimits.MaxPasswordLength) throw ApiException(400, "Passwords can be at most ${SyncLimits.MaxPasswordLength} characters.")
        val salt = ByteArray(16).also(random::nextBytes)
        val hash = hash(password, salt, iterations)
        val id = UUID.randomUUID()
        return try {
            db.transaction { c ->
                c.update(
                    "INSERT INTO users(id, email, password_hash, password_salt, password_iterations) VALUES (?, ?, ?, ?, ?)",
                    id, normalized, hash, salt, iterations,
                )
                newSession(c, id, normalized, deviceName)
            }
        } catch (e: SQLException) {
            if (e.sqlState == "23505") throw ApiException(409, "An account with that email already exists.")
            throw e
        }
    }

    fun login(email: String, password: String, deviceName: String?): Session = db.transaction { c ->
        val normalized = normalizeEmail(email)
        if (password.length > SyncLimits.MaxPasswordLength) throw ApiException(401, "Wrong email or password.")
        val user = c.queryOne("SELECT id, password_hash, password_salt, password_iterations FROM users WHERE email = ?", normalized) {
            Triple(it.getObject(1, UUID::class.java), it.getBytes(2), it.getBytes(3) to it.getInt(4))
        }
        // Hash even for an unknown email, so timing doesn't reveal which emails exist.
        val (salt, rounds) = user?.third ?: (ByteArray(16) to iterations)
        val candidate = hash(password, salt, rounds)
        if (user == null || !MessageDigest.isEqual(candidate, user.second)) throw ApiException(401, "Wrong email or password.")
        newSession(c, user.first, normalized, deviceName)
    }

    /** The session behind [token], if it exists and hasn't expired. */
    fun authenticate(token: String): AuthenticatedUser? = db.transaction { c ->
        val tokenHash = sha256(token)
        val userId = c.queryOne("SELECT user_id FROM sessions WHERE token_hash = ? AND expires_at > now()", tokenHash) {
            it.getObject(1, UUID::class.java)
        } ?: return@transaction null
        c.update(
            "UPDATE sessions SET last_used_at = now(), expires_at = now() + make_interval(secs => ?) WHERE token_hash = ? AND last_used_at < now() - interval '1 hour'",
            sessionLifetime.seconds.toDouble(), tokenHash,
        )
        AuthenticatedUser(userId, tokenHash)
    }

    fun logout(user: AuthenticatedUser) = db.transaction { c -> c.update("DELETE FROM sessions WHERE token_hash = ?", user.tokenHash) }

    private fun newSession(c: java.sql.Connection, userId: UUID, email: String, deviceName: String?): Session {
        val token = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also(random::nextBytes))
        c.update(
            "INSERT INTO sessions(token_hash, user_id, device_name, expires_at) VALUES (?, ?, ?, now() + make_interval(secs => ?))",
            sha256(token), userId, deviceName?.take(100), sessionLifetime.seconds.toDouble(),
        )
        return Session(token, userId.toString(), email)
    }

    private fun normalizeEmail(email: String): String {
        val e = email.trim().lowercase()
        if (!Regex("""[^@\s]+@[^@\s]+\.[^@\s]+""").matches(e) || e.length > 254) throw ApiException(400, "That doesn't look like an email address.")
        return e
    }

    private fun hash(password: String, salt: ByteArray, rounds: Int): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(password.toCharArray(), salt, rounds, 256))
            .encoded

    private fun sha256(value: String): ByteArray = MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
}
