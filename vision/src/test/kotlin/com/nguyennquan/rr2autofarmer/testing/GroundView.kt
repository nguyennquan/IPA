package com.nguyennquan.rr2autofarmer.testing

import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Mặt đất nhìn qua camera trong trận của game 12.11.0 (số liệu đọc từ mã, xem GAME_COMPATIBILITY.md): camera ở sau hero 7,5 đơn vị và
 * cao 7,5 đơn vị, góc nhìn 45 độ, nên hero ở chính giữa màn hình và phần đất gần trôi nhanh hơn phần xa nhiều lần. Hoa văn mặt đất là
 * tự vẽ.
 */
internal class GroundView(private val texture: Mat = Pictures.noise(TEXTURE, TEXTURE, seed = 3, blur = 3.0), private val width: Int = 1280, private val height: Int = 720) {

    /** Khung hình khi hero đứng ở ([x], [y]) đơn vị và camera nhìn theo hướng [angle]. */
    fun at(x: Double, y: Double, angle: Double): Mat {
        val unit = height / 640.0
        val lens = 772.548 * unit; val wide = lens * sqrt(2.0)
        val c = cos(angle); val s = sin(angle)
        // Từ pixel của hoa văn sang vị trí so với hero, rồi ra xa (ahead) và sang phải (aside) theo hướng nhìn.
        val ahead = doubleArrayOf(c / PER_UNIT, s / PER_UNIT, -(MIDDLE + x) * c - (MIDDLE + y) * s)
        val aside = doubleArrayOf(s / PER_UNIT, -c / PER_UNIT, -(MIDDLE + x) * s + (MIDDLE + y) * c)
        val depth = doubleArrayOf(ahead[0], ahead[1], ahead[2] + 15)
        val view = Mat(3, 3, CvType.CV_64F)
        for (i in 0..2) {
            view.put(0, i, width / 2.0 * depth[i] + wide * aside[i])
            view.put(1, i, height / 2.0 * depth[i] - lens * ahead[i])
            view.put(2, i, depth[i])
        }
        return Mat().also { Imgproc.warpPerspective(texture, it, view, Size(width.toDouble(), height.toDouble()), Imgproc.INTER_AREA) }
    }

    companion object {
        /** Camera nhìn lệch so với con đường bao nhiêu: trong mã là trừ 2,4 radian rồi quay ngược lại. */
        const val ASIDE = Math.PI - 2.4

        const val TEXTURE = 4096
        const val PER_UNIT = 48.0
        private const val MIDDLE = TEXTURE / PER_UNIT / 2
    }
}
