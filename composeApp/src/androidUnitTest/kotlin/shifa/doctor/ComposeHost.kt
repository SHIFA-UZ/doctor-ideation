package shifa.doctor

import android.content.ComponentName
import androidx.activity.ComponentActivity
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

/** `runComposeUiTest` hosts its content in a ComponentActivity, which the app's manifest doesn't declare. */
fun registerComposeHost() {
    val app = RuntimeEnvironment.getApplication()
    shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java))
}
