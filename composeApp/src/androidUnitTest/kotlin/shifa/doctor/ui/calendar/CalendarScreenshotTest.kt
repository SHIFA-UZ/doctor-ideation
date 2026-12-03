package shifa.doctor.ui.calendar

import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w402dp-h874dp-xhdpi")
class CalendarScreenshotTest {
    @Test
    fun monthPicker() = captureRoboImage("screenshots/Calendar_monthPicker.png") { MonthPickerPreview() }

    @Test
    @Config(qualifiers = "w402dp-h1400dp-xhdpi")
    fun day() = captureRoboImage("screenshots/Calendar_day.png") { CalendarDayPreview() }

    @Test
    fun awayFiltered() = captureRoboImage("screenshots/Calendar_awayFiltered.png") { CalendarAwayFilteredPreview() }

    @Test
    fun mismatch() = captureRoboImage("screenshots/Calendar_mismatch.png") { CalendarMismatchPreview() }

    @Test
    fun colleague() = captureRoboImage("screenshots/Calendar_colleague.png") { ClinicDoctorSchedulePreview() }

    @Test
    fun staff() = captureRoboImage("screenshots/Calendar_staff.png") { CalendarStaffPreview() }

    @Test
    @Config(qualifiers = "w402dp-h1500dp-xhdpi")
    fun details() = captureRoboImage("screenshots/Calendar_details.png") { CalendarDetailsPreview() }

    @Test
    fun appointmentPanel() = captureRoboImage("screenshots/Calendar_appointmentPanel.png") { AppointmentPanelPreview() }

    @Test
    fun appointmentPanelTooEarly() =
        captureRoboImage("screenshots/Calendar_appointmentPanelTooEarly.png") { AppointmentPanelTooEarlyPreview() }

    @Test
    fun appointmentPanelCompleted() =
        captureRoboImage("screenshots/Calendar_appointmentPanelCompleted.png") { AppointmentPanelCompletedPreview() }

    @Test
    fun booking() = captureRoboImage("screenshots/Calendar_booking.png") { BookingPreview() }

    @Test
    fun bookingPast() = captureRoboImage("screenshots/Calendar_bookingPast.png") { BookingPastPreview() }

    @Test
    fun blockTime() = captureRoboImage("screenshots/Calendar_blockTime.png") { BlockTimePreview() }

    @Test
    fun blockTimeOne() = captureRoboImage("screenshots/Calendar_blockTimeOne.png") { BlockTimeOnePreview() }

    @Test
    fun blockPanel() = captureRoboImage("screenshots/Calendar_blockPanel.png") { BlockPanelPreview() }

    @Test
    @Config(qualifiers = "w1180dp-h900dp-mdpi")
    fun wide() = captureRoboImage("screenshots/Calendar_wide.png") { CalendarWidePreview() }

    @Test
    @Config(qualifiers = "w1180dp-h900dp-mdpi")
    fun week() = captureRoboImage("screenshots/Calendar_week.png") { CalendarWeekPreview() }

    @Test
    @Config(qualifiers = "w1180dp-h900dp-mdpi")
    fun month() = captureRoboImage("screenshots/Calendar_month.png") { CalendarMonthPreview() }

    @Test
    fun appointmentPanelLate() =
        captureRoboImage("screenshots/Calendar_appointmentPanelLate.png") { AppointmentPanelLatePreview() }
}
