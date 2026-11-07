package com.paperchat

import android.app.Application

class PaperChatApp : Application() {
    val container: AppContainer by lazy { AppContainer(this) }
}
