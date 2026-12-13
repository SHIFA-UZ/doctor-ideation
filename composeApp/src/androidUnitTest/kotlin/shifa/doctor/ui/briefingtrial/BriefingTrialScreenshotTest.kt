package shifa.doctor.ui.briefingtrial

import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w402dp-h1500dp-xhdpi")
class BriefingTrialScreenshotTest {
    @Test
    fun phone() = captureRoboImage("screenshots/BriefingTrial_phone.png") { BriefingTrialPreview() }

    @Test
    @Config(qualifiers = "w760dp-h800dp-xhdpi")
    fun wide() = captureRoboImage("screenshots/BriefingTrial_wide.png") { BriefingTrialWidePreview() }

    @Test
    @Config(qualifiers = "w402dp-h900dp-xhdpi")
    fun oneMissing() = captureRoboImage("screenshots/BriefingTrial_oneMissing.png") { BriefingTrialOneMissingPreview() }
}
