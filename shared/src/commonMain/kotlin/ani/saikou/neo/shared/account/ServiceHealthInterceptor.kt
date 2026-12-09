package ani.saikou.neo.shared.account

import ani.saikou.neo.shared.catalogue.AniListError
import ani.saikou.neo.shared.catalogue.toAniListError
import com.apollographql.apollo.api.ApolloRequest
import com.apollographql.apollo.api.ApolloResponse
import com.apollographql.apollo.api.Error
import com.apollographql.apollo.api.Operation
import com.apollographql.apollo.exception.ApolloException
import com.apollographql.apollo.exception.JsonEncodingException
import com.apollographql.apollo.interceptor.ApolloInterceptor
import com.apollographql.apollo.interceptor.ApolloInterceptorChain
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.onEach

/**
 * Reports every AniList request's outcome to [health] (#787), whoever made it: the catalogue, the account calls and
 * waiting changes. Watching it from the client means no call can forget. [observe] hears each request's response
 * headers, for the request budget (#785).
 */
internal class ServiceHealthInterceptor(
    private val health: ServiceHealth,
    private val observe: (Map<String, String>) -> Unit = {},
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
