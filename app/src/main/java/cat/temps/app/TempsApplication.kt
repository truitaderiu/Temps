package cat.temps.app

import android.app.Application
import cat.temps.app.di.AppContainer

class TempsApplication : Application() {
    lateinit var appContainer: AppContainer
        private set

    val container: AppContainer
        get() = appContainer

    override fun onCreate() {
        super.onCreate()
        appContainer = AppContainer(context = applicationContext)
        appContainer.scheduleBackgroundSync()
    }
}
