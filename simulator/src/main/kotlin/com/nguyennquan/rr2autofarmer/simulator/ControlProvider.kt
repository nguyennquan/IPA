package com.nguyennquan.rr2autofarmer.simulator

import android.content.ContentProvider
import android.content.ContentValues
import android.net.Uri
import android.os.Bundle

/**
 * Kênh để test điều khiển trình mô phỏng qua `ContentResolver.call`:
 *
 * - `start`: đặt kịch bản mới, `arg` là màn hình đầu tiên (mặc định là màn hình tải).
 * - `interrupt`: chen màn hình `arg` vào giữa chừng.
 * - `journal`: đọc những gì màn hình đã nhận.
 * - `layout`: vị trí các rương theo tỷ lệ màn hình, cho cỡ màn hình `width` x `height`.
 */
class ControlProvider : ContentProvider() {
    override fun onCreate() = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle = synchronized(sharedWorld) {
        when (method) {
            "start" -> sharedWorld.start(scenario(extras ?: Bundle.EMPTY), arg?.let(Scene::valueOf) ?: Scene.LOADING)
            "interrupt" -> sharedWorld.interrupt(Scene.valueOf(requireNotNull(arg)))
            "journal" -> return@synchronized journal()
            "layout" -> return@synchronized chests(requireNotNull(extras))
            else -> throw IllegalArgumentException("Không có lệnh $method")
        }
        Bundle.EMPTY
    }

    private fun scenario(b: Bundle): Scenario {
        val usual = Scenario()
        return Scenario(
            cups = b.getIntArray("cups")?.toList() ?: usual.cups,
            roads = b.getStringArray("roads")?.toList() ?: usual.roads,
            tiles = b.getInt("tiles", usual.tiles),
            walls = b.getInt("walls", usual.walls),
            stick = b.getBoolean("stick", usual.stick),
            battleMs = b.getLong("battleMs", usual.battleMs),
            damagePerSecond = b.getFloat("damagePerSecond", usual.damagePerSecond),
            deadlyEvery = b.getInt("deadlyEvery", usual.deadlyEvery),
            chests = b.getInt("chests", usual.chests),
            trapAt = b.getInt("trapAt", usual.trapAt),
            offerEvery = b.getInt("offerEvery", usual.offerEvery),
            loadingMs = b.getLong("loadingMs", usual.loadingMs),
            food = b.getInt("food", usual.food),
            frameMs = b.getLong("frameMs", usual.frameMs),
        )
    }

    private fun journal() = Bundle().apply {
        val j = sharedWorld.journal
        putString("scene", sharedWorld.scene.name)
        putInt("touches", j.touches); putInt("missed", j.missed); putInt("opponents", j.opponents)
        putIntArray("attackedCups", j.attackedCups.toIntArray())
        putInt("battles", j.battles); putInt("wins", j.wins); putInt("losses", j.losses); putInt("loops", j.loops)
        putStringArrayList("fights", ArrayList(j.fights.map { "$it" }))
        putInt("chests", j.chests); putInt("reopenedChests", j.reopenedChests)
        putInt("troops", j.troops); putInt("spells", j.spells); putInt("wastedSlotTaps", j.wastedSlotTaps)
        putFloat("travelled", sharedWorld.march.along); putFloat("health", sharedWorld.health)
        putStringArrayList("forbidden", ArrayList(j.forbidden)); putStringArrayList("escaped", ArrayList(j.escaped))
        putFloatArray("points", j.points.flatMap { listOf(it.first, it.second) }.toFloatArray())
        putFloatArray("lifts", j.lifts.flatMap { listOf(it.first, it.second) }.toFloatArray())
        putInt("gold", sharedWorld.gold); putInt("food", sharedWorld.food); putInt("pearls", sharedWorld.pearls); putInt("gems", sharedWorld.gems)
    }

    private fun chests(b: Bundle): Bundle {
        val layout = Layout(b.getInt("width"), b.getInt("height"))
        val areas = (0 until sharedWorld.scenario.chests).map(layout::chest)
        return Bundle().apply {
            putFloatArray("chests", areas.flatMap { listOf(it.left / layout.width, it.top / layout.height, it.right / layout.width, it.bottom / layout.height) }.toFloatArray())
        }
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, order: String?) = null
    override fun getType(uri: Uri) = null
    override fun insert(uri: Uri, values: ContentValues?) = null
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
}
