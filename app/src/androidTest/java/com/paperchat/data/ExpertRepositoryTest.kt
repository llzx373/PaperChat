package com.paperchat.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.paperchat.data.settings.SecretStore
import com.paperchat.data.settings.SettingsStore
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ExpertRepositoryTest {
    private lateinit var context: Context
    private lateinit var database: PaperChatDatabase
    private lateinit var repository: ExpertRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("paperchat_settings", Context.MODE_PRIVATE)
            .edit().clear().commit()
        context.getSharedPreferences("paperchat_secrets", Context.MODE_PRIVATE)
            .edit().clear().commit()
        database = Room.inMemoryDatabaseBuilder(context, PaperChatDatabase::class.java).build()
        repository = ExpertRepository(
            dao = database.expertDao(),
            chatDao = database.chatDao(),
            database = database,
            settingsStore = SettingsStore(context, SecretStore(context)),
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun deletingExpertClearsConversationReferenceAndDefault() = runBlocking {
        val created = repository.create(
            ExpertDraft(
                name = "自定义专家",
                description = "",
                prompt = "你是测试专家。",
                rules = ExpertRule.DEFAULT_SET,
            ),
        )
        val expert = (created as ExpertResult.Success).expert
        database.chatDao().insertConversation(
            ConversationEntity(
                id = "conversation",
                title = "测试",
                createdAt = 1L,
                updatedAt = 1L,
                expertId = expert.id,
            ),
        )
        repository.setDefaultExpert(expert.id)
        assertThat(repository.defaultExpertId).isEqualTo(expert.id)

        repository.delete(expert.id)

        assertThat(database.chatDao().getConversation("conversation")?.expertId).isNull()
        assertThat(database.expertDao().getExpert(expert.id)).isNull()
        assertThat(repository.defaultExpertId).isEmpty()
    }

    @Test
    fun builtInExpertCannotBeUpdatedOrDeleted() = runBlocking {
        repository.seedBuiltIns()
        val builtIn = database.expertDao().getExpert("builtin-translator")
        assertThat(builtIn).isNotNull()

        val update = repository.update(
            builtIn!!.id,
            ExpertDraft("改名", "", "新提示词", ""),
        )
        val delete = repository.delete(builtIn.id)

        assertThat(update).isInstanceOf(ExpertResult.Error::class.java)
        assertThat(delete).isInstanceOf(ExpertResult.Error::class.java)
        assertThat(database.expertDao().getExpert(builtIn.id)?.name).isEqualTo("翻译")
    }

    @Test
    fun duplicateBuiltInCreatesEditableCustomCopy() = runBlocking {
        repository.seedBuiltIns()

        val result = repository.duplicate("builtin-coder")

        val copy = (result as ExpertResult.Success).expert
        assertThat(copy.builtIn).isFalse()
        assertThat(copy.prompt).isEqualTo(database.expertDao().getExpert("builtin-coder")?.prompt)
        assertThat(repository.update(copy.id, ExpertDraft("副本", "", "新提示词", "")))
            .isInstanceOf(ExpertResult.Success::class.java)
    }
}
