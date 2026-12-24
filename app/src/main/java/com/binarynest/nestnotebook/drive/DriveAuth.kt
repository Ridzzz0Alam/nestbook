package com.binarynest.nestnotebook.drive

import android.accounts.Account
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Tasks
import java.io.IOException
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/** Access to Drive through the Google account on the phone. Nest never sees a password. All calls block. */
object DriveAuth {
    /** Only files that Nest itself put in Drive. */
    private const val SCOPE = "https://www.googleapis.com/auth/drive.file"

    sealed interface Answer {
        data class Token(val value: String) : Answer
        /** The person has to agree first, on the screen behind [screen]. */
        data class Ask(val screen: PendingIntent) : Answer
    }

    /** Without an [email], Google asks which account to use. */
    fun request(context: Context, email: String?): Answer {
        val request = AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(SCOPE)))
        if (email != null) request.setAccount(Account(email, "com.google"))
        return answer(wait(Identity.getAuthorizationClient(context).authorize(request.build())))
    }

    fun fromScreen(context: Context, data: Intent?): Answer = try {
        answer(Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data))
    } catch (e: ApiException) {
        throw readable(e)
    }

    /** Makes Google hand out a fresh token next time. */
    fun forget(context: Context, token: String) {
        wait(Identity.getAuthorizationClient(context).clearToken(ClearTokenRequest.builder().setToken(token).build()))
    }

    private fun answer(result: AuthorizationResult): Answer {
        result.pendingIntent?.takeIf { result.hasResolution() }?.let { return Answer.Ask(it) }
        val token = result.accessToken
        check(token != null && SCOPE in result.grantedScopes) { "Notewren needs your permission to save files in Google Drive." }
        return Answer.Token(token)
    }

    private fun <T> wait(task: com.google.android.gms.tasks.Task<T>): T = try {
        Tasks.await(task, 60, TimeUnit.SECONDS)
    } catch (e: ExecutionException) {
        throw (e.cause as? ApiException)?.let(::readable) ?: IOException(e)
    } catch (e: TimeoutException) {
        throw IOException(e)
    }

    private fun readable(e: ApiException): Exception = when (e.statusCode) {
        CommonStatusCodes.CANCELED -> IllegalStateException("Sign-in was cancelled.")
        CommonStatusCodes.NETWORK_ERROR, CommonStatusCodes.TIMEOUT -> IOException(e)
        CommonStatusCodes.DEVELOPER_ERROR -> IllegalStateException("Google doesn't recognise this version of Notewren yet. A change there can take a few hours.")
        else -> IllegalStateException("Google sign-in didn't work (${CommonStatusCodes.getStatusCodeString(e.statusCode)}).")
    }
}
