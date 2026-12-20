package com.bililite.app

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ApplicationProvider
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], packageName = "com.bililite.ai")
class StartupSmokeTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun startupDoesNotCrash() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        com.bililite.core.BiliTheme.init(ctx)
        rule.mainClock.autoAdvance = false
        rule.setContent { BiliLiteApp() }
        repeat(40) {
            rule.mainClock.advanceTimeBy(100)
        }
        rule.waitForIdle()
    }

    /** 游客态直接进主界面（等价于真机已登录用户走 HomeScreen 的那条路径）。 */
    @Test
    fun guestHomeDoesNotCrash() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        com.bililite.core.BiliTheme.init(ctx)
        com.bililite.core.LoginSession.setGuest(ctx, true)
        rule.mainClock.autoAdvance = false
        rule.setContent { BiliLiteApp() }
        repeat(40) { rule.mainClock.advanceTimeBy(100) }
        rule.waitForIdle()
        // 必须真的渲染到主界面（底部导航），否则「通过」是假象
        val tabs = rule.onAllNodesWithText("首页").fetchSemanticsNodes()
        org.junit.Assert.assertTrue("未进入主界面，底部导航缺失", tabs.isNotEmpty())
    }
}
