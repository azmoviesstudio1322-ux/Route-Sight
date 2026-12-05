package app.routesight.mobile

import android.content.pm.ActivityInfo
import org.junit.Assert.assertTrue

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import androidx.compose.ui.graphics.asAndroidBitmap
import android.graphics.Bitmap
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import androidx.compose.ui.semantics.SemanticsActions

@RunWith(AndroidJUnit4::class)
class TransferFlowTest {
    @get:Rule val ui=createAndroidComposeRule<MainActivity>()
    /** Saves a screenshot where Android Studio copies additional test output back to the computer. */
    private fun capture(name:String) {
        ui.waitForIdle()
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        // The top-most window (a dialog, if one is open).
        val image=ui.onAllNodes(isRoot()).onLast().captureToImage().asAndroidBitmap()
        val dir=File(context.externalMediaDirs.first(),"additional_test_output").apply { mkdirs() }
        File(dir,"screen-"+name+".png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG,100,it) }
    }
    /** First launch shows the swipeable introduction; tests start from the workspace. */
    private fun skipIntro() {
        ui.waitForIdle()
        if (ui.onAllNodesWithText("Skip").fetchSemanticsNodes().isNotEmpty()) ui.onNodeWithText("Skip").performClick()
        ui.waitForIdle()
    }
    @Test fun recordThreeLocationsAndReopenHistory() {
        skipIntro()
        val name="Optical sensor kit"
        capture("01-work")
        ui.onNodeWithText("Create transfer").performScrollTo().performClick()
        capture("02-create")
        val edit=ui.onAllNodes(hasSetTextAction())
        listOf(name,"M05","I05","E09").forEachIndexed { index,text ->
            edit[index].performScrollTo().performTextInput(text)
        }
        ui.onNodeWithText("Save transfer").performScrollTo().performClick()
        val field=ui.onNode(hasSetTextAction())
        field.performScrollTo().performTextInput("I05")
        ui.onNodeWithText("Confirm pickup").performScrollTo().performClick()
        ui.onNodeWithText("Location does not match.",substring=true).assertExists()
        listOf("pickup" to "M05","drop-off" to "I05","placement" to "E09").forEach { (stage,code) ->
            ui.onNodeWithText(name).performScrollTo()
            capture("03-"+stage)
            field.performScrollTo().performTextReplacement(code)
            ui.onNodeWithText("Confirm "+stage).performScrollTo().assertIsEnabled().performSemanticsAction(SemanticsActions.OnClick)
        }
        ui.onNodeWithText("Placement confirmed").assertExists()
        capture("04-complete")
        ui.activityRule.scenario.recreate()
        ui.onNodeWithText("Placement confirmed").assertExists()
        listOf("Picked up at M05","Dropped off at I05","Placed at E09").forEach {
            ui.onNodeWithText(it,substring=true).assertExists()
        }
        ui.onNodeWithText("Floor", useUnmergedTree=true).performClick()
        capture("05-floor")
        ui.onNodeWithText("Photo", useUnmergedTree=true).performClick()
        capture("06-photo")
        ui.onNodeWithText("Profile", useUnmergedTree=true).performClick()
        capture("07-profile")
        ui.onNodeWithText("Map practice").performScrollTo().performClick()
        capture("08-practice")
        ui.onNodeWithText("Profile", useUnmergedTree=true).performClick()
        ui.onNodeWithText("Operator guide").performScrollTo().performClick()
        capture("09-guide")
    }

    @Test fun undoAndSupervisorCorrectionStayInHistory() {
        skipIntro()
        val name = "Undo check kit"
        ui.onNodeWithText("Create transfer").performScrollTo().performClick()
        val edit = ui.onAllNodes(hasSetTextAction())
        listOf(name, "M05", "I05", "E09").forEachIndexed { i, t -> edit[i].performScrollTo().performTextInput(t) }
        ui.onNodeWithText("Save transfer").performScrollTo().performClick()
        ui.onNode(hasSetTextAction()).performScrollTo().performTextInput("M05")
        ui.onNodeWithText("Confirm pickup").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        // Undo from the confirmation snackbar reopens the checkpoint and leaves an audit entry.
        ui.waitUntil(5000) { ui.onAllNodesWithText("Undo").fetchSemanticsNodes().isNotEmpty() }
        capture("11-undo-offer")
        ui.onNodeWithText("Undo").performClick()
        ui.waitUntil(5000) { ui.onAllNodesWithText("Picked up at M05 undone").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Awaiting first pickup", substring = true).assertExists()
        // Confirm again, then a supervisor reopens it with a reason.
        ui.onNode(hasSetTextAction()).performScrollTo().performTextReplacement("M05")
        ui.onNodeWithText("Confirm pickup").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        ui.onNodeWithText("Correct last record").performScrollTo().performClick()
        ui.onNode(hasSetTextAction() and hasText("Supervisor name", substring = true)).performTextReplacement("Priya")
        ui.onNode(hasSetTextAction() and hasText("Reason", substring = true)).performTextInput("Wrong shelf")
        capture("12-correction")
        ui.onNodeWithText("Reopen checkpoint").performClick()
        ui.waitUntil(5000) { ui.onAllNodesWithText("reopened: Wrong shelf", substring = true).fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("by Priya", substring = true).assertExists()
        ui.onNodeWithText("Awaiting first pickup", substring = true).assertExists()
        ui.activityRule.scenario.recreate()
        ui.onNodeWithText("Picked up at M05 undone").assertExists()
        ui.onNodeWithText("reopened: Wrong shelf", substring = true).assertExists()
    }

    @Test fun settingsHindiDarkShelfLookupAndDashboard() {
        skipIntro()
        try {
            // Shelf lookup: typing a location code shows what is there and what is heading there.
            ui.onNodeWithText("Work", useUnmergedTree = true).performClick()
            ui.onNode(hasSetTextAction()).performScrollTo().performTextInput("M05")
            ui.onNodeWithText("Shelf M05").assertExists()
            ui.onNodeWithText("Heading here next").assertExists()
            capture("13-shelf-lookup")
            ui.onNode(hasSetTextAction()).performTextReplacement("")
            // Dark mode and large text apply immediately and are remembered.
            ui.onNodeWithText("Profile", useUnmergedTree = true).performClick()
            ui.onNodeWithText("Dark").performScrollTo().performClick()
            ui.onNodeWithText("Large text").performScrollTo().performClick()
            ui.waitForIdle()
            assertTrue(AppSettings.dark); assertTrue(AppSettings.largeText)
            capture("14-dark-large")
            // Hindi switches every screen, including navigation.
            ui.onNodeWithText("हिन्दी").performScrollTo().performClick()
            ui.onNodeWithText("काम", useUnmergedTree = true).assertExists()
            ui.onNodeWithText("ऑपरेटर प्रोफ़ाइल").assertExists()
            capture("15-hindi")
            ui.activityRule.scenario.recreate()
            ui.onNodeWithText("ऑपरेटर प्रोफ़ाइल").assertExists()
            ui.onNodeWithText("English").performScrollTo().performClick()
            ui.onNodeWithText("Operator profile").assertExists()
            // Shift dashboard opens from Profile tools.
            ui.onNodeWithText("Shift dashboard").performScrollTo().performClick()
            ui.onNodeWithText("Handoffs by hour").assertExists()
            ui.onNodeWithText("Export PDF report").performScrollTo().assertExists()
            capture("16-dashboard")
            ui.onNodeWithText("Back to profile").performClick()
        } finally {
            AppSettings.theme = "system"; AppSettings.largeText = false; AppSettings.language = "en"
            ui.activityRule.scenario.onActivity { AppSettings.save(it.getSharedPreferences("floor", android.content.Context.MODE_PRIVATE)) }
        }
    }

    @Test fun wideScreenShowsQueueBesideTransfer() {
        skipIntro()
        ui.activityRule.scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
        ui.waitForIdle()
        val wide = ui.activity.resources.configuration.screenWidthDp >= 840
        ui.onNodeWithText("Work", useUnmergedTree = true).performClick()
        ui.onNodeWithText("Cable harness kits").performScrollTo().performClick()
        ui.onNodeWithText("Transfer itinerary").assertExists()
        if (wide) ui.onNodeWithText("Transfer queue").assertExists() // two panes side by side
        capture("17-two-pane")
        ui.activityRule.scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
    }

    @Test fun profileSurvivesRotationAndSave() {
        skipIntro()
        val prefs=ui.activity.getSharedPreferences("floor",0)
        val originalName=prefs.getString("operator",null)
        val originalRole=prefs.getString("role",null)
        val orientation=ui.activity.requestedOrientation
        try {
            ui.activityRule.scenario.onActivity { it.requestedOrientation=android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
            ui.waitUntil(timeoutMillis=15000) { ui.activity.resources.configuration.orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE }
            ui.onNodeWithText("Profile",useUnmergedTree=true).performClick()
            ui.onNodeWithText("Edit profile").performScrollTo().performClick()
            val fields=ui.onAllNodes(hasSetTextAction())
            fields[0].performScrollTo().performTextReplacement("Alex Rivera")
            fields[1].performScrollTo().performTextReplacement("Shift lead")
            ui.onNodeWithText("Save profile").performScrollTo().performClick()
            ui.activityRule.scenario.recreate()
            ui.onNodeWithText("Alex Rivera").assertExists()
            ui.onNodeWithText("Shift lead",substring=true).assertExists()
            ui.onNodeWithText("Alex Rivera").performScrollTo()
            capture("10-wide-profile")
        } finally {
            prefs.edit().putString("operator",originalName).putString("role",originalRole).commit()
            ui.activityRule.scenario.onActivity { it.requestedOrientation=orientation }
        }
    }
}
