package com.kushan.browser

import com.kushan.browser.privacy.SiteMediaPermissionPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SiteMediaPermissionPolicyTest {

    @Test
    fun secureOriginCanRequestCameraAndMicrophone() {
        val plan = SiteMediaPermissionPolicy.createPlan(
            "https://ai.example/",
            listOf(
                SiteMediaPermissionPolicy.RESOURCE_AUDIO_CAPTURE,
                SiteMediaPermissionPolicy.RESOURCE_VIDEO_CAPTURE
            )
        )

        assertNotNull(plan)
        assertEquals("https://ai.example", plan?.origin)
        assertEquals(
            setOf(
                SiteMediaPermissionPolicy.PERMISSION_RECORD_AUDIO,
                SiteMediaPermissionPolicy.PERMISSION_CAMERA
            ),
            plan?.androidPermissions
        )
        assertEquals(listOf("麦克风", "摄像头"), plan?.labels)
    }

    @Test
    fun plainHttpIsRejectedExceptLoopbackDevelopmentHosts() {
        assertNull(
            SiteMediaPermissionPolicy.createPlan(
                "http://ai.example/",
                listOf(SiteMediaPermissionPolicy.RESOURCE_AUDIO_CAPTURE)
            )
        )
        assertNotNull(
            SiteMediaPermissionPolicy.createPlan(
                "http://localhost:8080/",
                listOf(SiteMediaPermissionPolicy.RESOURCE_AUDIO_CAPTURE)
            )
        )
        assertNotNull(
            SiteMediaPermissionPolicy.createPlan(
                "http://127.0.0.1:8080/",
                listOf(SiteMediaPermissionPolicy.RESOURCE_AUDIO_CAPTURE)
            )
        )
    }

    @Test
    fun unknownResourcesAreRejectedRatherThanGranted() {
        assertNull(
            SiteMediaPermissionPolicy.createPlan(
                "https://ai.example/",
                listOf("android.webkit.resource.UNKNOWN")
            )
        )
        assertNull(
            SiteMediaPermissionPolicy.createPlan(
                "https://ai.example/",
                emptyList()
            )
        )
    }

    @Test
    fun originMustNotContainCredentialsQueryOrNonRootPath() {
        listOf(
            "https://user:password@ai.example/",
            "https://ai.example/path",
            "https://ai.example/?next=other",
            "https://ai.example/#fragment"
        ).forEach { origin ->
            assertFalse(
                SiteMediaPermissionPolicy.createPlan(
                    origin,
                    listOf(SiteMediaPermissionPolicy.RESOURCE_AUDIO_CAPTURE)
                ) != null
            )
        }
    }
}
