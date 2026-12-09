package my.silentmode.pentana

import android.app.Application
import my.silentmode.pentana.core.AppContainer
import my.silentmode.pentana.core.push.Push

class App : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        Push.init(this)
        container = AppContainer(this)
    }
}
