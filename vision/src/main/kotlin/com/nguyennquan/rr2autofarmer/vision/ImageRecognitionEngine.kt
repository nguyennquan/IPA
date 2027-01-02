package com.nguyennquan.rr2autofarmer.vision

import com.nguyennquan.rr2autofarmer.automation.ObservationRequest
import com.nguyennquan.rr2autofarmer.battle.BattleReader
import com.nguyennquan.rr2autofarmer.calibration.CalibrationProfile
import com.nguyennquan.rr2autofarmer.calibration.CalibrationRegion
import com.nguyennquan.rr2autofarmer.core.RectPx
import com.nguyennquan.rr2autofarmer.ocr.DigitReader
import com.nguyennquan.rr2autofarmer.ocr.GameText
import com.nguyennquan.rr2autofarmer.ocr.LabelFinder
import com.nguyennquan.rr2autofarmer.ocr.LabelHit
import com.nguyennquan.rr2autofarmer.ocr.NumberReader
import com.nguyennquan.rr2autofarmer.ocr.OpponentReader
import com.nguyennquan.rr2autofarmer.ocr.PriceReader
import com.nguyennquan.rr2autofarmer.ocr.ResourceReader
import com.nguyennquan.rr2autofarmer.ocr.TextReader
import org.opencv.core.Core
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

/**
 * Biến một khung hình thành [ScreenObservation]: chỉ nhìn và mô tả, không quyết định và không thao tác.
 *
 * Trong trận, nút tạm dừng là đủ để biết trận còn chạy nên chữ chỉ được đọc lại định kỳ; mọi màn hình khác đều qua OCR.
 * Không dùng đồng thời từ nhiều luồng.
 */
