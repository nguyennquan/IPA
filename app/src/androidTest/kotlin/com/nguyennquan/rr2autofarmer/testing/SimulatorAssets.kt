package com.nguyennquan.rr2autofarmer.testing

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import com.nguyennquan.rr2autofarmer.assets.GameAssets
import com.nguyennquan.rr2autofarmer.ocr.DigitGlyphs
import com.nguyennquan.rr2autofarmer.vision.IconId
import com.nguyennquan.rr2autofarmer.vision.IconSet
import com.nguyennquan.rr2autofarmer.vision.IconTemplate
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.imgproc.Imgproc

/** Ảnh mẫu lấy từ gói của trình mô phỏng, đúng như bản thật lấy icon và chữ số từ gói của game. */
internal object SimulatorAssets {
    private const val PIXELS_PER_UNIT = 2
    private const val SLOT = 128f

    // Bề rộng tính bằng đơn vị UI, khớp với cỡ trình mô phỏng vẽ; icon tiền lấy cỡ trên nút, như `GameAssetLoader`.
    private val icons = mapOf(
        IconId.BATTLE to ("icon_battle" to 165f), IconId.PAUSE to ("icon_pause" to 80f), IconId.CLOSE to ("icon_close" to 49f),
        IconId.CROWN to ("icon_crown" to 70f), IconId.TROPHY to ("icon_trophy" to 40f),
        IconId.PEARL to ("icon_pearl" to 32f), IconId.GEM to ("icon_gem" to 32f), IconId.GOLD to ("icon_gold" to 32f), IconId.FOOD to ("icon_food" to 32f),
    )

    fun load(context: Context): GameAssets {
        val game = context.createPackageContext(Simulator.PACKAGE, 0)
        fun icon(name: String, unitsWide: Float) = template(game, name, unitsWide)
        fun frame(name: String) = icon(name, SLOT).let { whole -> whole.rimOnly().also { whole.mask.release() } }
        val set = IconSet(
            icons = icons.mapValues { (_, drawn) -> icon(drawn.first, drawn.second) },
            troopFrames = listOf(frame("frame_troop")),
            spellFrames = listOf(frame("frame_spell")),
            spells = mapOf(IconSet.HEAL to icon("spell_heal", SLOT), "fire" to icon("spell_fire", SLOT)),
        )
        return GameAssets(set, DigitGlyphs.fromPictures(('0'..'9').associateWith(::digit)), emptyList())
    }

    private fun template(game: Context, name: String, unitsWide: Float): IconTemplate {
        val id = game.resources.getIdentifier(name, "drawable", game.packageName)
        val drawable = checkNotNull(game.getDrawable(id)) { "Trình mô phỏng không có hình $name" }
        val width = (unitsWide * PIXELS_PER_UNIT).toInt()
        val height = width * drawable.intrinsicHeight / drawable.intrinsicWidth
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        drawable.setBounds(0, 0, width, height)
        drawable.draw(Canvas(bitmap))
        val rgba = Mat(); val rgb = Mat(); val mask = Mat()
        Utils.bitmapToMat(bitmap, rgba, true)
        Imgproc.cvtColor(rgba, rgb, Imgproc.COLOR_RGBA2RGB)
        Core.extractChannel(rgba, mask, 3)
        rgba.release()
        return IconTemplate(name, rgb, mask, unitsWide)
    }

    /** Trình mô phỏng viết số bằng font đậm của hệ thống. */
    private fun digit(char: Char): Mat {
        val bitmap = Bitmap.createBitmap(160, 200, Bitmap.Config.ARGB_8888)
        val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 160f; color = Color.WHITE; typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD) }
        Canvas(bitmap).apply { drawColor(Color.BLACK); drawText(char.toString(), 20f, 160f, pen) }
        val rgba = Mat(); val gray = Mat()
        Utils.bitmapToMat(bitmap, rgba)
        Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
        rgba.release()
        return gray
    }
}
