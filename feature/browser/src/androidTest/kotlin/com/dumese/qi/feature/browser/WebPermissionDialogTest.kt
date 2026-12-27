package com.dumese.qi.feature.browser

import android.Manifest
import android.net.Uri
import android.webkit.PermissionRequest
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.dumese.qi.core.browser.BrowserRequest
import com.dumese.qi.core.designsystem.theme.QiTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WebPermissionDialogTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun str(resId: Int): String =
        InstrumentationRegistry.getInstrumentation().targetContext.getString(resId)

    private fun cameraRequest(origin: String = "https://cam.example"): BrowserRequest.WebPermission =
        BrowserRequest.WebPermission(
            origin = origin,
            resources = listOf(PermissionRequest.RESOURCE_VIDEO_CAPTURE),
            request = FakePermissionRequest(origin, arrayOf(PermissionRequest.RESOURCE_VIDEO_CAPTURE)),
        )

    @Test
    fun allowWithoutRemember_returnsCameraPermissionAndRememberFalse() {
        var allowedPerms: List<String>? = null
        var remembered: Boolean? = null
        composeRule.setContent {
            QiTheme {
                WebPermissionDialog(
                    permission = cameraRequest(),
                    onAllow = { perms, remember ->
                        allowedPerms = perms
                        remembered = remember
                    },
                    onDeny = { error("Unexpected deny") },
                )
            }
        }

        composeRule.onNode(isToggleable()).assertIsOff()
        composeRule.onNodeWithText(str(R.string.browser_allow)).performClick()

        assertEquals(listOf(Manifest.permission.CAMERA), allowedPerms)
        assertFalse(remembered!!)
    }

    @Test
    fun allowWithRemember_returnsRememberTrue() {
        var allowedPerms: List<String>? = null
        var remembered: Boolean? = null
        composeRule.setContent {
            QiTheme {
                WebPermissionDialog(
                    permission = cameraRequest(),
                    onAllow = { perms, remember ->
                        allowedPerms = perms
                        remembered = remember
                    },
                    onDeny = { error("Unexpected deny") },
                )
            }
        }

        composeRule.onNodeWithText(str(R.string.browser_remember_choice)).performClick()
        composeRule.onNode(isToggleable()).assertIsOn()
        composeRule.onNodeWithText(str(R.string.browser_allow)).performClick()

        assertEquals(listOf(Manifest.permission.CAMERA), allowedPerms)
        assertTrue(remembered!!)
    }

    @Test
    fun denyWithoutRemember_returnsRememberFalse() {
        var deniedRemember: Boolean? = null
        composeRule.setContent {
            QiTheme {
                WebPermissionDialog(
                    permission = cameraRequest(),
                    onAllow = { _, _ -> error("Unexpected allow") },
                    onDeny = { remember -> deniedRemember = remember },
                )
            }
        }

        composeRule.onNode(isToggleable()).assertIsOff()
        composeRule.onNodeWithText(str(R.string.browser_deny)).performClick()

        assertFalse(deniedRemember!!)
    }

    @Test
    fun denyWithRemember_returnsRememberTrue() {
        var deniedRemember: Boolean? = null
        var allowed = false
        composeRule.setContent {
            QiTheme {
                WebPermissionDialog(
                    permission = cameraRequest(),
                    onAllow = { _, _ -> allowed = true },
                    onDeny = { remember -> deniedRemember = remember },
                )
            }
        }

        composeRule.onNodeWithText(str(R.string.browser_remember_choice)).performClick()
        composeRule.onNode(isToggleable()).assertIsOn()
        composeRule.onNodeWithText(str(R.string.browser_deny)).performClick()

        assertFalse(allowed)
        assertTrue(deniedRemember!!)
    }

    @Test
    fun switchingToMultipleResources_mapsCameraAndMicrophoneWithoutDuplicates() {
        var allowedPerms: List<String>? = null
        val resources = listOf(
            PermissionRequest.RESOURCE_VIDEO_CAPTURE,
            PermissionRequest.RESOURCE_AUDIO_CAPTURE,
            PermissionRequest.RESOURCE_VIDEO_CAPTURE,
        )
        val req = BrowserRequest.WebPermission(
            origin = "https://meet.example",
            resources = resources,
            request = FakePermissionRequest("https://meet.example", resources.toTypedArray()),
        )
        composeRule.setContent {
            QiTheme {
                WebPermissionDialog(
                    permission = req,
                    onAllow = { perms, _ -> allowedPerms = perms },
                    onDeny = {},
                )
            }
        }

        composeRule.onNodeWithText(str(R.string.browser_allow)).performClick()

        assertEquals(
            listOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO),
            allowedPerms,
        )
        assertNull(req.request.takeIf { (it as FakePermissionRequest).denied })
    }

    @Test
    fun incognitoRequest_hidesRememberChoiceCheckbox() {
        var remembered: Boolean? = null
        val req = BrowserRequest.WebPermission(
            origin = "https://private.example",
            resources = listOf(PermissionRequest.RESOURCE_VIDEO_CAPTURE),
            request = FakePermissionRequest("https://private.example", arrayOf(PermissionRequest.RESOURCE_VIDEO_CAPTURE)),
            isIncognito = true,
        )
        composeRule.setContent {
            QiTheme {
                WebPermissionDialog(
                    permission = req,
                    onAllow = { _, remember -> remembered = remember },
                    onDeny = { error("Unexpected deny") },
                )
            }
        }

        composeRule.onNodeWithText(str(R.string.browser_remember_choice)).assertDoesNotExist()
        composeRule.onNodeWithText(str(R.string.browser_allow)).performClick()
        assertFalse(remembered!!)
    }

    private class FakePermissionRequest(
        private val originString: String,
        private val requestedResources: Array<String>,
    ) : PermissionRequest() {
        var denied = false

        override fun getOrigin(): Uri = Uri.parse(originString)
        override fun getResources(): Array<String> = requestedResources
        override fun grant(resources: Array<out String>?) = Unit
        override fun deny() {
            denied = true
        }
    }
}
