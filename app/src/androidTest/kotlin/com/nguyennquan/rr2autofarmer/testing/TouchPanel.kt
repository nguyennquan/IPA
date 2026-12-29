package com.nguyennquan.rr2autofarmer.testing

import android.view.InputDevice
import com.nguyennquan.rr2autofarmer.core.PointPx
import org.junit.Assume.assumeTrue
import java.io.Closeable
import kotlin.math.roundToInt

/**
 * Ngón tay thật: một màn hình cảm ứng USB ảo do lệnh `hid` có sẵn trong Android cắm vào máy. Cú chạm đi từ kernel lên và qua bộ lọc
 * của Trợ năng, nơi Android hủy cử chỉ đang chạy của app. Ngón tay của [Phone] được đặt thẳng vào hệ thống nên bỏ qua bước đó.
 */
class TouchPanel : Closeable {
    init {
        assumeTrue("Máy này không cho cắm thiết bị ảo", script("test -w /dev/uhid && echo yes") == "yes")
        unplug() // của một lần chạy trước bị ngắt giữa chừng
        // SELinux không cho shell tạo đường ống có tên, nên `tail` chuyển từng dòng mới của một file thường cho `hid`.
        script("echo -n >$FILE")
        Phone.begin(line("sh -c 'echo $$ >$FILE.pid; exec tail -f $FILE'|hid -"))
        tell(""""command":"register","name":"$NAME","vid":6353,"pid":16962,"bus":"usb","descriptor":${DESCRIPTOR.toList()}""")
        awaitTrue("màn hình cảm ứng ảo được cắm vào", 20) { isPlugged }
    }

    fun press(at: PointPx) {
        val spot = Phone.onPanel(at)
        val across = (spot.x * AXIS).roundToInt().coerceIn(0, AXIS - 1); val down = (spot.y * AXIS).roundToInt().coerceIn(0, AXIS - 1)
        report(1, 0, across and 255, across shr 8, down and 255, down shr 8)
    }

    fun lift() = report(0, 0, 0, 0, 0, 0)

    fun tap(at: PointPx) {
        press(at)
        lift()
    }

    override fun close() {
        unplug()
        awaitTrue("màn hình cảm ứng ảo được rút ra", 20) { !isPlugged }
    }

    private fun unplug() = script("kill $(cat $FILE.pid); rm -f $FILE $FILE.pid")

    private val isPlugged: Boolean get() = InputDevice.getDeviceIds().any { InputDevice.getDevice(it)?.name?.startsWith(NAME) == true }

    private fun report(vararg finger: Int) = tell(""""command":"report","report":${listOf(1) + finger.toList() + 1}""")

    private fun tell(command: String) {
        script("echo '{\"id\":1,$command}' >>$FILE".replace(", ", ","))
    }

    private fun script(text: String): String = Phone.shell(line(text))

    /**
     * Android tách lệnh ở mỗi khoảng trắng, nên cả kịch bản phải là một từ duy nhất đối với nó. Ngay sau tên file của `>` không được có
     * khoảng trắng: shell coi `${IFS}` ở đó là một phần của tên file.
     */
    private fun line(text: String) = "sh -c " + text.replace(" ", "\${IFS}")

    private companion object {
        const val NAME = "RR2-test-finger"
        const val FILE = "/data/local/tmp/rr2-finger"
        const val AXIS = 32_768

        /** Màn hình cảm ứng một ngón theo chuẩn HID: báo cáo số 1 gồm có chạm hay không, mã ngón, X, Y và số ngón. */
        val DESCRIPTOR = intArrayOf(
            0x05, 0x0D, 0x09, 0x04, 0xA1, 0x01, 0x85, 0x01, // Digitizer, Touch Screen, Application, Report ID 1
            0x09, 0x22, 0xA1, 0x02, // Finger
            0x09, 0x42, 0x15, 0x00, 0x25, 0x01, 0x75, 0x01, 0x95, 0x01, 0x81, 0x02, 0x95, 0x07, 0x81, 0x03, // Tip Switch, đệm 7 bit
            0x09, 0x51, 0x25, 0x0F, 0x75, 0x08, 0x95, 0x01, 0x81, 0x02, // Contact Identifier
            0x05, 0x01, 0x26, 0xFF, 0x7F, 0x75, 0x10, 0x09, 0x30, 0x81, 0x02, 0x09, 0x31, 0x81, 0x02, 0xC0, // X, Y từ 0 tới 32767
            0x05, 0x0D, 0x09, 0x54, 0x15, 0x00, 0x25, 0x01, 0x75, 0x08, 0x95, 0x01, 0x81, 0x02, 0xC0, // Contact Count
        )
    }
}
