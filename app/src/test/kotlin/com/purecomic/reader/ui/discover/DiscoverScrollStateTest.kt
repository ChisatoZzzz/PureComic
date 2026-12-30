package com.purecomic.reader.ui.discover

import com.purecomic.core.domain.model.DiscoverPaginationMode
import com.purecomic.core.domain.model.EngineType
import com.purecomic.core.domain.model.SourceRule
import com.purecomic.core.domain.model.UserPreferences
import com.purecomic.core.domain.network.DomainHttpClient
import com.purecomic.core.domain.network.HttpRequest
import com.purecomic.core.domain.network.HttpResponse
import com.purecomic.core.domain.repository.PreferencesRepository
import com.purecomic.core.domain.repository.SourceRuleRepository
import com.purecomic.core.network.dns.CustomDns
import com.purecomic.core.ruleengine.registry.SourceRegistry
import com.purecomic.core.ruleengine.zscomic.crypto.SubscriptionDecryptor
import com.purecomic.core.ruleengine.zscomic.crypto.SubscriptionFetcher
import com.purecomic.reader.data.SourceRuntimeManager
import com.purecomic.reader.ui.cf.CloudflareChallengeCoordinator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DiscoverScrollStateTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun ruleJson(id: Int, name: String): String = """
        {
          "sourceId": $id,
          "sourceName": "$name",
          "baseUrl": "https://mock$id.example",
          "categoryList": "[{\"name\":\"最新\",\"categoryUrl\":\"/new/{{page}}\"},{\"name\":\"热门\",\"categoryUrl\":\"/hot/{{page}}\"}]",
          "categoryUrl": "@get:https://mock$id.example{{categoryUrl}}",
          "parseCategoryList": "@css:a.item",
          "parseCategoryTitle": "@css:@text",
          "parseCategoryCid": "@css:@href"
        }
    """.trimIndent()

    private fun createViewModel(): DiscoverViewModel {
        val rulesFlow = MutableStateFlow(
            listOf(
                SourceRule(
                    sourceId = "1",
                    engineType = EngineType.ZSCOMIC,
                    name = "MockA",
                    rawPayloadJson = ruleJson(1, "MockA"),
                    isEnabled = true,
                ),
                SourceRule(
                    sourceId = "2",
                    engineType = EngineType.ZSCOMIC,
                    name = "MockB",
                    rawPayloadJson = ruleJson(2, "MockB"),
                    isEnabled = true,
                ),
            ),
        )
        val ruleRepo = object : SourceRuleRepository {
            override fun observeAll(): Flow<List<SourceRule>> = rulesFlow
            override fun observeEnabled(): Flow<List<SourceRule>> = rulesFlow
            override suspend fun getById(sourceId: String): SourceRule? = rulesFlow.value.firstOrNull { it.sourceId == sourceId }
            override suspend fun upsertAll(rules: List<SourceRule>) { rulesFlow.value = rules }
            override suspend fun setEnabled(sourceId: String, enabled: Boolean) = Unit
            override suspend fun setCfAccelEnabled(sourceId: String, enabled: Boolean) = Unit
            override suspend fun updateLatency(sourceId: String, latencyMs: Long?) = Unit
            override suspend fun delete(sourceId: String) = Unit
        }
        val prefsFlow = MutableStateFlow(UserPreferences(discoverPaginationMode = DiscoverPaginationMode.INFINITE_SCROLL))
        val prefsRepo = object : PreferencesRepository {
            override val preferences: Flow<UserPreferences> = prefsFlow
            override suspend fun update(transform: (UserPreferences) -> UserPreferences) {
                prefsFlow.value = transform(prefsFlow.value)
            }
        }
        val httpClient = object : DomainHttpClient {
            override suspend fun execute(request: HttpRequest): HttpResponse {
                val pageSuffix = request.url.substringAfterLast("/")
                val body = """
                    <html><body>
                      <a class="item" href="/m/${request.url.hashCode()}_1_$pageSuffix">Comic 1-$pageSuffix</a>
                      <a class="item" href="/m/${request.url.hashCode()}_2_$pageSuffix">Comic 2-$pageSuffix</a>
                    </body></html>
                """.trimIndent()
                return HttpResponse(url = request.url, statusCode = 200, headers = emptyMap(), body = body)
            }
        }
        val decryptor = SubscriptionDecryptor()
        val runtimeManager = SourceRuntimeManager(
            sourceRuleRepository = ruleRepo,
            preferencesRepository = prefsRepo,
            sourceRegistry = SourceRegistry(),
            customDns = CustomDns(),
            httpClient = httpClient,
            decryptor = decryptor,
            fetcher = SubscriptionFetcher(httpClient, decryptor),
        )
        return DiscoverViewModel(
            sourceRuleRepository = ruleRepo,
            preferencesRepository = prefsRepo,
            runtimeManager = runtimeManager,
            cfCoordinator = CloudflareChallengeCoordinator(),
        )
    }

    @Test
    fun scrollPositionSurvivesReturnAndInfiniteAppendWhileExplicitSwitchesResetNonce() = runTest(testDispatcher) {
        val vm = createViewModel()
        advanceUntilIdle()

        // Initial load completes without spurious reset nonce.
        assertEquals(2, vm.uiState.value.items.size)
        assertEquals(0L, vm.uiState.value.scrollResetNonce)
        assertEquals(0L, vm.uiState.value.lastHandledResetNonce)

        // User scrolls down and opens a comic -> scroll anchor saved without bumping reset nonce.
        vm.onIntent(DiscoverUiIntent.SaveScrollPosition(index = 18, offset = 240))
        assertEquals(18, vm.savedScrollIndex)
        assertEquals(240, vm.savedScrollOffset)
        assertEquals(0L, vm.uiState.value.scrollResetNonce)

        // Infinite scroll LoadNextPage appends items without resetting scroll anchor or bumping reset nonce.
        vm.onIntent(DiscoverUiIntent.LoadNextPage)
        advanceUntilIdle()
        assertEquals(4, vm.uiState.value.items.size)
        assertEquals(18, vm.savedScrollIndex)
        assertEquals(240, vm.savedScrollOffset)
        assertEquals(0L, vm.uiState.value.scrollResetNonce)

        // Switching category explicitly resets scroll position and increments scrollResetNonce.
        vm.onIntent(DiscoverUiIntent.SelectCategory(1))
        advanceUntilIdle()
        assertEquals(0, vm.savedScrollIndex)
        assertEquals(0, vm.savedScrollOffset)
        val afterCategoryNonce = vm.uiState.value.scrollResetNonce
        assertTrue(afterCategoryNonce > 0L)

        // UI consumes the reset nonce; returning later from Detail sees nonce already handled.
        vm.onIntent(DiscoverUiIntent.MarkScrollResetHandled(afterCategoryNonce))
        assertEquals(afterCategoryNonce, vm.uiState.value.lastHandledResetNonce)
        vm.onIntent(DiscoverUiIntent.SaveScrollPosition(index = 12, offset = 90))
        assertEquals(12, vm.savedScrollIndex)
        assertEquals(90, vm.savedScrollOffset)
        assertEquals(vm.uiState.value.scrollResetNonce, vm.uiState.value.lastHandledResetNonce)

        // Switching source increments reset nonce again and clears saved scroll position.
        val secondSourceId = vm.uiState.value.sources.first { it.id != vm.uiState.value.selectedSourceId }.id
        vm.onIntent(DiscoverUiIntent.SelectSource(secondSourceId))
        advanceUntilIdle()
        assertEquals(0, vm.savedScrollIndex)
        assertEquals(0, vm.savedScrollOffset)
        assertTrue(vm.uiState.value.scrollResetNonce > afterCategoryNonce)

        // Paged mode next/prev increments reset nonce.
        val beforePagedNonce = vm.uiState.value.scrollResetNonce
        vm.onIntent(DiscoverUiIntent.TogglePaginationMode)
        advanceUntilIdle()
        vm.onIntent(DiscoverUiIntent.LoadNextPage)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.scrollResetNonce > beforePagedNonce)
    }
}