class ImageRecognitionEngine(
    private val text: TextReader,
    icons: IconSet,
    digits: DigitReader?,
    private val calibration: CalibrationProfile? = null,
    private val userTemplates: List<UserTemplate> = emptyList(),
    requireTwoReaders: Boolean = true,
    private val clock: () -> Long = { System.nanoTime() / 1_000_000 },
) : AutoCloseable {
    private val finder = IconFinder(icons)
    private val numbers = NumberReader(text, digits, requireTwoReaders)
    private val prices = PriceReader(finder, numbers)
    private val opponents = OpponentReader(finder, numbers)
    private val resources = ResourceReader(finder, numbers, calibration)
    private val battle = BattleReader(icons, digits, calibration, clock = clock)
    private val guard = AnchorGuard()
    private var lastTextMs = Long.MIN_VALUE / 2

    /** Lần đọc chữ gần nhất mất bao lâu. */
    private var readingMs = 0L

    override fun close() {
        opponents.close()
        battle.close()
        guard.close()
    }

    suspend fun recognize(frame: Frame, request: ObservationRequest): ScreenObservation = look(frame, request).also {
        if (it.screen in OUTSIDE_BATTLE) battle.isOver()
        guard.remember(frame, it)
    }

    /**
     * Nhìn lại [anchor] của lần nhận diện gần nhất mà không đọc chữ. [pressed] là khi ngón tay đang đặt trên chính nó;
     * nếu không, nó chỉ làm chứng rằng trận đấu còn đang chạy.
     */
    fun stillThere(anchor: DetectedElement, pressed: Boolean, frame: Frame): Boolean {
        val there = guard.isStillThere(anchor, pressed, frame)
        if (there && anchor.element == UiElement.PAUSE_BUTTON) battle.glance(frame)
        return there
    }

    private suspend fun look(frame: Frame, request: ObservationRequest): ScreenObservation {
        if (isBlack(frame)) return ScreenObservation(frame.id, frame.timeMs, frame.size, ScreenKind.BLACK, 1f)
        // Nút tạm dừng còn sáng nghĩa là không có gì che trận đấu, nên đọc chữ chỉ để phòng xa. Hero đứng chờ trong lúc đọc, vì vậy máy đọc chậm thì đọc thưa.
        if (request.battleHud && frame.timeMs - lastTextMs < maxOf(TEXT_INTERVAL_IN_BATTLE_MS, readingMs * TEXT_RARITY_IN_BATTLE)) {
            findPause(frame)?.let { return inBattle(frame, it.score, listOf(DetectedElement(UiElement.PAUSE_BUTTON, it.bounds, it.score))) }
        }

        val from = clock()
        val scene = Scene(frame, text.read(frame.rgb, RectPx(0, 0, frame.size.width, frame.size.height)))
        readingMs = clock() - from
        lastTextMs = frame.timeMs
        val templates = userTemplates.mapNotNull { t -> locate(frame, t)?.let { t.region to it } }
        val labels = LabelFinder.find(scene.lines).let { found -> found + labelsFrom(templates, found) }
        val guess = ScreenClassifier.classify(labels, anchors(frame, labels, templates))
        if (guess.screen == ScreenKind.BATTLE) return inBattle(frame, guess.confidence, guess.elements)

        val priced = guess.elements.map { e -> e to if (e.element in MAY_HAVE_PRICE) prices.onButton(scene, e.bounds) else null }
        val elements = priced.map { (e, price) -> if (price == null) e else e.copy(cost = price.cost) }
        val opponent = if (guess.screen == ScreenKind.OPPONENT) opponents.read(scene, labels) else null
        val read = buildMap {
            opponent?.numbers?.let(::putAll)
            priced.firstOrNull { it.first.element == UiElement.NEXT_OPPONENT_BUTTON }?.second?.reading?.let { put(NumberField.SEARCH_COST, it) }
            priced.firstOrNull { it.first.element == UiElement.ATTACK_BUTTON }?.second?.reading?.let { put(NumberField.ATTACK_COST, it) }
            if (NumberField.CUSTOM_DEFENSE in request.numbers) customDefense(scene)?.let { put(NumberField.CUSTOM_DEFENSE, it) }
            if (guess.screen == ScreenKind.MAIN_MENU) putAll(resources.read(scene, request.numbers))
        }
        val (covered, chests) = (if (guess.screen == ScreenKind.CHAMBER_OF_FORTUNE) chestAreas(frame, templates) else emptyList()).partition(frame::covers)
        val open = chests.map { chest(scene, it) }
        val hidden = covered + scene.mustSee
        return ScreenObservation(
            frame.id, frame.timeMs, frame.size, guess.screen, guess.confidence, elements + open, read, opponentKey = opponent?.key,
            // Cả các nhãn nữa: nếu cửa sổ nổi rời rương mà lại che tiêu đề thì lần sau không còn nhận ra đây là phòng rương.
            mustSee = if (hidden.isEmpty()) emptyList() else hidden + chests + labels.map { it.bounds },
        )
    }

    private fun inBattle(frame: Frame, confidence: Float, elements: List<DetectedElement>) =
        ScreenObservation(frame.id, frame.timeMs, frame.size, ScreenKind.BATTLE, confidence, elements, battle = battle.read(frame))

    private fun findPause(frame: Frame) = finder.find(frame, IconId.PAUSE, frame.part(0f, 0f, 1f, 0.34f))

    /** Icon làm mốc, mỗi icon chỉ tìm ở phần màn hình mà game đặt nó. */
    private fun anchors(frame: Frame, labels: List<LabelHit>, templates: List<Pair<CalibrationRegion, IconMatch>>): List<IconHit> = buildList {
        fun add(id: IconId, match: IconMatch?) = match?.let { add(IconHit(id, it.bounds, it.score.coerceAtMost(1f))) }
        add(IconId.PAUSE, findPause(frame))
        add(IconId.BATTLE, templates.firstOrNull { it.first == CalibrationRegion.SEARCH }?.second ?: finder.find(frame, IconId.BATTLE, frame.part(0.66f, 0.5f, 1f, 1f)))
        add(IconId.CLOSE, finder.find(frame, IconId.CLOSE, frame.part(0.45f, 0f, 1f, 0.6f)))
        add(IconId.BACK, finder.find(frame, IconId.BACK, frame.part(0.7f, 0f, 1f, 0.35f)))
        if (labels.any { it.text == GameText.RAID }) add(IconId.CROWN, finder.find(frame, IconId.CROWN, frame.part(0f, 0f, 1f, 1f)))
    }

    private fun locate(frame: Frame, template: UserTemplate): IconMatch? {
        val area = calibration?.pixels(template.region, frame.size)?.firstOrNull()?.let { it.expand(it.width / 6, it.height / 6) } ?: frame.part(0f, 0f, 1f, 1f)
        val scale = frame.size.height.toFloat() / template.frameHeight
        return TemplateMatcher.find(frame.rgb, template.icon, area, listOf(scale * 0.96f, scale, scale * 1.04f), USER_TEMPLATE_SCORE)
            ?.takeIf { it.brightness >= IconFinder.MIN_BRIGHTNESS && !frame.covers(it.bounds) }
    }

    /** Ảnh mẫu của người dùng thay cho nhãn chữ mà OCR không đọc được. */
    private fun labelsFrom(templates: List<Pair<CalibrationRegion, IconMatch>>, found: List<LabelHit>): List<LabelHit> = templates.mapNotNull { (region, match) ->
        val label = REGION_LABELS[region] ?: return@mapNotNull null
        if (found.any { it.text == label }) null else LabelHit(label, match.bounds, match.score.coerceAtMost(1f))
    }

    /** Vùng tự chọn chỉ có giá trị khi trong đó đúng một con số. */
    private suspend fun customDefense(scene: Scene): NumberReading? {
        val area = calibration?.pixels(CalibrationRegion.DEFENSE_CUP, scene.frame.size)?.firstOrNull() ?: return null
        val tokens = numbers.numberTokens(scene, area)
        return if (tokens.size > 1) NumberReading(null, 0f, tokens.joinToString(" / ") { it.text }) else numbers.read(scene, area, strict = true)
    }

    private fun chestAreas(frame: Frame, templates: List<Pair<CalibrationRegion, IconMatch>>): List<RectPx> {
        val drawn = calibration?.pixels(CalibrationRegion.CHEST, frame.size).orEmpty()
        return drawn + templates.filter { it.first == CalibrationRegion.CHEST }.map { it.second.bounds }.filter { m -> drawn.none { it.intersects(m) } }
    }

    private suspend fun chest(scene: Scene, area: RectPx) =
        DetectedElement(UiElement.CHEST, area, CHEST_CONFIDENCE, prices.onChest(scene, area), look = appearance(scene.frame, area))

    private fun appearance(frame: Frame, area: RectPx): Look = matScope {
        val small = mat()
        Imgproc.resize(own(frame.rgb.submat(area.insideOf(frame.rgb).toCv())), small, Size(LOOK_SIDE, LOOK_SIDE), 0.0, 0.0, Imgproc.INTER_AREA)
        val bytes = ByteArray((small.total() * small.elemSize()).toInt()).also { small.get(0, 0, it) }
        Look(bytes.map { it.toInt() and 0xFF })
    }

    private fun isBlack(frame: Frame): Boolean = matScope {
        val small = mat()
        Imgproc.resize(frame.rgb, small, Size(96.0, 54.0), 0.0, 0.0, Imgproc.INTER_AREA)
        val sx = 96f / frame.size.width; val sy = 54f / frame.size.height
        for (h in frame.hidden) {
            val r = RectPx((h.left * sx).toInt() - 1, (h.top * sy).toInt() - 1, (h.right * sx).toInt() + 2, (h.bottom * sy).toInt() + 2).insideOf(small)
            if (r.width > 0 && r.height > 0) own(small.submat(r.toCv())).setTo(Scalar.all(0.0))
        }
        Core.minMaxLoc(own(small.reshape(1))).maxVal < BLACK_LEVEL
    }

    private companion object {
        const val TEXT_INTERVAL_IN_BATTLE_MS = 2_000L
        const val TEXT_RARITY_IN_BATTLE = 8
        const val BLACK_LEVEL = 26.0
        const val USER_TEMPLATE_SCORE = 0.82f

        // Vị trí rương do người dùng vẽ và màn hình đã được tiêu đề xác nhận.
        const val CHEST_CONFIDENCE = 0.9f
        const val LOOK_SIDE = 8.0

        /** Màn hình chỉ có khi trận đã xong. Hộp hồi sinh, bảng tạm dừng và một khung hình lạ thì vẫn thuộc về trận đang đánh. */
        val OUTSIDE_BATTLE = ScreenKind.entries.toSet() - setOf(ScreenKind.BATTLE, ScreenKind.BATTLE_PAUSED, ScreenKind.REVIVE, ScreenKind.POPUP, ScreenKind.UNKNOWN, ScreenKind.BLACK)

        val MAY_HAVE_PRICE = setOf(
            UiElement.ATTACK_BUTTON, UiElement.NEXT_OPPONENT_BUTTON, UiElement.CONTINUE_BUTTON, UiElement.COLLECT_BUTTON, UiElement.CLAIM_BUTTON,
            UiElement.OPEN_BUTTON, UiElement.KEEP_BUTTON, UiElement.GIVE_UP_BUTTON, UiElement.RETREAT_BUTTON, UiElement.RESUME_BUTTON,
            UiElement.RETRY_BUTTON, UiElement.OK_BUTTON,
        )
        val REGION_LABELS = mapOf(
            CalibrationRegion.ATTACK to GameText.ATTACK, CalibrationRegion.NEXT_OPPONENT to GameText.NEW_ENEMY,
            CalibrationRegion.VICTORY to GameText.VICTORY, CalibrationRegion.DEFEAT to GameText.DEFEAT,
            CalibrationRegion.CONTINUE to GameText.CONTINUE, CalibrationRegion.COLLECT to GameText.COLLECT,
        )
    }
}
