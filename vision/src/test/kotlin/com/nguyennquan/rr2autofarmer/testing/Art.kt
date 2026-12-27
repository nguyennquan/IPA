package com.nguyennquan.rr2autofarmer.testing

import com.nguyennquan.rr2autofarmer.assets.GameAssetLoader
import com.nguyennquan.rr2autofarmer.assets.NtxTexture
import com.nguyennquan.rr2autofarmer.ocr.DigitGlyphs
import com.nguyennquan.rr2autofarmer.ocr.DigitReader
import com.nguyennquan.rr2autofarmer.vision.IconId
import com.nguyennquan.rr2autofarmer.vision.IconSet
import com.nguyennquan.rr2autofarmer.vision.IconTemplate
import org.opencv.core.Mat
import org.opencv.core.Scalar

/** Icon và chữ để dựng màn hình thử. [moment] chọn khung hình của những icon chuyển động. */
internal interface Art {
    val icons: IconSet
    val digits: DigitReader

    fun picture(id: IconId, moment: Int = 0): Pair<Mat, Mat>

    /** Viết [text] với chữ số cao [height] pixel, chân chữ ở [baseline]. */
    fun write(frame: Mat, text: String, left: Int, baseline: Int, height: Int)

    fun width(text: String, height: Int): Int
}

/** Hình và chữ TỰ VẼ, dùng được ở mọi máy. */
internal object DrawnArt : Art {
    init { Pictures.load() }

    private val pictures = mapOf(
        IconId.TROPHY to Pictures.trophy(40),
        IconId.PEARL to Pictures.icon(64, Scalar(120.0, 50.0, 200.0), Scalar(50.0, 20.0, 110.0)),
        IconId.GEM to Pictures.icon(64, Scalar(220.0, 40.0, 90.0), Scalar(255.0, 160.0, 190.0)),
        IconId.FOOD to Pictures.icon(64, Scalar(190.0, 140.0, 90.0), Scalar(90.0, 50.0, 20.0)),
        IconId.PAUSE to Pictures.icon(80, Scalar(40.0, 120.0, 230.0), Scalar(230.0, 200.0, 120.0)),
        IconId.BATTLE to Pictures.icon(165, Scalar(170.0, 190.0, 200.0), Scalar(120.0, 70.0, 30.0)),
        IconId.CLOSE to Pictures.icon(49, Scalar(200.0, 40.0, 30.0), Scalar(250.0, 210.0, 120.0)),
    )
    private val money = setOf(IconId.PEARL, IconId.GEM, IconId.FOOD)
    private val gold = List(Pictures.MOMENTS) { Pictures.coin(64, it) }

    override val icons = IconSet(
        pictures.mapValues { (id, p) -> IconTemplate(id.name, p.first, p.second, if (id in money) 32f else p.first.cols().toFloat()) } +
            (IconId.GOLD to IconTemplate.averageOf("GOLD", gold, 32f)),
    )
    override val digits = DigitReader(DigitGlyphs.fromPictures(('0'..'9').associateWith(Pictures::glyph)))

    override fun picture(id: IconId, moment: Int) = if (id == IconId.GOLD) gold[moment % gold.size] else pictures.getValue(id)
    override fun write(frame: Mat, text: String, left: Int, baseline: Int, height: Int) = Pictures.numberOn(frame, text, left, baseline, height)
    override fun width(text: String, height: Int) = Pictures.inkWidth(text, height)
}

/** Hình và chữ THẬT đọc từ bản cài của game, chỉ có trên máy phân tích; máy khác sẽ bỏ qua test. */
internal class GameArt : Art {
    private val ink = GameInk()
    private val assets = GameAssetLoader.load { Pictures.realAsset(it) }
    private val moments = mapOf(
        IconId.GOLD to (0..15).map { "gui_gold_anim%04d.ntx".format(it) },
        IconId.GEM to (0..15).map { "gui_gem_x2_anim%04d.ntx".format(it) },
        IconId.PEARL to (0..32).map { "gui_pearl_128_anim%03d.ntx".format(it) },
        IconId.FOOD to listOf("bar_food.ntx"),
    ).mapValues { (_, names) -> names.map { name -> NtxTexture.decode(Pictures.realAsset(name))!!.let { it.rgb to it.alpha } } }

    override val icons = assets.icons
    override val digits = assets.digits!!

    override fun picture(id: IconId, moment: Int) = moments[id]?.let { it[moment % it.size] } ?: icons.icons.getValue(id).let { it.rgb to it.mask }
    // GameInk nhận chiều cao tính cả phần viền mờ quanh nét chữ.
    override fun write(frame: Mat, text: String, left: Int, baseline: Int, height: Int) { ink.draw(frame, text, left, baseline, height * 37 / 34) }
    override fun width(text: String, height: Int) = ink.width(text, height * 37 / 34).toInt()
}
