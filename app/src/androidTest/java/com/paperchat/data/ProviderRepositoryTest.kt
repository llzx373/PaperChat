package com.paperchat.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.paperchat.data.settings.SecretStore
import com.paperchat.data.settings.SettingsStore
import com.paperchat.network.ProviderProtocol
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProviderRepositoryTest {
    private lateinit var database: PaperChatDatabase
    private lateinit var secrets: SecretStore
    private lateinit var repository: ProviderRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("paperchat_settings", Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences("paperchat_secrets", Context.MODE_PRIVATE)
            .edit().clear().commit()
        database = Room.inMemoryDatabaseBuilder(context, PaperChatDatabase::class.java).build()
        secrets = SecretStore(context)
        repository = ProviderRepository(
            database.providerDao(),
            database,
            secrets,
            SettingsStore(context, secrets),
        )
        runBlocking { repository.seedIfNeeded("", "") }
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun updateRejectsBlankAndDuplicateNames() = runBlocking {
        val locked = database.providerDao().getLockedProvider()!!
        val created = repository.createProvider(
            name = "Other",
            protocol = ProviderProtocol.OPENAI,
            baseUrl = "https://example.com/v1",
            apiKey = "",
        ) as CreateProviderResult.Success

        assertThat(repository.updateProvider(locked.copy(name = ""))).contains("名称")
        assertThat(repository.updateProvider(locked.copy(name = "Other")))
            .isEqualTo("已存在同名供应商")
        assertThat(database.providerDao().getProvider(created.provider.id)?.name)
            .isEqualTo("Other")
    }

    @Test
    fun unavailableModelCannotBeResurrectedAsDefault() = runBlocking {
        val provider = database.providerDao().getLockedProvider()!!
        val model = database.providerDao().getDefaultModel(provider.id)!!
        repository.updateModel(model.copy(available = false))

        repository.setModelDefault(provider.id, model.id)

        assertThat(database.providerDao().getModel(model.id)?.available).isFalse()
    }

    @Test
    fun lockedProviderProtocolCannotBeChanged() = runBlocking {
        val locked = database.providerDao().getLockedProvider()!!
        val error = repository.updateProvider(
            locked.copy(protocol = ProviderProtocol.OPENAI.id),
        )

        assertThat(error).contains("Responses")
        assertThat(database.providerDao().getProvider(locked.id)?.protocol)
            .isEqualTo(ProviderProtocol.OPENAI_RESPONSES.id)
    }

    @Test
    fun secretStoreRoundTripsAndRemovesValues() {
        secrets.put("test", "secret-value")
        assertThat(secrets.get("test")).isEqualTo("secret-value")

        secrets.remove("test")
        assertThat(secrets.get("test")).isNull()
    }
}
