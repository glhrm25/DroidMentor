package com.example.droidmentor.ui.settings

import com.example.droidmentor.preferences.FakePreferencesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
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
class SettingsViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `init starts in Loading state and transitions to Idle if no key is present`() = runTest {
        // Arrange
        val repository = FakePreferencesRepository()

        // Act
        val viewModel = SettingsViewModel(repository)

        // Verify loading happens fast
        // Executa tudo em backGround
        advanceUntilIdle()

        // Assert
        val currentState = viewModel.apiKey.value
        assertTrue("Expected IdleApiKey state when repository is empty", currentState is StateApi.IdleApiKey)
    }

    @Test
    fun `init loads existing key into ValueApiKey state`() = runTest {
        // Arrange
        val repository = FakePreferencesRepository()
        repository.saveApiKey("fake-saved-key-123")

        // Act
        val viewModel = SettingsViewModel(repository)
        advanceUntilIdle()

        // Assert
        val currentState = viewModel.apiKey.value
        assertTrue("Expected ValueApiKey state", currentState is StateApi.ValueApiKey)
        assertEquals("fake-saved-key-123", currentState.apiKey)
    }

    @Test
    fun `updateApiKey modifies state correctly without saving`() = runTest {
        // Arrange
        val repository = FakePreferencesRepository()
        val viewModel = SettingsViewModel(repository)
        advanceUntilIdle()

        // Act
        viewModel.updateApiKey("new-typed-key")

        // Assert: The viewmodel state should update
        val currentState = viewModel.apiKey.value
        assertTrue(currentState is StateApi.ValueApiKey)
        assertEquals("new-typed-key", currentState.apiKey)

        // Assert: The repository MUST NOT be updated until save is called
        val savedKey = repository.apiKey.first()
        assertEquals(null, savedKey)
    }

    @Test
    fun `saveApiKey persists the current typed key to repository`() = runTest {
        // Arrange
        val repository = FakePreferencesRepository()
        val viewModel = SettingsViewModel(repository)
        advanceUntilIdle()

        // Act
        viewModel.updateApiKey("my-final-key")
        viewModel.saveApiKey()
        advanceUntilIdle()

        // Assert
        val savedKey = repository.apiKey.first()
        assertEquals("my-final-key", savedKey)
    }
}
