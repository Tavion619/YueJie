package mihon.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@LargeTest
class BaselineProfileGenerator {

    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun generate() {
        rule.collect(TARGET_PACKAGE_NAME) {
            pressHome()
            startActivityAndWait()

            device.awaitShelf()
            device.exerciseDock()
        }
    }
}

internal fun UiDevice.awaitShelf() {
    check(wait(Until.hasObject(By.pkg(TARGET_PACKAGE_NAME).text(java.util.regex.Pattern.compile("书架|Library|Bookshelf"))), 10000)) {
        "Expected a configured YueJie test shelf"
    }
}

internal fun UiDevice.exerciseDock() {
    for (title in listOf("历史|History", "更多|More", "书架|Library|Bookshelf")) {
        val selector = By.pkg(TARGET_PACKAGE_NAME).text(java.util.regex.Pattern.compile(title))
        check(wait(Until.hasObject(selector), 5000))
        val node = checkNotNull(findObjects(selector).maxByOrNull { it.visibleBounds.bottom })
        check(currentPackageName == TARGET_PACKAGE_NAME)
        node.click()
        waitForIdle(1500)
    }
}
