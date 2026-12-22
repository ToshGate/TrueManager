package pt.truemanager

import android.app.Activity
import android.app.Application
import android.os.Bundle

class TrueManagerApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppLog.init(this)   // o mais cedo possível, para apanhar tudo o que vem a seguir
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(a: Activity) { AppLog.i("App", "Ecrã visível") }
            override fun onActivityStopped(a: Activity) {
                AppLog.i("App", "Ecrã deixou de estar visível (a mudar de configuração: ${a.isChangingConfigurations})")
            }
            override fun onActivityCreated(a: Activity, s: Bundle?) { AppLog.d("App", "Atividade criada (estado guardado: ${s != null})") }
            override fun onActivityResumed(a: Activity) {}
            override fun onActivityPaused(a: Activity) {}
            override fun onActivitySaveInstanceState(a: Activity, o: Bundle) {}
            override fun onActivityDestroyed(a: Activity) { AppLog.d("App", "Atividade destruída (a mudar de configuração: ${a.isChangingConfigurations})") }
        })
    }
}
