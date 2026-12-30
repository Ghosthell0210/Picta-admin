package cu.picta.adminstudio

import android.app.Application
import android.content.Context
import cu.picta.adminstudio.core.network.PictaApiClient
import cu.picta.adminstudio.core.network.SessionStore

class PictaStudioApp : Application() {
    lateinit var sessionStore: SessionStore
        private set
    lateinit var apiClient: PictaApiClient
        private set

    override fun onCreate() {
        super.onCreate()
        sessionStore = SessionStore(this)
        apiClient = PictaApiClient(sessionStore)
    }

    companion object {
        fun from(context: Context): PictaStudioApp {
            return context.applicationContext as PictaStudioApp
        }
    }
}
