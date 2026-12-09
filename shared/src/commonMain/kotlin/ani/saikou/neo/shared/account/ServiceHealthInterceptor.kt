package ani.saikou.neo.shared.account

import ani.saikou.neo.shared.catalogue.AniListError
import ani.saikou.neo.shared.catalogue.toAniListError
import com.apollographql.apollo.api.ApolloRequest
import com.apollographql.apollo.api.ApolloResponse
import com.apollographql.apollo.api.Error
import com.apollographql.apollo.api.Operation
import com.apollographql.apollo.api.http.HttpRequest
import com.apollographql.apollo.api.http.HttpResponse
import com.apollographql.apollo.exception.ApolloException
import com.apollographql.apollo.exception.JsonEncodingException
import com.apollographql.apollo.interceptor.ApolloInterceptor
import com.apollographql.apollo.interceptor.ApolloInterceptorChain
import com.apollographql.apollo.network.http.HttpInterceptor
import com.apollographql.apollo.network.http.HttpInterceptorChain
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.onEach
import kotlin.time.Duration.Companion.seconds

/**
 * Reports every AniList request's outcome to [health] (#787), whoever made it: the catalogue, the account calls and
 * waiting changes. Watching it from the client means no call can forget.
 */
internal class ServiceHealthInterceptor(
    private val health: ServiceHealth,
) : ApolloInterceptor {
    override fun <D : Operation.Data> intercept(
        request: ApolloRequest<D>,
        chain: ApolloInterceptorChain,
    ): Flow<ApolloResponse<D>> =
        chain.proceed(request).onEach { response ->
            val exception = response.exception
            val failure = exception?.let { it.toAniListError() to it.isNotJson() } ?: response.errors.serverError()?.let { it to false }
            if (failure == null) health.succeeded(Service.ANILIST) else health.failed(Service.ANILIST, failure.first, failure.second)
        }
}

/**
 * Counts each AniList request against [budget], and lets what AniList says about its limits in the response headers
 * adjust it (#785). A 429 blocks sending for the time it names.
 */
internal class BudgetInterceptor(
    private val budget: RequestBudget,
) : HttpInterceptor {
    override suspend fun intercept(
        request: HttpRequest,
        chain: HttpInterceptorChain,
    ): HttpResponse {
        budget.record()
        val response = chain.proceed(request)

        fun header(name: String) = response.headers.firstOrNull { it.name.equals(name, ignoreCase = true) }?.value
        budget.observe(header("X-RateLimit-Remaining")?.toIntOrNull())
        if (response.statusCode == TOO_MANY_REQUESTS) {
            budget.blockFor(header("Retry-After")?.toLongOrNull()?.seconds ?: DEFAULT_RETRY)
        }
        return response
    }
}

private const val TOO_MANY_REQUESTS = 429
private val DEFAULT_RETRY = 60.seconds

// AniList can answer 200 with its own error inside, and the status it puts there is the one that counts (#714).
private fun List<Error>?.serverError(): AniListError? {
    val status = this?.firstOrNull()?.nonStandardFields?.get("status")
    val code = (status as? Number)?.toInt() ?: status?.toString()?.toIntOrNull()
    return code?.let { AniListError.Http(it) }
}

// A page that isn't JSON at all, such as a maintenance or proxy page, means AniList itself wasn't reached.
internal fun ApolloException.isNotJson(): Boolean =
    generateSequence<Throwable>(this) {
        it.cause
    }.take(MAX_CAUSES).any { it is JsonEncodingException }

private const val MAX_CAUSES = 10
